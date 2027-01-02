package com.example.dogtracker.data.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataStoreSettingsRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "settings.preferences_pb") }

    private fun flags(settings: SettingsRepository) = suspend {
        listOf(
            settings.notificationPermissionAsked.first(),
            settings.microphonePermissionAsked.first(),
            settings.cameraPermissionAsked.first(),
            settings.onboardingDone.first(),
        )
    }

    @Test
    fun `everything starts unasked and each flag sticks across restarts`() = runTest {
        val firstScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val first = DataStoreSettingsRepository(PreferenceDataStoreFactory.create(scope = firstScope) { file })
        assertEquals(listOf(false, false, false, false), flags(first)())

        first.setMicrophonePermissionAsked()
        assertEquals(listOf(false, true, false, false), flags(first)())
        first.setNotificationPermissionAsked()
        first.setCameraPermissionAsked()
        first.setOnboardingDone()
        assertEquals(listOf(true, true, true, true), flags(first)())
        firstScope.cancel()

        // A new process reads the same file.
        val secondScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler) + Job())
        val second = DataStoreSettingsRepository(PreferenceDataStoreFactory.create(scope = secondScope) { file })
        assertEquals(listOf(true, true, true, true), flags(second)())
        secondScope.cancel()
    }
}
