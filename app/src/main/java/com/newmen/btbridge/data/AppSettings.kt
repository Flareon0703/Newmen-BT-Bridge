package com.newmen.btbridge.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** User-visible preferences. All defaults are safe for a gaming-first bridge. */
data class SettingsData(
    val autoStartOnLaunch: Boolean = true,
    val autoStartOnUsbAttach: Boolean = true,
    val autoConnectLastHost: Boolean = true,
    val autoReconnect: Boolean = true,
    val preferNewmen: Boolean = true,
    val gdModeDefault: Boolean = true,
    val gdKeepScreenOn: Boolean = true,
    val keepScreenOn: Boolean = false,
    val diagnosticLogging: Boolean = false,
    val autoCheckUpdates: Boolean = true
)

class AppSettings(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<SettingsData> = _state
    val current: SettingsData get() = _state.value

    init {
        DiagnosticsLog.verbose = _state.value.diagnosticLogging
    }

    private fun load(): SettingsData = SettingsData(
        autoStartOnLaunch = prefs.getBoolean(KEY_AUTO_START_LAUNCH, true),
        autoStartOnUsbAttach = prefs.getBoolean(KEY_AUTO_START_USB, true),
        autoConnectLastHost = prefs.getBoolean(KEY_AUTO_CONNECT_LAST, true),
        autoReconnect = prefs.getBoolean(KEY_AUTO_RECONNECT, true),
        preferNewmen = prefs.getBoolean(KEY_PREFER_NEWMEN, true),
        gdModeDefault = prefs.getBoolean(KEY_GD_DEFAULT, true),
        gdKeepScreenOn = prefs.getBoolean(KEY_GD_KEEP_SCREEN_ON, true),
        keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, false),
        diagnosticLogging = prefs.getBoolean(KEY_DIAGNOSTIC_LOGGING, false),
        autoCheckUpdates = prefs.getBoolean(KEY_AUTO_CHECK_UPDATES, true)
    )

    fun update(transform: (SettingsData) -> SettingsData) {
        val next = transform(_state.value)
        _state.value = next
        prefs.edit()
            .putBoolean(KEY_AUTO_START_LAUNCH, next.autoStartOnLaunch)
            .putBoolean(KEY_AUTO_START_USB, next.autoStartOnUsbAttach)
            .putBoolean(KEY_AUTO_CONNECT_LAST, next.autoConnectLastHost)
            .putBoolean(KEY_AUTO_RECONNECT, next.autoReconnect)
            .putBoolean(KEY_PREFER_NEWMEN, next.preferNewmen)
            .putBoolean(KEY_GD_DEFAULT, next.gdModeDefault)
            .putBoolean(KEY_GD_KEEP_SCREEN_ON, next.gdKeepScreenOn)
            .putBoolean(KEY_KEEP_SCREEN_ON, next.keepScreenOn)
            .putBoolean(KEY_DIAGNOSTIC_LOGGING, next.diagnosticLogging)
            .putBoolean(KEY_AUTO_CHECK_UPDATES, next.autoCheckUpdates)
            .apply()
        DiagnosticsLog.verbose = next.diagnosticLogging
    }

    val lastHostAddress: String? get() = prefs.getString(KEY_LAST_HOST_ADDRESS, null)
    val lastHostName: String? get() = prefs.getString(KEY_LAST_HOST_NAME, null)

    fun saveLastHost(address: String, name: String?) {
        prefs.edit()
            .putString(KEY_LAST_HOST_ADDRESS, address)
            .putString(KEY_LAST_HOST_NAME, name ?: address)
            .apply()
    }

    private companion object {
        const val KEY_AUTO_START_LAUNCH = "auto_start_launch"
        const val KEY_AUTO_START_USB = "auto_start_usb"
        const val KEY_AUTO_CONNECT_LAST = "auto_connect_last"
        const val KEY_AUTO_RECONNECT = "auto_reconnect"
        const val KEY_PREFER_NEWMEN = "prefer_newmen"
        const val KEY_GD_DEFAULT = "gd_default"
        const val KEY_GD_KEEP_SCREEN_ON = "gd_keep_screen_on"
        const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        const val KEY_DIAGNOSTIC_LOGGING = "diagnostic_logging"
        const val KEY_AUTO_CHECK_UPDATES = "auto_check_updates"
        const val KEY_LAST_HOST_ADDRESS = "last_host_address"
        const val KEY_LAST_HOST_NAME = "last_host_name"
    }
}
