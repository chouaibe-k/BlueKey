package com.chouaibe.bluekey.ui

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.chouaibe.bluekey.R
import com.chouaibe.bluekey.hid.HidKeyMap

class KeyboardBuilder(
    private val context: Context,
    private val onKeyTap: (modifier: Int, usageId: Int) -> Unit,
    private val onConsumerTap: (usageId: Int) -> Unit,
    private val onComboTap: (modifier: Int, usageId: Int) -> Unit
) {

    enum class Mode {
        QWERTY,
        FN_NAV,
        MEDIA_MACROS
    }

    var shiftLatched = false
        private set
    var ctrlLatched = false
        private set
    var altLatched = false
        private set
    var winLatched = false
        private set

    private var currentMode = Mode.QWERTY
    private var containerRef: LinearLayout? = null

    private fun currentModifierMask(): Int {
        var mask = 0
        if (ctrlLatched) mask = mask or HidKeyMap.MOD_LEFT_CTRL
        if (shiftLatched) mask = mask or HidKeyMap.MOD_LEFT_SHIFT
        if (altLatched) mask = mask or HidKeyMap.MOD_LEFT_ALT
        if (winLatched) mask = mask or HidKeyMap.MOD_LEFT_GUI
        return mask
    }

    private fun clearOneShotModifiers() {
        var changed = false
        if (shiftLatched) { shiftLatched = false; changed = true }
        if (ctrlLatched) { ctrlLatched = false; changed = true }
        if (altLatched) { altLatched = false; changed = true }
        if (winLatched) { winLatched = false; changed = true }
        if (changed) {
            containerRef?.let { render(it, currentMode) }
        }
    }

    fun render(container: LinearLayout, mode: Mode) {
        containerRef = container
        currentMode = mode
        container.removeAllViews()

        when (mode) {
            Mode.QWERTY -> renderQwerty(container)
            Mode.FN_NAV -> renderFnNav(container)
            Mode.MEDIA_MACROS -> renderMediaMacros(container)
        }
    }

    private fun renderQwerty(container: LinearLayout) {
        // Row 0: Esc, Tab, 1..0 or !..)
        val numLabels = if (shiftLatched) {
            listOf("!", "@", "#", "$", "%", "^", "&", "*", "(", ")")
        } else {
            listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        }
        val numCodes = listOf(0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27)
        container.addView(buildRow { row ->
            numLabels.forEachIndexed { idx, label ->
                row.addView(createKeyButton(label, weight = 1f) {
                    val mod = currentModifierMask()
                    onKeyTap(mod, numCodes[idx])
                    clearOneShotModifiers()
                })
            }
        })

        // Row 1: Q W E R T Y U I O P
        val row1 = "QWERTYUIOP"
        container.addView(buildRow { row ->
            row1.forEach { ch ->
                val label = if (shiftLatched) ch.toString() else ch.lowercaseChar().toString()
                val stroke = HidKeyMap.fromChar(ch.lowercaseChar())!!
                row.addView(createKeyButton(label, weight = 1f) {
                    val mod = currentModifierMask()
                    onKeyTap(mod, stroke.usageId)
                    clearOneShotModifiers()
                })
            }
        })

        // Row 2: A S D F G H J K L + Backspace
        val row2 = "ASDFGHJKL"
        container.addView(buildRow { row ->
            row2.forEach { ch ->
                val label = if (shiftLatched) ch.toString() else ch.lowercaseChar().toString()
                val stroke = HidKeyMap.fromChar(ch.lowercaseChar())!!
                row.addView(createKeyButton(label, weight = 1f) {
                    val mod = currentModifierMask()
                    onKeyTap(mod, stroke.usageId)
                    clearOneShotModifiers()
                })
            }
            row.addView(createKeyButton("⌫", weight = 1.4f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_BACKSPACE)
                clearOneShotModifiers()
            })
        })

        // Row 3: Shift + Z X C V B N M , . + Enter
        val row3 = "ZXCVBNM"
        container.addView(buildRow { row ->
            row.addView(createKeyButton("⇧", weight = 1.4f, isSpecial = true, isActive = shiftLatched) {
                shiftLatched = !shiftLatched
                render(container, Mode.QWERTY)
            })
            row3.forEach { ch ->
                val label = if (shiftLatched) ch.toString() else ch.lowercaseChar().toString()
                val stroke = HidKeyMap.fromChar(ch.lowercaseChar())!!
                row.addView(createKeyButton(label, weight = 1f) {
                    val mod = currentModifierMask()
                    onKeyTap(mod, stroke.usageId)
                    clearOneShotModifiers()
                })
            }
            val commaLabel = if (shiftLatched) "<" else ","
            val dotLabel = if (shiftLatched) ">" else "."
            row.addView(createKeyButton(commaLabel, weight = 0.9f) {
                onKeyTap(currentModifierMask(), 0x36)
                clearOneShotModifiers()
            })
            row.addView(createKeyButton(dotLabel, weight = 0.9f) {
                onKeyTap(currentModifierMask(), 0x37)
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("⏎", weight = 1.5f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_ENTER)
                clearOneShotModifiers()
            })
        })

        // Row 4: Symbols / Quick Punctuation: - = [ ] \ ; ' / `
        val symLabels = if (shiftLatched) {
            listOf("_", "+", "{", "}", "|", ":", "\"", "?", "~")
        } else {
            listOf("-", "=", "[", "]", "\\", ";", "'", "/", "`")
        }
        val symCodes = listOf(0x2D, 0x2E, 0x2F, 0x30, 0x31, 0x33, 0x34, 0x38, 0x35)
        container.addView(buildRow { row ->
            symLabels.forEachIndexed { idx, label ->
                row.addView(createKeyButton(label, weight = 1f, isSpecial = true) {
                    onKeyTap(currentModifierMask(), symCodes[idx])
                    clearOneShotModifiers()
                })
            }
        })

        // Row 5: Bottom Modifiers + Space + Arrows
        container.addView(buildRow { row ->
            row.addView(createKeyButton("Ctrl", weight = 1.15f, isSpecial = true, isActive = ctrlLatched) {
                ctrlLatched = !ctrlLatched
                render(container, Mode.QWERTY)
            })
            row.addView(createKeyButton("Win", weight = 1.1f, isSpecial = true, isActive = winLatched) {
                winLatched = !winLatched
                render(container, Mode.QWERTY)
            })
            row.addView(createKeyButton("Alt", weight = 1.1f, isSpecial = true, isActive = altLatched) {
                altLatched = !altLatched
                render(container, Mode.QWERTY)
            })
            row.addView(createKeyButton("Space", weight = 3.2f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_SPACE)
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("Tab", weight = 1.1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_TAB)
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("Esc", weight = 1.1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_ESC)
                clearOneShotModifiers()
            })
        })
    }

    private fun renderFnNav(container: LinearLayout) {
        // Row 1: F1 - F6
        container.addView(buildRow { row ->
            for (i in 1..6) {
                val code = HidKeyMap.KEY_F1 + (i - 1)
                row.addView(createKeyButton("F$i", weight = 1f) {
                    onKeyTap(currentModifierMask(), code)
                    clearOneShotModifiers()
                })
            }
        })
        // Row 2: F7 - F12
        container.addView(buildRow { row ->
            for (i in 7..12) {
                val code = HidKeyMap.KEY_F1 + (i - 1)
                row.addView(createKeyButton("F$i", weight = 1f) {
                    onKeyTap(currentModifierMask(), code)
                    clearOneShotModifiers()
                })
            }
        })
        // Row 3: Esc, Ins, Home, PgUp, PrtSc
        container.addView(buildRow { row ->
            row.addView(createKeyButton("Esc", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_ESC)
            })
            row.addView(createKeyButton("Ins", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_INSERT)
            })
            row.addView(createKeyButton("Home", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_HOME)
            })
            row.addView(createKeyButton("PgUp", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_PAGE_UP)
            })
            row.addView(createKeyButton("PrtSc", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_PRINT_SCREEN)
            })
        })
        // Row 4: Tab, Del, End, PgDn, Caps
        container.addView(buildRow { row ->
            row.addView(createKeyButton("Tab", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_TAB)
            })
            row.addView(createKeyButton("Del", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_DELETE)
            })
            row.addView(createKeyButton("End", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_END)
            })
            row.addView(createKeyButton("PgDn", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_PAGE_DOWN)
            })
            row.addView(createKeyButton("Caps", weight = 1f, isSpecial = true) {
                onKeyTap(HidKeyMap.MOD_NONE, HidKeyMap.KEY_CAPS_LOCK)
            })
        })
        // Row 5: Up Arrow centered
        container.addView(buildRow { row ->
            row.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            })
            row.addView(createKeyButton("▲", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_UP)
            })
            row.addView(View(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            })
        })
        // Row 6: Left, Down, Right
        container.addView(buildRow { row ->
            row.addView(createKeyButton("◀", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_LEFT)
            })
            row.addView(createKeyButton("▼", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_DOWN)
            })
            row.addView(createKeyButton("▶", weight = 1f, isSpecial = true) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_RIGHT)
            })
        })
    }

    private fun renderMediaMacros(container: LinearLayout) {
        // Row 1: Volume Controls
        container.addView(buildRow { row ->
            row.addView(createKeyButton("Vol −", weight = 1f, isSpecial = true) {
                onConsumerTap(HidKeyMap.MEDIA_VOL_DOWN)
            })
            row.addView(createKeyButton("Mute", weight = 1f, isSpecial = true) {
                onConsumerTap(HidKeyMap.MEDIA_MUTE)
            })
            row.addView(createKeyButton("Vol +", weight = 1f, isSpecial = true) {
                onConsumerTap(HidKeyMap.MEDIA_VOL_UP)
            })
        })

        // Row 2: Playback Controls
        container.addView(buildRow { row ->
            row.addView(createKeyButton("⏮ Prev", weight = 1f, isSpecial = true) {
                onConsumerTap(HidKeyMap.MEDIA_PREV)
            })
            row.addView(createKeyButton("⏯ Play/Pause", weight = 1.4f, isSpecial = true) {
                onConsumerTap(HidKeyMap.MEDIA_PLAY_PAUSE)
            })
            row.addView(createKeyButton("Next ⏭", weight = 1f, isSpecial = true) {
                onConsumerTap(HidKeyMap.MEDIA_NEXT)
            })
        })

        // Row 3: Common Edit Shortcuts
        container.addView(buildRow { row ->
            row.addView(createKeyButton("Ctrl+C\nCopy", weight = 1f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL, 0x06) // C
            })
            row.addView(createKeyButton("Ctrl+V\nPaste", weight = 1f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL, 0x19) // V
            })
            row.addView(createKeyButton("Ctrl+X\nCut", weight = 1f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL, 0x1B) // X
            })
            row.addView(createKeyButton("Ctrl+Z\nUndo", weight = 1f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL, 0x1D) // Z
            })
        })

        // Row 4: Window & Selection Shortcuts
        container.addView(buildRow { row ->
            row.addView(createKeyButton("Ctrl+A\nSelect All", weight = 1f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL, 0x04) // A
            })
            row.addView(createKeyButton("Alt+Tab\nSwitch", weight = 1f) {
                onComboTap(HidKeyMap.MOD_LEFT_ALT, HidKeyMap.KEY_TAB)
            })
            row.addView(createKeyButton("Win+D\nDesktop", weight = 1f) {
                onComboTap(HidKeyMap.MOD_LEFT_GUI, 0x07) // D
            })
            row.addView(createKeyButton("Alt+F4\nClose", weight = 1f) {
                onComboTap(HidKeyMap.MOD_LEFT_ALT, HidKeyMap.KEY_F4)
            })
        })

        // Row 5: System Shortcuts
        container.addView(buildRow { row ->
            row.addView(createKeyButton("Win+L\nLock PC", weight = 1f, isSpecial = true) {
                onComboTap(HidKeyMap.MOD_LEFT_GUI, 0x0F) // L
            })
            row.addView(createKeyButton("Ctrl+Shift+Esc\nTask Mgr", weight = 1.3f, isSpecial = true) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL or HidKeyMap.MOD_LEFT_SHIFT, HidKeyMap.KEY_ESC)
            })
        })
    }

    private fun buildRow(populate: (LinearLayout) -> Unit): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            ).apply {
                setMargins(0, dp(3), 0, dp(3))
            }
        }
        populate(row)
        return row
    }

    private fun createKeyButton(
        label: String,
        weight: Float,
        isSpecial: Boolean = false,
        isActive: Boolean = false,
        onClick: () -> Unit
    ): TextView {
        val normalColor = when {
            isActive -> ContextCompat.getColor(context, R.color.key_accent)
            isSpecial -> ContextCompat.getColor(context, R.color.key_special)
            else -> ContextCompat.getColor(context, R.color.key_normal)
        }
        val pressedColor = ContextCompat.getColor(context, R.color.key_pressed)
        val textColor = if (isActive) {
            ContextCompat.getColor(context, R.color.bg_dark)
        } else {
            ContextCompat.getColor(context, R.color.text_primary)
        }

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(8).toFloat()
            setColor(normalColor)
            if (isActive) {
                setStroke(dp(1), Color.WHITE)
            }
        }

        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, if (label.contains("\n")) 12f else 15f)
            isAllCaps = false
            background = bg
            layoutParams = LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.MATCH_PARENT,
                weight
            ).apply {
                setMargins(dp(2), 0, dp(2), 0)
            }

            setOnTouchListener { v, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        bg.setColor(pressedColor)
                        v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        bg.setColor(normalColor)
                        onClick()
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        bg.setColor(normalColor)
                        true
                    }
                    else -> false
                }
            }
        }
    }

    private fun dp(value: Int): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            context.resources.displayMetrics
        ).toInt()
    }
}
