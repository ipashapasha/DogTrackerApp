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
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class HistoryViewModel(
    private val eventRepository: EventRepository,
    recordRepository: RecordRepository,
    currentDate: Flow<LocalDate>,
    private val zone: () -> ZoneId,
) : ViewModel() {

    private val filter = MutableStateFlow(HistoryFilter.ALL)
    private val editingId = MutableStateFlow<Long?>(null)
    private val deleted = MutableStateFlow<DeletedMessage?>(null)

    private val prompts = combine(filter, editingId, deleted, ::Triple)

    /** Null until the first data arrives from the database. */
    val uiState: StateFlow<HistoryUiState?> = combine(
        currentDate,
        eventRepository.observeEvents(),
        recordRepository.observeProcedureTypes(),
        prompts,
    ) { today, events, types, (filter, editingId, deleted) ->
        val days = HistoryList.build(events, types, filter, zone())
        HistoryUiState(
            today = today,
            filter = filter,
            days = days,
            noRecords = events.isEmpty(),
            editing = editingId?.let { id ->
                HistoryList.build(events.filter { it.id == id }, types, HistoryFilter.ALL, zone())
                    .firstOrNull()?.items?.firstOrNull()
            },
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

    /** Only the fields that make sense for the record's kind are passed; the rest stay as they were. */
    fun saveEdit(item: HistoryItem, at: LocalDateTime, drug: String?, weightGrams: Int?, note: String?) {
        val event = item.event
        val weightChanged = weightGrams != null && weightGrams != event.weightGrams
        val updated = event.copy(
            at = at.atZone(zone()).toInstant(),
            drug = drug?.trim()?.takeIf { it.isNotEmpty() },
            weightGrams = weightGrams ?: event.weightGrams,
            // "41 lb" no longer describes a corrected value.
            rawValue = if (weightChanged) null else event.rawValue,
            note = note?.trim()?.takeIf { it.isNotEmpty() } ?: event.note,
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
                    container.zone,
                )
            }
        }
    }
}
