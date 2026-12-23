package com.newmen.btbridge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newmen.btbridge.BuildConfig
import com.newmen.btbridge.bt.BluetoothUiState
import com.newmen.btbridge.bt.HidRegStatus
import com.newmen.btbridge.data.SettingsData
import com.newmen.btbridge.engine.BridgeEngine
import com.newmen.btbridge.engine.BridgeMode
import com.newmen.btbridge.engine.InputSourceKind
import com.newmen.btbridge.engine.RuntimeUiState
import com.newmen.btbridge.engine.StatsUiState
import com.newmen.btbridge.input.KeyInputHub
import com.newmen.btbridge.ui.Screen
import com.newmen.btbridge.ui.components.AppCard
import com.newmen.btbridge.ui.components.Banner
import com.newmen.btbridge.ui.components.BulletRow
import com.newmen.btbridge.ui.components.GhostButton
import com.newmen.btbridge.ui.components.IconBadge
import com.newmen.btbridge.ui.components.KeyValueRow
import com.newmen.btbridge.ui.components.Pill
import com.newmen.btbridge.ui.components.PrimaryActionButton
import com.newmen.btbridge.ui.components.PulsingDot
import com.newmen.btbridge.ui.components.ScreenContainer
import com.newmen.btbridge.ui.components.SectionTitle
import com.newmen.btbridge.ui.components.StatTile
import com.newmen.btbridge.ui.components.ThinDivider
import com.newmen.btbridge.ui.components.formatCount
import com.newmen.btbridge.ui.components.formatNs
import com.newmen.btbridge.ui.components.formatUptime
import com.newmen.btbridge.ui.theme.Amber
import com.newmen.btbridge.ui.theme.Cyan
import com.newmen.btbridge.ui.theme.Mint
import com.newmen.btbridge.ui.theme.OutlineAccent
import com.newmen.btbridge.ui.theme.Pink
import com.newmen.btbridge.ui.theme.Red
import com.newmen.btbridge.ui.theme.Surface2
import com.newmen.btbridge.ui.theme.TextMuted
import com.newmen.btbridge.ui.theme.TextPrimary
import com.newmen.btbridge.ui.theme.TextSecondary
import com.newmen.btbridge.ui.theme.Violet
import com.newmen.btbridge.usb.ExternalKeyboard
import com.newmen.btbridge.usb.RawUsbStatus
import com.newmen.btbridge.usb.RawUsbUiState

