package com.example.dogtracker.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.dogtracker.DogTrackerApplication
import com.example.dogtracker.data.db.EventSource
import com.example.dogtracker.data.db.ProcedureType
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.ScheduleRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

class TodayViewModel(
    dogRepository: DogRepository,
    private val eventRepository: EventRepository,
    scheduleRepository: ScheduleRepository,
    currentDate: Flow<LocalDate>,
) : ViewModel() {

    private val undo = MutableStateFlow<DoneMessage?>(null)

    /** Procedure types being saved right now, so a double tap doesn't record twice. */
    private val inFlight = mutableSetOf<Long>()

    /** Null until the first data arrives from the database. */
    val uiState: StateFlow<TodayUiState?> = combine(
        currentDate,
        dogRepository.observeDog(),
        eventRepository.observeLatestWeight(),
        scheduleRepository.observeDueItems(),
        undo,
    ) { today, dog, latestWeight, dueItems, undo ->
        TodayUiState(
            today = today,
            dog = DogHeader.from(dog, latestWeight, today),
            sections = DueSections.from(dueItems, today),
            undo = undo,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun markDone(type: ProcedureType) {
        // The button only exists once state is loaded.
        val today = uiState.value?.today ?: return
        if (!inFlight.add(type.id)) return
        viewModelScope.launch {
            try {
                val eventId = eventRepository.markProcedureDone(type.id, EventSource.TAP)
                // Recording closes any open plan of this type, so the next date comes from the interval.
                undo.value = DoneMessage(eventId, type, today.plusDays(type.intervalDays.toLong()))
            } finally {
                inFlight.remove(type.id)
            }
        }
    }

    fun undo(message: DoneMessage) {
        undo.update { if (it == message) null else it }
        viewModelScope.launch { eventRepository.deleteEvent(message.eventId) }
    }

    /** The snackbar timed out or was swiped away; the record stays. */
    fun undoDismissed(message: DoneMessage) {
        undo.update { if (it == message) null else it }
    }

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as DogTrackerApplication).container
                TodayViewModel(
                    container.dogRepository,
                    container.eventRepository,
                    container.scheduleRepository,
                    container.currentDate,
                )
            }
        }
    }
}
