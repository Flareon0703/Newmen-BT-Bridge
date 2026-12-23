package com.newmen.btbridge.engine

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import com.newmen.btbridge.bt.BluetoothUiState
import com.newmen.btbridge.bt.HidDeviceManager
import com.newmen.btbridge.bt.HostConnectionListener
import com.newmen.btbridge.core.BootReport
import com.newmen.btbridge.core.BridgeCore
import com.newmen.btbridge.core.Hid
import com.newmen.btbridge.core.LatencySnapshot
import com.newmen.btbridge.core.LatencyTracker
import com.newmen.btbridge.core.SystemKeySource
import com.newmen.btbridge.data.AppSettings
import com.newmen.btbridge.data.DiagnosticsLog
import com.newmen.btbridge.data.SettingsData
import com.newmen.btbridge.input.KeyInputHub
import com.newmen.btbridge.usb.ExternalKeyboard
import com.newmen.btbridge.usb.InputDeviceMonitor
import com.newmen.btbridge.usb.RawUsbListener
import com.newmen.btbridge.usb.UsbRawManager
import com.newmen.btbridge.usb.RawUsbUiState
import com.newmen.btbridge.usb.UsbCandidateInfo
import com.newmen.btbridge.update.UpdateManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.atomic.AtomicLong

enum class BridgeMode { NORMAL, GAMING_GD }
enum class InputSourceKind { NONE, USB_DIRECT, SYSTEM_INPUT }

data class RuntimeUiState(
    val running: Boolean = false,
    val mode: BridgeMode = BridgeMode.GAMING_GD,
    val inputSource: InputSourceKind = InputSourceKind.NONE,
    val sourceDetail: String = "Bridge stopped",
    val startedAtMs: Long = 0L,
    val hostReady: Boolean = false,
    val inputModeNote: String? = null
)

data class StatsUiState(
    val latency: LatencySnapshot = LatencySnapshot.Empty,
    val reportsReceived: Long = 0L,
    val stateChanges: Long = 0L,
    val duplicateReports: Long = 0L,
    val malformedReports: Long = 0L,
    val rolloverErrors: Long = 0L,
    val overflowKeys: Long = 0L,
    val keyDownEvents: Long = 0L,
    val keyUpEvents: Long = 0L,
    val reportsSentOk: Long = 0L,
    val resyncReports: Long = 0L,
    val sendFailures: Long = 0L,
    val releaseAllCount: Long = 0L,
    val rawReports: Long = 0L,
    val systemReports: Long = 0L,
    val connects: Long = 0L,
    val disconnects: Long = 0L
)

data class TraceChange(val usage: Int, val down: Boolean)

data class TraceEvent(
    val changes: List<TraceChange>,
    val held: List<Int>,
    val modifiers: Int,
    val timestampNanos: Long,
    val source: String
)

/**
 * Orchestrates the bridge pipeline:
 *
 *   raw USB HID report (or system key event)
 *     -> BridgeCore (normalise, compare, key-state tracking)
 *     -> BluetoothHidDevice.sendReport() on the same thread
 *
 * Reports are never queued, buffered, smoothed, debounced, or delayed. The
 * only work between USB receipt and the Bluetooth call is a small state update
 * and the Binder call into the Bluetooth stack.
 */
class BridgeEngine(private val app: Application) : RawUsbListener, HostConnectionListener {
    val settings = AppSettings(app)
    val inputMonitor = InputDeviceMonitor(app)
    val core = BridgeCore()
    val latency = LatencyTracker()

    private val mainHandler = Handler(Looper.getMainLooper())
    private val sendLock = Any()
    private val traceLock = Any()

    val usbRaw = UsbRawManager(app, settings, this)
    val bt = HidDeviceManager(app, settings, this).also { it.lastReportProvider = { core.lastSentReport() } }
    val updater = UpdateManager(app)

    val btState: StateFlow<BluetoothUiState> get() = bt.state
    val usbRawState: StateFlow<RawUsbUiState> get() = usbRaw.state
    val keyboards: StateFlow<List<ExternalKeyboard>> get() = inputMonitor.keyboards
    val settingsState: StateFlow<SettingsData> get() = settings.state

    private val initialMode = if (settings.current.gdModeDefault) BridgeMode.GAMING_GD else BridgeMode.NORMAL
    private val _runtime = MutableStateFlow(RuntimeUiState(mode = initialMode, sourceDetail = "Bridge stopped"))
    val runtime: StateFlow<RuntimeUiState> = _runtime

    private val systemKeySource = SystemKeySource()

