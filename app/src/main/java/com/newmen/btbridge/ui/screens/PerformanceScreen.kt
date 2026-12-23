package com.newmen.btbridge.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.newmen.btbridge.bt.BluetoothUiState
import com.newmen.btbridge.engine.BridgeMode
import com.newmen.btbridge.engine.InputSourceKind
import com.newmen.btbridge.engine.RuntimeUiState
import com.newmen.btbridge.engine.StatsUiState
import com.newmen.btbridge.ui.components.AppCard
import com.newmen.btbridge.ui.components.GhostButton
import com.newmen.btbridge.ui.components.KeyValueRow
import com.newmen.btbridge.ui.components.Pill
import com.newmen.btbridge.ui.components.ScreenContainer
import com.newmen.btbridge.ui.components.SectionTitle
import com.newmen.btbridge.ui.components.StatTile
import com.newmen.btbridge.ui.components.ThinDivider
import com.newmen.btbridge.ui.components.TopBar
import com.newmen.btbridge.ui.components.formatCount
import com.newmen.btbridge.ui.components.formatNs
import com.newmen.btbridge.ui.components.formatUptime
import com.newmen.btbridge.ui.theme.Amber
import com.newmen.btbridge.ui.theme.Cyan
import com.newmen.btbridge.ui.theme.Mint
import com.newmen.btbridge.ui.theme.Red
import com.newmen.btbridge.ui.theme.TextMuted
import com.newmen.btbridge.ui.theme.TextPrimary
import com.newmen.btbridge.ui.theme.TextSecondary
import com.newmen.btbridge.usb.RawUsbStatus
import com.newmen.btbridge.usb.RawUsbUiState

