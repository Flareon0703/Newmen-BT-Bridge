package com.newmen.btbridge.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.newmen.btbridge.data.DiagnosticsLog
import com.newmen.btbridge.engine.BridgeEngine
import com.newmen.btbridge.engine.BridgeMode
import com.newmen.btbridge.engine.InputSourceKind
import com.newmen.btbridge.engine.StatsUiState
import com.newmen.btbridge.input.KeyInputHub
import com.newmen.btbridge.service.BridgeAccessibilityService
import com.newmen.btbridge.service.BridgeService
import com.newmen.btbridge.service.NewmenApp
import com.newmen.btbridge.ui.screens.CompatibilityScreen
import com.newmen.btbridge.ui.screens.DashboardScreen
import com.newmen.btbridge.ui.screens.DeviceManagerScreen
import com.newmen.btbridge.ui.screens.KeyboardTesterScreen
import com.newmen.btbridge.ui.screens.PerformanceScreen
import com.newmen.btbridge.ui.screens.SettingsScreen
import com.newmen.btbridge.ui.theme.Bg
import com.newmen.btbridge.ui.theme.BgGlow
import com.newmen.btbridge.ui.theme.Mint
import com.newmen.btbridge.ui.theme.NewmenTheme
import com.newmen.btbridge.ui.theme.Surface3
import com.newmen.btbridge.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val engine = (application as NewmenApp).engine
        setContent {
            NewmenTheme {
                BridgeApp(engine)
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val engine = (application as NewmenApp).engine
        val runtime = engine.runtime.value
        // In system-input fallback mode, swallow external keyboard events before the view
        // hierarchy sees them, so focused Compose controls (buttons, switches, lists) do
        // not react to bridged keys.
        if (runtime.running && runtime.inputSource == InputSourceKind.SYSTEM_INPUT &&
            KeyInputHub.isExternalKeyboardEvent(event)
        ) {
            KeyInputHub.dispatchFromActivity(event)
            return true
        }
        val handled = super.dispatchKeyEvent(event)
        KeyInputHub.dispatchFromActivity(event)
        return handled
    }
}

