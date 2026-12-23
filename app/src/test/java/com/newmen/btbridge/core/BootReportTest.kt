package com.newmen.btbridge.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BootReportTest {

    private fun rep(mods: Int = 0, keys: List<Int> = emptyList()): ByteArray {
        val b = ByteArray(Hid.REPORT_SIZE)
        b[0] = mods.toByte()
        keys.take(Hid.MAX_KEYS).forEachIndexed { i, k -> b[2 + i] = k.toByte() }
        return b
    }

    @Test
    fun modifiersAreListedBeforeKeys() {
        val held = BootReport.heldUsages(rep(Hid.MOD_LCTRL or Hid.MOD_RSHIFT, listOf(Hid.USAGE_A, Hid.USAGE_B)))
        assertEquals(listOf(Hid.USAGE_LCTRL, Hid.USAGE_RSHIFT, Hid.USAGE_A, Hid.USAGE_B), held)
    }

    @Test
    fun emptyReportHasNoHeldUsages() {
        assertTrue(BootReport.heldUsages(rep()).isEmpty())
        assertTrue(BootReport.isZero(rep()))
        assertFalse(BootReport.isZero(rep(0, listOf(Hid.USAGE_A))))
    }

    @Test
    fun keysIgnoresZeroSlotsAndModifiers() {
        val report = rep(Hid.MOD_LSHIFT, listOf(Hid.USAGE_A, 0, Hid.USAGE_B))
        assertEquals(listOf(Hid.USAGE_A, Hid.USAGE_B), BootReport.keys(report))
        assertEquals(Hid.MOD_LSHIFT, BootReport.modifiers(report))
    }

    @Test
    fun diffReportsReleasesBeforePresses() {
        val old = rep(0, listOf(Hid.USAGE_A, Hid.USAGE_B))
        val new = rep(Hid.MOD_LSHIFT, listOf(Hid.USAGE_B, Hid.USAGE_C))
        val diff = BootReport.diffUsages(old, new)
        assertEquals(
            listOf(
                KeyChange(Hid.USAGE_A, false),
                KeyChange(Hid.USAGE_LSHIFT, true),
                KeyChange(Hid.USAGE_C, true)
            ),
            diff
        )
    }

    @Test
    fun diffOfIdenticalReportsIsEmpty() {
        val r = rep(Hid.MOD_LCTRL, listOf(Hid.USAGE_SPACE))
        assertTrue(BootReport.diffUsages(r, r.copyOf()).isEmpty())
    }

    @Test
    fun diffDetectsModifierRelease() {
        val f4 = Hid.USAGE_F1 + 3
        val diff = BootReport.diffUsages(rep(Hid.MOD_LALT, listOf(f4)), rep(0, listOf(f4)))
        assertEquals(listOf(KeyChange(Hid.USAGE_LALT, false)), diff)
    }

    @Test
    fun describeUsesReadableNames() {
        assertEquals("none", BootReport.describe(rep()))
        assertEquals("LShift + A", BootReport.describe(rep(Hid.MOD_LSHIFT, listOf(Hid.USAGE_A))))
        assertEquals("Space", BootReport.describe(rep(0, listOf(Hid.USAGE_SPACE))))
    }

    @Test
    fun usageNamesCoverStandardKeys() {
        assertEquals("A", HidUsageNames.name(Hid.USAGE_A))
        assertEquals("Z", HidUsageNames.name(Hid.USAGE_Z))
        assertEquals("1", HidUsageNames.name(Hid.USAGE_1))
        assertEquals("0", HidUsageNames.name(Hid.USAGE_0))
        assertEquals("Enter", HidUsageNames.name(Hid.USAGE_ENTER))
        assertEquals("Esc", HidUsageNames.name(Hid.USAGE_ESCAPE))
        assertEquals("F1", HidUsageNames.name(Hid.USAGE_F1))
        assertEquals("F12", HidUsageNames.name(Hid.USAGE_F12))
        assertEquals("Up", HidUsageNames.name(Hid.USAGE_UP_ARROW))
        assertEquals("Right", HidUsageNames.name(Hid.USAGE_RIGHT_ARROW))
        assertEquals("LCtrl", HidUsageNames.name(Hid.USAGE_LCTRL))
        assertEquals("RWin", HidUsageNames.name(Hid.USAGE_RGUI))
        assertEquals("0x7E", HidUsageNames.name(0x7E)) // unknown usage falls back to hex
    }

    @Test
    fun descriptorIsStandardBootKeyboard() {
        // 63 bytes, starts with Generic Desktop / Keyboard / Application collection.
        assertEquals(63, Hid.KEYBOARD_REPORT_DESCRIPTOR.size)
        assertEquals(0x05, Hid.KEYBOARD_REPORT_DESCRIPTOR[0].toInt() and 0xFF)
        assertEquals(0x01, Hid.KEYBOARD_REPORT_DESCRIPTOR[1].toInt() and 0xFF)
        assertEquals(0x09, Hid.KEYBOARD_REPORT_DESCRIPTOR[2].toInt() and 0xFF)
        assertEquals(0x06, Hid.KEYBOARD_REPORT_DESCRIPTOR[3].toInt() and 0xFF)
        // Ends with End Collection.
        assertEquals(0xC0, Hid.KEYBOARD_REPORT_DESCRIPTOR.last().toInt() and 0xFF)
    }
}
