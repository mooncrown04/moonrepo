package com.mooncrown04.fontplugin

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

/**
 * Her kumanda tusu icin ayri ac/kapat, islem ve simge secimi + yeni tus tanitma.
 *
 * TV kumandasi icin tasarlandi: her kart odaklandiginda altin cerceveyle
 * vurgulanir, ustteki durum satiri o an hangi tusun secili oldugunu yazar.
 * XML kullanmaz; koyu, altin vurgulu bir panel cizer.
 *
 * v16: islem listesi profile gore suzulur (video oynarken gezinme islemleri,
 * ana sayfada oynatici islemleri cikmaz), "Orijinal" secenegi eklendi ve
 * kumandadan basilan tus yakalanip yeni tus olarak tanitilabiliyor.
 */
object KeySettingsDialog {

    private const val GOLD = "#FDB912"
    private const val PANEL = "#10151A"
    private const val CARD = "#1A222A"
    private const val CARD_FOCUS = "#243040"
    private const val TEXT = "#F3F6F8"
    private const val MUTED = "#8FA3B0"
    private const val BORDER = "#33FDB912"
    private const val OFF = "#2A343E"
    private const val OFF_ACCENT = "#3B4753"

    /** Tus simgesi olarak secilebilecek hazir simgeler ("" = simge yok). */
    private val ICON_CHOICES = listOf(
        "", "🔴", "🟢", "🟡", "🔵", "⚪", "⚫",
        "⬆️", "⬇️", "⬅️", "➡️", "↩️",
        "⏪", "⏩", "⏯️", "⏮️", "⏭️", "⏹️", "🔁", "🔀",
        "🔍", "⚙️", "🏠", "⭐", "❤️", "🎬", "📺", "📁",
        "🔢", "ℹ️", "☰", "🔊", "🔇", "🌐", "🚫", "✖️", "✅", "📌",
    )

    fun show(context: Context) {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(12))
            background = rounded(context, PANEL, BORDER, 20, 1)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // Tum icerik tek bir kaydirma alanina girer: kartlar eski (genis) boyutunda
        // kalir, panel ekrana sigmadiginda asagi kaydirilir; alttaki dugmeler hep gorunur.
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        val title = TextView(context).apply {
            text = context.s(Str.KS_TITLE)
            setTextColor(Color.parseColor(GOLD))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = 0.08f
        }
        val subtitle = TextView(context).apply {
            text = context.s(Str.KS_SUBTITLE)
            setTextColor(Color.parseColor(MUTED))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(0, dp(4), 0, dp(10))
        }
        content.addView(title)
        content.addView(subtitle)

