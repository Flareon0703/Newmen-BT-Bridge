package com.newmen.btbridge.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Accessibility
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.newmen.btbridge.BuildConfig
import com.newmen.btbridge.bt.BluetoothUiState
import com.newmen.btbridge.data.DiagnosticsLog
import com.newmen.btbridge.data.SettingsData
import com.newmen.btbridge.engine.BridgeEngine
import com.newmen.btbridge.engine.BridgeMode
import com.newmen.btbridge.engine.RuntimeUiState
import com.newmen.btbridge.ui.components.AppCard
import com.newmen.btbridge.ui.components.GhostButton
import com.newmen.btbridge.ui.components.KeyValueRow
import com.newmen.btbridge.ui.components.ScreenContainer
import com.newmen.btbridge.ui.components.SectionTitle
import com.newmen.btbridge.ui.components.ToggleRow
import com.newmen.btbridge.ui.components.TopBar
import com.newmen.btbridge.ui.theme.Amber
import com.newmen.btbridge.ui.theme.Cyan
import com.newmen.btbridge.ui.theme.Mint
import com.newmen.btbridge.ui.theme.Outline1
import com.newmen.btbridge.ui.theme.Pink
import com.newmen.btbridge.ui.theme.TextMuted
import com.newmen.btbridge.ui.theme.TextPrimary
import com.newmen.btbridge.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    engine: BridgeEngine,
    settings: SettingsData,
    runtime: RuntimeUiState,
    bt: BluetoothUiState,
    logLines: List<String>,
    accessibilityEnabled: Boolean,
    accessibilityConnected: Boolean,
    onBack: () -> Unit,
    onGrantPermissions: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onOpenCompatibility: () -> Unit
) {
    val context = LocalContext.current
    val notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val updateState by engine.updater.state.collectAsStateWithLifecycle()

    ScreenContainer {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TopBar("Settings", "Startup, connection, gaming and diagnostics", onBack)

            // Startup behaviour
            AppCard {
                SectionTitle("Startup")
                ToggleRow(
                    title = "Start bridge at launch",
                    description = "Start automatically when the app opens with a keyboard attached.",
                    checked = settings.autoStartOnLaunch,
                    onCheckedChange = { value -> engine.settings.update { it.copy(autoStartOnLaunch = value) } }
                )
                ToggleRow(
                    title = "Start when the keyboard attaches",
                    description = "Start automatically when the app comes to the front because the Newmen GM326 was just attached (Android opens the app for a USB keyboard attach).",
                    checked = settings.autoStartOnUsbAttach,
                    onCheckedChange = { value -> engine.settings.update { it.copy(autoStartOnUsbAttach = value) } }
                )
            }

            // Connection preferences
            AppCard {
                SectionTitle("Connection")
                ToggleRow(
                    title = "Connect to previous host",
                    description = "When the bridge starts, connect to the last paired PC automatically.",
                    checked = settings.autoConnectLastHost,
                    onCheckedChange = { value -> engine.settings.update { it.copy(autoConnectLastHost = value) } }
                )
                ToggleRow(
                    title = "Reconnect if the link drops",
                    description = "Keep retrying with increasing delays while the bridge runs, for example after a Windows restart.",
                    checked = settings.autoReconnect,
                    onCheckedChange = { value -> engine.settings.update { it.copy(autoReconnect = value) } }
                )
                ToggleRow(
                    title = "Prefer the Newmen GM326",
                    description = "When several USB keyboards are attached, pick the Newmen GM326 first. Other keyboards work as fallback.",
                    checked = settings.preferNewmen,
                    onCheckedChange = { value -> engine.settings.update { it.copy(preferNewmen = value) } }
                )
            }

            // Gaming mode preferences
            AppCard(accent = Pink) {
                SectionTitle("Gaming", color = Pink)
                ToggleRow(
                    title = "GD Gaming Mode by default",
                    description = "The default mode for the dashboard toggle and for every start.",
                    checked = settings.gdModeDefault,
                    onCheckedChange = { value ->
                        engine.settings.update { it.copy(gdModeDefault = value) }
                        if (!runtime.running) engine.setGdMode(value)
                    }
                )
                ToggleRow(
                    title = "Keep the screen awake in GD mode",
                    description = "Prevents the handheld from sleeping while the bridge runs in GD Gaming Mode.",
                    checked = settings.gdKeepScreenOn,
                    onCheckedChange = { value -> engine.settings.update { it.copy(gdKeepScreenOn = value) } }
                )
                ToggleRow(
                    title = "Keep the screen awake in any mode",
                    description = "Applies while the bridge runs, including Normal mode.",
                    checked = settings.keepScreenOn,
                    onCheckedChange = { value -> engine.settings.update { it.copy(keepScreenOn = value) } }
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "GD Gaming Mode sets the USB reader thread to urgent-audio priority and applies the screen-awake policy. Normal mode uses the same direct, zero-buffer report path. Neither mode adds smoothing, debounce or batching, and neither can remove Bluetooth air time.",
                    color = TextSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )
                Spacer(Modifier.height(4.dp))
                KeyValueRow("Active mode", if (runtime.mode == BridgeMode.GAMING_GD) "GD Gaming Mode" else "Normal", if (runtime.mode == BridgeMode.GAMING_GD) Pink else Cyan)
            }

            // Diagnostics
            AppCard {
                SectionTitle("Diagnostics")
                ToggleRow(
                    title = "Diagnostic logging",
                    description = "Keeps connection and error events in a small in-memory log. Key identities and typed text are never logged.",
                    checked = settings.diagnosticLogging,
                    onCheckedChange = { value -> engine.settings.update { it.copy(diagnosticLogging = value) } }
                )
                if (logLines.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("Recent events", Modifier.weight(1f))
                        Text(
                            text = "Clear",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { DiagnosticsLog.clear() }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    logLines.takeLast(12).reversed().forEach { line ->
                        Text(
                            text = line,
                            color = TextSecondary,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 14.sp,
                            modifier = Modifier.padding(vertical = 1.dp)
                        )
                    }
                } else {
                    Spacer(Modifier.height(4.dp))
                    Text("No diagnostic events recorded yet.", color = TextMuted, fontSize = 12.sp)
                }
            }

            // Updates from GitHub Releases
            AppCard(accent = Cyan) {
                SectionTitle("Updates", color = Cyan)
                ToggleRow(
                    title = "Check for updates at launch",
                    description = "Asks GitHub Releases for a newer version when the app opens. Uses only the public project repository; no account and no paid service.",
                    checked = settings.autoCheckUpdates,
                    onCheckedChange = { value -> engine.settings.update { it.copy(autoCheckUpdates = value) } }
                )
                Spacer(Modifier.height(4.dp))
                KeyValueRow("Installed version", BuildConfig.VERSION_NAME)
                val release = updateState.release
                KeyValueRow(
                    "Latest release",
                    when {
                        updateState.checking -> "Checking…"
                        release != null -> release.versionName
                        else -> "Not checked"
                    },
                    if (updateState.updateAvailable) Mint else TextPrimary
                )
                if (updateState.updateAvailable && release != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Version ${release.versionName} is available on GitHub (${release.tagName}).",
                        color = Mint,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                updateState.message?.let { message ->
                    Spacer(Modifier.height(4.dp))
                    Text(message, color = TextSecondary, fontSize = 12.sp, lineHeight = 16.sp)
                }
                updateState.error?.let { error ->
                    Spacer(Modifier.height(4.dp))
                    Text(error, color = Amber, fontSize = 12.sp, lineHeight = 16.sp)
                }
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GhostButton(
                        if (updateState.checking) "Checking…" else "Check now",
                        onClick = { engine.updater.check() },
                        enabled = !updateState.checking && !updateState.downloading,
                        color = Cyan
                    )
                    if (updateState.updateAvailable) {
                        GhostButton(
                            if (updateState.downloading) "Downloading…" else "Download and install",
                            onClick = { engine.updater.downloadAndInstall() },
                            enabled = !updateState.downloading,
                            color = Mint
                        )
                    }
                    GhostButton("Release page", onClick = { engine.updater.openReleasePage() }, color = TextPrimary)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "The update APK is downloaded from the GitHub release and handed to Android's installer. Android asks you to allow “Install unknown apps” for Newmen BT Bridge the first time. The app never installs anything silently.",
                    color = TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }

            // Permissions and system access
            AppCard {
                SectionTitle("Permissions & system access")
                Spacer(Modifier.height(6.dp))
                KeyValueRow("Nearby devices", if (bt.permissionGranted) "Granted" else "Not granted", if (bt.permissionGranted) Mint else Amber)
                KeyValueRow("Bluetooth scan", if (bt.scanPermissionGranted) "Granted" else "Not granted", if (bt.scanPermissionGranted) Mint else Amber)
                KeyValueRow("Notifications", if (notificationsGranted) "Granted" else "Not granted", if (notificationsGranted) Mint else Amber)
                KeyValueRow(
                    "Accessibility fallback",
                    when {
                        accessibilityConnected -> "On and connected"
                        accessibilityEnabled -> "Enabled in settings"
                        else -> "Off"
                    },
                    if (accessibilityConnected) Mint else TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GhostButton("Grant permissions", onGrantPermissions, icon = Icons.Rounded.Lock, color = Mint)
                    GhostButton(
                        if (accessibilityConnected) "Accessibility: on" else "Accessibility settings",
                        onOpenAccessibilitySettings,
                        icon = Icons.Rounded.Accessibility,
                        color = if (accessibilityConnected) Mint else TextPrimary
                    )
                    GhostButton("App system settings", onOpenAppSettings, color = TextPrimary)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Nearby devices is required to register the HID keyboard and connect a host. Notifications show the ongoing bridge status. USB access is granted per keyboard in a system dialog when the bridge starts. No storage, camera or microphone access is requested. On Android 11 and lower, Android requires location permission for Bluetooth scanning: the app asks for it only when you tap Scan for PCs and never uses location for anything else.",
                    color = TextMuted,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }

            // About / compatibility entry
            AppCard(onClick = onOpenCompatibility) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SectionTitle("About")
                        Spacer(Modifier.height(2.dp))
                        Text("Newmen BT Bridge", color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · free and open source · MIT licence",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            lineHeight = 16.sp
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = TextMuted, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Device", "${Build.MANUFACTURER} ${Build.MODEL}")
                KeyValueRow("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                Spacer(Modifier.height(6.dp))
                Text("Tap to open Compatibility info", color = Cyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(6.dp))
        }
    }
}
