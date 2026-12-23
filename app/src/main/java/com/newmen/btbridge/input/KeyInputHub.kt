package com.newmen.btbridge.input

import android.os.Build
import android.view.InputDevice
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Fan-out point for hardware key events captured either from the foreground
 * activity or, when the user enables it, from the accessibility service.
 * The accessibility service receives all key events system-wide, so activity
 * events are ignored while it is connected to avoid duplicate forwarding.
 */
object KeyInputHub {
    enum class Source { ACTIVITY, ACCESSIBILITY }

    fun interface Listener {
        fun onKey(event: KeyEvent, source: Source)
    }

    val accessibilityConnected = MutableStateFlow(false)
    private val listeners = CopyOnWriteArraySet<Listener>()

    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    fun dispatchFromActivity(event: KeyEvent) {
        if (accessibilityConnected.value) return
        dispatch(event, Source.ACTIVITY)
    }

    fun dispatchFromAccessibility(event: KeyEvent) {
        dispatch(event, Source.ACCESSIBILITY)
    }

    private fun dispatch(event: KeyEvent, source: Source) {
        for (listener in listeners) {
            runCatching { listener.onKey(event, source) }
        }
    }

    /** True only for a real, external hardware keyboard (not the handheld's built-in buttons). */
    fun isExternalKeyboardEvent(event: KeyEvent): Boolean {
        val device = event.device ?: return false
        if (device.isVirtual) return false
        if ((device.sources and InputDevice.SOURCE_KEYBOARD) != InputDevice.SOURCE_KEYBOARD) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !device.isExternal) return false
        return true
    }
}
