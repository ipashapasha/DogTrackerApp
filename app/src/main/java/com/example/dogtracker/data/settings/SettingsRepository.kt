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
}

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class DataStoreSettingsRepository(private val dataStore: DataStore<Preferences>) : SettingsRepository {
    override val notificationPermissionAsked: Flow<Boolean> =
        dataStore.data.map { it[NOTIFICATION_PERMISSION_ASKED] ?: false }

    override suspend fun setNotificationPermissionAsked() {
        dataStore.edit { it[NOTIFICATION_PERMISSION_ASKED] = true }
    }

    private companion object {
        val NOTIFICATION_PERMISSION_ASKED = booleanPreferencesKey("notification_permission_asked")
    }
}
