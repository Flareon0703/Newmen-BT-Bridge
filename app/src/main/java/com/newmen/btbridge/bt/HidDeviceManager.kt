package com.newmen.btbridge.bt

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import com.newmen.btbridge.core.Hid
import com.newmen.btbridge.data.AppSettings
import com.newmen.btbridge.data.DiagnosticsLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executors

enum class HidRegStatus(val label: String) {
    IDLE("Idle"),
    ACQUIRING_PROXY("Starting HID service"),
    REGISTERING("Registering"),
    REGISTERED("Ready"),
    UNAVAILABLE("Not available"),
    ERROR("Error")
}

data class HostDevice(
    val address: String,
    val name: String?,
    val bonded: Boolean,
    val discovered: Boolean = false,
    val pairing: Boolean = false,
    val connecting: Boolean = false,
    val connected: Boolean = false
)

data class BluetoothUiState(
    val supported: Boolean = true,
    val enabled: Boolean = false,
    val permissionGranted: Boolean = false,
    val scanPermissionGranted: Boolean = false,
    val regStatus: HidRegStatus = HidRegStatus.IDLE,
    val regMessage: String? = null,
    val proxyReady: Boolean = false,
    val connectedAddress: String? = null,
    val connectedName: String? = null,
    val connectingAddress: String? = null,
    val pairingAddress: String? = null,
    val connectionState: Int = BluetoothProfile.STATE_DISCONNECTED,
    val paired: List<HostDevice> = emptyList(),
    val discovered: List<HostDevice> = emptyList(),
    val discovering: Boolean = false,
    val adapterName: String? = null,
    val lastHostAddress: String? = null,
    val lastHostName: String? = null,
    val lastError: String? = null,
    val discoverableUntilMs: Long = 0L,
    val reconnectAttempt: Int = 0,
    val isConnected: Boolean = false
)

interface HostConnectionListener {
    fun onHostConnected(address: String, name: String?)
    fun onHostDisconnected(address: String?, reason: String)
    fun onHostOutputReport(ledByte: Int)

    /**
     * All-zero report to send to the current host before its link is dropped, or null when
     * the host holds no keys. The engine owns keyboard state, so it supplies this report.
     */
    fun releaseReportBeforeDisconnect(): ByteArray?
}

/**
 * Owns the Bluetooth HID Device role: profile proxy, SDP registration, pairing,
 * host connection, report transmission and automatic recovery.
 *
 * Registration is reference-counted by owner name ("service" while the bridge
 * runs, "deviceManager" while the Device Manager screen is visible). Android
 * unregisters HID apps whose process is no longer foreground, so the bridge
 * keeps a foreground service alive while registered.
 */
