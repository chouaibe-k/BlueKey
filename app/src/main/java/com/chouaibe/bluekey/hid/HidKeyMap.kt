package com.chouaibe.bluekey.hid

/**
 * USB HID Usage IDs (Page 0x07 Keyboard/Keypad and Page 0x0C Consumer)
 * and modifier bitmasks.
 */
object HidKeyMap {
    // Modifier bitmasks
    const val MOD_NONE: Int = 0x00
    const val MOD_LEFT_CTRL: Int = 0x01
    const val MOD_LEFT_SHIFT: Int = 0x02
    const val MOD_LEFT_ALT: Int = 0x04
    const val MOD_LEFT_GUI: Int = 0x08   // Windows / Command key
    const val MOD_RIGHT_CTRL: Int = 0x10
    const val MOD_RIGHT_SHIFT: Int = 0x20
    const val MOD_RIGHT_ALT: Int = 0x40
    const val MOD_RIGHT_GUI: Int = 0x80

    // Common non-printable / control keys (Page 0x07)
    const val KEY_NONE: Int = 0x00
    const val KEY_ENTER: Int = 0x28
    const val KEY_ESC: Int = 0x29
    const val KEY_BACKSPACE: Int = 0x2A
    const val KEY_TAB: Int = 0x2B
    const val KEY_SPACE: Int = 0x2C
    const val KEY_CAPS_LOCK: Int = 0x39

    const val KEY_F1: Int = 0x3A
    const val KEY_F2: Int = 0x3B
    const val KEY_F3: Int = 0x3C
    const val KEY_F4: Int = 0x3D
    const val KEY_F5: Int = 0x3E
    const val KEY_F6: Int = 0x3F
    const val KEY_F7: Int = 0x40
    const val KEY_F8: Int = 0x41
    const val KEY_F9: Int = 0x42
    const val KEY_F10: Int = 0x43
    const val KEY_F11: Int = 0x44
    const val KEY_F12: Int = 0x45

    const val KEY_PRINT_SCREEN: Int = 0x46
    const val KEY_INSERT: Int = 0x49
    const val KEY_HOME: Int = 0x4A
    const val KEY_PAGE_UP: Int = 0x4B
    const val KEY_DELETE: Int = 0x4C
    const val KEY_END: Int = 0x4D
    const val KEY_PAGE_DOWN: Int = 0x4E
    const val KEY_RIGHT: Int = 0x4F
    const val KEY_LEFT: Int = 0x50
    const val KEY_DOWN: Int = 0x51
    const val KEY_UP: Int = 0x52

    // Consumer Control Usage IDs (Page 0x0C)
    const val MEDIA_NEXT: Int = 0x00B5
    const val MEDIA_PREV: Int = 0x00B6
    const val MEDIA_STOP: Int = 0x00B7
    const val MEDIA_PLAY_PAUSE: Int = 0x00CD
    const val MEDIA_MUTE: Int = 0x00E2
    const val MEDIA_VOL_UP: Int = 0x00E9
    const val MEDIA_VOL_DOWN: Int = 0x00EA

    data class KeyStroke(val modifier: Int, val usageId: Int)

    private val charMap: Map<Char, KeyStroke> = buildMap {
        // Lowercase a-z -> 0x04..0x1D
        for (c in 'a'..'z') {
            val code = 0x04 + (c - 'a')
            put(c, KeyStroke(MOD_NONE, code))
            put(c.uppercaseChar(), KeyStroke(MOD_LEFT_SHIFT, code))
        }

        // Digits 1-9 -> 0x1E..0x26, 0 -> 0x27
        val shiftedDigits = ")!@#$%^&*("
        put('0', KeyStroke(MOD_NONE, 0x27))
        put(')', KeyStroke(MOD_LEFT_SHIFT, 0x27))
        for (i in 1..9) {
            val digitChar = ('0' + i)
            val code = 0x1E + (i - 1)
            put(digitChar, KeyStroke(MOD_NONE, code))
            put(shiftedDigits[i], KeyStroke(MOD_LEFT_SHIFT, code))
        }

        // Whitespace & control
        put(' ', KeyStroke(MOD_NONE, KEY_SPACE))
        put('\n', KeyStroke(MOD_NONE, KEY_ENTER))
        put('\r', KeyStroke(MOD_NONE, KEY_ENTER))
        put('\t', KeyStroke(MOD_NONE, KEY_TAB))

        // Punctuation (US QWERTY)
        put('-', KeyStroke(MOD_NONE, 0x2D))
        put('_', KeyStroke(MOD_LEFT_SHIFT, 0x2D))
        put('=', KeyStroke(MOD_NONE, 0x2E))
        put('+', KeyStroke(MOD_LEFT_SHIFT, 0x2E))
        put('[', KeyStroke(MOD_NONE, 0x2F))
        put('{', KeyStroke(MOD_LEFT_SHIFT, 0x2F))
        put(']', KeyStroke(MOD_NONE, 0x30))
        put('}', KeyStroke(MOD_LEFT_SHIFT, 0x30))
        put('\\', KeyStroke(MOD_NONE, 0x31))
        put('|', KeyStroke(MOD_LEFT_SHIFT, 0x31))
        put(';', KeyStroke(MOD_NONE, 0x33))
        put(':', KeyStroke(MOD_LEFT_SHIFT, 0x33))
        put('\'', KeyStroke(MOD_NONE, 0x34))
        put('"', KeyStroke(MOD_LEFT_SHIFT, 0x34))
        put('`', KeyStroke(MOD_NONE, 0x35))
        put('~', KeyStroke(MOD_LEFT_SHIFT, 0x35))
        put(',', KeyStroke(MOD_NONE, 0x36))
        put('<', KeyStroke(MOD_LEFT_SHIFT, 0x36))
        put('.', KeyStroke(MOD_NONE, 0x37))
        put('>', KeyStroke(MOD_LEFT_SHIFT, 0x37))
        put('/', KeyStroke(MOD_NONE, 0x38))
        put('?', KeyStroke(MOD_LEFT_SHIFT, 0x38))
    }

    fun fromChar(c: Char): KeyStroke? = charMap[c]
}