    @Volatile private var running = false
    @Volatile private var mode = initialMode
    @Volatile private var activeSource = InputSourceKind.NONE
    @Volatile private var usbSourceDetail = "Raw USB HID"
    @Volatile private var fallbackNote: String? = null
    @Volatile private var traceListener: ((TraceEvent) -> Unit)? = null

    private val traceLast = ByteArray(Hid.REPORT_SIZE)
    private var traceLastSource: String? = null
    private var systemKeyListener: KeyInputHub.Listener? = null

    // Hot-path operation counters (lock-free).
    private val rawReports = AtomicLong()
    private val systemReports = AtomicLong()
    private val rawMalformed = AtomicLong()
    private val rawRollover = AtomicLong()
    private val rawOverflow = AtomicLong()
    private val sentOk = AtomicLong()
    private val resyncReports = AtomicLong()
    private val connects = AtomicLong()
    private val disconnects = AtomicLong()

    // Retry state (guarded by sendLock); used only after a failed send.
    private var retryCount = 0
    private var retryPending = false
    private val retryRunnable = Runnable {
        synchronized(sendLock) {
            retryPending = false
            if (!running || !bt.isConnected()) return@Runnable
            val report = core.reportForRetry() ?: return@Runnable
            retryCount++
            transmitLocked(report, System.nanoTime(), resync = true)
        }
    }

    // ---------------------------------------------------------------- control

    fun startBridge(newMode: BridgeMode) {
        synchronized(sendLock) {
            if (running) {
                if (newMode != mode) applyModeLocked(newMode)
                return
            }
            running = true
            mode = newMode
            resetCountersLocked()
            core.onHostDisconnected()
            retryCount = 0
            retryPending = false
            mainHandler.removeCallbacks(retryRunnable)
        }
        activeSource = InputSourceKind.SYSTEM_INPUT
        fallbackNote = null
        _runtime.value = RuntimeUiState(
            running = true,
            mode = newMode,
            inputSource = activeSource,
            sourceDetail = "Starting…",
            startedAtMs = System.currentTimeMillis(),
            hostReady = bt.isConnected()
        )
        DiagnosticsLog.i(TAG, "Bridge start (${newMode.name})")

        val listener = KeyInputHub.Listener { event, _ -> onSystemKey(event) }
        systemKeyListener = listener
        KeyInputHub.addListener(listener)

        bt.acquire(OWNER_SERVICE, resumeAutoConnect = true)
        usbRaw.start(lowLatency = newMode == BridgeMode.GAMING_GD)
        if (bt.isConnected()) handleHostConnectedNow()
        refreshRuntime()
    }

    fun stopBridge() {
        val wasRunning: Boolean
        synchronized(sendLock) {
            wasRunning = running
            if (!wasRunning) return
            running = false
            retryPending = false
            mainHandler.removeCallbacks(retryRunnable)
            // Release every key on the host before the link goes away.
            core.releaseAll()?.let { transmitLocked(it, System.nanoTime(), resync = true) }
            core.onHostDisconnected()
        }
        DiagnosticsLog.i(TAG, "Bridge stop")
        systemKeyListener?.let { KeyInputHub.removeListener(it) }
        systemKeyListener = null
        systemKeySource.releaseAll()
        usbRaw.stop()
        bt.disconnectForStop()
        bt.release(OWNER_SERVICE)
        activeSource = InputSourceKind.NONE
        fallbackNote = null
        _runtime.value = _runtime.value.copy(
            running = false,
            inputSource = InputSourceKind.NONE,
            sourceDetail = "Bridge stopped",
            startedAtMs = 0L,
            hostReady = false
        )
    }

    fun setGdMode(enabled: Boolean) {
        val newMode = if (enabled) BridgeMode.GAMING_GD else BridgeMode.NORMAL
        synchronized(sendLock) { applyModeLocked(newMode) }
    }

    private fun applyModeLocked(newMode: BridgeMode) {
        if (mode == newMode) return
        mode = newMode
        // GD Gaming Mode changes two real things: USB reader priority and screen-awake policy.
        usbRaw.setLowLatency(newMode == BridgeMode.GAMING_GD)
        _runtime.value = _runtime.value.copy(mode = newMode)
        DiagnosticsLog.i(TAG, "Mode changed: ${newMode.name}")
    }

    fun retryUsb() = usbRaw.retry()