@Composable
fun DashboardScreen(
    engine: BridgeEngine,
    runtime: RuntimeUiState,
    bt: BluetoothUiState,
    usbRaw: RawUsbUiState,
    keyboards: List<ExternalKeyboard>,
    settings: SettingsData,
    stats: StatsUiState,
    nowMs: Long,
    connectMissing: Boolean,
    scanMissing: Boolean,
    notificationsMissing: Boolean,
    onGrantPermissions: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRetryUsb: () -> Unit,
    onReconnectLast: () -> Unit,
    onNavigate: (Screen) -> Unit
) {
    ScreenContainer {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            DashboardHeader(runtime)

            if (connectMissing) {
                Banner(
                    text = "Nearby devices permission is needed to register the HID keyboard and connect a host.",
                    color = Amber,
                    icon = Icons.Rounded.Warning,
                    actionText = "Grant",
                    onAction = onGrantPermissions
                )
            } else if (scanMissing) {
                Banner(
                    text = "Bluetooth scan permission is off, so Device Manager cannot search for PCs. You can still pair from Windows.",
                    color = Cyan,
                    icon = Icons.Rounded.Info,
                    actionText = "Grant",
                    onAction = onGrantPermissions
                )
            }
            if (notificationsMissing) {
                Banner(
                    text = "Notifications are off. The bridge still runs, but its ongoing status notification stays hidden.",
                    color = Cyan,
                    icon = Icons.Rounded.Info,
                    actionText = "Allow",
                    onAction = onGrantPermissions
                )
            }

            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val wide = maxWidth >= 780.dp
                if (wide) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            HeroCard(
                                engine, runtime, bt, usbRaw, keyboards, stats, nowMs,
                                onStart, onStop, onRetryUsb, onNavigate
                            )
                            ConnectionsCard(bt, usbRaw, keyboards, onRetryUsb, onReconnectLast, onNavigate)
                            QuickActions(onNavigate)
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            GdCard(engine, runtime, settings)
                            StatsCard(stats) { onNavigate(Screen.PERFORMANCE) }
                            DiagnosticsCard(runtime, bt, usbRaw)
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        HeroCard(
                            engine, runtime, bt, usbRaw, keyboards, stats, nowMs,
                            onStart, onStop, onRetryUsb, onNavigate
                        )
                        ConnectionsCard(bt, usbRaw, keyboards, onRetryUsb, onReconnectLast, onNavigate)
                        GdCard(engine, runtime, settings)
                        StatsCard(stats) { onNavigate(Screen.PERFORMANCE) }
                        QuickActions(onNavigate)
                        DiagnosticsCard(runtime, bt, usbRaw)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun DashboardHeader(runtime: RuntimeUiState) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("NEWMEN", color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Black, letterSpacing = 2.6.sp)
                Spacer(Modifier.width(8.dp))
                Text("USB → BLUETOOTH HID", color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
            }
            Text(
                "BT Bridge",
                color = TextPrimary,
                fontSize = 31.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-0.9).sp
            )
            Text("Built for the Newmen GM326 and Geometry Dash · v${BuildConfig.VERSION_NAME}", color = TextSecondary, fontSize = 12.sp)
        }
        Pill(if (runtime.running) "LIVE" else "STANDBY", if (runtime.running) Mint else TextSecondary)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HeroCard(
    engine: BridgeEngine,
    runtime: RuntimeUiState,
    bt: BluetoothUiState,
    usbRaw: RawUsbUiState,
    keyboards: List<ExternalKeyboard>,
    stats: StatsUiState,
    nowMs: Long,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onRetryUsb: () -> Unit,
    onNavigate: (Screen) -> Unit
) {
    val accessibility by KeyInputHub.accessibilityConnected.collectAsState()
    AppCard(accent = if (runtime.running) Mint else null, contentPadding = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PulsingDot(color = if (runtime.running) Mint else TextMuted, active = runtime.running, size = 11.dp)
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = if (runtime.running) "Bridge active" else "Bridge stopped",
                    color = TextPrimary,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = (-0.3).sp
                )
                Text(
                    text = if (runtime.running) runtime.sourceDetail
                    else "Plug in the GM326, connect a host, then press Start.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }
        }

        Spacer(Modifier.height(11.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Pill(
                if (runtime.mode == BridgeMode.GAMING_GD) "GD GAMING" else "NORMAL",
                if (runtime.mode == BridgeMode.GAMING_GD) Pink else Cyan,
                icon = if (runtime.mode == BridgeMode.GAMING_GD) Icons.Rounded.Bolt else null
            )
            Pill(
                when (runtime.inputSource) {
                    InputSourceKind.USB_DIRECT -> "USB DIRECT"
                    InputSourceKind.SYSTEM_INPUT -> "SYSTEM INPUT"
                    InputSourceKind.NONE -> "NO INPUT"
                },
                when (runtime.inputSource) {
                    InputSourceKind.USB_DIRECT -> Mint
                    InputSourceKind.SYSTEM_INPUT -> Amber
                    InputSourceKind.NONE -> TextMuted
                },
                icon = Icons.Rounded.Keyboard
            )
            Pill(
                if (bt.isConnected) "HOST: ${bt.connectedName ?: bt.connectedAddress ?: "CONNECTED"}" else "NO HOST",
                if (bt.isConnected) Mint else TextMuted,
                icon = Icons.Rounded.Bluetooth
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(formatUptime(runtime.startedAtMs, nowMs), "Uptime", Modifier.weight(1f))
            StatTile(formatNs(stats.latency.avgNanos), "Processing avg", Modifier.weight(1f), accent = Mint)
            StatTile(formatCount(stats.reportsSentOk), "Reports sent", Modifier.weight(1f))
        }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (runtime.running) {
                PrimaryActionButton(
                    text = "Stop bridge",
                    icon = Icons.Rounded.Stop,
                    onClick = onStop,
                    modifier = Modifier.weight(1f),
                    color = Red,
                    contentColor = Color(0xFF2A0004)
                )
            } else {
                PrimaryActionButton(
                    text = "Start bridge",
                    icon = Icons.Rounded.PlayArrow,
                    onClick = onStart,
                    modifier = Modifier.weight(1f)
                )
            }
            val gdOn = runtime.mode == BridgeMode.GAMING_GD
            GhostButton(
                text = if (gdOn) "GD Mode: ON" else "GD Mode: OFF",
                onClick = { engine.setGdMode(!gdOn) },
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Bolt,
                color = if (gdOn) Pink else TextSecondary,
                borderColor = if (gdOn) Pink.copy(alpha = 0.75f) else OutlineAccent
            )
        }

        if (runtime.running && runtime.inputSource == InputSourceKind.SYSTEM_INPUT) {
            Spacer(Modifier.height(10.dp))
            Banner(
                text = if (accessibility) {
                    "Fallback active: USB direct capture is not in use. Keys arrive through the accessibility service."
                } else {
                    "Fallback active: USB direct capture is not in use. Keep this screen visible, or enable the accessibility service in Settings."
                },
                color = Amber,
                icon = Icons.Rounded.Warning,
                actionText = "Settings",
                onAction = { onNavigate(Screen.SETTINGS) }
            )
        }
        if (runtime.running && usbRaw.status == RawUsbStatus.WAITING_PERMISSION) {
            Spacer(Modifier.height(10.dp))
            Banner(
                text = usbRaw.message ?: "Allow USB access for the keyboard in the system dialog.",
                color = Amber,
                icon = Icons.Rounded.Usb,
                actionText = "Grant",
                onAction = onRetryUsb
            )
        }
        if (runtime.running && usbRaw.status == RawUsbStatus.ERROR) {
            Spacer(Modifier.height(10.dp))
            Banner(
                text = usbRaw.message ?: "Raw USB capture is unavailable. System input fallback is in use.",
                color = Amber,
                icon = Icons.Rounded.Warning,
                actionText = "Retry",
                onAction = onRetryUsb
            )
        }
        if (!runtime.running && keyboards.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            val kb = keyboards.firstOrNull { it.isNewmen } ?: keyboards.first()
            Text("Keyboard attached: ${kb.name}", color = TextSecondary, fontSize = 12.sp)
        }
    }
}

