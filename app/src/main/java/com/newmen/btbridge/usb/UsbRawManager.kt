package com.newmen.btbridge.usb

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.hardware.usb.UsbRequest
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.newmen.btbridge.core.Hid
import com.newmen.btbridge.core.HidDescriptorParser
import com.newmen.btbridge.core.KeyboardLayout
import com.newmen.btbridge.data.AppSettings
import com.newmen.btbridge.data.DiagnosticsLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.nio.ByteBuffer
import java.util.concurrent.Executors

enum class RawUsbStatus { IDLE, NO_DEVICE, WAITING_PERMISSION, OPENING, STREAMING, ERROR }

data class UsbCandidateInfo(
    val deviceId: Int,
    val vendorId: Int,
    val productId: Int,
    val name: String?,
    val manufacturer: String?,
    val interfaceId: Int,
    val bootInterface: Boolean,
    val isNewmen: Boolean,
    val endpointAddress: Int,
    val maxPacketSize: Int,
    val intervalMs: Int,
    val protocol: String? = null
) {
    val vidPid: String get() = "%04X:%04X".format(vendorId, productId)
}

data class RawUsbUiState(
    val status: RawUsbStatus = RawUsbStatus.IDLE,
    val message: String? = null,
    val candidate: UsbCandidateInfo? = null,
    val protocol: String? = null,
    val streamingSinceMs: Long = 0L
)

interface RawUsbListener {
    fun onRawReport(report: ByteArray, receivedAtNanos: Long, source: String)
    fun onRawSessionStarted(info: UsbCandidateInfo, protocol: String)
    fun onRawSessionEnded(reason: String)
    fun onRawAnomaly(malformed: Boolean, rollover: Boolean, overflowKeys: Int)
}

/**
 * Raw USB HID keyboard reader (no root needed).
 *
 * It finds a USB HID keyboard interface (preferring the Newmen GM326 by name),
 * asks for USB permission, claims the interface with force=true (this detaches
 * the kernel HID driver so Android stops consuming the keyboard), switches the
 * keyboard to the 8-byte boot protocol where possible, and reads interrupt-IN
 * reports with UsbRequest. If boot protocol is refused, it fetches and parses
 * the HID report descriptor and converts report-protocol packets instead.
 *
 * All reports are handed to the listener on the reader thread with the timestamp
 * taken as soon as the USB request completes.
 */