    /**
     * True while the bridge runs. The optional accessibility filter then consumes
     * external keyboard events before Android's shortcut handling so Win and
     * Alt+Tab reach the host instead of opening the Android app switcher.
     * In USB direct mode Android normally never sees the keys; if it still does,
     * consuming the duplicate copy is harmless.
     */
    fun shouldAccessibilityConsumeKeys(): Boolean = running && activeSource != InputSourceKind.NONE

    /** Screen-awake policy used by the UI. */
    fun shouldKeepScreenOn(current: SettingsData = settings.current): Boolean {
        val state = _runtime.value
        if (!state.running) return false
        return current.keepScreenOn || (state.mode == BridgeMode.GAMING_GD && current.gdKeepScreenOn)
    }

    fun resetStats() {
        synchronized(sendLock) { resetCountersLocked() }
    }

    private fun resetCountersLocked() {
        core.resetCounters()
        latency.reset()
        rawReports.set(0)
        systemReports.set(0)
        rawMalformed.set(0)
        rawRollover.set(0)
        rawOverflow.set(0)
        sentOk.set(0)
        resyncReports.set(0)
        connects.set(0)
        disconnects.set(0)
    }

    fun snapshotStats(): StatsUiState {
        val counters = core.counters()
        return StatsUiState(
            latency = latency.snapshot(),
            reportsReceived = rawReports.get() + systemReports.get(),
            stateChanges = counters.stateChanges,
            duplicateReports = counters.duplicateReports,
            malformedReports = counters.malformedReports + rawMalformed.get(),
            rolloverErrors = counters.rolloverErrors + rawRollover.get(),
            overflowKeys = rawOverflow.get(),
            keyDownEvents = counters.keyDownEvents,
            keyUpEvents = counters.keyUpEvents,
            reportsSentOk = sentOk.get(),
            resyncReports = resyncReports.get(),
            sendFailures = counters.sendFailures,
            releaseAllCount = counters.releaseAllCount,
            rawReports = rawReports.get(),
            systemReports = systemReports.get(),
            connects = connects.get(),
            disconnects = disconnects.get()
        )
    }

    // ---------------------------------------------------------------- trace (keyboard tester)

    fun setTraceListener(listener: ((TraceEvent) -> Unit)?) {
        synchronized(traceLock) {
            traceListener = listener
            traceLast.fill(0)
            traceLastSource = null
            if (listener != null) {
                System.arraycopy(core.lastSentReport(), 0, traceLast, 0, Hid.REPORT_SIZE)
            }
        }
    }

    fun currentHeldReport(): ByteArray = core.lastSentReport()

    private fun traceIfNeeded(report: ByteArray, source: String, timestampNanos: Long) {
        if (traceListener == null) return
        var listener: ((TraceEvent) -> Unit)? = null
        var event: TraceEvent? = null
        synchronized(traceLock) {
            val activeListener = traceListener ?: return
            if (traceLastSource != source) {
                traceLastSource = source
                traceLast.fill(0)
            }
            val changes = BootReport.diffUsages(traceLast, report)
            System.arraycopy(report, 0, traceLast, 0, Hid.REPORT_SIZE)
            if (changes.isEmpty()) return
            listener = activeListener
            event = TraceEvent(
                changes = changes.map { TraceChange(it.usage, it.down) },
                held = BootReport.heldUsages(report),
                modifiers = BootReport.modifiers(report),
                timestampNanos = timestampNanos,
                source = source
            )
        }
        val l = listener
        val e = event
        if (l != null && e != null) runCatching { l(e) }
    }

    // ---------------------------------------------------------------- Bluetooth host events

    override fun onHostConnected(address: String, name: String?) {
        connects.incrementAndGet()
        handleHostConnectedNow()
        refreshRuntime()
        DiagnosticsLog.i(TAG, "Host link ready: ${name ?: address}")
    }

    private fun handleHostConnectedNow() {
        synchronized(sendLock) {
            if (!running) return
            val syncReports = core.onHostConnected()
            for (report in syncReports) {
                resyncReports.incrementAndGet()
                transmitLocked(report, System.nanoTime(), resync = true)
            }
            retryCount = 0
            retryPending = false
            mainHandler.removeCallbacks(retryRunnable)
        }
    }

    override fun onHostDisconnected(address: String?, reason: String) {
        if (running) disconnects.incrementAndGet()
        synchronized(sendLock) {
            core.onHostDisconnected()
            retryPending = false
            mainHandler.removeCallbacks(retryRunnable)
        }
        refreshRuntime()
    }

    override fun onHostOutputReport(ledByte: Int) {
        usbRaw.sendLeds(ledByte)
    }