private data class ConnectionSummary(
    val value: String,
    val subtitle: String,
    val color: Color,
    val pill: String? = null,
    val actionText: String? = null,
    val action: (() -> Unit)? = null
)

@Composable
private fun ConnectionsCard(
    bt: BluetoothUiState,
    usbRaw: RawUsbUiState,
    keyboards: List<ExternalKeyboard>,
    onRetryUsb: () -> Unit,
    onReconnectLast: () -> Unit,
    onNavigate: (Screen) -> Unit
) {
    val usb = usbSummary(usbRaw, keyboards, onRetryUsb)
    val bluetooth = bluetoothSummary(bt)
    val host = hostSummary(bt, onReconnectLast, onNavigate)

    AppCard {
        SectionTitle("Connections")
        Spacer(Modifier.height(4.dp))
        ConnectionRow(
            icon = Icons.Rounded.Usb,
            label = "USB keyboard",
            summary = usb
        )
        ThinDivider()
        ConnectionRow(
            icon = Icons.Rounded.Bluetooth,
            label = "Bluetooth HID",
            summary = bluetooth
        )
        ThinDivider()
        ConnectionRow(
            icon = Icons.Rounded.Devices,
            label = "Host",
            summary = host
        )
    }
}

@Composable
private fun ConnectionRow(icon: ImageVector, label: String, summary: ConnectionSummary) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        IconBadge(icon, summary.color, size = 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label.uppercase(), color = TextMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                if (summary.pill != null) {
                    Spacer(Modifier.width(6.dp))
                    Pill(summary.pill, summary.color)
                }
            }
            Text(summary.value, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(summary.subtitle, color = TextSecondary, fontSize = 11.5.sp, lineHeight = 15.sp)
        }
        if (summary.actionText != null && summary.action != null) {
            Spacer(Modifier.width(8.dp))
            GhostButton(
                text = summary.actionText,
                onClick = summary.action,
                icon = if (summary.actionText == "Grant") Icons.Rounded.Lock else Icons.Rounded.Refresh
            )
        }
    }
}

