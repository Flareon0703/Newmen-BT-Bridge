package com.newmen.btbridge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newmen.btbridge.bt.BluetoothUiState
import com.newmen.btbridge.bt.HidRegStatus
import com.newmen.btbridge.bt.HostDevice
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
import com.newmen.btbridge.ui.components.ThinDivider
import com.newmen.btbridge.ui.components.TopBar
import com.newmen.btbridge.ui.theme.Amber
import com.newmen.btbridge.ui.theme.Cyan
import com.newmen.btbridge.ui.theme.Mint
import com.newmen.btbridge.ui.theme.Red
import com.newmen.btbridge.ui.theme.TextMuted
import com.newmen.btbridge.ui.theme.TextPrimary
import com.newmen.btbridge.ui.theme.TextSecondary

@Composable
fun DeviceManagerScreen(
    bt: BluetoothUiState,
    nowMs: Long,
    onBack: () -> Unit,
    onRequestDiscoverable: () -> Unit,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onConnect: (String) -> Unit,
    onDisconnect: () -> Unit,
    onPair: (String) -> Unit,
    onReconnectLast: () -> Unit,
    onGrantPermissions: () -> Unit
) {
    val discoverRemaining = ((bt.discoverableUntilMs - nowMs).coerceAtLeast(0L) / 1000L).toInt()
    val hidReady = bt.regStatus == HidRegStatus.REGISTERED
    val regColor = when (bt.regStatus) {
        HidRegStatus.REGISTERED -> Mint
        HidRegStatus.REGISTERING, HidRegStatus.ACQUIRING_PROXY -> Cyan
        HidRegStatus.ERROR, HidRegStatus.UNAVAILABLE -> Red
        HidRegStatus.IDLE -> TextMuted
    }

    ScreenContainer {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopBar("Device Manager", "Pair and connect a Bluetooth HID host", onBack)

            if (!bt.permissionGranted) {
                Banner(
                    text = "Nearby devices permission is needed to register the HID keyboard, pair, and connect.",
                    color = Amber,
                    icon = Icons.Rounded.Warning,
                    actionText = "Grant",
                    onAction = onGrantPermissions
                )
            }
            if (bt.lastError != null) {
                Banner(text = bt.lastError!!, color = Amber, icon = Icons.Rounded.Warning)
            }

            // HID service status
            AppCard(accent = if (hidReady) Mint else null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PulsingDot(
                        color = if (hidReady) Mint else regColor,
                        active = hidReady || bt.regStatus == HidRegStatus.REGISTERING || bt.regStatus == HidRegStatus.ACQUIRING_PROXY
                    )
                    Spacer(Modifier.width(6.dp))
                    Column(Modifier.weight(1f)) {
                        SectionTitle("HID Device service")
                        Text(
                            text = when {
                                bt.regStatus == HidRegStatus.REGISTERED -> "Ready to pair and connect"
                                bt.regStatus == HidRegStatus.UNAVAILABLE -> "HID Device role unavailable"
                                bt.regStatus == HidRegStatus.ERROR -> "HID registration problem"
                                bt.regStatus == HidRegStatus.REGISTERING || bt.regStatus == HidRegStatus.ACQUIRING_PROXY -> "Preparing the HID service…"
                                !bt.enabled -> "Bluetooth is off"
                                else -> "Not active"
                            },
                            color = TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Pill(bt.regStatus.label, regColor)
                }
                if (bt.regMessage != null) {
                    Spacer(Modifier.height(7.dp))
                    Text(bt.regMessage!!, color = TextSecondary, fontSize = 12.sp, lineHeight = 17.sp)
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Visible as", bt.adapterName ?: "—")
                KeyValueRow("HID profile", if (bt.proxyReady) "Proxy connected" else if (bt.enabled) "Not connected" else "Bluetooth off")
                if (bt.isConnected) {
                    KeyValueRow("Connected host", "${bt.connectedName ?: "Host"} · ${bt.connectedAddress ?: ""}", Mint)
                }
                if (bt.regStatus == HidRegStatus.UNAVAILABLE || bt.regStatus == HidRegStatus.ERROR) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "The handheld's firmware did not confirm the HID Device role. The app keeps retrying. Without root the role cannot be forced on; see Settings → Compatibility info.",
                        color = Amber,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
            }

            // Pairing from Windows
            AppCard(accent = Cyan) {
                SectionTitle("Pair with Windows")
                Spacer(Modifier.height(6.dp))
                Text(
                    "Easiest path: make this handheld discoverable, then add it from Windows. Keep this app open until pairing finishes.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(10.dp))
                PrimaryActionButton(
                    text = "Make discoverable",
                    icon = Icons.Rounded.Search,
                    onClick = onRequestDiscoverable,
                    modifier = Modifier.fillMaxWidth(),
                    color = Cyan,
                    contentColor = Color(0xFF00202E),
                    enabled = bt.permissionGranted && bt.enabled && hidReady
                )
                if (discoverRemaining > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Discoverable for about $discoverRemaining s. On Windows open Settings → Bluetooth & devices → Add device → select “${bt.adapterName ?: "this handheld"}”.",
                        color = Mint,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
                Spacer(Modifier.height(8.dp))
                BulletRow("Tap Make discoverable and accept the system dialog.", Cyan)
                BulletRow("On Windows 10/11: Settings → Bluetooth & devices → Add device → Bluetooth.", Cyan)
                BulletRow("Pick this handheld (name shown above). Accept the pairing request here; the bridge then connects automatically.", Cyan)
                BulletRow("Avoid opening Android's Bluetooth settings while bridging; it can drop the HID registration. The app recovers by itself.", Cyan)
            }

            // Active host
            if (bt.isConnected) {
                AppCard(accent = Mint) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Bluetooth, Mint, size = 38.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            SectionTitle("Active host")
                            Text(bt.connectedName ?: "Bluetooth host", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Text(bt.connectedAddress ?: "", color = TextSecondary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                        }
                        Pill("CONNECTED", Mint)
                    }
                    Spacer(Modifier.height(10.dp))
                    GhostButton(
                        text = "Disconnect",
                        onClick = onDisconnect,
                        icon = Icons.Rounded.LinkOff,
                        color = Amber,
                        borderColor = Amber.copy(alpha = 0.55f)
                    )
                }
            }

            // Saved / paired hosts
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Saved hosts", Modifier.weight(1f))
                    if (bt.lastHostAddress != null) {
                        GhostButton(
                            text = "Reconnect previous",
                            onClick = onReconnectLast,
                            icon = Icons.Rounded.Refresh,
                            enabled = hidReady && !bt.isConnected,
                            color = Mint
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (bt.paired.isEmpty()) {
                    Text(
                        "No paired hosts yet. Pair from Windows above, or scan for nearby PCs below.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                } else {
                    if (bt.lastHostAddress != null) {
                        Text(
                            "Previous host: ${bt.lastHostName ?: bt.lastHostAddress}",
                            color = TextMuted,
                            fontSize = 11.sp
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                    bt.paired.forEachIndexed { index, host ->
                        if (index > 0) ThinDivider()
                        HostRow(host = host, canAct = hidReady && bt.permissionGranted, onConnect = onConnect, onPair = onPair)
                    }
                }
            }

            // Nearby hosts found by scanning
            AppCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle("Nearby hosts", Modifier.weight(1f))
                    GhostButton(
                        text = if (bt.discovering) "Stop scan" else "Scan for PCs",
                        onClick = if (bt.discovering) onStopDiscovery else onStartDiscovery,
                        icon = if (bt.discovering) Icons.Rounded.Stop else Icons.Rounded.Search,
                        color = Cyan,
                        enabled = bt.enabled && bt.permissionGranted && (bt.discovering || bt.scanPermissionGranted)
                    )
                }
                Spacer(Modifier.height(6.dp))
                if (bt.discovered.isEmpty()) {
                    Text(
                        text = if (bt.discovering) "Searching for Bluetooth hosts…"
                        else "No new hosts yet. Make the PC discoverable (open “Add device” on Windows), then tap Scan for PCs. You can also pair from Windows with Make discoverable above.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                } else {
                    bt.discovered.forEachIndexed { index, host ->
                        if (index > 0) ThinDivider()
                        HostRow(host = host, canAct = hidReady && bt.permissionGranted, onConnect = onConnect, onPair = onPair)
                    }
                }
            }

            AppCard {
                SectionTitle("Pairing tips")
                Spacer(Modifier.height(6.dp))
                BulletRow("Windows shows this handheld by its Bluetooth name, not the app name. The name is listed at the top of this screen.")
                BulletRow("After pairing, if Windows does not connect by itself, tap Connect on the saved host here.")
                BulletRow("Windows caches the HID descriptor from the first pairing. If a host misbehaves after an app update, remove the handheld in Windows and pair again.")
                BulletRow("Only one Bluetooth host is active at a time.")
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun HostRow(
    host: HostDevice,
    canAct: Boolean,
    onConnect: (String) -> Unit,
    onPair: (String) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
        IconBadge(
            icon = if (host.connected) Icons.Rounded.Link else Icons.Rounded.Devices,
            tint = when {
                host.connected -> Mint
                host.connecting || host.pairing -> Cyan
                else -> TextSecondary
            },
            size = 36.dp
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(host.name ?: "Bluetooth host", color = TextPrimary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(host.address, color = TextMuted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            when {
                host.connected -> Text("Connected", color = Mint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                host.connecting -> Text("Connecting…", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                host.pairing -> Text("Pairing…", color = Cyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                !host.bonded -> Text("Not paired", color = Amber, fontSize = 11.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        when {
            host.connected -> Pill("LIVE", Mint)
            host.connecting || host.pairing -> Pill("WAIT", Cyan)
            host.bonded -> GhostButton("Connect", { onConnect(host.address) }, enabled = canAct)
            else -> GhostButton("Pair", { onPair(host.address) }, icon = Icons.Rounded.Link, color = Cyan, enabled = canAct)
        }
    }
}
