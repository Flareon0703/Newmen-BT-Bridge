package com.newmen.btbridge.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidKeyMapperTest {

    @Test
    fun mapsLettersAndDigits() {
        assertEquals(Hid.USAGE_A, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_A))
        assertEquals(Hid.USAGE_Z, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_Z))
        assertEquals(Hid.USAGE_1, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_1))
        assertEquals(Hid.USAGE_0, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_0))
    }

    @Test
    fun mapsFunctionNavigationAndNumpadKeys() {
        assertEquals(Hid.USAGE_F1, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_F1))
        assertEquals(Hid.USAGE_F12, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_F12))
        assertEquals(Hid.USAGE_UP_ARROW, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_DPAD_UP))
        assertEquals(Hid.USAGE_LEFT_ARROW, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_DPAD_LEFT))
        assertEquals(0x4C, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_FORWARD_DEL))
        assertEquals(0x59, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_NUMPAD_1))
        assertEquals(0x61, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_NUMPAD_9))
        assertEquals(0x62, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_NUMPAD_0))
        assertEquals(0x58, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_NUMPAD_ENTER))
        assertEquals(Hid.USAGE_ENTER, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_ENTER))
        assertEquals(Hid.USAGE_ESCAPE, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_ESCAPE))
        assertEquals(Hid.USAGE_SPACE, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_SPACE))
        assertEquals(Hid.USAGE_TAB, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_TAB))
    }

    @Test
    fun mapsLeftAndRightModifiersSeparately() {
        assertEquals(Hid.USAGE_LCTRL, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_CTRL_LEFT))
        assertEquals(Hid.USAGE_RCTRL, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_CTRL_RIGHT))
        assertEquals(Hid.USAGE_LSHIFT, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_SHIFT_LEFT))
        assertEquals(Hid.USAGE_RSHIFT, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_SHIFT_RIGHT))
        assertEquals(Hid.USAGE_LALT, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_ALT_LEFT))
        assertEquals(Hid.USAGE_RALT, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_ALT_RIGHT))
        assertEquals(Hid.USAGE_LGUI, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_META_LEFT))
        assertEquals(Hid.USAGE_RGUI, AndroidKeyMapper.usageForKeyCode(AndroidKeyMapper.KEYCODE_META_RIGHT))
    }

    @Test
    fun unsupportedKeysReturnNull() {
        assertNull(AndroidKeyMapper.usageForKeyCode(24)) // KEYCODE_VOLUME_UP
        assertNull(AndroidKeyMapper.usageForKeyCode(25)) // KEYCODE_VOLUME_DOWN
        assertNull(AndroidKeyMapper.usageForKeyCode(3))  // KEYCODE_HOME
        assertNull(AndroidKeyMapper.usageForKeyCode(4))  // KEYCODE_BACK
        assertNull(AndroidKeyMapper.usageForKeyCode(96)) // KEYCODE_BUTTON_A
    }

    @Test
    fun displayNamesAreReadable() {
        assertEquals("A", AndroidKeyMapper.androidKeyName(AndroidKeyMapper.KEYCODE_A))
        assertEquals("Space", AndroidKeyMapper.androidKeyName(AndroidKeyMapper.KEYCODE_SPACE))
        assertEquals("F12", AndroidKeyMapper.androidKeyName(AndroidKeyMapper.KEYCODE_F12))
        assertEquals("LWin", AndroidKeyMapper.androidKeyName(AndroidKeyMapper.KEYCODE_META_LEFT))
        assertEquals("Volume", AndroidKeyMapper.androidKeyName(24))
    }
}

class SystemKeySourceTest {

    private val down = AndroidKeyMapper.ACTION_DOWN
    private val up = AndroidKeyMapper.ACTION_UP

    @Test
    fun pressAndReleaseProduceBootReports() {
        val source = SystemKeySource()
        val press = source.onKey(AndroidKeyMapper.KEYCODE_A, down, 0)
        assertNotNull(press)
        assertEquals(listOf(Hid.USAGE_A), BootReport.keys(press!!))
        assertEquals(0, press[0].toInt())

        val release = source.onKey(AndroidKeyMapper.KEYCODE_A, up, 0)
        assertNotNull(release)
        assertTrue(BootReport.isZero(release!!))
        assertEquals(0, source.heldCount())
    }

    @Test
    fun keyRepeatAndUnknownKeysAreIgnored() {
        val source = SystemKeySource()
        assertNotNull(source.onKey(AndroidKeyMapper.KEYCODE_SPACE, down, 0))
        assertNull(source.onKey(AndroidKeyMapper.KEYCODE_SPACE, down, 1))
        assertNull(source.onKey(AndroidKeyMapper.KEYCODE_SPACE, down, 5))
        assertNull(source.onKey(24, down, 0)) // volume key: not bridged
        assertNull(source.onKey(AndroidKeyMapper.KEYCODE_A, up, 0)) // not pressed
        assertNull(source.onKey(AndroidKeyMapper.KEYCODE_A, 2, 0)) // ACTION_MULTIPLE
        assertEquals(1, source.heldCount())
    }