private fun usbSummary(usbRaw: RawUsbUiState, keyboards: List<ExternalKeyboard>, onRetryUsb: () -> Unit): ConnectionSummary {
    val candidate = usbRaw.candidate
    val keyboard = keyboards.firstOrNull { it.isNewmen } ?: keyboards.firstOrNull()
    return when (usbRaw.status) {
        RawUsbStatus.STREAMING -> ConnectionSummary(
            value = candidate?.name ?: "USB keyboard",
            subtitle = buildString {
                append(usbRaw.protocol ?: "Raw HID")
                candidate?.let { append(" · ${it.vidPid} · iface ${it.interfaceId} · ep 0x%02X".format(it.endpointAddress)) }
                append(" · raw capture active")
            },
            color = Mint,
            pill = "USB DIRECT"
        )
        RawUsbStatus.WAITING_PERMISSION -> ConnectionSummary(
            value = candidate?.name ?: "USB keyboard found",
            subtitle = usbRaw.message ?: "Allow USB access in the system dialog.",
            color = Amber,
            pill = "PERMISSION",
            actionText = "Grant",
            action = onRetryUsb
        )
        RawUsbStatus.OPENING -> ConnectionSummary(
            value = candidate?.name ?: "USB keyboard",
            subtitle = "Claiming the keyboard interface…",
            color = Cyan
        )
        RawUsbStatus.ERROR -> ConnectionSummary(
            value = candidate?.name ?: keyboard?.name ?: "Raw USB unavailable",
            subtitle = usbRaw.message ?: "Raw USB capture failed. System input fallback is in use.",
            color = Amber,
            pill = "FALLBACK",
            actionText = "Retry",
            action = onRetryUsb
        )
        RawUsbStatus.NO_DEVICE -> ConnectionSummary(
            value = keyboard?.name ?: "Not detected",
            subtitle = keyboard?.let { "Detected by Android. Raw capture starts with the bridge." }
                ?: (usbRaw.message ?: "Plug the Newmen GM326 into the USB-C port with an OTG adapter."),
            color = if (keyboard != null) Cyan else TextMuted
        )
        RawUsbStatus.IDLE -> ConnectionSummary(
            value = keyboard?.name ?: "Not detected",
            subtitle = keyboard?.let { "Detected by Android. Raw capture starts with the bridge." }
                ?: "Plug the Newmen GM326 into the USB-C port with an OTG adapter.",
            color = if (keyboard != null) Cyan else TextMuted,
            pill = if (keyboard?.isNewmen == true) "NEWMEN GM326" else null
        )
    }
}