        // O an odakta olan tus; TV'de "hangi satirdayim" sorusunu yanitlar.
        val status = TextView(context).apply {
            setTextColor(Color.parseColor("#FFE08A"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(context, "#1F2A33", GOLD, 10, 1)
        }
        content.addView(
            status,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        )

        // Gecerli profil: video oynarken veya ana sayfa. Atamalar profillere ayrilir.
        var mode = KeyMode.VIDEO

        fun updateStatus(spec: KeySpec?) {
            if (spec == null) {
                status.text = context.s(Str.KS_STATUS_EMPTY, context.s(mode.label))
                return
            }
            val enabled = RemoteShortcuts.isKeyEnabled(context, spec, mode)
            val icon = RemoteShortcuts.icon(context, spec.code)
            val prefix = if (icon.isEmpty()) "" else "$icon "
            status.text = context.s(
                Str.KS_STATUS,
                context.s(mode.label),
                prefix,
                spec.title(context),
                context.s(RemoteShortcuts.action(context, spec, mode).label),
                context.s(if (enabled) Str.KS_ON else Str.KS_OFF),
            )
        }
        updateStatus(null)

        // ---------------------------------------------------------- profil secimi
        val tabButtons = ArrayList<Button>()
        val tabs = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
        }

        fun renderTabs() {
            tabButtons.forEachIndexed { index, button ->
                val entry = KeyMode.entries[index]
                val selected = entry == mode
                button.text = context.s(entry.label)
                button.setTextColor(
                    when {
                        selected -> Color.BLACK
                        button.hasFocus() -> Color.WHITE
                        else -> Color.parseColor(MUTED)
                    }
                )
                button.background = when {
                    selected -> rounded(context, GOLD, null, 10, 0)
                    button.hasFocus() -> rounded(context, "#39485A", "#FFFFFF", 10, 2)
                    else -> rounded(context, OFF, BORDER, 10, 1)
                }
            }
        }

        KeyMode.entries.forEach { entry ->
            val button = Button(context).apply {
                isAllCaps = false
                typeface = Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                minWidth = 0
                minHeight = 0
                minimumWidth = 0
                minimumHeight = 0
                setPadding(dp(10), dp(9), dp(10), dp(9))
                setOnFocusChangeListener { _, _ -> renderTabs() }
            }
            tabButtons.add(button)
            tabs.addView(
                button,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { if (tabButtons.size > 1) leftMargin = dp(8) }
            )
        }
        renderTabs()
        content.addView(
            tabs,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        )

        // Sayi tuslari: yayinda kanal numarasina atlama (1-2-3 ...).
        val digitsCard = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(context, CARD, BORDER, 14, 1)
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val digitsLabels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        val digitsTitle = TextView(context).apply {
            text = context.s(Str.KS_DIGITS_TITLE)
            setTextColor(Color.parseColor(TEXT))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
        }
        val digitsSub = TextView(context).apply {
            setTextColor(Color.parseColor(MUTED))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            setPadding(0, dp(2), 0, 0)
            maxLines = 2
        }
        digitsLabels.addView(digitsTitle)
        digitsLabels.addView(digitsSub)
        digitsCard.addView(
            digitsLabels,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val digitsToggle = Button(context).apply {
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            letterSpacing = 0.06f
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        digitsCard.addView(digitsToggle)

        fun renderDigits() {
            val on = RemoteShortcuts.isDigitJumpEnabled(context)
            digitsSub.text = context.s(if (on) Str.KS_DIGITS_ON else Str.KS_DIGITS_OFF)
            digitsToggle.text = context.s(if (on) Str.KS_ON else Str.KS_OFF)
            digitsToggle.setTextColor(
                when {
                    digitsToggle.hasFocus() -> Color.WHITE
                    on -> Color.BLACK
                    else -> Color.parseColor(MUTED)
                }
            )
            digitsToggle.background = when {
                digitsToggle.hasFocus() && on -> rounded(context, "#FFD34D", "#FFFFFF", 10, 2)
                digitsToggle.hasFocus() -> rounded(context, "#39485A", "#FFFFFF", 10, 2)
                on -> rounded(context, GOLD, null, 10, 0)
                else -> rounded(context, OFF, BORDER, 10, 1)
            }
        }

        fun digitsStatus(): String = context.s(
            Str.KS_DIGITS_STATUS,
            context.s(
                if (RemoteShortcuts.isDigitJumpEnabled(context)) Str.KS_ON else Str.KS_OFF
            ),
        )

        digitsToggle.setOnFocusChangeListener { _, hasFocus ->
            if (hasFocus) status.text = digitsStatus()
            renderDigits()
        }
        digitsToggle.setOnClickListener {
            RemoteShortcuts.setDigitJumpEnabled(
                context,
                !RemoteShortcuts.isDigitJumpEnabled(context)
            )
            renderDigits()
            status.text = digitsStatus()
        }
        renderDigits()

        content.addView(
            digitsCard,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        )

        // Kumandadan yeni tus tanitma: basilacak tus yakalanir, sonra islem secilir.
        val addKeyButton = Button(context).apply {
            isAllCaps = false
            text = context.s(Str.KS_ADD_KEY)
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Color.parseColor(GOLD))
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = rounded(context, "#1F2A33", BORDER, 12, 1)
            setOnFocusChangeListener { view, hasFocus ->
                background = if (hasFocus) {
                    rounded(context, "#3A2F14", GOLD, 12, 2)
                } else {
                    rounded(context, "#1F2A33", BORDER, 12, 1)
                }
                view.alpha = if (hasFocus) 1f else 0.92f
            }
        }
        content.addView(
            addKeyButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        )

        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        content.addView(
            list,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val summary = TextView(context).apply {
            setTextColor(Color.parseColor(MUTED))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setPadding(dp(2), dp(8), 0, dp(4))
        }
        content.addView(summary)

        // Panel icerigi kayar; alttaki Varsayilanlar/Kapat dugmeleri kaydirma disinda
        // durdugu icin her zaman gorunur.
        val scroll = ScrollView(context).apply {
            isFocusable = false
            isVerticalScrollBarEnabled = true
            addView(
                content,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        var firstFocusable: View? = null

        fun refreshSummary() {
            val specs = RemoteShortcuts.allKeys(context)
            val enabled = specs.count { RemoteShortcuts.isKeyEnabled(context, it, mode) }
            val digits = context.s(
                if (RemoteShortcuts.isDigitJumpEnabled(context)) Str.KS_ON else Str.KS_OFF
            )
            val custom = specs.count { it.custom }
            summary.text = context.s(
                Str.KS_SUMMARY_KEYS,
                context.s(mode.label),
                enabled,
                specs.size,
                digits,
                custom,
            ) + "\n" +
                context.s(Str.KS_SUMMARY_PROFILE, KeyAction.forMode(mode).size) + "\n" +
                context.s(Str.KS_SUMMARY_ORIGINAL)
        }

        fun rebuild() {
            list.removeAllViews()
            firstFocusable = null
            RemoteShortcuts.allKeys(context).forEach { spec ->
                val card = buildRow(
                    context = context,
                    spec = spec,
                    mode = mode,
                    onFocus = { focused -> updateStatus(focused) },
                    onChanged = { refreshSummary() },
                    onRemoved = {
                        rebuild()
                        updateStatus(null)
                    },
                )
                if (firstFocusable == null) firstFocusable = card.tag as? View
                list.addView(
                    card,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(9) }
                )
            }
            refreshSummary()
        }
        rebuild()

        addKeyButton.setOnClickListener {
            captureKeyDialog(context, mode) {
                rebuild()
                updateStatus(null)
            }
        }

        // Profil sekmesine basinca o profilin atamalari listelenir.
        tabButtons.forEachIndexed { index, button ->
            button.setOnClickListener {
                mode = KeyMode.entries[index]
                renderTabs()
                rebuild()
                updateStatus(null)
            }
        }

        val footer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(8), 0, 0)
        }
        val reset = tweenButton(
            context,
            context.s(Str.KS_RESET),
            fill = "#1F2A33",
            textColor = GOLD,
        ) {
            RemoteShortcuts.resetBindings(context)
            rebuild()
            updateStatus(null)
        }
        val close = tweenButton(
            context,
            context.s(Str.KS_CLOSE),
            fill = GOLD,
            textColor = "#10151A",
        )
        footer.addView(reset)
        footer.addView(
            close,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(8) }
        )
        root.addView(
            footer,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val dialog = AlertDialog.Builder(context)
            .setView(root)
            .create()

        close.setOnClickListener { dialog.dismiss() }
        dialog.setOnShowListener {
            dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            val metrics = context.resources.displayMetrics
            val width = (metrics.widthPixels * 0.94f).roundToInt()
            // Yukseklik ekrana sabitlenir: panel tasmaz, liste kalan alani kullanip kayar.
            val height = (metrics.heightPixels * 0.92f).roundToInt()
            dialog.window?.setLayout(width, height)
            firstFocusable?.post { firstFocusable?.requestFocus() }
        }
        dialog.show()
    }

    /** Karti ve ilk odaklanabilir ogreni dondurur (tag uzerinden). */
    private fun buildRow(
        context: Context,
        spec: KeySpec,
        mode: KeyMode,
        onFocus: (KeySpec) -> Unit,
        onChanged: () -> Unit,
        onRemoved: () -> Unit,
    ): View {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(context, CARD, BORDER, 14, 1)
            isFocusable = false
            isClickable = false
        }

        val accent = View(context).apply {
            background = rounded(context, OFF_ACCENT, null, 2, 0)
        }
        card.addView(
            accent,
            LinearLayout.LayoutParams(dp(4), ViewGroup.LayoutParams.MATCH_PARENT)
        )

        val inner = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        card.addView(
            inner,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        // Tus simgesi (emoji). Simge secilmemisse notr bir nokta gorunur.
        val iconView = TextView(context).apply {
            text = RemoteShortcuts.icon(context, spec.code).ifBlank { "•" }
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            minWidth = dp(36)
            setPadding(0, 0, dp(10), 0)
        }
        top.addView(iconView)

        val labels = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        labels.addView(
            TextView(context).apply {
                text = spec.title(context)
                setTextColor(Color.parseColor(TEXT))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                typeface = Typeface.DEFAULT_BOLD
            }
        )
        labels.addView(
            TextView(context).apply {
                text = context.s(
                    Str.KS_KEY_META,
                    spec.code,
                    if (spec.custom) context.s(Str.KS_KEY_META_ADDED) else "",
                    context.s(spec.defaultAction(mode).label),
                )
                setTextColor(Color.parseColor(MUTED))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                setPadding(0, dp(2), 0, 0)
            }
        )
        top.addView(
            labels,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )

        val toggle = Button(context).apply {
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            letterSpacing = 0.06f
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        top.addView(toggle)
        inner.addView(
            top,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        val actionButton = Button(context).apply {
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            minHeight = 0
            minimumHeight = 0
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }
        inner.addView(
            actionButton,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )

        val iconButton = Button(context).apply {
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0
            setPadding(dp(10), dp(7), dp(10), dp(7))
            setTextColor(Color.parseColor(MUTED))
            background = rounded(context, "#161E25", BORDER, 10, 1)
        }

        val removeButton = if (spec.custom) {
            Button(context).apply {
                isAllCaps = false
                typeface = Typeface.DEFAULT_BOLD
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                minWidth = 0
                minHeight = 0
                minimumWidth = 0
                minimumHeight = 0
                setPadding(dp(12), dp(7), dp(12), dp(7))
                text = context.s(Str.KS_REMOVE)
                setTextColor(Color.parseColor("#FF8A80"))
                background = rounded(context, "#2A1A1A", "#66FF8A80", 10, 1)
            }
        } else {
            null
        }

        val optionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        optionsRow.addView(
            iconButton,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (removeButton != null) {
            optionsRow.addView(
                removeButton,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { leftMargin = dp(8) }
            )
        }
        inner.addView(
            optionsRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        )

        fun anyFocused(): Boolean =
            toggle.hasFocus() ||
                actionButton.hasFocus() ||
                iconButton.hasFocus() ||
                (removeButton?.hasFocus() == true)

        fun applyCardStyle() {
            val focused = anyFocused()
            val enabled = RemoteShortcuts.isKeyEnabled(context, spec, mode)
            card.background = if (focused) {
                rounded(context, CARD_FOCUS, GOLD, 14, 2)
            } else {
                rounded(context, CARD, BORDER, 14, 1)
            }
            accent.background = rounded(
                context,
                when {
                    focused -> GOLD
                    enabled -> GOLD
                    else -> OFF_ACCENT
                },
                null,
                2,
                0,
            )
        }

        fun renderToggle() {
            val enabled = RemoteShortcuts.isKeyEnabled(context, spec, mode)
            val focused = toggle.hasFocus()
            toggle.text = context.s(if (enabled) Str.KS_ON else Str.KS_OFF)
            toggle.setTextColor(
                when {
                    focused && enabled -> Color.BLACK
                    focused -> Color.WHITE
                    enabled -> Color.BLACK
                    else -> Color.parseColor(MUTED)
                }
            )
            toggle.background = when {
                focused && enabled -> rounded(context, "#FFD34D", "#FFFFFF", 10, 2)
                focused -> rounded(context, "#39485A", "#FFFFFF", 10, 2)
                enabled -> rounded(context, GOLD, null, 10, 0)
                else -> rounded(context, OFF, BORDER, 10, 1)
            }
        }

        fun renderAction() {
            val action = RemoteShortcuts.action(context, spec, mode)
            val focused = actionButton.hasFocus()
            actionButton.text = when (action) {
                KeyAction.ORIGINAL -> context.s(Str.KS_ACTION_ORIGINAL)
                KeyAction.NONE -> context.s(Str.KS_ACTION_NONE)
                else -> context.s(Str.KS_ACTION, context.s(action.label))
            }
            actionButton.setTextColor(
                if (focused) Color.parseColor("#FFE08A") else Color.parseColor(GOLD)
            )
            actionButton.background = if (focused) {
                rounded(context, "#3A2F14", GOLD, 10, 2)
            } else {
                rounded(context, "#222C35", BORDER, 10, 1)
            }
        }

        fun renderIcon() {
            val icon = RemoteShortcuts.icon(context, spec.code)
            iconView.text = icon.ifBlank { "•" }
            iconButton.text = context.s(
                Str.KS_ICON,
                icon.ifBlank { context.s(Str.KS_ICON_NONE) },
            )
            val focused = iconButton.hasFocus()
            iconButton.setTextColor(
                if (focused) Color.parseColor("#FFE08A") else Color.parseColor(MUTED)
            )
            iconButton.background = if (focused) {
                rounded(context, "#3A2F14", GOLD, 10, 2)
            } else {
                rounded(context, "#161E25", BORDER, 10, 1)
            }
        }

        fun renderAll() {
            applyCardStyle()
            renderToggle()
            renderAction()
            renderIcon()
        }

        val focusWatcher = View.OnFocusChangeListener { _, hasFocus ->
            if (hasFocus) {
                onFocus(spec)
                // Odaklanan kart gorunur alanin disindaysa kaydir (son satirlar da gorunur).
                card.post {
                    val target = Rect(
                        0,
                        0,
                        card.width,
                        card.height + (9 * density).roundToInt()
                    )
                    card.requestRectangleOnScreen(target, false)
                }
            }
            renderAll()
        }

        toggle.setOnFocusChangeListener(focusWatcher)
        actionButton.setOnFocusChangeListener(focusWatcher)
        iconButton.setOnFocusChangeListener(focusWatcher)
        removeButton?.setOnFocusChangeListener(focusWatcher)

        toggle.setOnClickListener {
            val next = !RemoteShortcuts.isKeyEnabled(context, spec, mode)
            RemoteShortcuts.setKeyEnabled(context, spec, mode, next)
            renderAll()
            onFocus(spec)
            onChanged()
        }

        actionButton.setOnClickListener {
            showActionPicker(context, spec, mode) {
                onChanged()
                renderAll()
                onFocus(spec)
            }
        }

        iconButton.setOnClickListener {
            showIconPicker(context, spec) {
                renderAll()
                onFocus(spec)
                onChanged()
            }
        }

        removeButton?.setOnClickListener {
            RemoteShortcuts.removeCustomKey(context, spec.code)
            onRemoved()
        }

        renderAll()

        // Ilk odaklanabilir ogreni kartin tag'ine koy; ana dongu ilk karta odaklanir.
        card.tag = toggle
        return card
    }

    /**
     * Kumandadan basilacak tusu yakalar, tusu listeye ekler ve hemen islem secimini acar.
     *
     * Sayi tuslari kanal girisi icin ayri kullanildigindan tus olarak eklenmez.
     */
    private fun captureKeyDialog(
        context: Context,
        mode: KeyMode,
        onAdded: () -> Unit,
    ) {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val info = TextView(context).apply {
            text = context.s(Str.CAPTURE_INFO)
            setTextColor(Color.parseColor(TEXT))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setPadding(dp(20), dp(16), dp(20), dp(16))
            minHeight = dp(120)
        }

        var finished = false
        val dialog = AlertDialog.Builder(context)
            .setTitle(context.s(Str.CAPTURE_TITLE, context.s(mode.label)))
            .setView(info)
            .setNegativeButton(context.s(Str.KS_CANCEL), null)
            .create()

        dialog.setOnKeyListener { _, keyCode, event ->
            if (finished) return@setOnKeyListener true
            if (event.action != KeyEvent.ACTION_DOWN) return@setOnKeyListener true
            if (keyCode == KeyEvent.KEYCODE_BACK) return@setOnKeyListener false
            if (event.repeatCount > 0) return@setOnKeyListener true
            if (keyCode in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) {
                info.text = context.s(Str.CAPTURE_DIGITS)
                return@setOnKeyListener true
            }

            finished = true
            val name = keyName(context, keyCode)
            val alreadyBuiltIn = RemoteShortcuts.keys.any { it.code == keyCode }
            val added = RemoteShortcuts.addCustomKey(context, keyCode, name)

            info.text = context.s(Str.CAPTURE_PRESSED, name, keyCode)
            dialog.dismiss()

            val spec = RemoteShortcuts.allKeys(context).firstOrNull { it.code == keyCode }
            if (spec == null) {
                toast(context, context.s(Str.CAPTURE_FAILED))
                return@setOnKeyListener true
            }

            if (!added && !alreadyBuiltIn) {
                toast(context, context.s(Str.CAPTURE_ALREADY))
            } else if (alreadyBuiltIn) {
                toast(context, context.s(Str.CAPTURE_BUILTIN, name))
            }

            // Hemen gorev secimi: basilan tus -> islem.
            showActionPicker(context, spec, mode) {
                onAdded()
            }
            true
        }

        dialog.show()
    }

    private fun keyName(context: Context, keyCode: Int): String {
        val raw = runCatching { KeyEvent.keyCodeToString(keyCode) }.getOrDefault("KEYCODE_$keyCode")
        val cleaned = raw.removePrefix("KEYCODE_").replace('_', ' ')
        return cleaned.lowercase()
            .split(' ')
            .joinToString(" ") { word ->
                word.replaceFirstChar { char -> char.uppercase() }
            }
            .ifBlank { context.s(Str.KEY_UNKNOWN, keyCode) }
    }

    private fun showActionPicker(
        context: Context,
        spec: KeySpec,
        mode: KeyMode,
        onPick: (KeyAction) -> Unit,
    ) {
        // Liste profile gore suzulur: yalniz o ekranda anlamli islemler gorunur.
        val actions = KeyAction.forMode(mode)
        val labels = actions.map { action ->
            when (action) {
                KeyAction.ORIGINAL -> context.s(Str.KS_PICKER_ORIGINAL)
                KeyAction.NONE -> context.s(Str.KS_PICKER_NONE)
                else -> context.s(action.label)
            }
        }.toTypedArray()
        val selected = actions.indexOf(RemoteShortcuts.action(context, spec, mode))

        val title = context.s(
            Str.KS_PICKER_TITLE,
            spec.title(context),
            context.s(mode.label),
        )

        AlertDialog.Builder(context)
            .setTitle(title)
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                val action = actions[which]
                RemoteShortcuts.setAction(context, spec, mode, action)
                // Islem secildiginde tusu otomatik ac: "atadim ama calismiyor" durumunu onler.
                if (action != KeyAction.NONE && action != KeyAction.ORIGINAL) {
                    RemoteShortcuts.setKeyEnabled(context, spec, mode, true)
                }
                onPick(action)
                dialog.dismiss()
            }
            .setNegativeButton(context.s(Str.KS_CANCEL), null)
            .show()
    }

    private fun showIconPicker(
        context: Context,
        spec: KeySpec,
        onChanged: () -> Unit,
    ) {
        val current = RemoteShortcuts.icon(context, spec.code)
        val labels = ICON_CHOICES.map { icon ->
            if (icon.isEmpty()) context.s(Str.KS_ICON_NONE_LABEL) else icon
        }.toTypedArray()
        val selected = ICON_CHOICES.indexOf(current)

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.KS_ICON_TITLE, spec.title(context)))
            .setSingleChoiceItems(labels, selected) { dialog, which ->
                RemoteShortcuts.setIcon(context, spec.code, ICON_CHOICES[which])
                onChanged()
                dialog.dismiss()
            }
            .setNegativeButton(context.s(Str.KS_CANCEL), null)
            .show()
    }

    /** Odaklandiginda dolgusu degisen, TV'de secili oldugu belli olan dugme. */
    private fun tweenButton(
        context: Context,
        label: String,
        fill: String,
        textColor: String,
        onClick: (() -> Unit)? = null,
    ): Button {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val dark = fill != GOLD
        val button = Button(context).apply {
            text = label
            isAllCaps = false
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.parseColor(textColor))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            minWidth = 0
            minHeight = 0
            minimumWidth = 0
            minimumHeight = 0
            setPadding(dp(20), dp(9), dp(20), dp(9))
            background = rounded(context, fill, if (dark) BORDER else null, 12, 1)
            setOnClickListener { onClick?.invoke() }
            setOnFocusChangeListener { view, hasFocus ->
                background = when {
                    hasFocus && dark -> rounded(context, "#3A2F14", GOLD, 12, 2)
                    hasFocus -> rounded(context, "#FFD34D", "#FFFFFF", 12, 2)
                    dark -> rounded(context, fill, BORDER, 12, 1)
                    else -> rounded(context, GOLD, null, 12, 0)
                }
                view.alpha = if (hasFocus) 1f else 0.92f
            }
        }
        return button
    }

    private fun toast(context: Context, message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun rounded(
        context: Context,
        fill: String,
        stroke: String?,
        radiusDp: Int,
        strokeDp: Int,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(Color.parseColor(fill))
        cornerRadius = (radiusDp * context.resources.displayMetrics.density)
        if (stroke != null) {
            setStroke(
                (strokeDp * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1),
                Color.parseColor(stroke),
            )
        }
    }
}
