package com.newmen.btbridge.core

/** Builds a ByteArray from unsigned integer literals (0..255). */
fun bytesOf(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }

/** One key state transition (usage id + pressed/released). */
data class KeyChange(val usage: Int, val down: Boolean)

/**
 * HID constants and boot-keyboard report helpers.
 *
 * A boot keyboard report is 8 bytes:
 *  byte 0    modifier bitmap (LeftCtrl, LeftShift, LeftAlt, LeftGUI, RightCtrl, RightShift, RightAlt, RightGUI)
 *  byte 1    reserved (0)
 *  byte 2-7  up to six HID keyboard usage ids
 *
 * USB boot reports and Bluetooth HID boot reports use the same layout, so the
 * bridge can forward normalized bytes without translation loss.
 */
object Hid {
    const val REPORT_SIZE = 8
    const val MAX_KEYS = 6

    // Modifier bit masks (byte 0).
    const val MOD_LCTRL = 0x01
    const val MOD_LSHIFT = 0x02
    const val MOD_LALT = 0x04
    const val MOD_LGUI = 0x08
    const val MOD_RCTRL = 0x10
    const val MOD_RSHIFT = 0x20
    const val MOD_RALT = 0x40
    const val MOD_RGUI = 0x80

    // Modifier usages (HID Keyboard/Keypad page 0x07).
    const val USAGE_LCTRL = 0xE0
    const val USAGE_LSHIFT = 0xE1
    const val USAGE_LALT = 0xE2
    const val USAGE_LGUI = 0xE3
    const val USAGE_RCTRL = 0xE4
    const val USAGE_RSHIFT = 0xE5
    const val USAGE_RALT = 0xE6
    const val USAGE_RGUI = 0xE7

    const val USAGE_A = 0x04
    const val USAGE_B = 0x05
    const val USAGE_C = 0x06
    const val USAGE_D = 0x07
    const val USAGE_E = 0x08
    const val USAGE_F = 0x09
    const val USAGE_G = 0x0A
    const val USAGE_Z = 0x1D
    const val USAGE_1 = 0x1E
    const val USAGE_0 = 0x27
    const val USAGE_ENTER = 0x28
    const val USAGE_ESCAPE = 0x29
    const val USAGE_BACKSPACE = 0x2A
    const val USAGE_TAB = 0x2B
    const val USAGE_SPACE = 0x2C
    const val USAGE_CAPS_LOCK = 0x39
    const val USAGE_F1 = 0x3A
    const val USAGE_F12 = 0x45
    const val USAGE_RIGHT_ARROW = 0x4F
    const val USAGE_LEFT_ARROW = 0x50
    const val USAGE_DOWN_ARROW = 0x51
    const val USAGE_UP_ARROW = 0x52

    /**
     * Standard HID boot keyboard report descriptor (USB HID 1.11 Appendix B.1),
     * report ID 0: 8 modifier bits, reserved byte, 5 LED output bits, 6-byte key array.
     * This is the descriptor published in the Bluetooth HID SDP record.
     */
    val KEYBOARD_REPORT_DESCRIPTOR: ByteArray = bytesOf(
        0x05, 0x01,             // Usage Page (Generic Desktop)
        0x09, 0x06,             // Usage (Keyboard)
        0xA1, 0x01,             // Collection (Application)
        0x05, 0x07,             //   Usage Page (Key Codes)
        0x19, 0xE0,             //   Usage Minimum (224)
        0x29, 0xE7,             //   Usage Maximum (231)
        0x15, 0x00,             //   Logical Minimum (0)
        0x25, 0x01,             //   Logical Maximum (1)
        0x75, 0x01,             //   Report Size (1)
        0x95, 0x08,             //   Report Count (8)
        0x81, 0x02,             //   Input (Data, Variable, Absolute) ; modifiers
        0x95, 0x01,             //   Report Count (1)
        0x75, 0x08,             //   Report Size (8)
        0x81, 0x01,             //   Input (Constant) ; reserved byte
        0x95, 0x05,             //   Report Count (5)
        0x75, 0x01,             //   Report Size (1)
        0x05, 0x08,             //   Usage Page (LEDs)
        0x19, 0x01,             //   Usage Minimum (1)
        0x29, 0x05,             //   Usage Maximum (5)
        0x91, 0x02,             //   Output (Data, Variable, Absolute) ; LEDs
        0x95, 0x01,             //   Report Count (1)
        0x75, 0x03,             //   Report Size (3)
        0x91, 0x01,             //   Output (Constant) ; LED padding
        0x95, 0x06,             //   Report Count (6)
        0x75, 0x08,             //   Report Size (8)
        0x15, 0x00,             //   Logical Minimum (0)
        0x25, 0x65,             //   Logical Maximum (101)
        0x05, 0x07,             //   Usage Page (Key Codes)
        0x19, 0x00,             //   Usage Minimum (0)
        0x29, 0x65,             //   Usage Maximum (101)
        0x81, 0x00,             //   Input (Data, Array, Absolute) ; key array
        0xC0                    // End Collection
    )
}