private fun bluetoothSummary(bt: BluetoothUiState): ConnectionSummary {
    val color = when {
        !bt.permissionGranted -> Amber
        !bt.enabled -> Amber
        bt.regStatus == HidRegStatus.REGISTERED -> Mint
        bt.regStatus == HidRegStatus.REGISTERING || bt.regStatus == HidRegStatus.ACQUIRING_PROXY -> Cyan
        bt.regStatus == HidRegStatus.UNAVAILABLE || bt.regStatus == HidRegStatus.ERROR -> Red
        else -> TextMuted
    }
    val value = when {
        !bt.permissionGranted -> "Permission needed"
        !bt.enabled -> "Bluetooth is off"
        bt.regStatus == HidRegStatus.REGISTERED -> "HID keyboard ready"
        else -> bt.regStatus.label
    }
    val subtitle = bt.regMessage
        ?: bt.adapterName?.let { "This handheld is visible as “$it”" }
        ?: "Bluetooth HID Device"
    val pill = when {
        bt.regStatus == HidRegStatus.REGISTERED -> "HID DEVICE"
        bt.regStatus == HidRegStatus.UNAVAILABLE || bt.regStatus == HidRegStatus.ERROR -> "UNAVAILABLE"
        else -> null
    }
    return ConnectionSummary(value = value, subtitle = subtitle, color = color, pill = pill)
}

private fun hostSummary(bt: BluetoothUiState, onReconnectLast: () -> Unit, onNavigate: (Screen) -> Unit): ConnectionSummary {
    if (bt.isConnected) {
        return ConnectionSummary(
            value = bt.connectedName ?: bt.connectedAddress ?: "Host",
            subtitle = "Connected · ${bt.connectedAddress}",
            color = Mint,
            pill = "CONNECTED"
        )
    }
    if (bt.connectingAddress != null) {
        return ConnectionSummary(
            value = bt.connectedName ?: bt.lastHostName ?: bt.connectingAddress,
            subtitle = "Connecting…",
            color = Cyan,
            pill = "CONNECTING"
        )
    }
    if (bt.lastHostAddress != null && bt.regStatus == HidRegStatus.REGISTERED) {
        return ConnectionSummary(
            value = bt.lastHostName ?: bt.lastHostAddress,
            subtitle = "Saved host · ${bt.lastHostAddress}",
            color = TextSecondary,
            actionText = "Connect",
            action = onReconnectLast
        )
    }
    return ConnectionSummary(
        value = "Not connected",
        subtitle = "Open Device Manager to pair or connect a host.",
        color = TextMuted,
        actionText = "Pair",
        action = { onNavigate(Screen.DEVICE_MANAGER) }
    )
}

@Composable
private fun GdCard(engine: BridgeEngine, runtime: RuntimeUiState, settings: SettingsData) {
    val enabled = runtime.mode == BridgeMode.GAMING_GD
    AppCard(accent = Pink) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.SportsEsports, Pink, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("GD Gaming Mode", color = TextPrimary, fontSize = 17.sp, fontWeight = FontWeight.Black)
                Text("Tuned for Geometry Dash tapping", color = TextSecondary, fontSize = 12.sp)
            }
            Switch(
                checked = enabled,
                onCheckedChange = { engine.setGdMode(it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color(0xFF2A0010),
                    checkedTrackColor = Pink,
                    checkedBorderColor = Pink,
                    uncheckedThumbColor = TextSecondary,
                    uncheckedTrackColor = Surface2,
                    uncheckedBorderColor = OutlineAccent
                )
            )
        }
        Spacer(Modifier.height(10.dp))
        BulletRow("Every key-down and key-up goes out immediately. No queue, no smoothing, no debounce.", Pink)
        BulletRow("Raises the USB reader thread priority and keeps the screen awake when the screen setting allows it.", Pink)
        BulletRow("Sends a release-all report when the keyboard unplugs, when the bridge stops, and before switching hosts, so nothing sticks.", Pink)
        BulletRow("Normal mode keeps the same direct path; GD mode adds scheduling priority and screen-awake policy.", Pink)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(if (enabled) "ENABLED" else "OFF", if (enabled) Pink else TextMuted)
            Spacer(Modifier.weight(1f))
            Text(
                if (settings.gdKeepScreenOn) "Screen stays awake in GD mode" else "Screen may sleep",
                color = TextMuted,
                fontSize = 11.sp
            )
        }
    }
}

