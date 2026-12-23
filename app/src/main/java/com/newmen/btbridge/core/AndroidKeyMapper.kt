package com.newmen.btbridge.core

/**
 * Maps Android key codes to HID keyboard usages and keeps a pressed-key state
 * for the fallback "system input" capture path. Pure Kotlin (key codes are
 * AOSP constants) so the logic can be unit-tested on the JVM.
 */
object AndroidKeyMapper {
    const val ACTION_DOWN = 0
    const val ACTION_UP = 1

    // AOSP KeyEvent key codes (android.view.KeyEvent).
    const val KEYCODE_0 = 7
    const val KEYCODE_1 = 8
    const val KEYCODE_9 = 16
    const val KEYCODE_DPAD_UP = 19
    const val KEYCODE_DPAD_DOWN = 20
    const val KEYCODE_DPAD_LEFT = 21
    const val KEYCODE_DPAD_RIGHT = 22
    const val KEYCODE_A = 29
    const val KEYCODE_B = 30
    const val KEYCODE_C = 31
    const val KEYCODE_Z = 54
    const val KEYCODE_COMMA = 55
    const val KEYCODE_PERIOD = 56
    const val KEYCODE_ALT_LEFT = 57
    const val KEYCODE_ALT_RIGHT = 58
    const val KEYCODE_SHIFT_LEFT = 59
    const val KEYCODE_SHIFT_RIGHT = 60
    const val KEYCODE_TAB = 61
    const val KEYCODE_SPACE = 62
    const val KEYCODE_ENTER = 66
    const val KEYCODE_DEL = 67
    const val KEYCODE_GRAVE = 68
    const val KEYCODE_MINUS = 69
    const val KEYCODE_EQUALS = 70
    const val KEYCODE_LEFT_BRACKET = 71
    const val KEYCODE_RIGHT_BRACKET = 72
    const val KEYCODE_BACKSLASH = 73
    const val KEYCODE_SEMICOLON = 74
    const val KEYCODE_APOSTROPHE = 75
    const val KEYCODE_SLASH = 76
    const val KEYCODE_MENU = 82
    const val KEYCODE_PAGE_UP = 92
    const val KEYCODE_PAGE_DOWN = 93
    const val KEYCODE_ESCAPE = 111
    const val KEYCODE_FORWARD_DEL = 112
    const val KEYCODE_CTRL_LEFT = 113
    const val KEYCODE_CTRL_RIGHT = 114
    const val KEYCODE_CAPS_LOCK = 115
    const val KEYCODE_SCROLL_LOCK = 116
    const val KEYCODE_META_LEFT = 117
    const val KEYCODE_META_RIGHT = 118
    const val KEYCODE_SYSRQ = 120
    const val KEYCODE_BREAK = 121
    const val KEYCODE_MOVE_HOME = 122
    const val KEYCODE_MOVE_END = 123
    const val KEYCODE_INSERT = 124
    const val KEYCODE_F1 = 131
    const val KEYCODE_F12 = 142
    const val KEYCODE_NUM_LOCK = 143
    const val KEYCODE_NUMPAD_0 = 144
    const val KEYCODE_NUMPAD_1 = 145
    const val KEYCODE_NUMPAD_9 = 153
    const val KEYCODE_NUMPAD_DIVIDE = 154
    const val KEYCODE_NUMPAD_MULTIPLY = 155
    const val KEYCODE_NUMPAD_SUBTRACT = 156
    const val KEYCODE_NUMPAD_ADD = 157
    const val KEYCODE_NUMPAD_DOT = 158
    const val KEYCODE_NUMPAD_ENTER = 160