    override fun releaseReportBeforeDisconnect(): ByteArray? = synchronized(sendLock) {
        val report = core.releaseAll() ?: return null
        core.markSent(report)
        report
    }

    // ---------------------------------------------------------------- raw USB events (reader thread)

    override fun onRawReport(report: ByteArray, receivedAtNanos: Long, source: String) {
        rawReports.incrementAndGet()
        traceIfNeeded(report, TRACE_SOURCE_USB, receivedAtNanos)
        handlePhysicalReport(report, receivedAtNanos)
    }

    override fun onRawSessionStarted(info: UsbCandidateInfo, protocol: String) {
        usbSourceDetail = "Raw USB HID · $protocol"
        fallbackNote = null
        activeSource = InputSourceKind.USB_DIRECT
        // If a fallback key was held on the host, release it; the raw keyboard resends its real state next.
        val cleared = systemKeySource.releaseAll()
        if (cleared != null) handlePhysicalReport(cleared, System.nanoTime())
        refreshRuntime()
        DiagnosticsLog.i(TAG, "Input source: USB direct ($protocol)")
    }

    override fun onRawSessionEnded(reason: String) {
        synchronized(sendLock) {
            if (!running) return
            core.releaseAll()?.let { transmitLocked(it, System.nanoTime(), resync = true) }
        }
        DiagnosticsLog.i(TAG, "USB raw ended ($reason); host keys released")
        if (running) {
            activeSource = InputSourceKind.SYSTEM_INPUT
            fallbackNote = "USB direct unavailable: $reason"
            refreshRuntime()
        }
    }

    override fun onRawAnomaly(malformed: Boolean, rollover: Boolean, overflowKeys: Int) {
        if (malformed) rawMalformed.incrementAndGet()
        if (rollover) rawRollover.incrementAndGet()
        if (overflowKeys > 0) rawOverflow.addAndGet(overflowKeys.toLong())
    }

    // ---------------------------------------------------------------- system key fallback

    private fun onSystemKey(event: KeyEvent) {
        if (!running) return
        if (activeSource == InputSourceKind.USB_DIRECT) return
        if (!KeyInputHub.isExternalKeyboardEvent(event)) return
        val report = systemKeySource.onKey(event.keyCode, event.action, event.repeatCount) ?: return
        systemReports.incrementAndGet()
        val now = System.nanoTime()
        traceIfNeeded(report, TRACE_SOURCE_SYSTEM, now)
        handlePhysicalReport(report, now)
    }

    // ---------------------------------------------------------------- hot path

    private fun handlePhysicalReport(report: ByteArray, receivedAtNanos: Long) {
        synchronized(sendLock) {
            if (!running) return
            retryCount = 0
            val toSend = core.submit(report) ?: return
            transmitLocked(toSend, receivedAtNanos, resync = false)
        }
    }

    private fun transmitLocked(report: ByteArray, receivedAtNanos: Long, resync: Boolean) {
        var ok = bt.sendReport(report)
        if (!ok) ok = bt.sendReport(report) // one immediate retry, no delay
        val elapsed = System.nanoTime() - receivedAtNanos
        if (ok) {
            core.markSent(report)
            retryCount = 0
            if (!resync) {
                sentOk.incrementAndGet()
                latency.record(elapsed)
            }
        } else {
            core.onSendFailed()
            if (!retryPending && retryCount < MAX_SEND_RETRIES) {
                retryPending = true
                mainHandler.postDelayed(retryRunnable, RETRY_DELAY_MS)
            }
        }
    }

    private fun refreshRuntime() {
        if (!running) return
        val source = activeSource
        val detail = when (source) {
            InputSourceKind.USB_DIRECT -> usbSourceDetail
            InputSourceKind.SYSTEM_INPUT -> {
                val accessibility = KeyInputHub.accessibilityConnected.value
                val capture = if (accessibility) "accessibility service" else "foreground app (keep this screen visible)"
                val note = fallbackNote?.let { " · $it" } ?: ""
                "System input · $capture$note"
            }
            InputSourceKind.NONE -> "Bridge stopped"
        }
        _runtime.value = _runtime.value.copy(
            inputSource = source,
            sourceDetail = detail,
            hostReady = bt.isConnected(),
            inputModeNote = fallbackNote
        )
    }

    companion object {
        private const val TAG = "BridgeEngine"
        const val OWNER_SERVICE = "service"
        const val TRACE_SOURCE_USB = "USB direct"
        const val TRACE_SOURCE_SYSTEM = "System input"
        private const val MAX_SEND_RETRIES = 5
        private const val RETRY_DELAY_MS = 40L
    }
}
