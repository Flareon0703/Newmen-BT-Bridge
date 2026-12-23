package com.newmen.btbridge.core

/** Point-in-time copy of the core counters, for the UI and tests. */
data class CoreCounters(
    val submittedReports: Long,
    val stateChanges: Long,
    val duplicateReports: Long,
    val malformedReports: Long,
    val rolloverErrors: Long,
    val keyDownEvents: Long,
    val keyUpEvents: Long,
    val sendFailures: Long,
    val releaseAllCount: Long
)

/**
 * Thread-safe keyboard state tracker for the bridge.
 *
 * Responsibilities:
 *  - normalise incoming 8-byte boot reports (reserved byte, duplicates, rollover),
 *  - suppress only byte-identical repeats, never state changes, so rapid taps and
 *    holds pass through untouched,
 *  - track the last state the Bluetooth host actually acknowledged,
 *  - produce a clean-slate sync on connect and a release-all report on teardown
 *    so keys cannot remain stuck.
 *
 * All methods are synchronized; the caller serialises transmission separately.
 */
class BridgeCore {
    private val physical = ByteArray(Hid.REPORT_SIZE)
    private val lastSent = ByteArray(Hid.REPORT_SIZE)
    private val scratch = ByteArray(Hid.REPORT_SIZE)
    private var physicalKnown = false
    private var hostConnected = false

    var submittedReports = 0L; private set
    var stateChanges = 0L; private set
    var duplicateReports = 0L; private set
    var malformedReports = 0L; private set
    var rolloverErrors = 0L; private set
    var keyDownEvents = 0L; private set
    var keyUpEvents = 0L; private set
    var sendFailures = 0L; private set
    var releaseAllCount = 0L; private set

    /**
     * Offers the latest physical keyboard state (boot report).
     * Returns a report to transmit if the host is connected and the state differs
     * from what the host last acknowledged; otherwise null.
     */
    @Synchronized
    fun submit(raw: ByteArray, length: Int = raw.size): ByteArray? {
        if (length < Hid.REPORT_SIZE) {
            malformedReports++
            return null
        }
        submittedReports++
        normalize(raw, scratch)
        physicalKnown = true
        if (!hostConnected) {
            System.arraycopy(scratch, 0, physical, 0, Hid.REPORT_SIZE)
            return null
        }
        if (scratch.contentEquals(lastSent)) {
            duplicateReports++
            System.arraycopy(scratch, 0, physical, 0, Hid.REPORT_SIZE)
            return null
        }
        countTransitions(lastSent, scratch)
        System.arraycopy(scratch, 0, physical, 0, Hid.REPORT_SIZE)
        stateChanges++
        return scratch.copyOf()
    }

    /**
     * Marks the Bluetooth host link as ready. Returns the reports to send, in order:
     * an all-zero report for a clean slate, then the current physical state when
     * keys are still held (for example while the Bluetooth link was reconnecting).
     */
    @Synchronized
    fun onHostConnected(): List<ByteArray> {
        hostConnected = true
        lastSent.fill(0)
        val out = ArrayList<ByteArray>(2)
        out.add(ByteArray(Hid.REPORT_SIZE))
        if (physicalKnown && !isZero(physical)) out.add(physical.copyOf())
        return out
    }

    /** Marks the Bluetooth host link as gone and forgets what the previous host saw. */
    @Synchronized
    fun onHostDisconnected() {
        hostConnected = false
        lastSent.fill(0)
    }

    /** Records that [report] was sent successfully; the host now reflects this state. */
    @Synchronized
    fun markSent(report: ByteArray) {
        if (report.size < Hid.REPORT_SIZE) return
        System.arraycopy(report, 0, lastSent, 0, Hid.REPORT_SIZE)
    }

    /** Records a failed transmission attempt. The last acknowledged state is kept. */
    @Synchronized
    fun onSendFailed() {
        sendFailures++
    }

