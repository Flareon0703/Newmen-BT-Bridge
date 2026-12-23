package com.newmen.btbridge.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BridgeCoreTest {

    private fun rep(mods: Int = 0, keys: List<Int> = emptyList()): ByteArray {
        val b = ByteArray(Hid.REPORT_SIZE)
        b[0] = mods.toByte()
        keys.take(Hid.MAX_KEYS).forEachIndexed { i, k -> b[2 + i] = k.toByte() }
        return b
    }

    private fun kre(vararg keys: Int): ByteArray = rep(0, keys.toList())

    private fun connectedCore(): BridgeCore {
        val core = BridgeCore()
        core.onHostConnected().forEach { core.markSent(it) }
        return core
    }

    @Test
    fun hostConnectSendsCleanSlateFirst() {
        val core = BridgeCore()
        val sync = core.onHostConnected()
        assertEquals(1, sync.size)
        assertTrue(BootReport.isZero(sync[0]))
    }

    @Test
    fun hostConnectResendsHeldKeysAfterReconnect() {
        val core = BridgeCore()
        // Host not connected yet: physical state is tracked, nothing is returned.
        assertNull(core.submit(kre(Hid.USAGE_A)))
        val sync = core.onHostConnected()
        assertEquals(2, sync.size)
        assertTrue(BootReport.isZero(sync[0]))
        assertEquals(listOf(Hid.USAGE_A), BootReport.keys(sync[1]))
    }

    @Test
    fun keyDownAndKeyUpPassThroughImmediately() {
        val core = connectedCore()
        val down = core.submit(kre(Hid.USAGE_A))
        assertNotNull(down)
        assertEquals(listOf(Hid.USAGE_A), BootReport.keys(down!!))
        core.markSent(down)
        val up = core.submit(rep())
        assertNotNull(up)
        assertTrue(BootReport.isZero(up!!))
        core.markSent(up)
        val c = core.counters()
        assertEquals(2, c.stateChanges)
        assertEquals(1, c.keyDownEvents)
        assertEquals(1, c.keyUpEvents)
        assertEquals(0, c.duplicateReports)
    }

    @Test
    fun rapidGeometryDashTappingIsNeverDroppedOrCoalesced() {
        val core = connectedCore()
        var sent = 0
        for (i in 0 until 500) {
            val down = core.submit(kre(Hid.USAGE_SPACE))
            assertNotNull("tap $i down must be sent", down)
            core.markSent(down!!)
            sent++
            val up = core.submit(rep())
            assertNotNull("tap $i up must be sent", up)
            core.markSent(up!!)
            sent++
        }
        assertEquals(1000, sent)
        val c = core.counters()
        assertEquals(1000, c.stateChanges)
        assertEquals(0, c.duplicateReports)
        assertEquals(500, c.keyDownEvents)
        assertEquals(500, c.keyUpEvents)
    }

    @Test
    fun longHoldSendsNothingExtraUntilRelease() {
        val core = connectedCore()
        val down = core.submit(kre(Hid.USAGE_SPACE))!!
        core.markSent(down)
        // The keyboard repeats the same held state many times (boot protocol keeps one report).
        for (i in 0 until 200) {
            assertNull(core.submit(kre(Hid.USAGE_SPACE)))
        }
        assertEquals(200, core.counters().duplicateReports)
        assertEquals(1, core.counters().keyDownEvents)
        val up = core.submit(rep())!!
        core.markSent(up)
        assertEquals(1, core.counters().keyUpEvents)
    }

    @Test
    fun modifiersAreForwardedAndCounted() {
        val core = connectedCore()
        val down = core.submit(rep(Hid.MOD_LSHIFT, listOf(Hid.USAGE_A)))!!
        assertEquals(Hid.MOD_LSHIFT.toByte(), down[0])
        core.markSent(down)
        assertEquals(2, core.counters().keyDownEvents)

        // Release Shift while A stays held: state must change, A must stay pressed.
        val shiftUp = core.submit(rep(0, listOf(Hid.USAGE_A)))
        assertNotNull(shiftUp)
        assertEquals(0, shiftUp!![0].toInt())
        assertEquals(listOf(Hid.USAGE_A), BootReport.keys(shiftUp))
        core.markSent(shiftUp)
        assertEquals(1, core.counters().keyUpEvents)
        assertEquals(2, core.counters().keyDownEvents)

        // Press right Alt while A is held.
        val alt = core.submit(rep(Hid.MOD_RALT, listOf(Hid.USAGE_A)))!!
        assertEquals(Hid.MOD_RALT.toByte(), alt[0])
        core.markSent(alt)
        assertEquals(3, core.counters().keyDownEvents)
    }

    @Test
    fun simultaneousKeysAllAppearInOneReport() {
        val core = connectedCore()
        val report = core.submit(kre(Hid.USAGE_A, Hid.USAGE_B, Hid.USAGE_C, Hid.USAGE_D, Hid.USAGE_E, Hid.USAGE_F))!!
        assertEquals(
            listOf(Hid.USAGE_A, Hid.USAGE_B, Hid.USAGE_C, Hid.USAGE_D, Hid.USAGE_E, Hid.USAGE_F),
            BootReport.keys(report)
        )
        assertEquals(6, core.counters().keyDownEvents)
    }

    @Test
    fun duplicateReportsAreSuppressedIncludingByteOrder() {
        val core = connectedCore()
        val first = core.submit(kre(Hid.USAGE_A, Hid.USAGE_B))!!
        core.markSent(first)
        assertNull(core.submit(kre(Hid.USAGE_A, Hid.USAGE_B)))
        assertEquals(1, core.counters().duplicateReports)
        // Same keys, different order: normalized to the same bytes, so it is a duplicate.
        assertNull(core.submit(kre(Hid.USAGE_B, Hid.USAGE_A)))
        assertEquals(2, core.counters().duplicateReports)
    }

    @Test
    fun reservedByteAndDuplicateSlotsAreNormalised() {
        val core = connectedCore()
        val raw = byteArrayOf(Hid.MOD_LSHIFT.toByte(), 0x7F, Hid.USAGE_A.toByte(), Hid.USAGE_A.toByte(), Hid.USAGE_B.toByte(), 0, 0, 0)
        val out = core.submit(raw)!!
        assertEquals(0, out[1].toInt())
        assertEquals(listOf(Hid.USAGE_A, Hid.USAGE_B), BootReport.keys(out))
        assertEquals(3, core.counters().keyDownEvents)
    }

    @Test
    fun moreThanSixKeysAreReducedToSixNotCorrupted() {
        val core = connectedCore()
        val out = core.submit(kre(Hid.USAGE_A, Hid.USAGE_B, Hid.USAGE_C, Hid.USAGE_D, Hid.USAGE_E, Hid.USAGE_F, Hid.USAGE_G))!!
        assertEquals(6, BootReport.keys(out).size)
        assertEquals(6, core.counters().keyDownEvents)
        assertEquals(0, core.counters().rolloverErrors)
    }

    @Test
    fun rolloverErrorReleasesKeysAndCounts() {
        val core = connectedCore()
        val down = core.submit(kre(Hid.USAGE_A, Hid.USAGE_B))!!
        core.markSent(down)
        val rollover = byteArrayOf(0, 0, 1, 0x04, 0, 0, 0, 0)
        val out = core.submit(rollover)
        assertNotNull(out)
        assertTrue(BootReport.isZero(out!!))
        assertEquals(1, core.counters().rolloverErrors)
        core.markSent(out)
        assertEquals(2, core.counters().keyUpEvents)
    }

    @Test
    fun malformedShortReportIsRejected() {
        val core = connectedCore()
        assertNull(core.submit(ByteArray(4)))
        assertEquals(1, core.counters().malformedReports)
        assertEquals(0, core.counters().stateChanges)
    }

    @Test
    fun nothingIsSentWhileNoHostIsConnected() {
        val core = BridgeCore()
        assertNull(core.submit(kre(Hid.USAGE_A)))
        assertNull(core.submit(rep()))
        assertEquals(0, core.counters().stateChanges)
        assertEquals(2, core.counters().submittedReports)
    }

    @Test
    fun releaseAllOnUnplugClearsHostOnlyWhenNeeded() {
        val core = connectedCore()
        // Nothing held: no report needed.
        assertNull(core.releaseAll())

        val down = core.submit(kre(Hid.USAGE_A))!!
        core.markSent(down)
        val release = core.releaseAll()
        assertNotNull(release)
        assertTrue(BootReport.isZero(release!!))
        // The engine marks the report as sent once the host acknowledges it.
        core.markSent(release)
        assertEquals(1, core.counters().releaseAllCount)
        // A second call does nothing because the host already has the zero state.
        assertNull(core.releaseAll())
        assertEquals(1, core.counters().releaseAllCount)

        // If the keyboard sends its released state afterwards, it equals the host state.
        assertNull(core.submit(rep()))
    }

    @Test
    fun disconnectForgetsPreviousHostStateAndConnectResyncs() {
        val core = connectedCore()
        val down = core.submit(kre(Hid.USAGE_A))!!
        core.markSent(down)
        core.onHostDisconnected()
        // Key released while disconnected: physical state is zero, nothing to send.
        assertNull(core.submit(rep()))
        val sync = core.onHostConnected()
        assertEquals(1, sync.size)
        assertTrue(BootReport.isZero(sync[0]))
    }

    @Test
    fun retryAfterSendFailureResendsPhysicalState() {
        val core = connectedCore()
        val down = core.submit(kre(Hid.USAGE_A))!!
        // Simulate sendReport() returning false: nothing is marked sent.
        core.onSendFailed()
        assertEquals(1, core.counters().sendFailures)
        val retry = core.reportForRetry()
        assertNotNull(retry)
        assertEquals(listOf(Hid.USAGE_A), BootReport.keys(retry!!))
        core.markSent(retry)
        assertNull(core.reportForRetry())
    }

    @Test
    fun lastSentReportIsZeroBeforeAnythingIsSent() {
        val core = BridgeCore()
        assertTrue(BootReport.isZero(core.lastSentReport()))
        val c = connectedCore()
        val down = c.submit(rep(Hid.MOD_LCTRL, listOf(Hid.USAGE_A)))!!
        c.markSent(down)
        assertFalse(BootReport.isZero(c.lastSentReport()))
        assertEquals(down.toList(), c.lastSentReport().toList())
    }

    @Test
    fun resetCountersKeepsStateTracking() {
        val core = connectedCore()
        val down = core.submit(kre(Hid.USAGE_A))!!
        core.markSent(down)
        core.resetCounters()
        assertEquals(0, core.counters().stateChanges)
        assertEquals(0, core.counters().keyDownEvents)
        assertNull(core.submit(kre(Hid.USAGE_A)))
        assertEquals(1, core.counters().duplicateReports)
    }

    @Test
    fun guiModifiersAndWindowsShortcutCombosAreForwarded() {
        val core = connectedCore()
        // Windows key down alone (Left GUI, bit 3).
        val win = core.submit(rep(Hid.MOD_LGUI))!!
        assertEquals(0x08, win[0].toInt() and 0xFF)
        core.markSent(win)

        // Win+R: modifier and key in the same report.
        val r = Hid.USAGE_A + ('R'.code - 'A'.code)
        val winR = core.submit(rep(Hid.MOD_LGUI, listOf(r)))!!
        assertEquals(Hid.MOD_LGUI.toByte(), winR[0])
        assertEquals(listOf(r), BootReport.keys(winR))
        core.markSent(winR)

        // Release the key but keep Win held, then release Win.
        val winOnly = core.submit(rep(Hid.MOD_LGUI))!!
        assertEquals(0, BootReport.keys(winOnly).size)
        core.markSent(winOnly)
        val none = core.submit(rep())!!
        assertTrue(BootReport.isZero(none))
        core.markSent(none)

        // Right GUI is the high bit and must not be merged with Left GUI.
        val rwin = core.submit(rep(Hid.MOD_RGUI))!!
        assertEquals(0x80, rwin[0].toInt() and 0xFF)
        core.markSent(rwin)

        // All eight modifiers at once with Alt+Tab style key content.
        val all = core.submit(rep(0xFF, listOf(Hid.USAGE_TAB)))!!
        assertEquals(0xFF, all[0].toInt() and 0xFF)
        assertEquals(listOf(Hid.USAGE_TAB), BootReport.keys(all))
        core.markSent(all)
        // L GUI, R on Win+R, R GUI, then 7 new modifier bits (all but R GUI) plus Tab.
        assertEquals(1 + 1 + 1 + 7 + 1, core.counters().keyDownEvents)
    }

    @Test
    fun functionKeysAndNumpadUsagesPassUnchanged() {
        val core = connectedCore()
        val f = core.submit(kre(Hid.USAGE_F1, Hid.USAGE_F12))!!
        assertEquals(listOf(Hid.USAGE_F1, Hid.USAGE_F12), BootReport.keys(f))
        core.markSent(f)
        val num = core.submit(kre(0x59, 0x62, 0x63))!!
        assertEquals(listOf(0x59, 0x62, 0x63), BootReport.keys(num))
    }
}
