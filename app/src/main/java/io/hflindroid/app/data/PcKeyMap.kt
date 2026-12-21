package io.hflindroid.app.data

data class PcKeyDef(
    val id: String,
    val label: String,
    val keysym: Int,
    val qmpName: String,
    val category: String
)

object PcKeyMap {
    val allKeys: List<PcKeyDef> = buildList {
        // Letters
        for (c in 'a'..'z') {
            add(PcKeyDef(c.toString(), c.uppercase(), c.code, c.toString(), "Letters"))
        }
        // Digits
        for (c in '0'..'9') {
            add(PcKeyDef(c.toString(), c.toString(), c.code, c.toString(), "Numbers"))
        }
        // Function keys
        for (i in 1..12) {
            add(PcKeyDef("f$i", "F$i", 0xFFBD + i, "f$i", "F-Keys"))
        }
        // Modifiers
        add(PcKeyDef("shift_l", "Shift", 0xFFE1, "shift", "Modifiers"))
        add(PcKeyDef("shift_r", "RShift", 0xFFE2, "shift_r", "Modifiers"))
        add(PcKeyDef("ctrl_l", "Ctrl", 0xFFE3, "ctrl", "Modifiers"))
        add(PcKeyDef("ctrl_r", "RCtrl", 0xFFE4, "ctrl_r", "Modifiers"))
        add(PcKeyDef("alt_l", "Alt", 0xFFE9, "alt", "Modifiers"))
        add(PcKeyDef("alt_r", "RAlt", 0xFFEA, "alt_r", "Modifiers"))
        add(PcKeyDef("super_l", "Win/Super", 0xFFEB, "meta_l", "Modifiers"))
        add(PcKeyDef("caps", "Caps", 0xFFE5, "caps_lock", "Modifiers"))

        // Core & Navigation
        add(PcKeyDef("esc", "ESC", 0xFF1B, "esc", "Nav"))
        add(PcKeyDef("tab", "TAB", 0xFF09, "tab", "Nav"))
        add(PcKeyDef("enter", "ENTER", 0xFF0D, "ret", "Nav"))
        add(PcKeyDef("space", "SPACE", 0x0020, "spc", "Nav"))
        add(PcKeyDef("backspace", "BKSP", 0xFF08, "backspace", "Nav"))
        add(PcKeyDef("delete", "DEL", 0xFFFF, "delete", "Nav"))
        add(PcKeyDef("insert", "INS", 0xFF63, "insert", "Nav"))
        add(PcKeyDef("home", "HOME", 0xFF50, "home", "Nav"))
        add(PcKeyDef("end", "END", 0xFF57, "end", "Nav"))
        add(PcKeyDef("pgup", "PGUP", 0xFF55, "pgup", "Nav"))
        add(PcKeyDef("pgdn", "PGDN", 0xFF56, "pgdn", "Nav"))
        add(PcKeyDef("up", "↑", 0xFF52, "up", "Nav"))
        add(PcKeyDef("down", "↓", 0xFF54, "down", "Nav"))
        add(PcKeyDef("left", "←", 0xFF51, "left", "Nav"))
        add(PcKeyDef("right", "→", 0xFF53, "right", "Nav"))
        add(PcKeyDef("prtsc", "PRTSC", 0xFF61, "print", "Nav"))
        add(PcKeyDef("pause", "PAUSE", 0xFF13, "pause", "Nav"))

        // Symbols
        val syms = listOf(
            Triple("grave", "`", 0x60),
            Triple("minus", "-", 0x2D),
            Triple("equal", "=", 0x3D),
            Triple("bracket_l", "[", 0x5B),
            Triple("bracket_r", "]", 0x5D),
            Triple("backslash", "\\", 0x5C),
            Triple("semicolon", ";", 0x3B),
            Triple("apostrophe", "'", 0x27),
            Triple("comma", ",", 0x2C),
            Triple("period", ".", 0x2E),
            Triple("slash", "/", 0x2F),
            Triple("pipe", "|", 0x7C),
            Triple("tilde", "~", 0x7E)
        )
        val qmpSymMap = mapOf(
            "grave" to "grave_accent",
            "minus" to "minus",
            "equal" to "equal",
            "bracket_l" to "bracket_left",
            "bracket_r" to "bracket_right",
            "backslash" to "backslash",
            "semicolon" to "semicolon",
            "apostrophe" to "apostrophe",
            "comma" to "comma",
            "period" to "dot",
            "slash" to "slash",
            "pipe" to "backslash",
            "tilde" to "grave_accent"
        )
        for ((id, lbl, sym) in syms) {
            add(PcKeyDef(id, lbl, sym, qmpSymMap[id] ?: id, "Symbols"))
        }
    }

