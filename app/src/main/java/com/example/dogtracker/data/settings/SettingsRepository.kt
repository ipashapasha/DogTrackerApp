package com.example.dogtracker.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Small app settings kept in DataStore (not in Room: they aren't part of the backup). */
interface SettingsRepository {
    /** Whether the POST_NOTIFICATIONS request has already been shown (or wasn't needed). */
    val notificationPermissionAsked: Flow<Boolean>

    suspend fun setNotificationPermissionAsked()

    /** Whether RECORD_AUDIO has been requested; tells "never asked" from "don't ask again". */
    val microphonePermissionAsked: Flow<Boolean>

    suspend fun setMicrophonePermissionAsked()

    /** Whether CAMERA has been requested (passport scan); tells "never asked" from "don't ask again". */
    val cameraPermissionAsked: Flow<Boolean>

    suspend fun setCameraPermissionAsked()

    /** The voice onboarding was finished or skipped; it isn't offered again. */
    val onboardingDone: Flow<Boolean>

    suspend fun setOnboardingDone()
}

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class DataStoreSettingsRepository(private val dataStore: DataStore<Preferences>) : SettingsRepository {
    override val notificationPermissionAsked: Flow<Boolean> =
        dataStore.data.map { it[NOTIFICATION_PERMISSION_ASKED] ?: false }

    override suspend fun setNotificationPermissionAsked() {
        dataStore.edit { it[NOTIFICATION_PERMISSION_ASKED] = true }
    }

    override val microphonePermissionAsked: Flow<Boolean> =
        dataStore.data.map { it[MICROPHONE_PERMISSION_ASKED] ?: false }

    override suspend fun setMicrophonePermissionAsked() {
        dataStore.edit { it[MICROPHONE_PERMISSION_ASKED] = true }
    }

    override val cameraPermissionAsked: Flow<Boolean> =
        dataStore.data.map { it[CAMERA_PERMISSION_ASKED] ?: false }

    override suspend fun setCameraPermissionAsked() {
        dataStore.edit { it[CAMERA_PERMISSION_ASKED] = true }
    }

    override val onboardingDone: Flow<Boolean> = dataStore.data.map { it[ONBOARDING_DONE] ?: false }

    override suspend fun setOnboardingDone() {
        dataStore.edit { it[ONBOARDING_DONE] = true }
    }

    private companion object {
        val NOTIFICATION_PERMISSION_ASKED = booleanPreferencesKey("notification_permission_asked")
        val MICROPHONE_PERMISSION_ASKED = booleanPreferencesKey("microphone_permission_asked")
        val CAMERA_PERMISSION_ASKED = booleanPreferencesKey("camera_permission_asked")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }
}
