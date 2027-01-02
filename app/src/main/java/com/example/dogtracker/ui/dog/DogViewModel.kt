package com.example.dogtracker.ui.dog

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.data.PhotoFiles
import com.example.dogtracker.data.backup.BackupFormatException
import com.example.dogtracker.data.backup.Backups
import com.example.dogtracker.data.db.CareCategory
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.RecordRepository
import com.example.dogtracker.data.repo.ScheduleRepository
import com.example.dogtracker.domain.profile.PetIdentifiers
import com.example.dogtracker.ui.history.HistoryList
import com.example.dogtracker.ui.history.WeightChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId
import kotlin.coroutines.cancellation.CancellationException

data class WeightPoint(val date: LocalDate, val grams: Int)

data class DogUiState(
    val today: LocalDate,
    val dog: Dog,
    /** Weights of the last year, oldest first, for the chart. */
    val weights: List<WeightPoint>,
    val latestWeightGrams: Int?,
    val weightChange: WeightChange?,
    val procedures: List<ProcedureType>,
)

/** What to do with the photo when the profile is saved. */
sealed interface PhotoChange {
    data object Keep : PhotoChange
    data object Remove : PhotoChange
    /** [uri] from the photo picker, as a string so the ViewModel stays free of Android types. */
    data class Replace(val uri: String) : PhotoChange
}

data class ProfileInput(
    val name: String,
    val breed: String,
    val birthDate: LocalDate?,
    val birthDayKnown: Boolean,
    val photo: PhotoChange = PhotoChange.Keep,
    val chipNumber: String = "",
    val tattooNumber: String = "",
)

/** A one-time message on the Dog tab: backup outcomes, or a photo that couldn't be opened. */
enum class DogNotice { EXPORTED, RESTORED, NOT_A_BACKUP, NEWER_VERSION, FAILED, PHOTO_FAILED }

class DogViewModel(
    private val dogRepository: DogRepository,
    eventRepository: EventRepository,
    records: RecordRepository,
    private val scheduleRepository: ScheduleRepository,
    private val photoStore: PhotoFiles,
    private val backups: Backups,
    currentDate: Flow<LocalDate>,
    private val zone: () -> ZoneId,
) : ViewModel() {

    private val _notice = MutableStateFlow<DogNotice?>(null)
    val notice: StateFlow<DogNotice?> = _notice

    /** Null until the first data arrives from the database. */
    val uiState: StateFlow<DogUiState?> = combine(
        currentDate,
        dogRepository.observeDog(),
        eventRepository.observeWeights(),
        records.observeProcedureTypes(),
    ) { today, dog, weights, types ->
        val latest = weights.lastOrNull()
        val yearAgo = today.minusYears(1)
        DogUiState(
            today = today,
            dog = dog,
            weights = weights
                .map { WeightPoint(it.at.atZone(zone()).toLocalDate(), it.weightGrams!!) }
                .filter { !it.date.isBefore(yearAgo) },
            latestWeightGrams = latest?.weightGrams,
            weightChange = HistoryList.latestWeightChange(weights),
            procedures = types,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun saveProfile(input: ProfileInput) {
        val dog = uiState.value?.dog ?: return
        viewModelScope.launch {
            val photo = when (val change = input.photo) {
                PhotoChange.Keep -> dog.photoUri
                PhotoChange.Remove -> null
                // A corrupt or unsupported image, or a revoked cloud URI: keep the old photo, still save the rest.
                is PhotoChange.Replace -> try {
                    photoStore.import(change.uri)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _notice.value = DogNotice.PHOTO_FAILED
                    dog.photoUri
                }
            }
            dogRepository.updateDog(
                dog.copy(
                    name = input.name.trim(),
                    breed = input.breed.trim().takeIf { it.isNotEmpty() },
                    birthDate = input.birthDate,
                    birthDayKnown = input.birthDate == null || input.birthDayKnown,
                    photoUri = photo,
                    chipNumber = PetIdentifiers.normalizeChip(input.chipNumber),
                    tattooNumber = PetIdentifiers.normalizeTattoo(input.tattooNumber),
                )
            )
            if (photo != dog.photoUri) dog.photoUri?.let { photoStore.delete(it) }
        }
    }

    /** New interval, and for a custom procedure a new name (its voice keywords follow the name), category and emoji. */
    fun updateProcedure(
        type: ProcedureType,
        intervalDays: Int,
        name: String?,
        category: CareCategory? = null,
        emoji: String? = type.emoji,
    ) {
        val newName = name?.trim()?.takeIf { it.isNotEmpty() && type.builtIn == null }
        viewModelScope.launch {
            scheduleRepository.updateProcedure(
                type.copy(
                    intervalDays = intervalDays,
                    name = newName ?: type.name,
                    keywords = newName?.let(ScheduleRepository::keywordsFor) ?: type.keywords,
                    category = category?.takeIf { type.builtIn == null } ?: type.category,
                    emoji = emoji.takeIf { type.builtIn == null },
                )
            )
        }
    }

    fun addProcedure(name: String, intervalDays: Int, category: CareCategory = CareCategory.CARE, emoji: String? = null) {
        if (name.isBlank()) return
        viewModelScope.launch { scheduleRepository.addCustomProcedure(name, intervalDays, category, emoji) }
    }

    fun exportBackup(uri: String) = runBackup(DogNotice.EXPORTED) { backups.export(uri) }

    /** Replaces everything with the file's contents; the screen asks for confirmation first. */
    fun importBackup(uri: String) = runBackup(DogNotice.RESTORED) { backups.import(uri) }

    fun noticeShown() {
        _notice.value = null
    }

    private fun runBackup(success: DogNotice, action: suspend () -> Unit) {
        viewModelScope.launch {
            _notice.value = try {
                action()
                success
            } catch (e: BackupFormatException) {
                if (e.newerVersion) DogNotice.NEWER_VERSION else DogNotice.NOT_A_BACKUP
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // IOException, but also providers that reject the mode (IllegalArgumentException)
                // or a lost document grant (SecurityException).
                DogNotice.FAILED
            }
        }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as DogTrackerApplication).container
                DogViewModel(
                    container.dogRepository,
                    container.eventRepository,
                    container.recordRepository,
                    container.scheduleRepository,
                    container.photoStore,
                    container.backupRepository,
                    container.currentDate,
                    container.zone,
                )
            }
        }
    }
}
