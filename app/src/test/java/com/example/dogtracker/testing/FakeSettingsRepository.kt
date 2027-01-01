package com.example.dogtracker.testing

import com.example.dogtracker.data.settings.SettingsRepository
import kotlinx.coroutines.flow.MutableStateFlow

class FakeSettingsRepository : SettingsRepository {
    override val notificationPermissionAsked = MutableStateFlow(false)

    override suspend fun setNotificationPermissionAsked() {
        notificationPermissionAsked.value = true
    }

    override val microphonePermissionAsked = MutableStateFlow(false)

    override suspend fun setMicrophonePermissionAsked() {
        microphonePermissionAsked.value = true
    }
}
