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
import com.example.dogtracker.data.settings.SettingsRepository
import com.example.dogtracker.domain.calendar.CalendarPeriod
import com.example.dogtracker.domain.calendar.DayMark
import com.example.dogtracker.domain.calendar.withNeighbors
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalDate

class TodayViewModel(
    dogRepository: DogRepository,
    private val eventRepository: EventRepository,
    private val scheduleRepository: ScheduleRepository,
    private val settingsRepository: SettingsRepository,
    currentDate: Flow<LocalDate>,
    /** Removes a reminder notification that's still showing for a procedure just marked done. */
    private val cancelReminder: (procedureTypeId: Long) -> Unit,
) : ViewModel() {

    private val undo = MutableStateFlow<DoneMessage?>(null)
    private val calendarPeriod = MutableStateFlow<CalendarPeriod?>(null)
    private val requestNotificationPermission = MutableStateFlow(false)

    /** Procedure types being saved right now, so a double tap doesn't record twice. */
    private val inFlight = mutableSetOf<Long>()

    private val prompts = combine(
        undo,
        requestNotificationPermission,
        settingsRepository.notificationPermissionAsked,
    ) { undo, request, asked -> Prompts(undo, request, asked) }

    /** Null until the first data arrives from the database. */
    val uiState: StateFlow<TodayUiState?> = combine(
        currentDate,
        dogRepository.observeDog(),
        eventRepository.observeLatestWeight(),
        scheduleRepository.observeDueItems(),
        prompts,
    ) { today, dog, latestWeight, dueItems, prompts ->
        TodayUiState(
            today = today,
            dog = DogHeader.from(dog, latestWeight, today),
            sections = DueSections.from(dueItems, today),
            undo = prompts.undo,
            requestNotificationPermission = prompts.requestNotificationPermission,
            notificationPermissionAsked = prompts.notificationPermissionAsked,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /**
     * Marks for the calendar's current period and its neighbors (shown while swiping to them);
     * updates when records, due dates or the day change.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    val calendarMarks: StateFlow<Map<LocalDate, List<DayMark>>> =
        combine(calendarPeriod.filterNotNull(), currentDate, ::Pair)
            .flatMapLatest { (period, today) -> scheduleRepository.observeDayMarks(period.withNeighbors(), today) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** The screen keeps the period (it survives rotation there) and tells the ViewModel what it shows. */
    fun showCalendarPeriod(period: CalendarPeriod) {
        calendarPeriod.value = period
    }

    fun markDone(type: ProcedureType) {
        // The button only exists once state is loaded.
        val today = uiState.value?.today ?: return
        if (!inFlight.add(type.id)) return
        viewModelScope.launch {
            try {
                val eventId = eventRepository.markProcedureDone(type.id, EventSource.TAP)
                cancelReminder(type.id)
                // Recording closes any open plan of this type, so the next date comes from the interval.
                undo.value = DoneMessage(eventId, type, today.plusDays(type.intervalDays.toLong()))
                // The first mark is when reminders start to make sense, so that's when we ask.
                if (!settingsRepository.notificationPermissionAsked.first()) {
                    requestNotificationPermission.value = true
                }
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

    /** The system dialog was shown and answered, or wasn't needed (already granted, Android 12 and lower). */
    fun onNotificationPermissionHandled() {
        requestNotificationPermission.value = false
        viewModelScope.launch { settingsRepository.setNotificationPermissionAsked() }
    }

    private data class Prompts(
        val undo: DoneMessage?,
        val requestNotificationPermission: Boolean,
        val notificationPermissionAsked: Boolean,
    )

    companion object {
        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val container = (this[APPLICATION_KEY] as DogTrackerApplication).container
                TodayViewModel(
                    container.dogRepository,
                    container.eventRepository,
                    container.scheduleRepository,
                    container.settingsRepository,
                    container.currentDate,
                    container.reminderNotifier::cancel,
                )
            }
        }
    }
}