    /** Physical state to retry after a failure, or null if the host is already in sync. */
    @Synchronized
    fun reportForRetry(): ByteArray? {
        if (!hostConnected || !physicalKnown) return null
        if (physical.contentEquals(lastSent)) return null
        return physical.copyOf()
    }

    /**
     * Releases every key, for example when the USB keyboard is unplugged.
     * Returns a zero report if the host last acknowledged a non-zero state.
     */
    @Synchronized
    fun releaseAll(): ByteArray? {
        physicalKnown = true
        physical.fill(0)
        if (!hostConnected || isZero(lastSent)) return null
        releaseAllCount++
        return ByteArray(Hid.REPORT_SIZE)
    }

    /** Last report acknowledged by the host (used to answer GET_REPORT). */
    @Synchronized
    fun lastSentReport(): ByteArray = lastSent.copyOf()

    @Synchronized
    fun counters(): CoreCounters = CoreCounters(
        submittedReports, stateChanges, duplicateReports, malformedReports,
        rolloverErrors, keyDownEvents, keyUpEvents, sendFailures, releaseAllCount
    )

    @Synchronized
    fun resetCounters() {
        submittedReports = 0
        stateChanges = 0
        duplicateReports = 0
        malformedReports = 0
        rolloverErrors = 0
        keyDownEvents = 0
        keyUpEvents = 0
        sendFailures = 0
        releaseAllCount = 0
    }

    private fun normalize(raw: ByteArray, out: ByteArray) {
        out[0] = raw[0]
        out[1] = 0
        var rollover = false
        for (i in 2 until Hid.REPORT_SIZE) {
            if ((raw[i].toInt() and 0xFF) in 1..3) {
                rollover = true
                break
            }
        }
        if (rollover) {
            rolloverErrors++
            for (i in 2 until Hid.REPORT_SIZE) out[i] = 0
            return
        }
        var count = 0
        for (i in 2 until Hid.REPORT_SIZE) {
            val value = raw[i].toInt() and 0xFF
            if (value == 0) continue
            var duplicate = false
            for (j in 0 until count) {
                if ((out[2 + j].toInt() and 0xFF) == value) {
                    duplicate = true
                    break
                }
            }
            if (!duplicate) {
                out[2 + count] = value.toByte()
                count++
            }
        }
        // Canonical order: the same set of keys always gives the same bytes, even if the
        // keyboard reports its key slots in a different order. This keeps duplicate
        // suppression reliable without ever merging two different key states.
        for (i in 1 until count) {
            val value = out[2 + i]
            var j = i - 1
            while (j >= 0 && (out[2 + j].toInt() and 0xFF) > (value.toInt() and 0xFF)) {
                out[2 + j + 1] = out[2 + j]
                j--
            }
            out[2 + j + 1] = value
        }
        for (i in count until Hid.MAX_KEYS) out[2 + i] = 0
    }

    private fun countTransitions(old: ByteArray, new: ByteArray) {
        val oldMods = old[0].toInt() and 0xFF
        val newMods = new[0].toInt() and 0xFF
        keyDownEvents += Integer.bitCount(newMods and oldMods.inv() and 0xFF)
        keyUpEvents += Integer.bitCount(oldMods and newMods.inv() and 0xFF)
        for (slot in 2 until Hid.REPORT_SIZE) {
            val usage = new[slot].toInt() and 0xFF
            if (usage != 0 && !containsUsage(old, usage)) keyDownEvents++
        }
        for (slot in 2 until Hid.REPORT_SIZE) {
            val usage = old[slot].toInt() and 0xFF
            if (usage != 0 && !containsUsage(new, usage)) keyUpEvents++
        }
    }

    private fun containsUsage(report: ByteArray, usage: Int): Boolean {
        for (slot in 2 until Hid.REPORT_SIZE) {
            if ((report[slot].toInt() and 0xFF) == usage) return true
        }
        return false
    }

    private fun isZero(report: ByteArray): Boolean {
        for (b in report) if (b.toInt() != 0) return false
        return true
    }
}