@Composable
private fun StatsCard(stats: StatsUiState, onPerformance: () -> Unit) {
    AppCard(onClick = onPerformance) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle("Input processing", Modifier.weight(1f))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile(formatNs(stats.latency.avgNanos), "Avg processing", Modifier.weight(1f), accent = Mint)
            StatTile(formatNs(stats.latency.p99Nanos), "P99 processing", Modifier.weight(1f))
            StatTile(formatCount(stats.keyDownEvents + stats.keyUpEvents), "Key events", Modifier.weight(1f))
        }
        Spacer(Modifier.height(7.dp))
        Text(
            "Internal timing only: input arrival → Bluetooth sendReport() return. It is not end-to-end latency.",
            color = TextMuted,
            fontSize = 10.5.sp,
            lineHeight = 14.sp
        )
    }
}

@Composable
private fun QuickActions(onNavigate: (Screen) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile("Device Manager", "Pair & connect hosts", Icons.Rounded.Devices, Cyan, Modifier.weight(1f)) {
                onNavigate(Screen.DEVICE_MANAGER)
            }
            QuickTile("Keyboard Tester", "Check every key", Icons.Rounded.Keyboard, Mint, Modifier.weight(1f)) {
                onNavigate(Screen.KEYBOARD_TESTER)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickTile("Performance", "Latency & counters", Icons.Rounded.Speed, Violet, Modifier.weight(1f)) {
                onNavigate(Screen.PERFORMANCE)
            }
            QuickTile("Settings", "Startup & options", Icons.Rounded.Settings, Amber, Modifier.weight(1f)) {
                onNavigate(Screen.SETTINGS)
            }
        }
    }
}

@Composable
private fun QuickTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    AppCard(modifier = modifier, onClick = onClick, contentPadding = 13.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, tint, size = 34.dp)
            Spacer(Modifier.weight(1f))
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(title, color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        Text(subtitle, color = TextSecondary, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2)
    }
}

@Composable
private fun DiagnosticsCard(runtime: RuntimeUiState, bt: BluetoothUiState, usbRaw: RawUsbUiState) {
    AppCard {
        SectionTitle("Connection diagnostics")
        Spacer(Modifier.height(6.dp))
        KeyValueRow(
            "Input source",
            when (runtime.inputSource) {
                InputSourceKind.USB_DIRECT -> "USB direct"
                InputSourceKind.SYSTEM_INPUT -> "System input"
                InputSourceKind.NONE -> "—"
            }
        )
        KeyValueRow(
            "USB raw",
            when (usbRaw.status) {
                RawUsbStatus.STREAMING -> "Streaming · ${usbRaw.protocol ?: "HID"}"
                RawUsbStatus.IDLE -> "Idle"
                RawUsbStatus.NO_DEVICE -> "No device"
                RawUsbStatus.WAITING_PERMISSION -> "Waiting for permission"
                RawUsbStatus.OPENING -> "Opening"
                RawUsbStatus.ERROR -> "Error"
            },
            if (usbRaw.status == RawUsbStatus.ERROR) Amber else TextPrimary
        )
        KeyValueRow("Bluetooth HID", "${bt.regStatus.label}${if (bt.proxyReady) " · proxy ok" else ""}")
        KeyValueRow(
            "Last issue",
            bt.lastError ?: usbRaw.message?.takeIf { usbRaw.status == RawUsbStatus.ERROR } ?: "None",
            if (bt.lastError != null) Amber else TextSecondary
        )
        KeyValueRow("Reconnect attempts", bt.reconnectAttempt.toString())
        if (runtime.running) {
            KeyValueRow("Mode", if (runtime.mode == BridgeMode.GAMING_GD) "GD Gaming (urgent reader priority)" else "Normal")
        }
    }
}
