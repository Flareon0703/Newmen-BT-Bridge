package com.newmen.btbridge.ui.screens

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newmen.btbridge.core.BootReport
import com.newmen.btbridge.core.Hid
import com.newmen.btbridge.core.HidUsageNames
import com.newmen.btbridge.core.KeyChange
import com.newmen.btbridge.core.SystemKeySource
import com.newmen.btbridge.engine.BridgeEngine
import com.newmen.btbridge.engine.InputSourceKind
import com.newmen.btbridge.engine.RuntimeUiState
import com.newmen.btbridge.engine.TraceEvent
import com.newmen.btbridge.input.KeyInputHub
import com.newmen.btbridge.ui.components.AppCard
import com.newmen.btbridge.ui.components.Banner
import com.newmen.btbridge.ui.components.BulletRow
import com.newmen.btbridge.ui.components.GhostButton
import com.newmen.btbridge.ui.components.KeyValueRow
import com.newmen.btbridge.ui.components.Pill
import com.newmen.btbridge.ui.components.ScreenContainer
import com.newmen.btbridge.ui.components.SectionTitle
import com.newmen.btbridge.ui.components.StatTile
import com.newmen.btbridge.ui.components.TopBar
import com.newmen.btbridge.ui.theme.Amber
import com.newmen.btbridge.ui.theme.Cyan
import com.newmen.btbridge.ui.theme.Mint
import com.newmen.btbridge.ui.theme.Outline1
import com.newmen.btbridge.ui.theme.Pink
import com.newmen.btbridge.ui.theme.Surface2
import com.newmen.btbridge.ui.theme.TextMuted
import com.newmen.btbridge.ui.theme.TextPrimary
import com.newmen.btbridge.ui.theme.TextSecondary
import com.newmen.btbridge.usb.RawUsbStatus
import com.newmen.btbridge.usb.RawUsbUiState
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private data class TesterEvent(
    val time: String,
    val key: String,
    val down: Boolean,
    val modifiers: Int,
    val reportHex: String,
    val status: String
)

private fun bootReportHex(held: List<Int>, modifiers: Int): String {
    val out = ByteArray(Hid.REPORT_SIZE)
    out[0] = modifiers.toByte()
    var slot = 2
    for (usage in held) {
        if (usage in Hid.USAGE_LCTRL..Hid.USAGE_RGUI) continue
        if (slot < Hid.REPORT_SIZE) out[slot++] = usage.toByte()
    }
    return out.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }
}