class UsbRawManager(
    private val context: Context,
    private val settings: AppSettings,
    private val listener: RawUsbListener
) {
    private val usbManager = context.getSystemService(Context.USB_SERVICE) as UsbManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val stateLock = Any()
    private val sessionLock = Any()
    private val controlExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "usb-hid-control").apply { isDaemon = true }
    }

    private val _state = MutableStateFlow(RawUsbUiState())
    val state: StateFlow<RawUsbUiState> = _state

    @Volatile private var active = false
    @Volatile private var desiredLowLatency = false
    @Volatile private var session: UsbSession? = null
    @Volatile private var connecting = false
    @Volatile private var failCount = 0
    private var receiverRegistered = false
    private var pendingPermissionDevice: UsbDevice? = null
    private var lastPermissionRequestMs = 0L

    private val retryAfterEndRunnable = Runnable {
        if (active) tryConnect()
    }

    private class Candidate(
        val device: UsbDevice,
        val interfaceIndex: Int,
        val intf: UsbInterface,
        val endpoint: UsbEndpoint,
        val bootKeyboard: Boolean,
        val isNewmen: Boolean,
        val product: String?,
        val manufacturer: String?
    ) {
        fun toInfo(protocol: String?): UsbCandidateInfo = UsbCandidateInfo(
            deviceId = device.deviceId,
            vendorId = device.vendorId,
            productId = device.productId,
            name = product,
            manufacturer = manufacturer,
            interfaceId = intf.id,
            bootInterface = bootKeyboard,
            isNewmen = isNewmen,
            endpointAddress = endpoint.address,
            maxPacketSize = endpoint.maxPacketSize,
            intervalMs = endpoint.interval,
            protocol = protocol
        )
    }

    /** Starts raw USB capture. Safe to call when already active. */
    @Synchronized
    fun start(lowLatency: Boolean) {
        desiredLowLatency = lowLatency
        active = true
        registerUsbReceiver()
        session?.lowLatency = lowLatency
        failCount = 0
        tryConnect()
    }

    /** Stops raw USB capture and gives the interface back to the Android input system. */
    @Synchronized
    fun stop() {
        active = false
        mainHandler.removeCallbacks(retryAfterEndRunnable)
        val running: UsbSession?
        synchronized(sessionLock) {
            running = session
            session = null
        }
        running?.stop("Stopped")
        pendingPermissionDevice = null
        unregisterUsbReceiver()
        setState { RawUsbUiState(status = RawUsbStatus.IDLE) }
    }

    /** GD Gaming Mode raises the reader thread priority to reduce scheduling delay. */
    fun setLowLatency(enabled: Boolean) {
        desiredLowLatency = enabled
        session?.lowLatency = enabled
    }

    /** User asked to try USB access again (re-shows the permission dialog if needed). */
    fun retry() {
        if (!active) return
        pendingPermissionDevice = null
        failCount = 0
        mainHandler.removeCallbacks(retryAfterEndRunnable)
        if (session != null || connecting) return
        tryConnect(forceRequest = true)
    }

    /** Forwards Caps Lock / Num Lock / Scroll Lock LEDs to the USB keyboard (boot protocol only). */
    fun sendLeds(ledByte: Int) {
        val current = session ?: return
        controlExecutor.execute { current.writeLeds(ledByte) }
    }

    fun refresh() {
        if (active) {
            mainHandler.post { tryConnect() }
        }
    }

    // ---------------------------------------------------------------- enumeration

    private fun findCandidates(): List<Candidate> {
        val out = ArrayList<Candidate>()
        val devices = try { usbManager.deviceList.values.toList() } catch (e: Exception) { emptyList() }
        for (device in devices) {
            val product = safeProductName(device)
            val manufacturer = safeManufacturerName(device)
            val deviceName = runCatching { device.deviceName }.getOrNull()
            val isNewmen = listOfNotNull(product, manufacturer, deviceName).any {
                it.contains("newmen", true) || it.contains("gm326", true) || it.contains("gm 326", true)
            }
            for (i in 0 until device.interfaceCount) {
                val intf = runCatching { device.getInterface(i) }.getOrNull() ?: continue
                if (intf.interfaceClass != UsbConstants.USB_CLASS_HID) continue
                val bootKeyboard = intf.interfaceSubclass == 1 && intf.interfaceProtocol == 1
                val genericHid = intf.interfaceSubclass == 0 && intf.interfaceProtocol == 0
                if (!bootKeyboard && !genericHid) continue
                var endpoint: UsbEndpoint? = null
                for (e in 0 until intf.endpointCount) {
                    val ep = runCatching { intf.getEndpoint(e) }.getOrNull() ?: continue
                    if (ep.type == UsbConstants.USB_ENDPOINT_XFER_INT && ep.direction == UsbConstants.USB_DIR_IN) {
                        endpoint = ep
                        break
                    }
                }
                if (endpoint == null) continue
                out.add(Candidate(device, i, intf, endpoint, bootKeyboard, isNewmen, product, manufacturer))
            }
        }
        val preferNewmen = settings.current.preferNewmen
        return out.sortedWith(
            compareByDescending<Candidate> { preferNewmen && it.isNewmen }
                .thenByDescending { it.bootKeyboard }
                .thenBy { it.device.deviceId }
                .thenBy { it.interfaceIndex }
        )
    }

    private fun safeProductName(device: UsbDevice): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { device.productName }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return runCatching { device.deviceName }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun safeManufacturerName(device: UsbDevice): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { device.manufacturerName }.getOrNull()?.takeIf { it.isNotBlank() }?.let { return it }
        }
        return null
    }

    // ---------------------------------------------------------------- connection

    private fun tryConnect(forceRequest: Boolean = false) {
        if (!active) return
        if (session != null || connecting) return
        val candidates = findCandidates()
        if (candidates.isEmpty()) {
            pendingPermissionDevice = null
            setState {
                RawUsbUiState(
                    status = RawUsbStatus.NO_DEVICE,
                    message = "No USB HID keyboard detected. Connect the Newmen GM326 with a USB adapter."
                )
            }
            return
        }
        val best = candidates.first()
        if (!usbManager.hasPermission(best.device)) {
            val now = SystemClock.elapsedRealtime()
            val pending = pendingPermissionDevice
            val samePending = pending != null && pending.deviceId == best.device.deviceId
            if (!forceRequest && samePending && now - lastPermissionRequestMs < PERMISSION_THROTTLE_MS) {
                setState {
                    RawUsbUiState(
                        status = RawUsbStatus.WAITING_PERMISSION,
                        message = "Allow USB access for the keyboard in the system dialog.",
                        candidate = best.toInfo(null)
                    )
                }
                return
            }
            requestUsbPermission(best.device)
            setState {
                RawUsbUiState(
                    status = RawUsbStatus.WAITING_PERMISSION,
                    message = "Allow USB access for the keyboard in the system dialog.",
                    candidate = best.toInfo(null)
                )
            }
            return
        }
        pendingPermissionDevice = null
        // Opening the device, claiming the interface and control transfers can block for
        // up to a few seconds. Keep them off the main thread: the USB control thread does
        // the setup, the reader thread only handles interrupt-IN reports.
        connecting = true
        controlExecutor.execute {
            try {
                if (active && session == null) startSession(best)
            } finally {
                connecting = false
            }
        }
    }

    private fun requestUsbPermission(device: UsbDevice) {
        pendingPermissionDevice = device
        lastPermissionRequestMs = SystemClock.elapsedRealtime()
        try {
            val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags = flags or PendingIntent.FLAG_MUTABLE
            val pending = PendingIntent.getBroadcast(context, 0, intent, flags)
            usbManager.requestPermission(device, pending)
        } catch (e: Exception) {
            DiagnosticsLog.w(TAG, "USB permission request failed: ${e.javaClass.simpleName}")
        }
    }

    private fun startSession(candidate: Candidate) {
        synchronized(sessionLock) { if (session != null || !active) return }
        val connection: UsbDeviceConnection? = try {
            usbManager.openDevice(candidate.device)
        } catch (e: Exception) {
            null
        }
        if (connection == null) {
            fail("Could not open the USB keyboard. Check the USB permission and cable.", candidate)
            return
        }
        val intf = candidate.intf
        val claimed = try {
            connection.claimInterface(intf, true)
        } catch (e: Exception) {
            false
        }
        if (!claimed) {
            runCatching { connection.close() }
            fail("Could not claim the USB keyboard interface. The system driver or another app may hold it.", candidate)
            return
        }

        // 1) Preferred: boot protocol (fixed 8-byte reports, no descriptor parsing needed).
        var bootMode = false
        var layout: KeyboardLayout? = null
        var protocol: String? = null
        if (candidate.bootKeyboard) {
            val result = try {
                connection.controlTransfer(0x21, 0x0B, 0, intf.id, null, 0, CONTROL_TIMEOUT_MS)
            } catch (e: Exception) {
                -1
            }
            if (result >= 0) {
                bootMode = true
                protocol = "Boot protocol"
            }
        }

        // 2) Fallback: report protocol using the HID report descriptor.
        if (!bootMode) {
            val buffer = ByteArray(4096)
            val length = try {
                connection.controlTransfer(0x81, 0x06, 0x2200, intf.id, buffer, buffer.size, CONTROL_TIMEOUT_MS)
            } catch (e: Exception) {
                -1
            }
            if (length > 0) {
                val parsed = HidDescriptorParser.parse(buffer.copyOf(length))
                if (parsed != null) {
                    layout = parsed
                    protocol = "Report protocol (HID descriptor parsed)"
                }
            }
            if (layout == null) {
                runCatching { connection.releaseInterface(intf) }
                runCatching { connection.close() }
                fail("This USB interface is not a supported keyboard (boot protocol refused and no keyboard report layout found).", candidate)
                return
            }
        }

        // Ask the keyboard to send reports only when its state changes (idle rate 0).
        runCatching { connection.controlTransfer(0x21, 0x0A, 0, intf.id, null, 0, CONTROL_TIMEOUT_MS) }

        val info = candidate.toInfo(protocol)
        val newSession = UsbSession(candidate.device.deviceId, info, connection, intf, candidate.endpoint, bootMode, layout)
        newSession.lowLatency = desiredLowLatency
        val accepted = synchronized(sessionLock) {
            if (session == null && active) {
                session = newSession
                true
            } else {
                false
            }
        }
        if (!accepted) {
            runCatching { connection.releaseInterface(intf) }
            runCatching { connection.close() }
            return
        }
        setState { RawUsbUiState(status = RawUsbStatus.OPENING, message = null, candidate = info, protocol = protocol) }
        newSession.start()
    }

    private fun fail(message: String, candidate: Candidate?) {
        DiagnosticsLog.w(TAG, message)
        setState {
            RawUsbUiState(
                status = RawUsbStatus.ERROR,
                message = message,
                candidate = candidate?.toInfo(null)
            )
        }
        // A transient failure (interface busy, permission race) recovers by itself with a
        // short backoff. The retries are bounded; a replug or Grant resets the counter.
        if (active && failCount < RETRY_FAIL_DELAYS.size) {
            val delay = RETRY_FAIL_DELAYS[failCount]
            failCount++
            mainHandler.removeCallbacks(retryAfterEndRunnable)
            mainHandler.postDelayed(retryAfterEndRunnable, delay)
        }
    }

    // ---------------------------------------------------------------- session callbacks (reader thread)

    private fun handleSessionStarted(started: UsbSession) {
        val current = synchronized(sessionLock) { session === started && active }
        if (!current) {
            started.stop("Stopped")
            return
        }
        failCount = 0
        setState {
            RawUsbUiState(
                status = RawUsbStatus.STREAMING,
                message = null,
                candidate = started.info,
                protocol = started.info.protocol,
                streamingSinceMs = System.currentTimeMillis()
            )
        }
        DiagnosticsLog.i(TAG, "Raw USB keyboard active: ${started.info.protocol} · ${started.info.name ?: started.info.vidPid}")
        listener.onRawSessionStarted(started.info, started.info.protocol ?: "USB HID")
    }

    private fun handleSessionEnded(ended: UsbSession, reason: String) {
        val wasCurrent = synchronized(sessionLock) {
            if (session === ended) {
                session = null
                true
            } else {
                false
            }
        }
        if (!wasCurrent) return
        DiagnosticsLog.i(TAG, "Raw USB session ended: $reason")
        listener.onRawSessionEnded(reason)
        if (active) {
            val detached = reason.contains("disconnected", true) || reason.contains("detached", true)
            setState {
                RawUsbUiState(
                    status = if (detached) RawUsbStatus.NO_DEVICE else RawUsbStatus.ERROR,
                    message = reason
                )
            }
            if (!detached) {
                mainHandler.removeCallbacks(retryAfterEndRunnable)
                mainHandler.postDelayed(retryAfterEndRunnable, 600)
            }
        } else {
            setState { RawUsbUiState(status = RawUsbStatus.IDLE) }
        }
    }

    private fun handleAnomaly(malformed: Boolean, rollover: Boolean, overflowKeys: Int) {
        listener.onRawAnomaly(malformed, rollover, overflowKeys)
    }

    // ---------------------------------------------------------------- broadcast receiver

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent == null) return
            when (intent.action) {
                ACTION_USB_PERMISSION -> {
                    val device: UsbDevice? = intent.parcelableUsbDevice()
                    val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                    if (!active) return
                    if (device != null && pendingPermissionDevice?.deviceId == device.deviceId) {
                        pendingPermissionDevice = null
                    }
                    if (granted) {
                        tryConnect()
                    } else {
                        setState {
                            RawUsbUiState(
                                status = RawUsbStatus.WAITING_PERMISSION,
                                message = "USB permission was denied. Tap “Grant” to try again."
                            )
                        }
                    }
                }

                UsbManager.ACTION_USB_DEVICE_ATTACHED -> if (active) {
                    failCount = 0
                    tryConnect()
                }

                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    val device = intent.parcelableUsbDevice()
                    if (device != null && pendingPermissionDevice?.deviceId == device.deviceId) {
                        pendingPermissionDevice = null
                    }
                    if (!active) return
                    failCount = 0
                    val current = session
                    if (current != null && device != null && current.deviceId == device.deviceId) {
                        current.stop("USB keyboard disconnected")
                    } else {
                        mainHandler.removeCallbacks(retryAfterEndRunnable)
                        mainHandler.postDelayed(retryAfterEndRunnable, 150)
                    }
                }
            }
        }
    }

    private fun Intent.parcelableUsbDevice(): UsbDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }

    private fun registerUsbReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(ACTION_USB_PERMISSION)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        val ok = runCatching {
            ContextCompat.registerReceiver(context, usbReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        }.isSuccess
        receiverRegistered = ok
    }

    private fun unregisterUsbReceiver() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(usbReceiver) }
        receiverRegistered = false
    }

    private fun setState(transform: () -> RawUsbUiState) {
        synchronized(stateLock) { _state.value = transform() }
    }

    // ---------------------------------------------------------------- interrupt-IN reader

    private inner class UsbSession(
        val deviceId: Int,
        val info: UsbCandidateInfo,
        private val connection: UsbDeviceConnection,
        private val intf: UsbInterface,
        private val endpoint: UsbEndpoint,
        private val bootMode: Boolean,
        private val layout: KeyboardLayout?
    ) {
        @Volatile var lowLatency: Boolean = false
        @Volatile private var running = true
        @Volatile private var stopReason: String? = null
        private val thread = Thread({ readLoop() }, "usb-hid-reader").apply { isDaemon = true }

        fun start() = thread.start()

        fun stop(reason: String) {
            stopReason = reason
            running = false
        }

        fun writeLeds(ledByte: Int) {
            if (!bootMode || !running) return
            runCatching {
                connection.controlTransfer(0x21, 0x09, 0x0200, intf.id, byteArrayOf(ledByte.toByte()), 1, CONTROL_TIMEOUT_MS)
            }
        }

        private fun readLoop() {
            var reason: String? = null
            try {
                if (lowLatency) Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
                val maxPacket = endpoint.maxPacketSize.coerceIn(Hid.REPORT_SIZE, 256)
                val buffer = ByteBuffer.allocate(maxPacket)
                val request = UsbRequest()
                if (!request.initialize(connection, endpoint)) {
                    reason = "Could not open the USB interrupt endpoint"
                } else {
                    buffer.clear()
                    if (!request.queue(buffer)) {
                        reason = "Could not start USB interrupt reads"
                    } else if (!running || !isCurrentSession()) {
                        reason = stopReason
                    } else {
                        handleSessionStarted(this@UsbSession)
                        var lastLowLatency = lowLatency
                        while (running) {
                            val done = try {
                                connection.requestWait(READ_TIMEOUT_MS)
                            } catch (e: Exception) {
                                reason = "USB read failed (${e.javaClass.simpleName})"
                                break
                            }
                            if (!running) break
                            if (done == null) {
                                // Timeout: no report yet. The queued request stays active.
                                if (lowLatency != lastLowLatency) {
                                    lastLowLatency = lowLatency
                                    applyPriority(lastLowLatency)
                                }
                                continue
                            }
                            if (done !== request) continue
                            val receivedAt = System.nanoTime()
                            val length = buffer.position()
                            if (length > 0) handlePacket(buffer.array(), length, receivedAt)
                            buffer.clear()
                            if (running && !request.queue(buffer)) {
                                reason = "USB interrupt read stopped"
                                break
                            }
                            if (lowLatency != lastLowLatency) {
                                lastLowLatency = lowLatency
                                applyPriority(lastLowLatency)
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                reason = "USB session error (${e.javaClass.simpleName})"
            } finally {
                running = false
                val finalReason = stopReason ?: reason ?: "USB keyboard disconnected"
                runCatching { connection.releaseInterface(intf) }
                runCatching { connection.close() }
                handleSessionEnded(this@UsbSession, finalReason)
            }
        }

        private fun isCurrentSession(): Boolean = synchronized(sessionLock) { session === this && active }

        private fun applyPriority(urgent: Boolean) {
            runCatching {
                Process.setThreadPriority(
                    if (urgent) Process.THREAD_PRIORITY_URGENT_AUDIO else Process.THREAD_PRIORITY_DEFAULT
                )
            }
        }

        private fun handlePacket(raw: ByteArray, length: Int, receivedAt: Long) {
            if (bootMode) {
                if (length < Hid.REPORT_SIZE) {
                    handleAnomaly(malformed = true, rollover = false, overflowKeys = 0)
                    return
                }
                val report = raw.copyOf(Hid.REPORT_SIZE)
                listener.onRawReport(report, receivedAt, SOURCE_USB_DIRECT)
                return
            }
            val parsed = layout ?: return
            if (parsed.reportId != 0 && (raw[0].toInt() and 0xFF) != parsed.reportId) {
                return // A different report ID on the same endpoint: not the keyboard report.
            }
            val converted = HidDescriptorParser.toBootReport(parsed, raw, length)
            if (converted == null) {
                handleAnomaly(malformed = true, rollover = false, overflowKeys = 0)
                return
            }
            if (converted.rollover || converted.overflowKeys > 0) {
                handleAnomaly(malformed = false, rollover = converted.rollover, overflowKeys = converted.overflowKeys)
            }
            listener.onRawReport(converted.report, receivedAt, SOURCE_USB_DIRECT)
        }
    }

    companion object {
        private const val TAG = "UsbRawManager"
        const val ACTION_USB_PERMISSION = "com.newmen.btbridge.USB_PERMISSION"
        const val SOURCE_USB_DIRECT = "USB direct"
        private const val READ_TIMEOUT_MS = 100L
        private const val CONTROL_TIMEOUT_MS = 800
        private const val PERMISSION_THROTTLE_MS = 3_000L
        private val RETRY_FAIL_DELAYS = longArrayOf(1_500L, 3_000L, 6_000L, 12_000L)
    }
}