    /** Returns the HID keyboard usage for an Android key code, or null if unsupported. */
    fun usageForKeyCode(keyCode: Int): Int? = when {
        keyCode in KEYCODE_A..KEYCODE_Z -> Hid.USAGE_A + (keyCode - KEYCODE_A)
        keyCode in KEYCODE_1..KEYCODE_9 -> Hid.USAGE_1 + (keyCode - KEYCODE_1)
        keyCode == KEYCODE_0 -> Hid.USAGE_0
        keyCode == KEYCODE_ENTER -> Hid.USAGE_ENTER
        keyCode == KEYCODE_ESCAPE -> Hid.USAGE_ESCAPE
        keyCode == KEYCODE_DEL -> Hid.USAGE_BACKSPACE
        keyCode == KEYCODE_TAB -> Hid.USAGE_TAB
        keyCode == KEYCODE_SPACE -> Hid.USAGE_SPACE
        keyCode == KEYCODE_MINUS -> 0x2D
        keyCode == KEYCODE_EQUALS -> 0x2E
        keyCode == KEYCODE_LEFT_BRACKET -> 0x2F
        keyCode == KEYCODE_RIGHT_BRACKET -> 0x30
        keyCode == KEYCODE_BACKSLASH -> 0x31
        keyCode == KEYCODE_SEMICOLON -> 0x33
        keyCode == KEYCODE_APOSTROPHE -> 0x34
        keyCode == KEYCODE_GRAVE -> 0x35
        keyCode == KEYCODE_COMMA -> 0x36
        keyCode == KEYCODE_PERIOD -> 0x37
        keyCode == KEYCODE_SLASH -> 0x38
        keyCode == KEYCODE_CAPS_LOCK -> Hid.USAGE_CAPS_LOCK
        keyCode in KEYCODE_F1..KEYCODE_F12 -> Hid.USAGE_F1 + (keyCode - KEYCODE_F1)
        keyCode == KEYCODE_SYSRQ -> 0x46
        keyCode == KEYCODE_SCROLL_LOCK -> 0x47
        keyCode == KEYCODE_BREAK -> 0x48
        keyCode == KEYCODE_INSERT -> 0x49
        keyCode == KEYCODE_MOVE_HOME -> 0x4A
        keyCode == KEYCODE_PAGE_UP -> 0x4B
        keyCode == KEYCODE_FORWARD_DEL -> 0x4C
        keyCode == KEYCODE_MOVE_END -> 0x4D
        keyCode == KEYCODE_PAGE_DOWN -> 0x4E
        keyCode == KEYCODE_DPAD_RIGHT -> 0x4F
        keyCode == KEYCODE_DPAD_LEFT -> 0x50
        keyCode == KEYCODE_DPAD_DOWN -> 0x51
        keyCode == KEYCODE_DPAD_UP -> 0x52
        keyCode == KEYCODE_NUM_LOCK -> 0x53
        keyCode == KEYCODE_NUMPAD_DIVIDE -> 0x54
        keyCode == KEYCODE_NUMPAD_MULTIPLY -> 0x55
        keyCode == KEYCODE_NUMPAD_SUBTRACT -> 0x56
        keyCode == KEYCODE_NUMPAD_ADD -> 0x57
        keyCode == KEYCODE_NUMPAD_ENTER -> 0x58
        keyCode in KEYCODE_NUMPAD_1..KEYCODE_NUMPAD_9 -> 0x59 + (keyCode - KEYCODE_NUMPAD_1)
        keyCode == KEYCODE_NUMPAD_0 -> 0x62
        keyCode == KEYCODE_NUMPAD_DOT -> 0x63
        keyCode == KEYCODE_MENU -> 0x65
        keyCode == KEYCODE_CTRL_LEFT -> Hid.USAGE_LCTRL
        keyCode == KEYCODE_SHIFT_LEFT -> Hid.USAGE_LSHIFT
        keyCode == KEYCODE_ALT_LEFT -> Hid.USAGE_LALT
        keyCode == KEYCODE_META_LEFT -> Hid.USAGE_LGUI
        keyCode == KEYCODE_CTRL_RIGHT -> Hid.USAGE_RCTRL
        keyCode == KEYCODE_SHIFT_RIGHT -> Hid.USAGE_RSHIFT
        keyCode == KEYCODE_ALT_RIGHT -> Hid.USAGE_RALT
        keyCode == KEYCODE_META_RIGHT -> Hid.USAGE_RGUI
        else -> null
    }

    /** AOSP key code names, for the keyboard tester display. */
    fun androidKeyName(keyCode: Int): String {
        val usage = usageForKeyCode(keyCode)
        if (usage != null && usage != Hid.USAGE_LGUI && usage != Hid.USAGE_RGUI) return HidUsageNames.name(usage)
        return when (keyCode) {
            KEYCODE_META_LEFT -> "LWin"
            KEYCODE_META_RIGHT -> "RWin"
            3 -> "Home"
            4 -> "Back"
            24, 25 -> "Volume"
            26 -> "Power"
            82 -> "Menu"
            84 -> "Search"
            85 -> "Media Play/Pause"
            87 -> "Media Next"
            88 -> "Media Previous"
            90 -> "Media Fast Forward"
            89 -> "Media Rewind"
            91 -> "Mute"
            96 -> "Button A"
            97 -> "Button B"
            98 -> "Button C"
            99 -> "Button X"
            100 -> "Button Y"
            101 -> "Button Z"
            102 -> "Button L1"
            103 -> "Button R1"
            104 -> "Button L2"
            105 -> "Button R2"
            106 -> "Button Thumb L"
            107 -> "Button Thumb R"
            108 -> "Button Start"
            109 -> "Button Select"
            110 -> "Button Mode"
            else -> "Key $keyCode"
        }
    }
}

/** Pressed-key state for the fallback system input path (Activity or accessibility key events). */
class SystemKeySource {
    private val pressed = LinkedHashSet<Int>()

    /** Keys that did not fit in the six key slots of the last report. */
    var overflowKeys = 0; private set

    /**
     * Applies one Android key event. Returns a new boot-format report when the
     * state changed, or null for repeats, unknown keys, and other actions.
     */
    fun onKey(keyCode: Int, action: Int, repeatCount: Int): ByteArray? {
        if (action != AndroidKeyMapper.ACTION_DOWN && action != AndroidKeyMapper.ACTION_UP) return null
        val usage = AndroidKeyMapper.usageForKeyCode(keyCode) ?: return null
        if (action == AndroidKeyMapper.ACTION_DOWN) {
            if (repeatCount > 0) return null // held key: state is unchanged
            if (!pressed.add(usage)) return null
        } else {
            if (!pressed.remove(usage)) return null
        }
        return buildReport()
    }

    /** Clears all keys; returns an all-zero report when something was held. */
    fun releaseAll(): ByteArray? {
        if (pressed.isEmpty()) return null
        pressed.clear()
        return buildReport()
    }

    fun report(): ByteArray = buildReport()

    fun heldCount(): Int = pressed.size

    private fun buildReport(): ByteArray {
        val out = ByteArray(Hid.REPORT_SIZE)
        var mods = 0
        var slot = 2
        var overflow = 0
        for (usage in pressed) {
            if (usage in Hid.USAGE_LCTRL..Hid.USAGE_RGUI) {
                mods = mods or (1 shl (usage - Hid.USAGE_LCTRL))
            } else if (slot < Hid.REPORT_SIZE) {
                out[slot++] = usage.toByte()
            } else {
                overflow++
            }
        }
        out[0] = mods.toByte()
        overflowKeys = overflow
        return out
    }
}
