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
    private val onKeyTap: (modifier: Int, usageId: Int, previewLabel: String?) -> Unit,
    private val onConsumerTap: (usageId: Int) -> Unit,
    private val onComboTap: (modifier: Int, usageId: Int, previewLabel: String?) -> Unit
) {

    enum class Mode {
        QWERTY,
        SYMBOLS,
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

    private fun isLandscape(): Boolean {
        return context.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
    }

    private fun rowHeight(portraitDp: Int, landscapeDp: Int): Int {
        return if (isLandscape()) landscapeDp else portraitDp
    }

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
            Mode.SYMBOLS -> renderSymbols(container)
            Mode.FN_NAV -> renderFnNav(container)
            Mode.MEDIA_MACROS -> renderMediaMacros(container)
        }
    }

    private fun renderModifierStrip(container: LinearLayout) {
        // Compact PC modifier + arrow strip above the Gboard-style keyboard
        container.addView(buildRow(heightDp = rowHeight(36, 30)) { row ->
            row.addView(createKeyButton("Ctrl", weight = 1.1f, isSpecial = true, isActive = ctrlLatched, fontSizeSp = 12f) {
                ctrlLatched = !ctrlLatched
                render(container, currentMode)
            })
            row.addView(createKeyButton("Win", weight = 1.0f, isSpecial = true, isActive = winLatched, fontSizeSp = 12f) {
                winLatched = !winLatched
                render(container, currentMode)
            })
            row.addView(createKeyButton("Alt", weight = 1.0f, isSpecial = true, isActive = altLatched, fontSizeSp = 12f) {
                altLatched = !altLatched
                render(container, currentMode)
            })
            row.addView(createKeyButton("Tab", weight = 1.0f, isSpecial = true, fontSizeSp = 12f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_TAB, "\t")
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("Esc", weight = 1.0f, isSpecial = true, fontSizeSp = 12f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_ESC, null)
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("◀", weight = 0.85f, isSpecial = true, fontSizeSp = 12f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_LEFT, null)
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("▲", weight = 0.85f, isSpecial = true, fontSizeSp = 12f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_UP, null)
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("▼", weight = 0.85f, isSpecial = true, fontSizeSp = 12f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_DOWN, null)
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("▶", weight = 0.85f, isSpecial = true, fontSizeSp = 12f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_RIGHT, null)
                clearOneShotModifiers()
            })
        })
    }

    private fun renderQwerty(container: LinearLayout) {
        renderModifierStrip(container)

        // Row 1: 1 2 3 4 5 6 7 8 9 0 (Gboard style)
        val numCodes = listOf(0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27)
        val numLabels = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        container.addView(buildRow(heightDp = rowHeight(46, 36)) { row ->
            numLabels.forEachIndexed { idx, label ->
                row.addView(createKeyButton(label, weight = 1f, fontSizeSp = 18f) {
                    onKeyTap(currentModifierMask(), numCodes[idx], label)
                    clearOneShotModifiers()
                })
            }
        })

        // Row 2: Q W E R T Y U I O P
        val row1 = "QWERTYUIOP"
        container.addView(buildRow(heightDp = rowHeight(50, 38)) { row ->
            row1.forEach { ch ->
                val label = if (shiftLatched) ch.toString() else ch.lowercaseChar().toString()
                val stroke = HidKeyMap.fromChar(ch.lowercaseChar())!!
                row.addView(createKeyButton(label, weight = 1f, fontSizeSp = 20f) {
                    onKeyTap(currentModifierMask(), stroke.usageId, label)
                    clearOneShotModifiers()
                })
            }
        })

        // Row 3: A S D F G H J K L (inset 0.5f on each side like Gboard)
        val row2 = "ASDFGHJKL"
        container.addView(buildRow(heightDp = rowHeight(50, 38)) { row ->
            row.addView(spacer(0.5f))
            row2.forEach { ch ->
                val label = if (shiftLatched) ch.toString() else ch.lowercaseChar().toString()
                val stroke = HidKeyMap.fromChar(ch.lowercaseChar())!!
                row.addView(createKeyButton(label, weight = 1f, fontSizeSp = 20f) {
                    onKeyTap(currentModifierMask(), stroke.usageId, label)
                    clearOneShotModifiers()
                })
            }
            row.addView(spacer(0.5f))
        })

        // Row 4: Shift (1.5f) + Z X C V B N M + Backspace (1.5f)
        val row3 = "ZXCVBNM"
        container.addView(buildRow(heightDp = rowHeight(50, 38)) { row ->
            row.addView(createKeyButton("⇧", weight = 1.5f, isSpecial = true, isActive = shiftLatched, fontSizeSp = 20f) {
                shiftLatched = !shiftLatched
                render(container, Mode.QWERTY)
            })
            row3.forEach { ch ->
                val label = if (shiftLatched) ch.toString() else ch.lowercaseChar().toString()
                val stroke = HidKeyMap.fromChar(ch.lowercaseChar())!!
                row.addView(createKeyButton(label, weight = 1f, fontSizeSp = 20f) {
                    onKeyTap(currentModifierMask(), stroke.usageId, label)
                    clearOneShotModifiers()
                })
            }
            row.addView(createKeyButton("⌫", weight = 1.5f, isSpecial = true, fontSizeSp = 19f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_BACKSPACE, "\b")
                clearOneShotModifiers()
            })
        })

        // Row 5: ?123 | , | Space | . | Enter (Gboard bottom row!)
        container.addView(buildRow(heightDp = rowHeight(50, 38)) { row ->
            row.addView(createKeyButton("?123", weight = 1.5f, isSpecial = true, fontSizeSp = 14f) {
                render(container, Mode.SYMBOLS)
            })
            row.addView(createKeyButton(",", weight = 1f, isSpecial = true, fontSizeSp = 20f) {
                onKeyTap(currentModifierMask(), 0x36, ",")
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("Space", weight = 4.2f, fontSizeSp = 14f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_SPACE, " ")
                clearOneShotModifiers()
            })
            row.addView(createKeyButton(".", weight = 1f, isSpecial = true, fontSizeSp = 20f) {
                onKeyTap(currentModifierMask(), 0x37, ".")
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("⏎", weight = 1.6f, isSpecial = true, isAccentAction = true, fontSizeSp = 20f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_ENTER, "\n")
                clearOneShotModifiers()
            })
        })
    }

    private fun renderSymbols(container: LinearLayout) {
        renderModifierStrip(container)

        // Row 1: 1-0
        val numCodes = listOf(0x1E, 0x1F, 0x20, 0x21, 0x22, 0x23, 0x24, 0x25, 0x26, 0x27)
        val numLabels = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        container.addView(buildRow(heightDp = rowHeight(46, 36)) { row ->
            numLabels.forEachIndexed { idx, label ->
                row.addView(createKeyButton(label, weight = 1f, fontSizeSp = 18f) {
                    onKeyTap(currentModifierMask(), numCodes[idx], label)
                    clearOneShotModifiers()
                })
            }
        })

        // Row 2: @ # $ _ & - + ( ) /
        val symRow2 = listOf(
            "@" to HidKeyMap.fromChar('@')!!,
            "#" to HidKeyMap.fromChar('#')!!,
            "$" to HidKeyMap.fromChar('$')!!,
            "_" to HidKeyMap.fromChar('_')!!,
            "&" to HidKeyMap.fromChar('&')!!,
            "-" to HidKeyMap.fromChar('-')!!,
            "+" to HidKeyMap.fromChar('+')!!,
            "(" to HidKeyMap.fromChar('(')!!,
            ")" to HidKeyMap.fromChar(')')!!,
            "/" to HidKeyMap.fromChar('/')!!
        )
        container.addView(buildRow(heightDp = rowHeight(50, 38)) { row ->
            symRow2.forEach { (lbl, stroke) ->
                row.addView(createKeyButton(lbl, weight = 1f, fontSizeSp = 18f) {
                    onKeyTap(currentModifierMask() or stroke.modifier, stroke.usageId, lbl)
                    clearOneShotModifiers()
                })
            }
        })

        // Row 3: * " ' : ; ! ? = % \
        val symRow3 = listOf(
            "*" to HidKeyMap.fromChar('*')!!,
            "\"" to HidKeyMap.fromChar('"')!!,
            "'" to HidKeyMap.fromChar('\'')!!,
            ":" to HidKeyMap.fromChar(':')!!,
            ";" to HidKeyMap.fromChar(';')!!,
            "!" to HidKeyMap.fromChar('!')!!,
            "?" to HidKeyMap.fromChar('?')!!,
            "=" to HidKeyMap.fromChar('=')!!,
            "%" to HidKeyMap.fromChar('%')!!,
            "\\" to HidKeyMap.fromChar('\\')!!
        )
        container.addView(buildRow(heightDp = rowHeight(50, 38)) { row ->
            symRow3.forEach { (lbl, stroke) ->
                row.addView(createKeyButton(lbl, weight = 1f, fontSizeSp = 18f) {
                    onKeyTap(currentModifierMask() or stroke.modifier, stroke.usageId, lbl)
                    clearOneShotModifiers()
                })
            }
        })

        // Row 4: ~ ` [ ] { } < > ^ + Backspace
        val symRow4 = listOf(
            "~" to HidKeyMap.fromChar('~')!!,
            "`" to HidKeyMap.fromChar('`')!!,
            "[" to HidKeyMap.fromChar('[')!!,
            "]" to HidKeyMap.fromChar(']')!!,
            "{" to HidKeyMap.fromChar('{')!!,
            "}" to HidKeyMap.fromChar('}')!!,
            "<" to HidKeyMap.fromChar('<')!!,
            ">" to HidKeyMap.fromChar('>')!!,
            "^" to HidKeyMap.fromChar('^')!!
        )
        container.addView(buildRow(heightDp = rowHeight(50, 38)) { row ->
            symRow4.forEach { (lbl, stroke) ->
                row.addView(createKeyButton(lbl, weight = 1f, fontSizeSp = 17f) {
                    onKeyTap(currentModifierMask() or stroke.modifier, stroke.usageId, lbl)
                    clearOneShotModifiers()
                })
            }
            row.addView(createKeyButton("⌫", weight = 1.5f, isSpecial = true, fontSizeSp = 19f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_BACKSPACE, "\b")
                clearOneShotModifiers()
            })
        })

        // Row 5: ABC | , | Space | . | Enter
        container.addView(buildRow(heightDp = rowHeight(50, 38)) { row ->
            row.addView(createKeyButton("ABC", weight = 1.5f, isSpecial = true, fontSizeSp = 14f) {
                render(container, Mode.QWERTY)
            })
            row.addView(createKeyButton(",", weight = 1f, isSpecial = true, fontSizeSp = 20f) {
                onKeyTap(currentModifierMask(), 0x36, ",")
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("Space", weight = 4.2f, fontSizeSp = 14f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_SPACE, " ")
                clearOneShotModifiers()
            })
            row.addView(createKeyButton(".", weight = 1f, isSpecial = true, fontSizeSp = 20f) {
                onKeyTap(currentModifierMask(), 0x37, ".")
                clearOneShotModifiers()
            })
            row.addView(createKeyButton("⏎", weight = 1.6f, isSpecial = true, isAccentAction = true, fontSizeSp = 20f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_ENTER, "\n")
                clearOneShotModifiers()
            })
        })
    }

    private fun renderFnNav(container: LinearLayout) {
        container.addView(buildRow(heightDp = rowHeight(48, 36)) { row ->
            for (i in 1..6) {
                val code = HidKeyMap.KEY_F1 + (i - 1)
                row.addView(createKeyButton("F$i", weight = 1f, fontSizeSp = 14f) {
                    onKeyTap(currentModifierMask(), code, null)
                    clearOneShotModifiers()
                })
            }
        })
        container.addView(buildRow(heightDp = rowHeight(48, 36)) { row ->
            for (i in 7..12) {
                val code = HidKeyMap.KEY_F1 + (i - 1)
                row.addView(createKeyButton("F$i", weight = 1f, fontSizeSp = 14f) {
                    onKeyTap(currentModifierMask(), code, null)
                    clearOneShotModifiers()
                })
            }
        })
        container.addView(buildRow(heightDp = rowHeight(48, 36)) { row ->
            row.addView(createKeyButton("Esc", weight = 1f, isSpecial = true, fontSizeSp = 13f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_ESC, null)
            })
            row.addView(createKeyButton("Ins", weight = 1f, isSpecial = true, fontSizeSp = 13f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_INSERT, null)
            })
            row.addView(createKeyButton("Home", weight = 1f, isSpecial = true, fontSizeSp = 13f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_HOME, null)
            })
            row.addView(createKeyButton("PgUp", weight = 1f, isSpecial = true, fontSizeSp = 13f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_PAGE_UP, null)
            })
            row.addView(createKeyButton("PrtSc", weight = 1f, isSpecial = true, fontSizeSp = 13f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_PRINT_SCREEN, null)
            })
        })
        container.addView(buildRow(heightDp = rowHeight(48, 36)) { row ->
            row.addView(createKeyButton("Tab", weight = 1f, isSpecial = true, fontSizeSp = 13f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_TAB, "\t")
            })
            row.addView(createKeyButton("Del", weight = 1f, isSpecial = true, fontSizeSp = 13f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_DELETE, null)
            })
            row.addView(createKeyButton("End", weight = 1f, isSpecial = true, fontSizeSp = 13f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_END, null)
            })
            row.addView(createKeyButton("PgDn", weight = 1f, isSpecial = true, fontSizeSp = 13f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_PAGE_DOWN, null)
            })
            row.addView(createKeyButton("Caps", weight = 1f, isSpecial = true, fontSizeSp = 13f) {
                onKeyTap(HidKeyMap.MOD_NONE, HidKeyMap.KEY_CAPS_LOCK, null)
            })
        })
        container.addView(buildRow(heightDp = rowHeight(48, 36)) { row ->
            row.addView(spacer(1f))
            row.addView(createKeyButton("▲", weight = 1f, isSpecial = true, fontSizeSp = 16f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_UP, null)
            })
            row.addView(spacer(1f))
        })
        container.addView(buildRow(heightDp = rowHeight(48, 36)) { row ->
            row.addView(createKeyButton("◀", weight = 1f, isSpecial = true, fontSizeSp = 16f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_LEFT, null)
            })
            row.addView(createKeyButton("▼", weight = 1f, isSpecial = true, fontSizeSp = 16f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_DOWN, null)
            })
            row.addView(createKeyButton("▶", weight = 1f, isSpecial = true, fontSizeSp = 16f) {
                onKeyTap(currentModifierMask(), HidKeyMap.KEY_RIGHT, null)
            })
        })
    }

    private fun renderMediaMacros(container: LinearLayout) {
        container.addView(buildRow(heightDp = rowHeight(50, 38)) { row ->
            row.addView(createKeyButton("Vol −", weight = 1f, isSpecial = true, fontSizeSp = 14f) {
                onConsumerTap(HidKeyMap.MEDIA_VOL_DOWN)
            })
            row.addView(createKeyButton("Mute", weight = 1f, isSpecial = true, fontSizeSp = 14f) {
                onConsumerTap(HidKeyMap.MEDIA_MUTE)
            })
            row.addView(createKeyButton("Vol +", weight = 1f, isSpecial = true, fontSizeSp = 14f) {
                onConsumerTap(HidKeyMap.MEDIA_VOL_UP)
            })
        })
        container.addView(buildRow(heightDp = rowHeight(50, 38)) { row ->
            row.addView(createKeyButton("⏮ Prev", weight = 1f, isSpecial = true, fontSizeSp = 14f) {
                onConsumerTap(HidKeyMap.MEDIA_PREV)
            })
            row.addView(createKeyButton("⏯ Play/Pause", weight = 1.4f, isSpecial = true, fontSizeSp = 14f) {
                onConsumerTap(HidKeyMap.MEDIA_PLAY_PAUSE)
            })
            row.addView(createKeyButton("Next ⏭", weight = 1f, isSpecial = true, fontSizeSp = 14f) {
                onConsumerTap(HidKeyMap.MEDIA_NEXT)
            })
        })
        container.addView(buildRow(heightDp = rowHeight(54, 42)) { row ->
            row.addView(createKeyButton("Ctrl+C\nCopy", weight = 1f, fontSizeSp = 12f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL, 0x06, "[Ctrl+C]")
            })
            row.addView(createKeyButton("Ctrl+V\nPaste", weight = 1f, fontSizeSp = 12f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL, 0x19, "[Ctrl+V]")
            })
            row.addView(createKeyButton("Ctrl+X\nCut", weight = 1f, fontSizeSp = 12f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL, 0x1B, "[Ctrl+X]")
            })
            row.addView(createKeyButton("Ctrl+Z\nUndo", weight = 1f, fontSizeSp = 12f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL, 0x1D, "[Ctrl+Z]")
            })
        })
        container.addView(buildRow(heightDp = rowHeight(54, 42)) { row ->
            row.addView(createKeyButton("Ctrl+A\nSelect All", weight = 1f, fontSizeSp = 12f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL, 0x04, "[Ctrl+A]")
            })
            row.addView(createKeyButton("Alt+Tab\nSwitch", weight = 1f, fontSizeSp = 12f) {
                onComboTap(HidKeyMap.MOD_LEFT_ALT, HidKeyMap.KEY_TAB, "[Alt+Tab]")
            })
            row.addView(createKeyButton("Win+D\nDesktop", weight = 1f, fontSizeSp = 12f) {
                onComboTap(HidKeyMap.MOD_LEFT_GUI, 0x07, "[Win+D]")
            })
            row.addView(createKeyButton("Alt+F4\nClose", weight = 1f, fontSizeSp = 12f) {
                onComboTap(HidKeyMap.MOD_LEFT_ALT, HidKeyMap.KEY_F4, "[Alt+F4]")
            })
        })
        container.addView(buildRow(heightDp = rowHeight(54, 42)) { row ->
            row.addView(createKeyButton("Win+L\nLock PC", weight = 1f, isSpecial = true, fontSizeSp = 12f) {
                onComboTap(HidKeyMap.MOD_LEFT_GUI, 0x0F, "[Win+L]")
            })
            row.addView(createKeyButton("Ctrl+Shift+Esc\nTask Mgr", weight = 1.3f, isSpecial = true, fontSizeSp = 12f) {
                onComboTap(HidKeyMap.MOD_LEFT_CTRL or HidKeyMap.MOD_LEFT_SHIFT, HidKeyMap.KEY_ESC, "[TaskMgr]")
            })
        })
    }

    private fun spacer(weight: Float): View {
        return View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weight)
        }
    }

    private fun buildRow(heightDp: Int, populate: (LinearLayout) -> Unit): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(heightDp)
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
        isAccentAction: Boolean = false,
        fontSizeSp: Float = 16f,
        onClick: () -> Unit
    ): TextView {
        val normalColor = when {
            isActive || isAccentAction -> ContextCompat.getColor(context, R.color.key_accent)
            isSpecial -> ContextCompat.getColor(context, R.color.key_special)
            else -> ContextCompat.getColor(context, R.color.key_normal)
        }
        val pressedColor = ContextCompat.getColor(context, R.color.key_pressed)
        val textColor = if (isActive || isAccentAction) {
            ContextCompat.getColor(context, R.color.bg_dark)
        } else {
            ContextCompat.getColor(context, R.color.text_primary)
        }

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(7).toFloat()
            setColor(normalColor)
            if (isActive) {
                setStroke(dp(1), Color.WHITE)
            }
        }

        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(textColor)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, fontSizeSp)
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
