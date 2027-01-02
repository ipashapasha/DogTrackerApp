package com.example.dogtracker.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.RecordRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class HistoryViewModel(
    private val eventRepository: EventRepository,
    recordRepository: RecordRepository,
    currentDate: Flow<LocalDate>,
    private val now: () -> Instant,
    private val zone: () -> ZoneId,
) : ViewModel() {

    private val filter = MutableStateFlow(HistoryFilter.ALL)
    private val editingId = MutableStateFlow<Long?>(null)
    private val deleted = MutableStateFlow<DeletedMessage?>(null)

    private data class Built(val filter: HistoryFilter, val days: List<HistoryDay>, val noRecords: Boolean)

    // Rebuilt only when the records, the procedure names or the filter change, not when a sheet or snackbar does.
    private val built = combine(
        eventRepository.observeEvents(),
        recordRepository.observeProcedureTypes(),
        filter,
    ) { events, types, filter ->
        Built(filter, HistoryList.build(events, types, filter, zone()), events.isEmpty())
    }

    /** Null until the first data arrives from the database. */
    val uiState: StateFlow<HistoryUiState?> = combine(
        currentDate,
        built,
        editingId,
        deleted,
    ) { today, built, editingId, deleted ->
        HistoryUiState(
            today = today,
            filter = built.filter,
            days = built.days,
            noRecords = built.noRecords,
            // The edit sheet opens from a row on screen, so the shown list has it.
            editing = editingId?.let { id -> built.days.firstNotNullOfOrNull { day -> day.items.firstOrNull { it.event.id == id } } },
            deleted = deleted,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun setFilter(value: HistoryFilter) {
        filter.value = value
    }

    fun delete(item: HistoryItem) {
        viewModelScope.launch {
            deleted.value = DeletedMessage(eventRepository.deleteForUndo(item.event), item)
        }
    }

    fun undoDelete(message: DeletedMessage) {
        deleted.update { if (it == message) null else it }
        viewModelScope.launch { eventRepository.restore(message.deleted) }
    }

    /** The snackbar timed out or was swiped away; the record stays deleted. */
    fun deleteDismissed(message: DeletedMessage) {
        deleted.update { if (it == message) null else it }
    }

    fun startEdit(item: HistoryItem) {
        editingId.value = item.event.id
    }

    fun cancelEdit() {
        editingId.value = null
    }

    /** Only the fields the sheet shows are passed (blank clears them); null ones stay as they were. */
    fun saveEdit(item: HistoryItem, at: LocalDateTime, drug: String?, weightGrams: Int?, note: String?) {
        val event = item.event
        val weightChanged = weightGrams != null && weightGrams != event.weightGrams
        // The date picker stops at today, but today with a later hour would still be in the future.
        val updated = event.copy(
            at = minOf(at.atZone(zone()).toInstant(), now()),
            drug = if (drug != null) drug.trim().takeIf { it.isNotEmpty() } else event.drug,
            weightGrams = weightGrams ?: event.weightGrams,
            // "41 lb" no longer describes a corrected value.
            rawValue = if (weightChanged) null else event.rawValue,
            note = if (note != null) note.trim().takeIf { it.isNotEmpty() } else event.note,
        )
        editingId.value = null
        viewModelScope.launch { eventRepository.update(updated) }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as DogTrackerApplication).container
                HistoryViewModel(
                    container.eventRepository,
                    container.recordRepository,
                    container.currentDate,
                    container.now,
                    container.zone,
                )
            }
        }
    }
}
