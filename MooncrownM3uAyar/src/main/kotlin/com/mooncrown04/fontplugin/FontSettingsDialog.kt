package com.mooncrown04.fontplugin

import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/**
 * Eklentinin ayar ekrani. CloudStream'in "Ayarlar -> Eklentiler -> <eklenti> -> disli"
 * yolundan acilir (openSettings).
 *
 * XML layout kullanmaz; requiresResources = false ile de calisir.
 */
object FontSettingsDialog {

    private const val PREVIEW_SP = 18f

    /** Ayar ekranindaki giris noktasi; her baslik kendi ekranini acar. */
    enum class Section(val title: Str) {
        ALL(Str.FD_SECTION_ALL),
        FONT(Str.FD_SECTION_FONT),
        THEME(Str.FD_SECTION_THEME),
    }

    fun show(context: Context) = show(context, Section.ALL)

    fun show(context: Context, section: Section) {
        var pendingSpec = FontPreferences.spec(context)
        var pendingTheme = CloudStreamTheme.current(context)
        val initialTheme = pendingTheme

        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val preview = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, PREVIEW_SP)
            setPadding(0, dp(12), 0, dp(12))
        }

        fun refreshPreview() {
            preview.text = context.s(Str.FD_SAMPLE)
            preview.typeface = FontLoader.load(context, pendingSpec)
        }

        val fontButton = Button(context).apply {
            text = context.s(Str.FD_FONT, FontLoader.displayName(context, pendingSpec))
            setOnClickListener {
                showFontPicker(context, pendingSpec) { newSpec ->
                    pendingSpec = newSpec
                    text = context.s(Str.FD_FONT, FontLoader.displayName(context, newSpec))
                    refreshPreview()
                }
            }
        }

        val themeButton = Button(context).apply {
            text = context.s(Str.FD_THEME, CloudStreamTheme.label(context, pendingTheme))
            setOnClickListener {
                showThemePicker(context) { newTheme ->
                    pendingTheme = newTheme
                    text = context.s(Str.FD_THEME, CloudStreamTheme.label(context, newTheme))
                }
            }
        }

        val keySettingsButton = Button(context).apply {
            text = context.s(Str.FD_KEYS, RemoteShortcuts.allKeys(context).size)
            setOnClickListener { KeySettingsDialog.show(context) }
        }

        val note = buildString {
            append(context.s(Str.FD_NOTE_BASE))
            if (section != Section.FONT) append(context.s(Str.FD_NOTE_THEME))
            if (section == Section.ALL) append(context.s(Str.FD_NOTE_KEYS))
        }

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            if (section != Section.THEME) {
                addView(preview, matchWidth())
                addView(fontButton, matchWidth())
            }
            if (section != Section.FONT) addView(themeButton, matchWidth())
            if (section == Section.ALL) addView(keySettingsButton, matchWidth())
            addView(
                TextView(context).apply {
                    text = note
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setPadding(0, dp(12), 0, 0)
                },
                matchWidth()
            )
        }

        val scroll = ScrollView(context).apply { addView(body) }
        refreshPreview()

        val sectionTitle = context.s(section.title)
        AlertDialog.Builder(context)
            .setTitle(sectionTitle)
            .setView(scroll)
            .setPositiveButton(context.s(Str.FD_SAVE)) { _, _ ->
                if (section != Section.THEME) {
                    FontPreferences.setSpec(context, pendingSpec)
                    FontController.refresh()
                }

                if (section != Section.FONT && pendingTheme != initialTheme) {
                    CloudStreamTheme.apply(context, pendingTheme)
                    FontController.recreateAll()
                }

                toast(context, context.s(Str.FD_SAVED, sectionTitle))
            }
            .setNeutralButton(context.s(Str.FD_RESET)) { _, _ ->
                FontPreferences.clear(context)
                FontController.reset()
                toast(context, context.s(Str.FD_RESET_DONE))
            }
            .setNegativeButton(context.s(Str.FD_CLOSE), null)
            .show()
    }

    private fun showThemePicker(context: Context, onPick: (String) -> Unit) {
        val values = listOf(
            CloudStreamTheme.SYSTEM,
            CloudStreamTheme.LIGHT,
            CloudStreamTheme.DARK,
            CloudStreamTheme.AMOLED,
        ) + CustomThemes.all.map { CustomThemes.customValue(it) }
        val labels = values.map { CloudStreamTheme.label(context, it) }.toTypedArray()

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.FD_THEME_PICK))
            .setItems(labels) { _, which -> onPick(values[which]) }
            .show()
    }

    private fun showFontPicker(context: Context, current: String, onPick: (String) -> Unit) {
        val labels = ArrayList<String>()
        val specs = ArrayList<String>()

        labels.add(context.s(Str.FD_SYSTEM_FONT))
        specs.add("")

        FontLoader.systemFamilies.forEach { (family, label) ->
            labels.add(label)
            specs.add(FontLoader.systemSpec(family))
        }

        FontLoader.localFontFiles().forEach { file ->
            labels.add(context.s(Str.FD_FILE_ITEM, file.name))
            specs.add(FontLoader.fileSpec(file.absolutePath))
        }

        labels.add(context.s(Str.FD_FILE_PATH_ITEM))
        labels.add(context.s(Str.FD_URI_ITEM))

        val fileIndex = labels.size - 2
        val uriIndex = labels.size - 1

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.FD_FONT_PICK))
            .setItems(labels.toTypedArray()) { _, which ->
                when (which) {
                    fileIndex -> askFilePath(context, current, onPick)
                    uriIndex -> askUri(context, onPick)
                    else -> onPick(specs[which])
                }
            }
            .show()
    }

    private fun askFilePath(context: Context, current: String, onPick: (String) -> Unit) {
        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            hint = "/sdcard/fonts/MyFont.ttf"
            if (current.startsWith("file:")) {
                setText(current.removePrefix("file:"))
            }
        }

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.FD_FONT_PATH_TITLE))
            .setView(input)
            .setPositiveButton(context.s(Str.FD_LOAD)) { _, _ ->
                val path = input.text.toString().trim()
                val lower = path.lowercase()

                when {
                    path.isEmpty() -> toast(context, context.s(Str.FD_PATH_EMPTY))

                    !lower.endsWith(".ttf") && !lower.endsWith(".otf") ->
                        toast(context, context.s(Str.FD_ONLY_TTF))

                    else -> {
                        val spec = FontLoader.fileSpec(path)
                        if (FontLoader.load(context, spec) == null) {
                            toast(context, context.s(Str.FD_FONT_LOAD_FAIL))
                        } else {
                            onPick(spec)
                        }
                    }
                }
            }
            .setNegativeButton(context.s(Str.FD_CANCEL), null)
            .show()
    }

    private fun askUri(context: Context, onPick: (String) -> Unit) {
        val input = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_TEXT
            hint = "content://com.example.documents/font/1234"
        }

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.FD_URI_TITLE))
            .setView(input)
            .setPositiveButton(context.s(Str.FD_IMPORT)) { _, _ ->
                val uri = input.text.toString().trim()
                if (uri.isEmpty()) {
                    toast(context, context.s(Str.FD_URI_EMPTY))
                } else {
                    val spec = FontLoader.uriSpec(uri)
                    if (FontLoader.load(context, spec) == null) {
                        toast(context, context.s(Str.FD_URI_FAIL))
                    } else {
                        onPick(spec)
                    }
                }
            }
            .setNegativeButton(context.s(Str.FD_CANCEL), null)
            .show()
    }

    private fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
}