    @Test
    fun modifiersCombineWithKeysAndReleaseIndependently() {
        val source = SystemKeySource()
        val shift = source.onKey(AndroidKeyMapper.KEYCODE_SHIFT_LEFT, down, 0)!!
        assertEquals(Hid.MOD_LSHIFT, shift[0].toInt())
        assertTrue(BootReport.keys(shift).isEmpty())

        val a = source.onKey(AndroidKeyMapper.KEYCODE_A, down, 0)!!
        assertEquals(Hid.MOD_LSHIFT, a[0].toInt())
        assertEquals(listOf(Hid.USAGE_A), BootReport.keys(a))

        val b = source.onKey(AndroidKeyMapper.KEYCODE_B, down, 0)!!
        assertEquals(listOf(Hid.USAGE_A, Hid.USAGE_B), BootReport.keys(b))

        val shiftUp = source.onKey(AndroidKeyMapper.KEYCODE_SHIFT_LEFT, up, 0)!!
        assertEquals(0, shiftUp[0].toInt())
        assertEquals(listOf(Hid.USAGE_A, Hid.USAGE_B), BootReport.keys(shiftUp))
        assertEquals(2, source.heldCount())
    }

    @Test
    fun rapidTappingProducesAlternatingReports() {
        val source = SystemKeySource()
        for (i in 0 until 300) {
            val press = source.onKey(AndroidKeyMapper.KEYCODE_SPACE, down, 0)
            assertNotNull(press)
            assertEquals(listOf(Hid.USAGE_SPACE), BootReport.keys(press!!))
            val release = source.onKey(AndroidKeyMapper.KEYCODE_SPACE, up, 0)
            assertNotNull(release)
            assertTrue(BootReport.isZero(release!!))
        }
        assertEquals(0, source.heldCount())
    }

    @Test
    fun releaseAllClearsHeldKeysOnce() {
        val source = SystemKeySource()
        source.onKey(AndroidKeyMapper.KEYCODE_CTRL_LEFT, down, 0)
        source.onKey(AndroidKeyMapper.KEYCODE_C, down, 0)
        val cleared = source.releaseAll()
        assertNotNull(cleared)
        assertTrue(BootReport.isZero(cleared!!))
        assertEquals(0, source.heldCount())
        assertNull(source.releaseAll())
    }

    @Test
    fun windowsKeyAndAltTabCombinationsAreForwarded() {
        val source = SystemKeySource()
        // Win down: Left GUI bit.
        val win = source.onKey(AndroidKeyMapper.KEYCODE_META_LEFT, down, 0)!!
        assertEquals(0x08, win[0].toInt() and 0xFF)
        // Win+R (KEYCODE_R = 46, HID usage 0x15).
        val winR = source.onKey(46, down, 0)!!
        assertEquals(Hid.MOD_LGUI, winR[0].toInt() and 0xFF)
        assertEquals(listOf(0x15), BootReport.keys(winR))
        assertNotNull(source.onKey(46, up, 0))
        val winUp = source.onKey(AndroidKeyMapper.KEYCODE_META_LEFT, up, 0)!!
        assertTrue(BootReport.isZero(winUp))

        // Alt+Tab: both events forwarded with the modifier state intact.
        source.onKey(AndroidKeyMapper.KEYCODE_ALT_LEFT, down, 0)
        val altTab = source.onKey(AndroidKeyMapper.KEYCODE_TAB, down, 0)!!
        assertEquals(Hid.MOD_LALT, altTab[0].toInt() and 0xFF)
        assertEquals(listOf(Hid.USAGE_TAB), BootReport.keys(altTab))
        assertNotNull(source.onKey(AndroidKeyMapper.KEYCODE_TAB, up, 0))
        val altUp = source.onKey(AndroidKeyMapper.KEYCODE_ALT_LEFT, up, 0)!!
        assertTrue(BootReport.isZero(altUp))

        // Right GUI is separate and uses the high modifier bit.
        val rwin = source.onKey(AndroidKeyMapper.KEYCODE_META_RIGHT, down, 0)!!
        assertEquals(0x80, rwin[0].toInt() and 0xFF)
        source.onKey(AndroidKeyMapper.KEYCODE_META_RIGHT, up, 0)

        // Ctrl+Shift+Esc and Alt+F4 use the same generic modifier path.
        source.onKey(AndroidKeyMapper.KEYCODE_CTRL_LEFT, down, 0)
        source.onKey(AndroidKeyMapper.KEYCODE_SHIFT_LEFT, down, 0)
        val cse = source.onKey(AndroidKeyMapper.KEYCODE_ESCAPE, down, 0)!!
        assertEquals((Hid.MOD_LCTRL or Hid.MOD_LSHIFT).toInt(), cse[0].toInt() and 0xFF)
        assertEquals(listOf(Hid.USAGE_ESCAPE), BootReport.keys(cse))
        source.releaseAll()
        source.onKey(AndroidKeyMapper.KEYCODE_ALT_LEFT, down, 0)
        val altF4 = source.onKey(AndroidKeyMapper.KEYCODE_F1 + 3, down, 0)!!
        assertEquals(Hid.MOD_LALT, altF4[0].toInt() and 0xFF)
        assertEquals(listOf(Hid.USAGE_F1 + 3), BootReport.keys(altF4))
    }

    @Test
    fun seventhKeyIsCountedAsOverflow() {
        val source = SystemKeySource()
        val codes = listOf(29, 30, 31, 32, 33, 34, 35) // A..G
        var last: ByteArray? = null
        for (code in codes) last = source.onKey(code, down, 0)
        assertNotNull(last)
        assertEquals(6, BootReport.keys(last!!).size)
        assertEquals(7, source.heldCount())
        assertEquals(1, source.overflowKeys)
        source.onKey(29, up, 0)
        assertEquals(0, source.overflowKeys)
    }
}
