package com.newmen.btbridge.service

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import com.newmen.btbridge.input.KeyInputHub

/**
 * Optional fallback input capture. When the user enables this service, Android
 * delivers hardware key events system-wide, including while the bridge app is
 * not the focused window. It is only needed if raw USB capture is unavailable.
 *
 * Events are never consumed, stored, or logged. They are forwarded only while
 * the bridge is running in system-input mode.
 */
class BridgeAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        KeyInputHub.accessibilityConnected.value = true
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event != null) KeyInputHub.dispatchFromAccessibility(event)
        return false // Do not consume: normal Android keyboard behaviour stays intact.
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        markDisconnected()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        markDisconnected()
        super.onDestroy()
    }

    private fun markDisconnected() {
        if (instance === this) instance = null
        KeyInputHub.accessibilityConnected.value = false
    }

    companion object {
        @Volatile
        var instance: BridgeAccessibilityService? = null
            private set

        /** Checks whether the user has enabled this service in system settings. */
        fun isEnabledInSettings(context: Context): Boolean {
            val expected = ComponentName(context, BridgeAccessibilityService::class.java)
            val enabled = runCatching {
                Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            }.getOrNull() ?: return false
            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabled)
            while (splitter.hasNext()) {
                val name = ComponentName.unflattenFromString(splitter.next())
                if (name != null && name == expected) return true
            }
            return false
        }
    }
}
