package com.example.dogtracker.di

import android.content.Context
import com.example.dogtracker.data.PhotoStore
import com.example.dogtracker.data.backup.BackupRepository
import com.example.dogtracker.data.db.AppDatabase
import com.example.dogtracker.data.repo.DogRepository
import com.example.dogtracker.data.repo.EventRepository
import com.example.dogtracker.data.repo.ParserContextRepository
import com.example.dogtracker.data.repo.PassportImportRepository
import com.example.dogtracker.data.repo.RecordRepository
import com.example.dogtracker.data.repo.ScheduleRepository
import com.example.dogtracker.data.repo.WidgetRepository
import com.example.dogtracker.data.repo.dateTicker
import com.example.dogtracker.data.settings.DataStoreSettingsRepository
import com.example.dogtracker.data.settings.SettingsRepository
import com.example.dogtracker.data.settings.settingsDataStore
import com.example.dogtracker.reminders.AndroidReminderNotifier
import com.example.dogtracker.reminders.ReminderActions
import com.example.dogtracker.reminders.ReminderScheduler
import com.example.dogtracker.scan.AndroidPageStore
import com.example.dogtracker.scan.GeminiNanoReader
import com.example.dogtracker.scan.MlKitPageRecognizer
import com.example.dogtracker.scan.OcrDumps
import com.example.dogtracker.widget.WidgetRefreshScheduler
import com.example.dogtracker.widget.WidgetUpdater
import com.example.dogtracker.widget.updateWidgets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Hand-written dependency container (no Hilt in the MVP). One instance lives in the Application. */
class AppContainer(context: Context) {
    // Read on every call so a time zone change takes effect without restarting the app.
    val now: () -> Instant = Instant::now
    val zone: () -> ZoneId = ZoneId::systemDefault

    /** For work that must outlive a screen, e.g. the notification "Отметить" action. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Today's local date, re-emitted after midnight. */
    val currentDate: Flow<LocalDate> = dateTicker(now, zone)

    val database: AppDatabase = AppDatabase.build(context)

    val settingsRepository: SettingsRepository = DataStoreSettingsRepository(context.settingsDataStore)

    val dogRepository = DogRepository(database.dogDao())

    val eventRepository = EventRepository(dogRepository, database.eventDao(), now)

    val scheduleRepository = ScheduleRepository(
        dogRepository,
        database.procedureTypeDao(),
        database.eventDao(),
        database.planDao(),
        shareScope = applicationScope,
        zone = zone,
    )

    val parserContextRepository = ParserContextRepository(
        dogRepository,
        database.procedureTypeDao(),
        database.eventDao(),
        now,
        zone,
    )

    val recordRepository = RecordRepository(
        dogRepository,
        database.procedureTypeDao(),
        database.eventDao(),
        now,
        zone,
    )

    val photoStore = PhotoStore(context)

    val pageStore = AndroidPageStore(context)

    val passportImportRepository = PassportImportRepository(
        dogRepository,
        database.procedureTypeDao(),
        database.eventDao(),
        now,
        zone,
    )

    val pageRecognizer by lazy { MlKitPageRecognizer() }

    val handwritingReader by lazy { GeminiNanoReader() }

    /** Debug builds only (see ScanViewModel). */
    val ocrDumps by lazy { OcrDumps(context) }

    val backupRepository = BackupRepository(context.contentResolver, database.backupDao(), photoStore, now)

    val widgetRepository = WidgetRepository(scheduleRepository, currentDate)

    // Room's invalidation signal for the tables the widgets read: no query runs until a redraw needs one.
    val widgetUpdater = WidgetUpdater(
        changes = database.invalidationTracker.createFlow("events", "plans", "procedure_types").map { },
        currentDate = currentDate,
        scope = applicationScope,
        redraw = { updateWidgets(context) },
    )

    val widgetRefreshScheduler = WidgetRefreshScheduler(context, now, zone)

    val reminderNotifier = AndroidReminderNotifier(context)

    val reminderScheduler = ReminderScheduler(context, now, zone)

    val reminderActions = ReminderActions(eventRepository, reminderNotifier, reminderScheduler::snooze)
}
