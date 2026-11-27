package com.mooncrown04.fontplugin

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/**
 * Ekran kanal tuş takımı.
 *
 * Sayi tusu olmayan kumandalar (ornegin Fire TV Stick) icin: yayindayken kumandanin
 * Menü tusuna uzun basilinca acilir. Yon tuslariyla basamaklar secilir, OK ile
 * eklenir, "Git" ile o numarali kanal acilir.
 *
 * Oynaticinin uzerinde kendi penceresinde acilir; odagi kendisi alir, boylece
 * DPAD tuslari kanal degistirmek yerine tus takiminda gezinir.
 */
object ChannelPad {

    private const val GOLD = "#FDB912"
    private const val PANEL = "#10151A"
    private const val CARD = "#1A222A"
    private const val CARD_FOCUS = "#243040"
    private const val TEXT = "#F3F6F8"
    private const val MUTED = "#8FA3B0"
    private const val BORDER = "#33FDB912"
    private const val MAX_DIGITS = 4

    /** Ayni anda iki tus takimi acilmasin. */
    @Volatile
    private var opened = false

    /** Acik panel; activity kapanirken kapatilir (pencere sizintisi/cokme olmasin). */
    @Volatile
    private var current: AlertDialog? = null

    /** Acik paneli kapatir; acik degilse zararsizdir. */
    fun dismiss() {
        val dialog = current
        current = null
        opened = false
        if (dialog != null) runCatching { dialog.dismiss() }
    }

    fun show(activity: Activity, currentNumber: Int?, total: Int?, onJump: (Int) -> Unit) {
        if (opened) return
        opened = true

        val density = activity.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val buffer = StringBuilder()
        // Lambdalardan erisildigi icin null olmayan, sonradan atanan bir degisken.
        lateinit var dialog: AlertDialog

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(12))
            background = rounded(activity, PANEL, BORDER, 20, 1)
        }

        root.addView(
            TextView(activity).apply {
                text = activity.s(Str.CP_TITLE)
                setTextColor(Color.parseColor(GOLD))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
                letterSpacing = 0.1f
                gravity = Gravity.CENTER_HORIZONTAL
            }
        )

        root.addView(
            TextView(activity).apply {
                text = buildString {
                    append(
                        activity.s(
                            Str.CP_NOW,
                            if (currentNumber != null) pad(currentNumber) else "—",
                        )
                    )
                    total?.let { append("  •  " + activity.s(Str.CP_COUNT, it)) }
                }
                setTextColor(Color.parseColor(MUTED))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(2), 0, dp(6))
            }
        )

        val display = TextView(activity).apply {
            setTextColor(Color.parseColor(MUTED))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.create("monospace", Typeface.BOLD)
            letterSpacing = 0.18f
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(0, dp(6), 0, dp(10))
        }
        root.addView(display)

        fun renderDisplay() {
            display.text = if (buffer.isEmpty()) "— — —" else buffer.toString()
            display.setTextColor(Color.parseColor(if (buffer.isEmpty()) MUTED else GOLD))
        }
        renderDisplay()

        fun push(digit: Char) {
            if (buffer.length >= MAX_DIGITS) return
            if (buffer.isEmpty() && digit == '0') return
            buffer.append(digit)
            renderDisplay()
        }

        fun backspace() {
            if (buffer.isNotEmpty()) buffer.deleteCharAt(buffer.length - 1)
            renderDisplay()
        }

        fun jump() {
            val target = buffer.toString().toIntOrNull()
            if (target == null || target <= 0) {
                toast(activity, activity.s(Str.CP_NEED_NUMBER))
                return
            }
            if (total != null && target > total) {
                toast(activity, activity.s(Str.CP_OUT_OF_RANGE, total))
                return
            }
            dialog.dismiss()
            onJump(target)
        }

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf("⌫", "0", activity.s(Str.CP_GO)),
        )

        var firstFocus: View? = null
        rows.forEach { row ->
            val line = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(3), 0, dp(3))
            }
            row.forEach { label ->
                val button = padButton(activity, label) {
                    when (label) {
                        "⌫" -> backspace()
                        activity.s(Str.CP_GO) -> jump()
                        else -> push(label[0])
                    }
                }
                if (firstFocus == null) firstFocus = button
                line.addView(
                    button,
                    LinearLayout.LayoutParams(0, dp(46), 1f).apply {
                        leftMargin = dp(3)
                        rightMargin = dp(3)
                    }
                )
            }
            root.addView(line)
        }

        root.addView(
            padButton(activity, activity.s(Str.CP_CLOSE)) { dialog.dismiss() },
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(42)
            ).apply { topMargin = dp(8) }
        )

        root.addView(
            TextView(activity).apply {
                text = activity.s(Str.CP_HINT)
                setTextColor(Color.parseColor(MUTED))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(0, dp(8), 0, 0)
            }
        )

        val created = runCatching { AlertDialog.Builder(activity).setView(root).create() }
            .getOrNull()
        if (created == null) {
            opened = false
            return
        }
        dialog = created
        current = created

        dialog.setOnDismissListener {
            opened = false
            current = null
        }
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val width = (activity.resources.displayMetrics.widthPixels * 0.46f)
                .roundToInt()
                .coerceAtLeast(dp(300))
            dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            val focusTarget = firstFocus ?: return@setOnShowListener
            focusTarget.post { focusTarget.requestFocus() }
        }

        val shown = runCatching { dialog.show() }.isSuccess
        if (!shown) {
            opened = false
            current = null
        }
    }

    private fun padButton(activity: Activity, label: String, onClick: () -> Unit): Button {
        val textSize = if (label.length > 2) 14f else 21f
        return Button(activity).apply {
            text = label
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, textSize)
            setTextColor(Color.parseColor(TEXT))
            minWidth = 0
            minimumWidth = 0
            minHeight = 0
            minimumHeight = 0
            setPadding(0, 0, 0, 0)
            isFocusable = true
            background = rounded(activity, CARD, BORDER, 12, 1)
            setOnClickListener { onClick() }
            setOnFocusChangeListener { view, hasFocus ->
                view.background = if (hasFocus) {
                    rounded(activity, CARD_FOCUS, GOLD, 12, 2)
                } else {
                    rounded(activity, CARD, BORDER, 12, 1)
                }
                (view as TextView).setTextColor(
                    Color.parseColor(if (hasFocus) "#FFFFFF" else TEXT)
                )
            }
        }
    }

    private fun pad(number: Int): String = number.toString().padStart(3, '0')

    private fun toast(activity: Activity, message: String) {
        runCatching { Toast.makeText(activity, message, Toast.LENGTH_SHORT).show() }
    }

    private fun rounded(
        activity: Activity,
        fill: String,
        stroke: String?,
        radiusDp: Int,
        strokeDp: Int,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(Color.parseColor(fill))
        cornerRadius = radiusDp * activity.resources.displayMetrics.density
        if (stroke != null) {
            setStroke(
                (strokeDp * activity.resources.displayMetrics.density).roundToInt().coerceAtLeast(1),
                Color.parseColor(stroke),
            )
        }
    }
}