    private val byId: Map<String, PcKeyDef> = allKeys.associateBy { it.id }

    fun get(id: String): PcKeyDef? = byId[id.lowercase()]

    fun keysymOf(id: String): Int = byId[id.lowercase()]?.keysym ?: 0

    fun qmpNameOf(id: String): String? = byId[id.lowercase()]?.qmpName

    fun categories(): List<String> = listOf("Letters", "Numbers", "Nav", "Modifiers", "F-Keys", "Symbols")

    fun unicodeToKeysym(ch: Char): Int {
        val code = ch.code
        return when {
            code in 0x20..0x7E -> code
            code == '\n'.code -> 0xFF0D
            code == '\t'.code -> 0xFF09
            code == '\b'.code -> 0xFF08
            else -> 0x01000000 or code
        }
    }

    fun androidKeyCodeToKeysym(keyCode: Int): Int? = when (keyCode) {
        android.view.KeyEvent.KEYCODE_ENTER,
        android.view.KeyEvent.KEYCODE_NUMPAD_ENTER -> 0xFF0D
        android.view.KeyEvent.KEYCODE_DEL -> 0xFF08
        android.view.KeyEvent.KEYCODE_FORWARD_DEL -> 0xFFFF
        android.view.KeyEvent.KEYCODE_TAB -> 0xFF09
        android.view.KeyEvent.KEYCODE_SPACE -> 0x0020
        android.view.KeyEvent.KEYCODE_ESCAPE -> 0xFF1B
        android.view.KeyEvent.KEYCODE_DPAD_UP -> 0xFF52
        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 0xFF54
        android.view.KeyEvent.KEYCODE_DPAD_LEFT -> 0xFF51
        android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 0xFF53
        android.view.KeyEvent.KEYCODE_MOVE_HOME -> 0xFF50
        android.view.KeyEvent.KEYCODE_MOVE_END -> 0xFF57
        android.view.KeyEvent.KEYCODE_PAGE_UP -> 0xFF55
        android.view.KeyEvent.KEYCODE_PAGE_DOWN -> 0xFF56
        android.view.KeyEvent.KEYCODE_INSERT -> 0xFF63
        android.view.KeyEvent.KEYCODE_SHIFT_LEFT -> 0xFFE1
        android.view.KeyEvent.KEYCODE_SHIFT_RIGHT -> 0xFFE2
        android.view.KeyEvent.KEYCODE_CTRL_LEFT -> 0xFFE3
        android.view.KeyEvent.KEYCODE_CTRL_RIGHT -> 0xFFE4
        android.view.KeyEvent.KEYCODE_ALT_LEFT -> 0xFFE9
        android.view.KeyEvent.KEYCODE_ALT_RIGHT -> 0xFFEA
        android.view.KeyEvent.KEYCODE_META_LEFT -> 0xFFEB
        android.view.KeyEvent.KEYCODE_CAPS_LOCK -> 0xFFE5
        // Hardware gamepad buttons mapped sensibly
        android.view.KeyEvent.KEYCODE_BUTTON_A -> 0x0020 // Space / Jump
        android.view.KeyEvent.KEYCODE_BUTTON_B -> 0xFF1B // Esc / Back
        android.view.KeyEvent.KEYCODE_BUTTON_X -> 'e'.code
        android.view.KeyEvent.KEYCODE_BUTTON_Y -> 'r'.code
        android.view.KeyEvent.KEYCODE_BUTTON_L1 -> 'q'.code
        android.view.KeyEvent.KEYCODE_BUTTON_R1 -> 'f'.code
        android.view.KeyEvent.KEYCODE_BUTTON_L2 -> 0xFFE3 // Ctrl
        android.view.KeyEvent.KEYCODE_BUTTON_R2 -> 0xFFE1 // Shift
        android.view.KeyEvent.KEYCODE_BUTTON_START -> 0xFF0D // Enter
        android.view.KeyEvent.KEYCODE_BUTTON_SELECT -> 0xFF09 // Tab
        in android.view.KeyEvent.KEYCODE_F1..android.view.KeyEvent.KEYCODE_F12 ->
            0xFFBE + (keyCode - android.view.KeyEvent.KEYCODE_F1)
        in android.view.KeyEvent.KEYCODE_A..android.view.KeyEvent.KEYCODE_Z ->
            'a'.code + (keyCode - android.view.KeyEvent.KEYCODE_A)
        in android.view.KeyEvent.KEYCODE_0..android.view.KeyEvent.KEYCODE_9 ->
            '0'.code + (keyCode - android.view.KeyEvent.KEYCODE_0)
        else -> null
    }
}