private val MODIFIER_LABELS = listOf("L CTRL", "L SHIFT", "L ALT", "L WIN", "R CTRL", "R SHIFT", "R ALT", "R WIN")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyboardTesterScreen(
    engine: BridgeEngine,
    runtime: RuntimeUiState,
    usbRaw: RawUsbUiState,
    accessibilityConnected: Boolean,
    onBack: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit
) {
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val clockFormat = remember { DateTimeFormatter.ofPattern("HH:mm:ss.SSS") }
    var held by remember { mutableStateOf<List<Int>>(emptyList()) }
    var modifiers by remember { mutableIntStateOf(0) }
    var events by remember { mutableStateOf<List<TesterEvent>>(emptyList()) }
    var keyDowns by remember { mutableIntStateOf(0) }
    var keyUps by remember { mutableIntStateOf(0) }
    var maxHeld by remember { mutableIntStateOf(0) }
    val localSource = remember { SystemKeySource() }
    val localLast = remember { ByteArray(Hid.REPORT_SIZE) }

    fun applyChanges(changes: List<KeyChange>, heldUsages: List<Int>, mods: Int) {
        if (changes.isEmpty()) return
        val time = LocalTime.now().format(clockFormat)
        val rt = engine.runtime.value
        val status = when {
            !rt.running -> "Captured only, bridge stopped"
            rt.hostReady -> "Sent to host"
            else -> "Not sent, no host connected"
        }
        val reportHex = bootReportHex(heldUsages, mods)
        val entries = changes.map { change ->
            if (change.down) keyDowns++ else keyUps++
            TesterEvent(time, HidUsageNames.name(change.usage), change.down, mods, reportHex, status)
        }
        events = (entries.reversed() + events).take(18)
        held = heldUsages
        modifiers = mods
        if (heldUsages.size > maxHeld) maxHeld = heldUsages.size
    }

    // While the bridge runs, mirror its pipeline. While stopped, capture external keys directly.
    DisposableEffect(runtime.running) {
        if (runtime.running) {
            val initial = engine.currentHeldReport()
            held = BootReport.heldUsages(initial)
            modifiers = BootReport.modifiers(initial)
            localLast.fill(0)
            val listener: (TraceEvent) -> Unit = { event ->
                mainHandler.post {
                    applyChanges(
                        event.changes.map { KeyChange(it.usage, it.down) },
                        event.held,
                        event.modifiers
                    )
                }
            }
            engine.setTraceListener(listener)
            onDispose { engine.setTraceListener(null) }
        } else {
            val listener = KeyInputHub.Listener { event, _ ->
                if (!KeyInputHub.isExternalKeyboardEvent(event)) return@Listener
                val report = localSource.onKey(event.keyCode, event.action, event.repeatCount) ?: return@Listener
                mainHandler.post {
                    val changes = BootReport.diffUsages(localLast, report)
                    System.arraycopy(report, 0, localLast, 0, Hid.REPORT_SIZE)
                    applyChanges(changes, BootReport.heldUsages(report), BootReport.modifiers(report))
                }
            }
            KeyInputHub.addListener(listener)
            onDispose {
                KeyInputHub.removeListener(listener)
                localSource.releaseAll()
                localLast.fill(0)
            }
        }
    }

    LaunchedEffect(runtime.running, runtime.inputSource) {
        if (runtime.running) {
            val initial = engine.currentHeldReport()
            held = BootReport.heldUsages(initial)
            modifiers = BootReport.modifiers(initial)
        }
    }

    val sourceTitle = when {
        runtime.running && runtime.inputSource == InputSourceKind.USB_DIRECT -> "Bridge pipeline · USB direct (raw HID)"
        runtime.running -> "Bridge pipeline · system input fallback"
        accessibilityConnected -> "System keyboard · accessibility service (global)"
        else -> "System keyboard · foreground capture (app visible)"
    }
    val sourceNote = when {
        runtime.running && runtime.inputSource == InputSourceKind.USB_DIRECT ->
            "Android no longer receives the keyboard while the bridge claims its USB interface. Every report below comes straight from the bridge pipeline — the same data sent to Bluetooth."
        runtime.running ->
            "Raw USB capture is not active, so the bridge is using Android key events. Keep this app visible, or enable the accessibility service for system-wide capture."
        accessibilityConnected ->
            "The accessibility service sees hardware keys from any app. Press keys on the Newmen GM326 now."
        else ->
            "Bridge is stopped. Press keys on the attached external keyboard. Foreground capture only works while this app is on screen."
    }

    ScreenContainer {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopBar("Keyboard Tester", "See exactly what the bridge receives", onBack) {
                Pill("LIVE TEST", Mint)
            }

            AppCard(accent = Cyan) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Listening to", Modifier.weight(1f))
                    Icon(Icons.Rounded.Accessibility, contentDescription = null, tint = Cyan)
                }
                Spacer(Modifier.height(4.dp))
                Text(sourceTitle, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(sourceNote, color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                if (runtime.running && runtime.inputSource == InputSourceKind.SYSTEM_INPUT && !accessibilityConnected) {
                    Spacer(Modifier.height(8.dp))
                    Banner(
                        text = "System-input fallback is active without the accessibility filter. Android can handle Win and Alt+Tab itself before the app receives them. Enable the accessibility service in Settings so the bridge consumes and forwards those keys.",
                        color = Amber,
                        icon = Icons.Rounded.Warning
                    )
                }
                if (runtime.running && accessibilityConnected) {
                    Spacer(Modifier.height(8.dp))
                    Banner(
                        text = "Accessibility filter active: external keys are consumed before Android shortcut handling and forwarded to the host.",
                        color = Mint,
                        icon = Icons.Rounded.CheckCircle
                    )
                }
                if (runtime.running && runtime.inputSource == InputSourceKind.USB_DIRECT) {
                    Spacer(Modifier.height(8.dp))
                    Banner(
                        text = "USB direct: Android's keyboard driver is detached, so Alt+Tab and Win never reach Android. They go straight to Windows.",
                        color = Mint,
                        icon = Icons.Rounded.CheckCircle
                    )
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow(
                    "USB raw",
                    when (usbRaw.status) {
                        RawUsbStatus.STREAMING -> "Streaming · ${usbRaw.protocol ?: "HID"}"
                        RawUsbStatus.WAITING_PERMISSION -> "Waiting for USB permission"
                        RawUsbStatus.NO_DEVICE -> "No USB keyboard"
                        RawUsbStatus.OPENING -> "Opening"
                        RawUsbStatus.ERROR -> "Error"
                        RawUsbStatus.IDLE -> "Idle"
                    }
                )
                if (!runtime.running) {
                    Spacer(Modifier.height(8.dp))
                    GhostButton(
                        text = if (accessibilityConnected) "Accessibility capture is on" else "Open accessibility settings",
                        onClick = onOpenAccessibilitySettings,
                        icon = Icons.Rounded.Accessibility,
                        color = if (accessibilityConnected) Mint else TextPrimary
                    )
                }
            }

            // Currently pressed
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Pressed now", Modifier.weight(1f))
                    Pill("${held.size} HELD", if (held.isEmpty()) TextMuted else Mint)
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (held.isEmpty()) {
                        Text("No keys held", color = TextMuted, fontSize = 13.sp)
                    } else {
                        held.forEach { usage -> KeyChip(HidUsageNames.name(usage), Mint, active = true) }
                    }
                }
                Spacer(Modifier.height(10.dp))
                SectionTitle("Modifiers")
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MODIFIER_LABELS.forEachIndexed { bit, label ->
                        KeyChip(label, Pink, active = (modifiers and (1 shl bit)) != 0)
                    }
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(held.size.toString(), "Keys held", Modifier.weight(1f), accent = Mint)
                StatTile(keyDowns.toString(), "Key downs", Modifier.weight(1f))
                StatTile(keyUps.toString(), "Key ups", Modifier.weight(1f))
                StatTile(maxHeld.toString(), "Max at once", Modifier.weight(1f), accent = Cyan)
            }

            // Event log
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Event inspector", Modifier.weight(1f))
                    Text(
                        "Clear",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                events = emptyList()
                                keyDowns = 0
                                keyUps = 0
                                maxHeld = held.size
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                if (events.isEmpty()) {
                    Text(
                        "Press any key on the Newmen GM326 to see it here: key, down/up state, modifier byte, HID report and forwarding status. An event that Android handles itself never appears here. In that case the banner above says so.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                } else {
                    events.forEach { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                item.time,
                                color = TextMuted,
                                fontSize = 10.5.sp,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.width(88.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    item.key,
                                    color = if (item.down) TextPrimary else TextSecondary,
                                    fontSize = 13.sp,
                                    fontWeight = if (item.down) FontWeight.Bold else FontWeight.Normal
                                )
                                Text(
                                    "mods %02X · HID %s · %s".format(item.modifiers, item.reportHex, item.status),
                                    color = TextMuted,
                                    fontSize = 9.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 13.sp
                                )
                            }
                            Text(
                                if (item.down) "DOWN" else "UP",
                                color = if (item.down) Mint else Amber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.6.sp
                            )
                        }
                    }
                }
            }

            // Help
            AppCard {
                SectionTitle("Missing inputs?")
                Spacer(Modifier.height(6.dp))
                BulletRow("USB direct mode detaches Android's keyboard driver, so Android gets no key events. This screen shows the bridge pipeline instead — what you see here is what Bluetooth sends.", Mint)
                BulletRow("If USB raw shows an error on the dashboard, the bridge falls back to system input. Keep the app visible, or enable the accessibility service in Settings and keep the app in the background.", Mint)
                BulletRow("Media and volume keys usually live on a second HID interface (consumer control) and are not bridged. Standard keys, modifiers, arrows, F1–F12 and numpad keys are bridged.", Mint)
                BulletRow("Up to six non-modifier keys plus all eight modifiers can be reported at once, which is the standard Bluetooth boot-keyboard limit. Extra keys are counted as overflow in Performance.", Mint)
                BulletRow("Held keys are released automatically when you leave this screen, stop the bridge, or unplug the keyboard.", Mint)
                BulletRow("If Win or Alt+Tab does nothing here while the system-input fallback is active, enable the accessibility service in Settings. Android's own input dispatcher consumes those shortcuts before a normal app receives them.", Mint)
                if (held.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Banner(
                        text = "Keys are still held: ${held.joinToString(" + ") { HidUsageNames.name(it) }}",
                        color = Amber,
                        icon = Icons.Rounded.CheckCircle
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun KeyChip(label: String, color: Color, active: Boolean) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(if (active) color.copy(alpha = 0.17f) else Surface2.copy(alpha = 0.7f))
            .border(1.dp, if (active) color.copy(alpha = 0.6f) else Outline1, shape)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (active) color else TextMuted,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}