@SuppressLint("MissingPermission")
class HidDeviceManager(
    private val context: Context,
    private val settings: AppSettings,
    private val listener: HostConnectionListener
) {
    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private val mainHandler = Handler(Looper.getMainLooper())
    private val callbackExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "hid-callback").apply { isDaemon = true }
    }
    private val stateLock = Any()
    private val ownerLock = Any()
    private val owners = HashSet<String>()

    private val _state = MutableStateFlow(BluetoothUiState())
    val state: StateFlow<BluetoothUiState> = _state

    /** Supplies the last report sent to the host, for GET_REPORT replies. */
    @Volatile
    var lastReportProvider: (() -> ByteArray)? = null

    @Volatile private var permissionOk = false
    @Volatile private var scanPermissionOk = false
    @Volatile private var hidDevice: BluetoothHidDevice? = null
    @Volatile private var registered = false
    @Volatile private var registering = false
    @Volatile private var connectedDevice: BluetoothDevice? = null
    @Volatile private var targetAddress: String? = null
    @Volatile private var manualDisconnect = false
    @Volatile private var proxyRequested = false

    // All fields below are touched on the main thread only.
    private var proxyRetryCount = 0
    private var registerAttempt = 0
    private var reconnectAttempt = 0
    private var pendingBondAddress: String? = null
    private var discoverableUntilMs = 0L
    private val discoveredDevices = LinkedHashMap<String, BluetoothDevice>()
    private val discoveredNames = HashMap<String, String>()

    private var proxyTimeoutRunnable: Runnable? = null
    private var proxyRetryRunnable: Runnable? = null
    private var registerTimeoutRunnable: Runnable? = null
    private var registerRetryRunnable: Runnable? = null
    private var reconnectRunnable: Runnable? = null
    private var connectTimeoutRunnable: Runnable? = null

    init {
        if (adapter == null) {
            update { it.copy(supported = false, regMessage = "This device has no Bluetooth adapter") }
        } else {
            update {
                it.copy(
                    adapterName = safeAdapterName(),
                    lastHostAddress = settings.lastHostAddress,
                    lastHostName = settings.lastHostName
                )
            }
            registerReceivers()
            refreshBasics()
        }
    }

    // ---------------------------------------------------------------- ownership

    fun acquire(owner: String, resumeAutoConnect: Boolean = false) {
        synchronized(ownerLock) { owners.add(owner) }
        // Only a deliberate bridge start (or an explicit Connect/Pair) clears a manual
        // disconnect. Opening a screen must not reconnect behind the user's back.
        if (resumeAutoConnect) manualDisconnect = false
        refreshBasics()
        if (permissionOk && adapterEnabled()) ensureProxyAndRegister()
    }

    fun release(owner: String) {
        val empty = synchronized(ownerLock) {
            owners.remove(owner)
            owners.isEmpty()
        }
        if (!empty) return
        onMain {
            cancelAllCallbacks()
            targetAddress = null
            pendingBondAddress = null
            reconnectAttempt = 0
            registerAttempt = 0
            val current = connectedDevice
            connectedDevice = null
            if (registered) runCatching { hidDevice?.unregisterApp() }
            val hid = hidDevice
            hidDevice = null
            proxyRequested = false
            if (hid != null) runCatching { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid) }
            registered = false
            registering = false
            setDisconnectedState()
            update { it.copy(regStatus = HidRegStatus.IDLE, regMessage = null, proxyReady = false) }
            // The engine owns release-all; this notification only resets host state if it still held keys.
            if (current != null) listener.onHostDisconnected(current.address, "HID device released")
        }
    }

    /** Best effort: sends an all-zero report to [device] before its link is dropped. */
    private fun releaseKeysOn(device: BluetoothDevice?) {
        if (device == null) return
        val hid = hidDevice ?: return
        val release = listener.releaseReportBeforeDisconnect() ?: return
        runCatching { hid.sendReport(device, 0, release) }
    }

    /** Disconnects the host when the bridge stops, without forgetting the saved host. */
    fun disconnectForStop() {
        onMain {
            cancelReconnect()
            cancelConnectTimeout()
            targetAddress = null
            pendingBondAddress = null
            reconnectAttempt = 0
            val current = connectedDevice
            if (current != null) {
                releaseKeysOn(current)
                connectedDevice = null
                runCatching { hidDevice?.disconnect(current) }
                setDisconnectedState()
            }
        }
    }

    /** User-initiated disconnect. Stays disconnected until the user connects again. */
    fun disconnectCurrent() {
        onMain {
            manualDisconnect = true
            pendingBondAddress = null
            cancelReconnect()
            cancelConnectTimeout()
            cancelRegisterRetry()
            val lostAddress = connectedDevice?.address ?: state.value.connectedAddress
            val current = connectedDevice ?: state.value.connectingAddress?.let { addr ->
                runCatching { adapter?.getRemoteDevice(addr) }.getOrNull()
            }
            targetAddress = null
            reconnectAttempt = 0
            connectedDevice = null
            if (current != null) {
                releaseKeysOn(current)
                runCatching { hidDevice?.disconnect(current) }
            }
            setDisconnectedState()
            DiagnosticsLog.i(TAG, "Host disconnected by user")
            listener.onHostDisconnected(lostAddress, "Disconnected by user")
        }
    }

    // ---------------------------------------------------------------- basics

    fun refreshBasics() {
        val adapter = adapter ?: return
        permissionOk = hasConnectPermission()
        scanPermissionOk = hasScanPermission()
        var enabled = false
        var name: String? = null
        if (permissionOk) {
            enabled = runCatching { adapter.isEnabled }.getOrDefault(false)
            name = safeAdapterName()
        }
        update {
            it.copy(
                supported = true,
                enabled = enabled,
                permissionGranted = permissionOk,
                scanPermissionGranted = scanPermissionOk,
                adapterName = name ?: it.adapterName,
                lastHostAddress = settings.lastHostAddress,
                lastHostName = settings.lastHostName,
                regMessage = when {
                    !permissionOk -> "Nearby devices permission is required"
                    !enabled -> "Bluetooth is off"
                    else -> it.regMessage
                },
                isConnected = connectedDevice != null
            )
        }
        if (permissionOk && enabled) refreshPaired()
    }

    fun onPermissionsChanged() {
        refreshBasics()
        if (permissionOk && adapterEnabled() && hasOwners()) ensureProxyAndRegister()
    }

    fun isConnected(): Boolean = connectedDevice != null

    private fun adapterEnabled(): Boolean = permissionOk && runCatching { adapter?.isEnabled == true }.getOrDefault(false)

    private fun hasConnectPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun hasScanPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED

    private fun hasLegacyLocationPermission(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun hasOwners(): Boolean = synchronized(ownerLock) { owners.isNotEmpty() }

    // ---------------------------------------------------------------- registration

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            onMain {
                cancelProxyTimeout()
                proxyRetryCount = 0
                val hid = proxy as? BluetoothHidDevice
                if (hid == null) {
                    proxyRequested = false
                    handleProxyUnavailable("HID Device service returned an unexpected profile")
                    return@onMain
                }
                hidDevice = hid
                update {
                    it.copy(
                        proxyReady = true,
                        regStatus = HidRegStatus.REGISTERING,
                        regMessage = "Registering HID keyboard…"
                    )
                }
                if (hasOwners()) {
                    registerApp()
                } else {
                    hidDevice = null
                    proxyRequested = false
                    runCatching { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid) }
                    update { it.copy(proxyReady = false, regStatus = HidRegStatus.IDLE, regMessage = null) }
                }
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            onMain {
                cancelRegisterTimeout()
                cancelConnectTimeout()
                cancelReconnect()
                val lost = connectedDevice
                hidDevice = null
                proxyRequested = false
                registered = false
                registering = false
                connectedDevice = null
                if (targetAddress == null) targetAddress = settings.lastHostAddress
                setDisconnectedState()
                update {
                    it.copy(
                        proxyReady = false,
                        regStatus = HidRegStatus.IDLE,
                        regMessage = "HID Device service disconnected"
                    )
                }
                if (lost != null) {
                    DiagnosticsLog.w(TAG, "Bluetooth HID service disconnected")
                    listener.onHostDisconnected(lost.address, "Bluetooth service disconnected")
                }
                if (hasOwners() && permissionOk && adapterEnabled()) {
                    cancelProxyRetry()
                    proxyRetryRunnable = Runnable {
                        proxyRetryRunnable = null
                        if (hasOwners() && hidDevice == null) ensureProxyAndRegister()
                    }.also { mainHandler.postDelayed(it, 1500) }
                }
            }
        }
    }

    private fun ensureProxyAndRegister() {
        val adapter = adapter ?: return
        if (!hasOwners() || !permissionOk || !adapterEnabled()) return
        if (registered) {
            maybeAutoConnect()
            return
        }
        if (registering) return
        val proxy = hidDevice
        if (proxy == null) {
            if (proxyRequested) return
            proxyRequested = true
            update { it.copy(regStatus = HidRegStatus.ACQUIRING_PROXY, regMessage = "Starting the HID Device service…") }
            val requested = runCatching {
                adapter.getProfileProxy(context, serviceListener, BluetoothProfile.HID_DEVICE)
            }.getOrDefault(false)
            if (!requested) {
                proxyRequested = false
                handleProxyUnavailable("The HID Device service could not be started on this device")
                return
            }
            cancelProxyTimeout()
            proxyTimeoutRunnable = Runnable {
                if (hidDevice == null && hasOwners()) {
                    proxyRequested = false
                    handleProxyUnavailable("HID Device service did not respond. The firmware may not enable the HID Device profile.")
                }
            }.also { mainHandler.postDelayed(it, PROXY_TIMEOUT_MS) }
            return
        }
        registerApp()
    }

    private fun handleProxyUnavailable(message: String) {
        update { it.copy(regStatus = HidRegStatus.UNAVAILABLE, regMessage = message, proxyReady = false) }
        DiagnosticsLog.w(TAG, message)
        if (!hasOwners()) return
        cancelProxyRetry()
        val delay = PROXY_RETRY_DELAYS[minOf(proxyRetryCount, PROXY_RETRY_DELAYS.size - 1)]
        proxyRetryCount++
        proxyRetryRunnable = Runnable {
            proxyRetryRunnable = null
            if (hasOwners() && hidDevice == null && permissionOk && adapterEnabled()) ensureProxyAndRegister()
        }.also { mainHandler.postDelayed(it, delay) }
    }

    private fun registerApp() {
        val hid = hidDevice ?: return
        if (registered || registering) return
        if (!hasOwners() || !permissionOk || !adapterEnabled()) return
        registering = true
        registerAttempt++
        val sdp = BluetoothHidDeviceAppSdpSettings(
            DEVICE_NAME,
            "USB to Bluetooth keyboard bridge",
            DEVICE_NAME,
            BluetoothHidDevice.SUBCLASS1_KEYBOARD,
            Hid.KEYBOARD_REPORT_DESCRIPTOR
        )
        val requested = runCatching {
            hid.registerApp(sdp, null, null, callbackExecutor, hidCallback)
        }.getOrDefault(false)
        if (!requested) {
            registering = false
            update { it.copy(regStatus = HidRegStatus.REGISTERING, regMessage = "HID registration not accepted yet; retrying…") }
            DiagnosticsLog.w(TAG, "registerApp() was not accepted; retrying")
            scheduleRegisterRetry()
            return
        }
        update { it.copy(regStatus = HidRegStatus.REGISTERING, regMessage = "Registering HID keyboard…") }
        cancelRegisterTimeout()
        registerTimeoutRunnable = Runnable {
            if (!registered) {
                registering = false
                update {
                    it.copy(
                        regStatus = HidRegStatus.ERROR,
                        regMessage = "HID registration timed out. This firmware may not expose the HID Device profile."
                    )
                }
                DiagnosticsLog.w(TAG, "HID registration timed out")
                scheduleRegisterRetry()
            }
        }.also { mainHandler.postDelayed(it, REGISTER_TIMEOUT_MS) }
    }

    private fun scheduleRegisterRetry() {
        if (!hasOwners()) return
        cancelRegisterRetry()
        val index = (registerAttempt - 1).coerceIn(0, REGISTER_RETRY_DELAYS.size - 1)
        val delay = REGISTER_RETRY_DELAYS[index]
        registerRetryRunnable = Runnable {
            registerRetryRunnable = null
            when {
                hidDevice == null -> {
                    proxyRequested = false
                    ensureProxyAndRegister()
                }
                registered || registering -> Unit
                else -> registerApp()
            }
        }.also { mainHandler.postDelayed(it, delay) }
    }

    // ---------------------------------------------------------------- callbacks from Bluetooth stack

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, isRegistered: Boolean) {
            onMain { handleAppStatusChanged(pluggedDevice, isRegistered) }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            onMain { handleConnectionStateChanged(device, state) }
        }

        override fun onGetReport(device: BluetoothDevice?, type: Byte, id: Byte, bufferSize: Int) {
            val hid = hidDevice ?: return
            if (device == null) return
            if (type == BluetoothHidDevice.REPORT_TYPE_INPUT) {
                val report = lastReportProvider?.invoke() ?: ByteArray(Hid.REPORT_SIZE)
                runCatching { hid.replyReport(device, type, id, report) }
            } else {
                runCatching { hid.reportError(device, BluetoothHidDevice.ERROR_RSP_UNSUPPORTED_REQ) }
            }
        }

        override fun onSetReport(device: BluetoothDevice?, type: Byte, id: Byte, data: ByteArray?) {
            if (type == BluetoothHidDevice.REPORT_TYPE_OUTPUT && id.toInt() == 0 && data != null && data.isNotEmpty()) {
                listener.onHostOutputReport(data[0].toInt() and 0xFF)
            }
        }

        override fun onSetProtocol(device: BluetoothDevice?, protocol: Byte) {
            // The published descriptor is a boot keyboard; reports are identical in both protocols.
        }

        override fun onInterruptData(device: BluetoothDevice?, reportId: Byte, data: ByteArray?) = Unit

        override fun onVirtualCableUnplug(device: BluetoothDevice?) {
            onMain { handleVirtualCableUnplug() }
        }
    }

    private fun handleAppStatusChanged(pluggedDevice: BluetoothDevice?, isRegistered: Boolean) {
        cancelRegisterTimeout()
        registering = false
        if (isRegistered) {
            registered = true
            registerAttempt = 0
            proxyRetryCount = 0
            update {
                it.copy(regStatus = HidRegStatus.REGISTERED, regMessage = null, proxyReady = true, lastError = null)
            }
            DiagnosticsLog.i(TAG, "HID keyboard registered")
            if (pluggedDevice != null) {
                connectInternal(pluggedDevice, userInitiated = false, resetBackoff = true)
            } else {
                maybeAutoConnect()
            }
        } else {
            val wasRegistered = registered
            registered = false
            val lost = connectedDevice
            connectedDevice = null
            setDisconnectedState()
            update { it.copy(regStatus = HidRegStatus.IDLE, regMessage = "HID registration is not active") }
            if (lost != null) listener.onHostDisconnected(lost.address, "HID registration lost")
            if (wasRegistered && hasOwners()) {
                DiagnosticsLog.w(TAG, "HID registration lost; registering again")
                update { it.copy(regMessage = "HID registration was lost; registering again…") }
                scheduleRegisterRetry()
            }
        }
    }

    private fun handleConnectionStateChanged(device: BluetoothDevice?, state: Int) {
        when (state) {
            BluetoothProfile.STATE_CONNECTED -> {
                if (device == null) return
                cancelConnectTimeout()
                cancelReconnect()
                reconnectAttempt = 0
                connectedDevice = device
                targetAddress = device.address
                val name = safeName(device)
                settings.saveLastHost(device.address, name)
                update {
                    it.copy(
                        connectionState = BluetoothProfile.STATE_CONNECTED,
                        connectedAddress = device.address,
                        connectedName = name,
                        connectingAddress = null,
                        isConnected = true,
                        lastError = null,
                        lastHostAddress = device.address,
                        lastHostName = name ?: it.lastHostName,
                        regMessage = null,
                        reconnectAttempt = 0
                    )
                }
                DiagnosticsLog.i(TAG, "Host connected: ${name ?: device.address}")
                listener.onHostConnected(device.address, name)
            }

            BluetoothProfile.STATE_DISCONNECTED -> {
                cancelConnectTimeout()
                val lost = connectedDevice
                if (lost != null && (device == null || device.address == lost.address)) {
                    connectedDevice = null
                    setDisconnectedState()
                    DiagnosticsLog.i(TAG, "Host disconnected: ${lost.address}")
                    listener.onHostDisconnected(lost.address, "Bluetooth link closed")
                } else if (connectedDevice == null) {
                    update {
                        it.copy(
                            connectionState = BluetoothProfile.STATE_DISCONNECTED,
                            connectingAddress = null
                        )
                    }
                }
                if (!manualDisconnect && targetAddress != null && hasOwners() && registered) scheduleReconnect()
            }

            BluetoothProfile.STATE_CONNECTING -> {
                update {
                    it.copy(
                        connectionState = BluetoothProfile.STATE_CONNECTING,
                        connectingAddress = device?.address ?: it.connectingAddress
                    )
                }
            }

            BluetoothProfile.STATE_DISCONNECTING -> {
                update { it.copy(connectionState = BluetoothProfile.STATE_DISCONNECTING) }
            }
        }
    }

    private fun handleVirtualCableUnplug() {
        val lost = connectedDevice
        connectedDevice = null
        setDisconnectedState()
        if (lost != null) {
            DiagnosticsLog.i(TAG, "Virtual cable unplugged: ${lost.address}")
            listener.onHostDisconnected(lost.address, "Virtual cable unplugged")
        }
        if (!manualDisconnect && targetAddress != null && hasOwners() && registered) scheduleReconnect()
    }

    // ---------------------------------------------------------------- connecting

    fun connect(address: String) {
        onMain {
            val device = findBondedDevice(address)
            if (device == null) {
                update { it.copy(lastError = "That host is not paired. Pair it first.") }
                return@onMain
            }
            connectInternal(device, userInitiated = true, resetBackoff = true)
        }
    }

    fun reconnectLastHost() {
        val address = settings.lastHostAddress
        if (address == null) {
            update { it.copy(lastError = "No previous host is saved yet") }
            return
        }
        connect(address)
    }

    private fun maybeAutoConnect() {
        if (!registered || manualDisconnect || connectedDevice != null) return
        if (!hasOwners() || !permissionOk) return
        val target = targetAddress
        val address = target ?: settings.lastHostAddress ?: return
        val allowed = if (target != null) settings.current.autoReconnect else settings.current.autoConnectLastHost
        if (!allowed) return
        val device = findBondedDevice(address)
        if (device == null) {
            if (target == null) DiagnosticsLog.i(TAG, "Saved host $address is not paired; skipping auto-connect")
            return
        }
        connectInternal(device, userInitiated = false, resetBackoff = true)
    }

    private fun connectInternal(device: BluetoothDevice, userInitiated: Boolean, resetBackoff: Boolean) {
        val hid = hidDevice
        if (!registered || hid == null) {
            update { it.copy(lastError = "HID keyboard is not ready yet") }
            if (userInitiated) ensureProxyAndRegister()
            return
        }
        if (!permissionOk) {
            update { it.copy(lastError = "Nearby devices permission is required") }
            return
        }
        if (runCatching { device.bondState }.getOrDefault(BluetoothDevice.BOND_NONE) != BluetoothDevice.BOND_BONDED) {
            update { it.copy(lastError = "The host must be paired before connecting") }
            return
        }
        if (manualDisconnect && !userInitiated) return
        if (userInitiated) manualDisconnect = false
        if (resetBackoff) {
            reconnectAttempt = 0
            cancelReconnect()
        }
        targetAddress = device.address
        cancelConnectTimeout()

        val current = connectedDevice
        if (current != null && current.address != device.address) {
            releaseKeysOn(current)
            runCatching { hid.disconnect(current) }
            connectedDevice = null
            listener.onHostDisconnected(current.address, "Switching host")
        }
        if (connectedDevice?.address == device.address) return

        val name = safeName(device)
        val ok = runCatching { hid.connect(device) }.getOrDefault(false)
        update {
            it.copy(
                connectingAddress = device.address,
                connectionState = BluetoothProfile.STATE_CONNECTING,
                lastError = if (ok) null else "Connect request failed; will retry",
                lastHostAddress = device.address,
                lastHostName = name ?: it.lastHostName,
                isConnected = connectedDevice != null
            )
        }
        if (!ok) {
            DiagnosticsLog.w(TAG, "connect() request was not accepted for ${device.address}")
            scheduleReconnect()
            return
        }
        connectTimeoutRunnable = Runnable {
            if (registered && connectedDevice == null && targetAddress == device.address) {
                DiagnosticsLog.w(TAG, "Connection attempt timed out")
                update {
                    it.copy(
                        connectingAddress = null,
                        connectionState = BluetoothProfile.STATE_DISCONNECTED,
                        lastError = "Connection attempt timed out; retrying"
                    )
                }
                scheduleReconnect()
            }
        }.also { mainHandler.postDelayed(it, CONNECT_TIMEOUT_MS) }
    }

    private fun scheduleReconnect() {
        if (manualDisconnect || !hasOwners() || !registered || !settings.current.autoReconnect) return
        val address = targetAddress ?: return
        cancelReconnect()
        val delay = RECONNECT_DELAYS[minOf(reconnectAttempt, RECONNECT_DELAYS.size - 1)]
        reconnectAttempt++
        update { it.copy(reconnectAttempt = reconnectAttempt) }
        val attemptNumber = reconnectAttempt
        reconnectRunnable = Runnable {
            reconnectRunnable = null
            if (manualDisconnect || !hasOwners() || !registered || connectedDevice != null) return@Runnable
            if (targetAddress != address) return@Runnable
            val device = findBondedDevice(address)
            if (device == null) {
                update { it.copy(lastError = "Saved host is no longer paired") }
                return@Runnable
            }
            DiagnosticsLog.i(TAG, "Reconnect attempt $attemptNumber for $address")
            connectInternal(device, userInitiated = false, resetBackoff = false)
        }.also { mainHandler.postDelayed(it, delay) }
    }

    private fun findBondedDevice(address: String): BluetoothDevice? {
        if (!permissionOk) return null
        val devices = runCatching { adapter?.bondedDevices }.getOrNull() ?: return null
        return devices.firstOrNull { it.address == address }
    }

    // ---------------------------------------------------------------- reports

    /**
     * Sends one 8-byte boot keyboard report (report id 0) to the connected host.
     * Safe to call from any thread; called directly from the USB reader thread on
     * the hot path to avoid queueing delays.
     */
    fun sendReport(report: ByteArray): Boolean {
        if (!permissionOk) return false
        val hid = hidDevice ?: return false
        val device = connectedDevice ?: return false
        return try {
            hid.sendReport(device, 0, report)
        } catch (e: Exception) {
            false
        }
    }

    // ---------------------------------------------------------------- pairing & discovery

    fun pair(address: String): Boolean {
        if (!permissionOk) {
            update { it.copy(lastError = "Nearby devices permission is required") }
            return false
        }
        val device = discoveredDevices[address] ?: runCatching { adapter?.getRemoteDevice(address) }.getOrNull()
        if (device == null) {
            update { it.copy(lastError = "Device is no longer available") }
            return false
        }
        pendingBondAddress = address
        update { it.copy(pairingAddress = address, lastError = null) }
        val ok = runCatching { device.createBond() }.getOrDefault(false)
        if (!ok) {
            pendingBondAddress = null
            update {
                it.copy(
                    pairingAddress = null,
                    lastError = "Could not start pairing. Make sure the PC is discoverable, then try again."
                )
            }
        } else {
            DiagnosticsLog.i(TAG, "Pairing started for $address")
        }
        return ok
    }

    fun startDiscovery(): Boolean {
        if (!permissionOk) {
            update { it.copy(lastError = "Nearby devices permission is required") }
            return false
        }
        if (adapter == null || !adapterEnabled()) {
            update { it.copy(lastError = "Turn Bluetooth on first") }
            return false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !scanPermissionOk) {
            update { it.copy(lastError = "Bluetooth scan permission is required to find hosts") }
            return false
        }
        if (!hasLegacyLocationPermission()) {
            update { it.copy(lastError = "Location permission is required for Bluetooth scanning on this Android version") }
            return false
        }
        if (state.value.discovering) return true
        discoveredDevices.clear()
        discoveredNames.clear()
        update { it.copy(discovered = emptyList(), discovering = true, lastError = null) }
        val started = runCatching { adapter?.startDiscovery() == true }.getOrDefault(false)
        if (!started) {
            update { it.copy(discovering = false, lastError = "Could not start Bluetooth discovery") }
        }
        return started
    }

    fun stopDiscovery() {
        runCatching { adapter?.cancelDiscovery() }
        update { it.copy(discovering = false) }
    }

    /** Called after the system discoverable dialog is accepted. */
    fun notifyDiscoverable(seconds: Int) {
        if (seconds <= 0) return
        discoverableUntilMs = System.currentTimeMillis() + seconds * 1000L
        update { it.copy(discoverableUntilMs = discoverableUntilMs, lastError = null) }
        DiagnosticsLog.i(TAG, "Discoverable for $seconds s")
        if (permissionOk && adapterEnabled() && hasOwners()) ensureProxyAndRegister()
    }

    private fun refreshPaired() {
        if (!permissionOk) {
            update { it.copy(paired = emptyList()) }
            return
        }
        val connectedAddr = connectedDevice?.address
        val connectingAddr = state.value.connectingAddress
        val pairingAddr = pendingBondAddress
        val bonded = runCatching { adapter?.bondedDevices }.getOrNull().orEmpty()
        val bondedAddresses = bonded.map { it.address }.toHashSet()
        val list = bonded.map { device ->
            val addr = device.address
            HostDevice(
                address = addr,
                name = safeName(device) ?: discoveredNames[addr] ?: "Bluetooth host",
                bonded = true,
                discovered = discoveredDevices.containsKey(addr),
                pairing = pairingAddr == addr,
                connecting = connectingAddr == addr,
                connected = connectedAddr == addr
            )
        }.sortedWith(
            compareByDescending<HostDevice> { it.connected }
                .thenByDescending { it.connecting }
                .thenBy { (it.name ?: "").lowercase() }
        )
        val discoveredList = discoveredDevices.values.mapNotNull { device ->
            val addr = device.address
            if (bondedAddresses.contains(addr)) return@mapNotNull null
            HostDevice(
                address = addr,
                name = discoveredNames[addr] ?: safeName(device) ?: "Bluetooth device",
                bonded = false,
                discovered = true,
                pairing = pairingAddr == addr
            )
        }.sortedBy { (it.name ?: "").lowercase() }
        val lastAddr = settings.lastHostAddress
        val lastDeviceName = list.firstOrNull { it.address == lastAddr }?.name
        update {
            it.copy(
                paired = list,
                discovered = discoveredList,
                lastHostAddress = lastAddr,
                lastHostName = settings.lastHostName ?: lastDeviceName,
                pairingAddress = pairingAddr,
                connectingAddress = connectingAddr
            )
        }
    }

    private fun handleBondChanged(device: BluetoothDevice?, bondState: Int) {
        if (device == null) return
        val address = device.address
        when (bondState) {
            BluetoothDevice.BOND_BONDING -> {
                pendingBondAddress = address
                refreshPaired()
                update { it.copy(pairingAddress = address) }
            }

            BluetoothDevice.BOND_BONDED -> {
                val wasPending = pendingBondAddress == address
                if (wasPending) pendingBondAddress = null
                update { it.copy(pairingAddress = null) }
                refreshPaired()
                val withinDiscoverableWindow = System.currentTimeMillis() < discoverableUntilMs
                if (registered && hasOwners() && !manualDisconnect && connectedDevice == null &&
                    (wasPending || withinDiscoverableWindow)
                ) {
                    DiagnosticsLog.i(TAG, "Host paired: ${safeName(device) ?: address}")
                    connectInternal(device, userInitiated = true, resetBackoff = true)
                }
            }

            BluetoothDevice.BOND_NONE -> {
                val wasPending = pendingBondAddress == address
                if (wasPending) {
                    pendingBondAddress = null
                    update {
                        it.copy(
                            pairingAddress = null,
                            lastError = "Pairing did not complete. Try again, or pair from Windows instead."
                        )
                    }
                }
                refreshPaired()
            }
        }
    }

    private fun onDeviceFound(intent: Intent) {
        val device = intent.parcelableDevice() ?: return
        discoveredDevices[device.address] = device
        val name = intent.getStringExtra(BluetoothDevice.EXTRA_NAME) ?: safeName(device)
        if (name != null) discoveredNames[device.address] = name
        refreshPaired()
    }

    private fun handleAdapterStateChanged(newState: Int) {
        when (newState) {
            BluetoothAdapter.STATE_ON -> {
                DiagnosticsLog.i(TAG, "Bluetooth turned on")
                refreshBasics()
                if (permissionOk && hasOwners()) {
                    proxyRequested = false
                    ensureProxyAndRegister()
                }
            }

            BluetoothAdapter.STATE_OFF -> {
                DiagnosticsLog.w(TAG, "Bluetooth turned off")
                cancelAllCallbacks()
                val lost = connectedDevice
                connectedDevice = null
                hidDevice = null
                proxyRequested = false
                registered = false
                registering = false
                if (targetAddress == null) targetAddress = settings.lastHostAddress
                update {
                    it.copy(
                        enabled = false,
                        proxyReady = false,
                        regStatus = HidRegStatus.IDLE,
                        regMessage = "Bluetooth is off",
                        connectedAddress = null,
                        connectedName = null,
                        connectingAddress = null,
                        connectionState = BluetoothProfile.STATE_DISCONNECTED,
                        isConnected = false,
                        discovering = false
                    )
                }
                if (lost != null) listener.onHostDisconnected(lost.address, "Bluetooth turned off")
            }
        }
    }

    // ---------------------------------------------------------------- receivers

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            when (intent.action) {
                BluetoothDevice.ACTION_FOUND -> onDeviceFound(intent)
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> update { it.copy(discovering = true) }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> update { it.copy(discovering = false) }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    val device = intent.parcelableDevice()
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                    onMain { handleBondChanged(device, bondState) }
                }
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val newState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    onMain { handleAdapterStateChanged(newState) }
                }
            }
        }
    }

    private fun registerReceivers() {
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        runCatching { ContextCompat.registerReceiver(context, bluetoothReceiver, filter, ContextCompat.RECEIVER_EXPORTED) }
    }

    // ---------------------------------------------------------------- helpers

    private fun Intent.parcelableDevice(): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

    private fun safeName(device: BluetoothDevice): String? =
        runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun safeAdapterName(): String? =
        runCatching { adapter?.name }.getOrNull()?.takeIf { it.isNotBlank() }

    private fun setDisconnectedState() {
        update {
            it.copy(
                connectionState = BluetoothProfile.STATE_DISCONNECTED,
                connectedAddress = null,
                connectedName = null,
                connectingAddress = null,
                isConnected = false
            )
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    private fun update(transform: (BluetoothUiState) -> BluetoothUiState) {
        synchronized(stateLock) { _state.value = transform(_state.value) }
    }

    private fun cancelProxyTimeout() {
        proxyTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        proxyTimeoutRunnable = null
    }

    private fun cancelProxyRetry() {
        proxyRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        proxyRetryRunnable = null
    }

    private fun cancelRegisterTimeout() {
        registerTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        registerTimeoutRunnable = null
    }

    private fun cancelRegisterRetry() {
        registerRetryRunnable?.let { mainHandler.removeCallbacks(it) }
        registerRetryRunnable = null
    }

    private fun cancelReconnect() {
        reconnectRunnable?.let { mainHandler.removeCallbacks(it) }
        reconnectRunnable = null
    }

    private fun cancelConnectTimeout() {
        connectTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        connectTimeoutRunnable = null
    }

    private fun cancelAllCallbacks() {
        cancelProxyTimeout()
        cancelProxyRetry()
        cancelRegisterTimeout()
        cancelRegisterRetry()
        cancelReconnect()
        cancelConnectTimeout()
    }

    companion object {
        private const val TAG = "HidDeviceManager"
        const val DEVICE_NAME = "Newmen BT Bridge"
        private const val PROXY_TIMEOUT_MS = 5_000L
        private const val REGISTER_TIMEOUT_MS = 8_000L
        private const val CONNECT_TIMEOUT_MS = 12_000L
        private val PROXY_RETRY_DELAYS = longArrayOf(3_000, 6_000, 12_000, 20_000)
        private val REGISTER_RETRY_DELAYS = longArrayOf(500, 1_000, 2_000, 4_000, 8_000, 15_000)
        private val RECONNECT_DELAYS = longArrayOf(1_000, 2_000, 4_000, 8_000, 15_000, 30_000)
    }
}