private tailrec fun Context.findActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun BridgeApp(engine: BridgeEngine) {
    val context = LocalContext.current
    val runtime by engine.runtime.collectAsStateWithLifecycle()
    val bt by engine.btState.collectAsStateWithLifecycle()
    val usbRaw by engine.usbRawState.collectAsStateWithLifecycle()
    val keyboards by engine.keyboards.collectAsStateWithLifecycle()
    val settings by engine.settingsState.collectAsStateWithLifecycle()
    val accessibilityConnected by KeyInputHub.accessibilityConnected.collectAsStateWithLifecycle()
    val logLines by DiagnosticsLog.lines.collectAsStateWithLifecycle()
    val updateState by engine.updater.state.collectAsStateWithLifecycle()

    var screen by rememberSaveable { mutableStateOf(Screen.DASHBOARD) }
    var stats by remember { mutableStateOf(StatsUiState()) }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var connectMissing by remember { mutableStateOf(false) }
    var scanMissing by remember { mutableStateOf(false) }
    var locationMissing by remember { mutableStateOf(false) }
    var notificationsMissing by remember { mutableStateOf(false) }
    var accessibilityEnabled by remember { mutableStateOf(false) }
    var autoStartChecked by rememberSaveable { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun refreshPermissionFlags() {
        connectMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !isGranted(Manifest.permission.BLUETOOTH_CONNECT)
        scanMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !isGranted(Manifest.permission.BLUETOOTH_SCAN)
        // Android 11 and lower require location permission for Bluetooth discovery.
        locationMissing = Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            !isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
        notificationsMissing = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !isGranted(Manifest.permission.POST_NOTIFICATIONS)
        accessibilityEnabled = BridgeAccessibilityService.isEnabledInSettings(context)
    }

    fun snackbar(message: String) {
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        }
    }

    // Auto update check against the project's GitHub Releases at launch (can be turned off in Settings).
    var updateCheckedOnce by rememberSaveable { mutableStateOf(false) }
    var updateNoticeShown by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!updateCheckedOnce) {
            updateCheckedOnce = true
            if (engine.settings.current.autoCheckUpdates) engine.updater.check()
        }
    }
    LaunchedEffect(updateState.checked, updateState.updateAvailable) {
        if (updateState.checked && updateState.updateAvailable && !updateNoticeShown) {
            updateNoticeShown = true
            val version = updateState.release?.versionName ?: "new"
            snackbar("Update $version is available. Open Settings to install it.")
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        engine.bt.onPermissionsChanged()
        refreshPermissionFlags()
        if (result.containsKey(Manifest.permission.ACCESS_FINE_LOCATION)) {
            // Legacy location prompt, asked only when Scan for PCs is tapped on Android 11 and lower.
            if (result[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
                snackbar("Location permission granted. Tap “Scan for PCs” again.")
            } else {
                snackbar("Bluetooth scanning needs location permission on Android 11 and lower. You can still pair from Windows.")
            }
            return@rememberLauncherForActivityResult
        }
        val connectGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            result[Manifest.permission.BLUETOOTH_CONNECT] == true || isGranted(Manifest.permission.BLUETOOTH_CONNECT)
        if (connectGranted) {
            snackbar("Permission updated. Bluetooth HID state refreshed.")
        } else {
            snackbar("Nearby devices permission is required to register the keyboard.")
        }
    }

    fun requestBridgePermissions() {
        val needed = ArrayList<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (!isGranted(Manifest.permission.BLUETOOTH_CONNECT)) needed.add(Manifest.permission.BLUETOOTH_CONNECT)
            if (!isGranted(Manifest.permission.BLUETOOTH_SCAN)) needed.add(Manifest.permission.BLUETOOTH_SCAN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !isGranted(Manifest.permission.POST_NOTIFICATIONS)
        ) {
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isEmpty()) {
            engine.bt.onPermissionsChanged()
            refreshPermissionFlags()
            snackbar("All permissions are already granted.")
        } else {
            permissionLauncher.launch(needed.toTypedArray())
        }
    }

    val discoverableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val seconds = result.resultCode
        if (seconds <= 0) {
            snackbar("Discoverable mode was not enabled.")
        } else {
            engine.bt.notifyDiscoverable(seconds)
            snackbar("Discoverable for about $seconds s. Add this handheld from Windows Bluetooth settings.")
        }
    }

    fun requestDiscoverable() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isGranted(Manifest.permission.BLUETOOTH_CONNECT)) {
            requestBridgePermissions()
            return
        }
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        val enabled = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
        if (adapter == null || !enabled) {
            snackbar("Turn Bluetooth on first.")
            return
        }
        if (bt.regStatus != com.newmen.btbridge.bt.HidRegStatus.REGISTERED) {
            snackbar("Wait until the HID service shows Ready, then try again.")
            return
        }
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE)
            .putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
        runCatching { discoverableLauncher.launch(intent) }
            .onFailure { snackbar("Could not open the discoverable dialog.") }
    }

    fun openAccessibilitySettings() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { snackbar("Could not open accessibility settings.") }
    }

    fun openAppSettings() {
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }.onFailure { snackbar("Could not open app settings.") }
    }

    // Refresh permission and accessibility flags whenever the app comes back to the foreground.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        refreshPermissionFlags()
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshPermissionFlags()
                engine.bt.refreshBasics()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Auto-start once per launch: start the bridge when a keyboard is attached and an auto-start
    // option is on. If no keyboard is attached, or both options are off, the user starts it manually.
    LaunchedEffect(bt.permissionGranted, bt.enabled, keyboards, settings.autoStartOnLaunch, settings.autoStartOnUsbAttach, autoStartChecked) {
        if (autoStartChecked || runtime.running) return@LaunchedEffect
        if (!bt.permissionGranted || !bt.enabled) return@LaunchedEffect
        val autoOptionOn = settings.autoStartOnLaunch || settings.autoStartOnUsbAttach
        if (!autoOptionOn) {
            autoStartChecked = true
            return@LaunchedEffect
        }
        if (keyboards.isNotEmpty()) {
            autoStartChecked = true
            BridgeService.start(context, runtime.mode == BridgeMode.GAMING_GD)
            snackbar("Keyboard detected. Starting bridge automatically.")
        }
    }

    // Stats and clock polling for the visible screen.
    LaunchedEffect(Unit) {
        while (true) {
            stats = engine.snapshotStats()
            nowMs = System.currentTimeMillis()
            delay(250)
        }
    }

    // Keep the screen awake according to the active mode and settings.
    val keepScreenOn = engine.shouldKeepScreenOn(settings)
    val activity = context.findActivity()
    LaunchedEffect(keepScreenOn) {
        val window = activity?.window ?: return@LaunchedEffect
        if (keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Hold the HID registration while the Device Manager or Compatibility screen is open.
    DisposableEffect(bt.permissionGranted, bt.enabled, screen) {
        var heldOwner: String? = null
        if (bt.permissionGranted && bt.enabled) {
            when (screen) {
                Screen.DEVICE_MANAGER -> {
                    engine.bt.acquire(OWNER_DEVICE_MANAGER)
                    heldOwner = OWNER_DEVICE_MANAGER
                }
                Screen.COMPATIBILITY -> {
                    engine.bt.acquire(OWNER_COMPATIBILITY)
                    heldOwner = OWNER_COMPATIBILITY
                }
                else -> Unit
            }
        }
        onDispose {
            heldOwner?.let { engine.bt.release(it) }
        }
    }

    BackHandler(enabled = screen != Screen.DASHBOARD) {
        screen = Screen.DASHBOARD
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(BgGlow, Bg, Bg)))
            .safeDrawingPadding()
    ) {
        Crossfade(targetState = screen, animationSpec = tween(180), label = "screen") { target ->
            when (target) {
                Screen.DASHBOARD -> DashboardScreen(
                    engine = engine,
                    runtime = runtime,
                    bt = bt,
                    usbRaw = usbRaw,
                    keyboards = keyboards,
                    settings = settings,
                    stats = stats,
                    nowMs = nowMs,
                    connectMissing = connectMissing,
                    scanMissing = scanMissing,
                    notificationsMissing = notificationsMissing,
                    onGrantPermissions = { requestBridgePermissions() },
                    onStart = {
                        if (connectMissing) {
                            snackbar("Grant Nearby devices permission first.")
                            requestBridgePermissions()
                        } else {
                            BridgeService.start(context, runtime.mode == BridgeMode.GAMING_GD)
                        }
                    },
                    onStop = { BridgeService.stop(context) },
                    onRetryUsb = {
                        engine.retryUsb()
                        snackbar("Checking the USB keyboard…")
                    },
                    onReconnectLast = { engine.bt.reconnectLastHost() },
                    onNavigate = { screen = it }
                )

                Screen.DEVICE_MANAGER -> DeviceManagerScreen(
                    bt = bt,
                    nowMs = nowMs,
                    onBack = { screen = Screen.DASHBOARD },
                    onRequestDiscoverable = { requestDiscoverable() },
                    onStartDiscovery = {
                        when {
                            scanMissing -> {
                                snackbar("Grant Nearby devices permission first.")
                                requestBridgePermissions()
                            }
                            locationMissing -> {
                                snackbar("Android needs location permission for Bluetooth scanning on this version. It is not used for anything else.")
                                permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
                            }
                            else -> {
                                val ok = engine.bt.startDiscovery()
                                if (!ok) snackbar(engine.btState.value.lastError ?: "Could not start discovery.")
                            }
                        }
                    },
                    onStopDiscovery = { engine.bt.stopDiscovery() },
                    onConnect = { address -> engine.bt.connect(address) },
                    onDisconnect = { engine.bt.disconnectCurrent() },
                    onPair = { address ->
                        if (!engine.bt.pair(address)) {
                            snackbar(engine.btState.value.lastError ?: "Could not start pairing.")
                        }
                    },
                    onReconnectLast = { engine.bt.reconnectLastHost() },
                    onGrantPermissions = { requestBridgePermissions() }
                )

                Screen.KEYBOARD_TESTER -> KeyboardTesterScreen(
                    engine = engine,
                    runtime = runtime,
                    usbRaw = usbRaw,
                    accessibilityConnected = accessibilityConnected,
                    onBack = { screen = Screen.DASHBOARD },
                    onOpenAccessibilitySettings = { openAccessibilitySettings() }
                )

                Screen.PERFORMANCE -> PerformanceScreen(
                    runtime = runtime,
                    stats = stats,
                    bt = bt,
                    usbRaw = usbRaw,
                    nowMs = nowMs,
                    onBack = { screen = Screen.DASHBOARD },
                    onReset = {
                        engine.resetStats()
                        stats = engine.snapshotStats()
                        snackbar("Statistics reset.")
                    }
                )

                Screen.SETTINGS -> SettingsScreen(
                    engine = engine,
                    settings = settings,
                    runtime = runtime,
                    bt = bt,
                    logLines = logLines,
                    accessibilityEnabled = accessibilityEnabled,
                    accessibilityConnected = accessibilityConnected,
                    onBack = { screen = Screen.DASHBOARD },
                    onGrantPermissions = { requestBridgePermissions() },
                    onOpenAccessibilitySettings = { openAccessibilitySettings() },
                    onOpenAppSettings = { openAppSettings() },
                    onOpenCompatibility = { screen = Screen.COMPATIBILITY }
                )

                Screen.COMPATIBILITY -> CompatibilityScreen(
                    bt = bt,
                    usbRaw = usbRaw,
                    keyboards = keyboards,
                    runtime = runtime,
                    accessibilityConnected = accessibilityConnected,
                    onBack = { screen = Screen.SETTINGS }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(12.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = Surface3,
                contentColor = TextPrimary,
                actionColor = Mint
            )
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

private const val OWNER_DEVICE_MANAGER = "deviceManager"
private const val OWNER_COMPATIBILITY = "compatibility"