@Composable
fun PerformanceScreen(
    runtime: RuntimeUiState,
    stats: StatsUiState,
    bt: BluetoothUiState,
    usbRaw: RawUsbUiState,
    nowMs: Long,
    onBack: () -> Unit,
    onReset: () -> Unit
) {
    val latency = stats.latency
    val hasSamples = latency.samples > 0

    ScreenContainer {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopBar("Performance Monitor", "Processing time, counters and link health", onBack) {
                Pill(if (runtime.running) "LIVE" else "IDLE", if (runtime.running) Mint else TextMuted)
            }

            // Internal processing latency
            AppCard(accent = if (hasSamples) Mint else null) {
                SectionTitle("Internal processing time")
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (hasSamples) formatNs(latency.p50Nanos) else "—",
                        color = if (hasSamples) Mint else TextMuted,
                        fontSize = 36.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Pill("MEDIAN", if (hasSamples) Mint else TextMuted)
                    }
                }
                Text(
                    "Input arrival → Bluetooth sendReport() return, on the same thread.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(if (hasSamples) formatNs(latency.avgNanos) else "—", "Average", Modifier.weight(1f))
                    StatTile(if (hasSamples) formatNs(latency.p95Nanos) else "—", "P95", Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(if (hasSamples) formatNs(latency.p99Nanos) else "—", "P99", Modifier.weight(1f), accent = Cyan)
                    StatTile(if (hasSamples) formatNs(latency.maxNanos) else "—", "Worst", Modifier.weight(1f), accent = Amber)
                }
                Spacer(Modifier.height(9.dp))
                KeyValueRow("Samples in window", "${latency.samples} / 4096")
                KeyValueRow("Samples recorded", formatCount(latency.totalRecorded))
                Spacer(Modifier.height(4.dp))
                if (!hasSamples) {
                    Text(
                        "No reports measured yet. Start the bridge, connect a host and press keys.",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        lineHeight = 17.sp
                    )
                }
                Text(
                    "This is NOT end-to-end latency. It excludes USB polling and keyboard scan time, Bluetooth radio transmission and scheduling, and Windows processing. End-to-end latency is higher. The measurement method for end-to-end timing is in docs/PERFORMANCE.md.",
                    color = TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }

            // Delivery counters
            AppCard {
                SectionTitle("Delivery counters")
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(formatCount(stats.reportsReceived), "Reports in", Modifier.weight(1f))
                    StatTile(formatCount(stats.reportsSentOk), "Sent OK", Modifier.weight(1f), accent = Mint)
                    StatTile(formatCount(stats.sendFailures), "Send failures", Modifier.weight(1f), accent = if (stats.sendFailures > 0) Red else TextPrimary)
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Key-down events", formatCount(stats.keyDownEvents), Mint)
                KeyValueRow("Key-up events", formatCount(stats.keyUpEvents), Cyan)
                KeyValueRow("Reports that changed state", formatCount(stats.stateChanges))
                KeyValueRow("Ignored duplicate reports", formatCount(stats.duplicateReports))
                KeyValueRow("Retries recovered (resync)", formatCount(stats.resyncReports))
                KeyValueRow("Release-all reports sent", formatCount(stats.releaseAllCount))
                KeyValueRow("Malformed reports", formatCount(stats.malformedReports), if (stats.malformedReports > 0) Amber else TextSecondary)
                KeyValueRow("Rollover errors", formatCount(stats.rolloverErrors), if (stats.rolloverErrors > 0) Amber else TextSecondary)
                KeyValueRow("Keys over 6-key limit", formatCount(stats.overflowKeys), if (stats.overflowKeys > 0) Amber else TextSecondary)
                ThinDivider()
                KeyValueRow("From raw USB HID", formatCount(stats.rawReports))
                KeyValueRow("From system input fallback", formatCount(stats.systemReports))
                Spacer(Modifier.height(4.dp))
                Text(
                    "\"Send failures\" counts reports Bluetooth refused. The bridge sends a release-all report when the keyboard unplugs, when the bridge stops, and before switching hosts. If the Bluetooth link itself drops, Android closes the HID connection and Windows clears its key state; the bridge resyncs on the next connect. Keys over the 6-key limit are counted, not silently lost — up to 6 non-modifier keys plus all 8 modifiers are reported at once.",
                    color = TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }

            // Connection stability
            AppCard {
                SectionTitle("Connection stability")
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatTile(formatUptime(runtime.startedAtMs, nowMs), "Bridge uptime", Modifier.weight(1f))
                    StatTile(formatCount(stats.connects), "Host connects", Modifier.weight(1f))
                    StatTile(formatCount(stats.disconnects), "Host drops", Modifier.weight(1f), accent = if (stats.disconnects > 0) Amber else TextPrimary)
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow(
                    "Bridge state",
                    if (runtime.running) "Running · ${if (runtime.mode == BridgeMode.GAMING_GD) "GD Gaming" else "Normal"}" else "Stopped",
                    if (runtime.running) Mint else TextSecondary
                )
                KeyValueRow(
                    "Input source",
                    when (runtime.inputSource) {
                        InputSourceKind.USB_DIRECT -> "USB direct"
                        InputSourceKind.SYSTEM_INPUT -> "System input fallback"
                        InputSourceKind.NONE -> "—"
                    }
                )
                KeyValueRow(
                    "USB raw",
                    when (usbRaw.status) {
                        RawUsbStatus.STREAMING -> "Streaming · ${usbRaw.protocol ?: "HID"}"
                        RawUsbStatus.WAITING_PERMISSION -> "Waiting for permission"
                        RawUsbStatus.OPENING -> "Opening"
                        RawUsbStatus.ERROR -> "Error"
                        RawUsbStatus.NO_DEVICE -> "No device"
                        RawUsbStatus.IDLE -> "Idle"
                    },
                    if (usbRaw.status == RawUsbStatus.STREAMING) Mint else if (usbRaw.status == RawUsbStatus.ERROR) Amber else TextSecondary
                )
                KeyValueRow("Bluetooth link", if (bt.isConnected) "Connected · ${bt.connectedName ?: bt.connectedAddress}" else "Not connected", if (bt.isConnected) Mint else TextSecondary)
                KeyValueRow("Bluetooth HID", bt.regStatus.label)
                KeyValueRow("Reconnect attempts", bt.reconnectAttempt.toString())
                if (runtime.inputModeNote != null) {
                    KeyValueRow("Fallback reason", runtime.inputModeNote, Amber)
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Statistics reset when the bridge starts.", color = TextMuted, fontSize = 11.sp)
                }
                GhostButton("Reset stats", onReset, icon = Icons.Rounded.Refresh)
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
