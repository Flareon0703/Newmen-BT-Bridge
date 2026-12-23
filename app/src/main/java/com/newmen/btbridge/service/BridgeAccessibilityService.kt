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
 * Events are never stored or logged. While the bridge runs, external keyboard
 * events are consumed after forwarding so Android's own shortcut handling does
 * not act on them: this is what lets Win and Alt+Tab reach Windows instead of
 * opening the Android app switcher. When the bridge is stopped the service
 * passes every key through untouched.
 */
class BridgeAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        KeyInputHub.accessibilityConnected.value = true
    }

    override fun onKeyEvent(event: KeyEvent?): Boolean {
        if (event == null) return false
        if (!KeyInputHub.isExternalKeyboardEvent(event)) return false
        KeyInputHub.dispatchFromAccessibility(event)
        val engine = (application as com.newmen.btbridge.service.NewmenApp).engine
        // Consume only while the bridge runs (and only external hardware keys):
        // Android's input filter runs before PhoneWindowManager handles Alt+Tab and
        // Meta, so consuming here stops the app switcher / Meta action and the
        // forwarded events reach the host. When the bridge is stopped, keys pass
        // through to Android normally.
        return engine.shouldAccessibilityConsumeKeys()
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
