package com.newmen.btbridge.ui.screens

import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newmen.btbridge.bt.BluetoothUiState
import com.newmen.btbridge.bt.HidRegStatus
import com.newmen.btbridge.engine.InputSourceKind
import com.newmen.btbridge.engine.RuntimeUiState
import com.newmen.btbridge.ui.components.AppCard
import com.newmen.btbridge.ui.components.Banner
import com.newmen.btbridge.ui.components.BulletRow
import com.newmen.btbridge.ui.components.KeyValueRow
import com.newmen.btbridge.ui.components.ScreenContainer
import com.newmen.btbridge.ui.components.SectionTitle
import com.newmen.btbridge.ui.components.TopBar
import com.newmen.btbridge.ui.theme.Amber
import com.newmen.btbridge.ui.theme.Cyan
import com.newmen.btbridge.ui.theme.Mint
import com.newmen.btbridge.ui.theme.Red
import com.newmen.btbridge.ui.theme.TextSecondary
import com.newmen.btbridge.usb.ExternalKeyboard
import com.newmen.btbridge.usb.RawUsbStatus
import com.newmen.btbridge.usb.RawUsbUiState

@Composable
fun CompatibilityScreen(
    bt: BluetoothUiState,
    usbRaw: RawUsbUiState,
    keyboards: List<ExternalKeyboard>,
    runtime: RuntimeUiState,
    accessibilityConnected: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val pm = context.packageManager
    val usbHost = remember { pm.hasSystemFeature(PackageManager.FEATURE_USB_HOST) }
    val bluetoothFeature = remember { pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH) }
    val regColor = when (bt.regStatus) {
        HidRegStatus.REGISTERED -> Mint
        HidRegStatus.REGISTERING, HidRegStatus.ACQUIRING_PROXY -> Cyan
        HidRegStatus.ERROR, HidRegStatus.UNAVAILABLE -> Red
        HidRegStatus.IDLE -> TextSecondary
    }
    val hidProblem = bt.regStatus == HidRegStatus.UNAVAILABLE || bt.regStatus == HidRegStatus.ERROR || !bt.supported
    val shortcutStatus = when {
        runtime.running && runtime.inputSource == InputSourceKind.USB_DIRECT ->
            "Forwarded from USB direct" to Mint
        runtime.running && runtime.inputSource == InputSourceKind.SYSTEM_INPUT && accessibilityConnected ->
            "Forwarded, consumed before Android" to Mint
        runtime.running && runtime.inputSource == InputSourceKind.SYSTEM_INPUT ->
            "Android may intercept (accessibility off)" to Amber
        else -> "Bridge stopped, not forwarding" to TextSecondary
    }

    ScreenContainer {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopBar("Compatibility", "Handheld, firmware and bridge capabilities", onBack)

            if (hidProblem) {
                Banner(
                    text = "The Bluetooth HID Device role is not confirmed on this firmware. The bridge cannot send keyboard reports until it registers. See the notes below.",
                    color = Amber,
                    icon = Icons.Rounded.Warning
                )
            }

            AppCard(accent = if (hidProblem) Amber else Mint) {
                SectionTitle("This device")
                Spacer(Modifier.height(6.dp))
                KeyValueRow("Name", "${Build.MANUFACTURER} ${Build.MODEL}")
                KeyValueRow("Android", "${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
                KeyValueRow("USB host", if (usbHost) "Supported" else "Not supported", if (usbHost) Mint else Red)
                KeyValueRow(
                    "Bluetooth adapter",
                    when {
                        !bluetoothFeature -> "Not present"
                        bt.enabled -> bt.adapterName ?: "On"
                        else -> "Off"
                    },
                    if (bt.enabled) Mint else Amber
                )
                KeyValueRow("HID Device role", bt.regStatus.label, regColor)
                KeyValueRow(
                    "HID service proxy",
                    when {
                        bt.proxyReady -> "Connected"
                        bt.regStatus == HidRegStatus.UNAVAILABLE -> "Unavailable"
                        else -> "Not connected"
                    }
                )
                KeyValueRow(
                    "External keyboards",
                    if (keyboards.isEmpty()) "None detected"
                    else keyboards.joinToString(", ") { it.name }
                )
                KeyValueRow(
                    "Raw USB capture",
                    when (usbRaw.status) {
                        RawUsbStatus.STREAMING -> "Streaming · ${usbRaw.protocol ?: "HID"}"
                        RawUsbStatus.WAITING_PERMISSION -> "Waiting for permission"
                        RawUsbStatus.OPENING -> "Opening"
                        RawUsbStatus.ERROR -> "Error"
                        RawUsbStatus.NO_DEVICE -> "No keyboard attached"
                        RawUsbStatus.IDLE -> "Idle"
                    },
                    if (usbRaw.status == RawUsbStatus.STREAMING) Mint else if (usbRaw.status == RawUsbStatus.ERROR) Amber else TextSecondary
                )
                if (bt.regMessage != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(bt.regMessage!!, color = Amber, fontSize = 12.sp, lineHeight = 17.sp)
                }
            }

            AppCard(accent = shortcutStatus.second.takeIf { it != TextSecondary }) {
                SectionTitle("Shortcut compatibility")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Forwarding path on this device right now: ${shortcutStatus.first}.",
                    color = shortcutStatus.second,
                    fontSize = 13.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold
                )
                Spacer(Modifier.height(4.dp))
                val combos = listOf(
                    "Win+R", "Win+E", "Win+D", "Win+Tab",
                    "Alt+Tab", "Alt+F4", "Ctrl+C", "Ctrl+V", "Ctrl+Shift+Esc", "Alt+Enter"
                )
                combos.forEach { combo -> KeyValueRow(combo, shortcutStatus.first, shortcutStatus.second) }
                Spacer(Modifier.height(6.dp))
                BulletRow("The bridge forwards key events, not fixed shortcuts. It does not hardcode any combination. Left and Right Ctrl, Shift, Alt and GUI are separate HID modifier bits.", Mint)
                BulletRow("USB direct: Android's keyboard driver is detached, so Android never sees the keys. Win and Alt+Tab go straight to Windows.", Mint)
                BulletRow("System-input fallback with the accessibility filter: Android delivers hardware keys to the accessibility service before its shortcut handling (Alt+Tab and Meta). The bridge consumes them and forwards the original modifier and key events.", Mint)
                BulletRow("System-input fallback without the accessibility filter: Android handles Win and Alt+Tab itself (app switcher / system action). A normal app cannot receive them first on Android 13 without root or firmware changes. Enable the accessibility fallback in Settings.", Amber)
                BulletRow("These statuses show the forwarding path only. Confirmation of the result inside Windows and Geometry Dash still needs the hardware validation run.", Amber)
            }

            AppCard {
                SectionTitle("What the app requires")
                Spacer(Modifier.height(6.dp))
                BulletRow("Android 9 (API 28) or newer, because BluetoothHidDevice starts at API 28. The app targets Android 14.", Mint)
                BulletRow("Firmware that exposes the HID Device profile (BluetoothProfile.HID_DEVICE). Some ROMs disable the profile with the bluetooth.profile.hid.device.enabled system property.", Mint)
                BulletRow("Registration: the app requests the HID Device proxy (5 s timeout), then registers a keyboard SDP record (subclass keyboard, 63-byte boot keyboard report descriptor, report ID 0) with an 8 s timeout guard. On failure it retries with backoff and shows the state here.", Mint)
                BulletRow("USB input without root: UsbManager claims the keyboard's HID interface (detaching Android's keyboard driver) and reads interrupt-IN reports. If boot protocol is refused, the HID report descriptor is parsed instead.", Mint)
                BulletRow("Fallback input: Android key events from the foreground activity, or the optional accessibility service for system-wide capture. While the bridge runs, that service consumes external keys after forwarding so Android does not act on Win or Alt+Tab. Never root, never hidden APIs.", Mint)
            }

            AppCard {
                SectionTitle("Retroid Pocket 4 Pro notes")
                Spacer(Modifier.height(6.dp))
                BulletRow("Hardware: MediaTek Dimensity 1100, 6 GB RAM, Android 13, Bluetooth 5.2, USB-C OTG. Android 13 includes the Bluetooth HID Device API.", Cyan)
                BulletRow("Expected to work as a standard Bluetooth HID keyboard, because BluetoothHidDevice is an AOSP API. On-device validation on the Retroid is still listed as pending in the release notes; the app reports the real state on this screen.", Amber)
                BulletRow("If HID Device role shows Not available: check for a system update, toggle Bluetooth off and on, reboot, and retry. If it still fails, record the firmware build number and report it for the compatibility report.", Cyan)
                BulletRow("Windows caches the keyboard's SDP descriptor when it first pairs. If a future version changes the descriptor, remove the handheld in Windows Bluetooth settings and pair again.", Cyan)
                BulletRow("Avoid opening Android's system Bluetooth settings while the bridge is registered; some firmwares drop the HID registration. The app re-registers by itself in that case.", Cyan)
            }

            AppCard {
                SectionTitle("Host support")
                Spacer(Modifier.height(6.dp))
                BulletRow("Windows 10 and 11: standard Bluetooth keyboard. No companion app, driver or installer is needed.", Mint)
                BulletRow("Android phones and tablets: visible as a normal Bluetooth keyboard in most ROMs.", Mint)
                BulletRow("iPadOS: pairs as a standard keyboard. The Windows/Command key and some media keys may not match Apple's layout.", Mint)
                BulletRow("macOS, Linux and ChromeOS: standard HID keyboard expected. Not tested yet by the author.", Mint)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Full reports are in the repository: docs/COMPATIBILITY.md, docs/PERFORMANCE.md and docs/LIMITATIONS.md.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