/** Helpers for reading boot keyboard reports. */
object BootReport {
    fun empty(): ByteArray = ByteArray(Hid.REPORT_SIZE)

    fun modifiers(report: ByteArray): Int = if (report.isNotEmpty()) report[0].toInt() and 0xFF else 0

    /** Non-zero key usages from bytes 2..7 (modifiers are not included). */
    fun keys(report: ByteArray): List<Int> {
        val out = ArrayList<Int>(Hid.MAX_KEYS)
        for (i in 2 until minOf(report.size, Hid.REPORT_SIZE)) {
            val v = report[i].toInt() and 0xFF
            if (v != 0) out.add(v)
        }
        return out
    }

    fun isZero(report: ByteArray): Boolean {
        for (i in 0 until minOf(report.size, Hid.REPORT_SIZE)) if (report[i].toInt() != 0) return false
        return true
    }

    /** Every held usage, modifiers first (as 0xE0..0xE7), then key usages. */
    fun heldUsages(report: ByteArray): List<Int> {
        val out = ArrayList<Int>(14)
        val mods = modifiers(report)
        for (bit in 0 until 8) if ((mods and (1 shl bit)) != 0) out.add(Hid.USAGE_LCTRL + bit)
        out.addAll(keys(report))
        return out
    }

    /** Key transitions from [old] to [new]: released keys first, then newly pressed keys. */
    fun diffUsages(old: ByteArray, new: ByteArray): List<KeyChange> {
        val out = ArrayList<KeyChange>(4)
        val oldHeld = heldUsages(old)
        val newHeld = heldUsages(new)
        for (u in oldHeld) if (!newHeld.contains(u)) out.add(KeyChange(u, false))
        for (u in newHeld) if (!oldHeld.contains(u)) out.add(KeyChange(u, true))
        return out
    }

    /** Human-readable short description such as "LShift + A". */
    fun describe(report: ByteArray): String {
        val held = heldUsages(report)
        if (held.isEmpty()) return "none"
        return held.joinToString(" + ") { HidUsageNames.name(it) }
    }
}

/** Display names for HID keyboard usages. */
object HidUsageNames {
    private val names = HashMap<Int, String>()

    init {
        for (i in 0..25) names[0x04 + i] = ('A' + i).toString()
        val digits = arrayOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        for (i in digits.indices) names[0x1E + i] = digits[i]
        val specials = mapOf(
            0x28 to "Enter", 0x29 to "Esc", 0x2A to "Backspace", 0x2B to "Tab", 0x2C to "Space",
            0x2D to "-", 0x2E to "=", 0x2F to "[", 0x30 to "]", 0x31 to "\\", 0x32 to "Non-US #",
            0x33 to ";", 0x34 to "'", 0x35 to "`", 0x36 to ",", 0x37 to ".", 0x38 to "/",
            0x39 to "Caps Lock", 0x46 to "Print Screen", 0x47 to "Scroll Lock", 0x48 to "Pause",
            0x49 to "Insert", 0x4A to "Home", 0x4B to "Page Up", 0x4C to "Delete", 0x4D to "End",
            0x4E to "Page Down", 0x4F to "Right", 0x50 to "Left", 0x51 to "Down", 0x52 to "Up",
            0x53 to "Num Lock", 0x54 to "Num /", 0x55 to "Num *", 0x56 to "Num -", 0x57 to "Num +",
            0x58 to "Num Enter", 0x59 to "Num 1", 0x5A to "Num 2", 0x5B to "Num 3", 0x5C to "Num 4",
            0x5D to "Num 5", 0x5E to "Num 6", 0x5F to "Num 7", 0x60 to "Num 8", 0x61 to "Num 9",
            0x62 to "Num 0", 0x63 to "Num .", 0x64 to "Non-US \\|", 0x65 to "Menu",
            Hid.USAGE_LCTRL to "LCtrl", Hid.USAGE_LSHIFT to "LShift", Hid.USAGE_LALT to "LAlt",
            Hid.USAGE_LGUI to "LWin", Hid.USAGE_RCTRL to "RCtrl", Hid.USAGE_RSHIFT to "RShift",
            Hid.USAGE_RALT to "RAlt", Hid.USAGE_RGUI to "RWin"
        )
        names.putAll(specials)
        for (i in 0..11) names[0x3A + i] = "F${i + 1}"
    }

    fun name(usage: Int): String = names[usage] ?: "0x%02X".format(usage)
}
