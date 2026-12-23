package com.newmen.btbridge.usb

import android.content.Context
import android.hardware.input.InputManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** External keyboard as reported by Android's input framework. */
data class ExternalKeyboard(
    val id: Int,
    val name: String,
    val isNewmen: Boolean
)

/**
 * Watches Android input devices so the app can show which physical keyboards are
 * attached. When a raw USB session claims the keyboard interface, the kernel HID
 * driver is detached and the keyboard disappears from this list until the session
 * is closed; the dashboard shows the raw USB state instead in that case.
 */
class InputDeviceMonitor(context: Context) {
    private val inputManager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
    private val handler = Handler(Looper.getMainLooper())
    private val _keyboards = MutableStateFlow<List<ExternalKeyboard>>(emptyList())
    val keyboards: StateFlow<List<ExternalKeyboard>> = _keyboards

    private val listener = object : InputManager.InputDeviceListener {
        override fun onInputDeviceAdded(deviceId: Int) = refresh()
        override fun onInputDeviceRemoved(deviceId: Int) = refresh()
        override fun onInputDeviceChanged(deviceId: Int) = refresh()
    }

    init {
        runCatching { inputManager.registerInputDeviceListener(listener, handler) }
        refresh()
    }

    fun refresh() {
        val out = ArrayList<ExternalKeyboard>()
        val ids = runCatching { inputManager.inputDeviceIds }.getOrDefault(IntArray(0))
        for (id in ids) {
            val device = runCatching { inputManager.getInputDevice(id) }.getOrNull() ?: continue
            if (device.isVirtual) continue
            if ((device.sources and InputDevice.SOURCE_KEYBOARD) != InputDevice.SOURCE_KEYBOARD) continue
            val name = device.name ?: continue
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                if (!device.isExternal) continue
            } else {
                val lower = name.lowercase()
                if (lower.contains("gpio") || lower.contains("keypad") || lower.contains("power") ||
                    lower.contains("volume") || lower.contains("retroid") || lower.contains("button")
                ) continue
            }
            val newmen = name.contains("newmen", true) || name.contains("gm326", true) || name.contains("gm 326", true)
            out.add(ExternalKeyboard(id, name, newmen))
        }
        _keyboards.value = out
    }
}
