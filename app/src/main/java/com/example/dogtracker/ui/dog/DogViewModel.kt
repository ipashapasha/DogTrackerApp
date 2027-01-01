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
import com.example.dogtracker.data.db.Dog
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.RecordRepository
import com.example.dogtracker.data.repo.ScheduleRepository
import com.example.dogtracker.ui.history.HistoryList
import com.example.dogtracker.ui.history.WeightChange
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId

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
)

/** The outcome of a backup action, shown once. */
enum class BackupResult { EXPORTED, RESTORED, NOT_A_BACKUP, NEWER_VERSION, FAILED }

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

    private val _backupResult = MutableStateFlow<BackupResult?>(null)
    val backupResult: StateFlow<BackupResult?> = _backupResult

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
            weightChange = latest?.let { HistoryList.weightChange(it, weights) },
            procedures = types,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun saveProfile(input: ProfileInput) {
        val dog = uiState.value?.dog ?: return
        viewModelScope.launch {
            val photo = when (val change = input.photo) {
                PhotoChange.Keep -> dog.photoUri
                PhotoChange.Remove -> null
                is PhotoChange.Replace -> photoStore.import(change.uri)
            }
            dogRepository.updateDog(
                dog.copy(
                    name = input.name.trim(),
                    breed = input.breed.trim().takeIf { it.isNotEmpty() },
                    birthDate = input.birthDate,
                    birthDayKnown = input.birthDate == null || input.birthDayKnown,
                    photoUri = photo,
                )
            )
            if (photo != dog.photoUri) dog.photoUri?.let { photoStore.delete(it) }
        }
    }

    /** New interval, and for a custom procedure a new name (its voice keywords follow the name). */
    fun updateProcedure(type: ProcedureType, intervalDays: Int, name: String?) {
        val newName = name?.trim()?.takeIf { it.isNotEmpty() && type.builtIn == null }
        viewModelScope.launch {
            scheduleRepository.updateProcedure(
                type.copy(
                    intervalDays = intervalDays,
                    name = newName ?: type.name,
                    keywords = newName?.let(ScheduleRepository::keywordsFor) ?: type.keywords,
                )
            )
        }
    }

    fun addProcedure(name: String, intervalDays: Int) {
        if (name.isBlank()) return
        viewModelScope.launch { scheduleRepository.addCustomProcedure(name, intervalDays) }
    }

    fun exportBackup(uri: String) = runBackup(BackupResult.EXPORTED) { backups.export(uri) }

    /** Replaces everything with the file's contents; the screen asks for confirmation first. */
    fun importBackup(uri: String) = runBackup(BackupResult.RESTORED) { backups.import(uri) }

    fun backupResultShown() {
        _backupResult.value = null
    }

    private fun runBackup(success: BackupResult, action: suspend () -> Unit) {
        viewModelScope.launch {
            _backupResult.value = try {
                action()
                success
            } catch (e: BackupFormatException) {
                if (e.newerVersion) BackupResult.NEWER_VERSION else BackupResult.NOT_A_BACKUP
            } catch (e: IOException) {
                BackupResult.FAILED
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
