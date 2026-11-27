package com.mooncrown04.mooncrown

import android.app.AlertDialog
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainActivity
import com.mooncrown04.fontplugin.FontController
import com.mooncrown04.fontplugin.Str
import com.mooncrown04.fontplugin.s
import com.mooncrown04.m3u.M3UStore
import java.io.File

/**
 * Yedekleme ve geri yukleme ekrani.
 *
 * Ustte "tek seferde" kisayollari (tum ayarlar), altinda iki grup halinde
 * bolum bolum secim:
 *   - MOONCROWN EKLENTISI: bu eklentinin kendi ayarlari (M3U, favoriler,
 *     font, tema, kumanda tuslari, afis duzeni).
 *   - CLOUDSTREAM (ORIJINAL APK): uygulamanin depoları ve kendi ayar
 *     ekranindaki secenekleri (oynatici, altyazi, gorunum, indirme vb.).
 * Her grubun altinda "bu grubun tumunu sec" satiri vardir.
 *
 * Yedek artik panoya degil, cihazda gercek bir .json dosyasina yazilir ve
 * dosyanin tam yolu ekranda gosterilir; geri yukleme de kaydedilmis dosya
 * listesinden secilerek yapilir. Boylece Fire TV gibi pano kullanilamayan
 * cihazlarda da yedek bulunabilir ve tasinabilir.
 */
object MooncrownBackupDialog {

    fun show(context: Context) {
        val skin = MooncrownSettingsDialog.Skin(context)
        val counts = SettingsBackup.counts(context)
        val all = SettingsBackup.Section.values().toList()
        val total = counts.values.sum()

        val selected = LinkedHashSet(all)
        val valueViews = LinkedHashMap<SettingsBackup.Section, TextView>()
        val groupViews = LinkedHashMap<SettingsBackup.Group, TextView>()
        var selectionSummary: TextView? = null

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(skin.dp(20), skin.dp(18), skin.dp(20), skin.dp(14))
        }

        fun add(view: View, topMargin: Int = 0) {
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = skin.dp(topMargin)
            body.addView(view, params)
        }

        fun selectionLabel(group: SettingsBackup.Group): String {
            val sections = group.sections
            val chosen = sections.count { it in selected }
            return when {
                chosen == 0 -> context.s(Str.BK_NONE)
                chosen == sections.size -> context.s(Str.BK_ALL)
                else -> "$chosen/${sections.size}"
            }
        }

        fun refresh() {
            for ((section, view) in valueViews) {
                val on = section in selected
                view.text = if (on) "✓" else "—"
                view.setTextColor(if (on) skin.accent else skin.subtitleColor)
            }
            for ((group, view) in groupViews) {
                view.text = selectionLabel(group)
            }
            selectionSummary?.text = if (selected.isEmpty()) {
                context.s(Str.BK_NO_SECTION)
            } else {
                context.s(
                    Str.BK_SELECTION,
                    selected.size,
                    selected.sumOf { counts[it] ?: 0 },
                )
            }
        }

        // ------------------------------------------------------------ baslik
        add(LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(context).apply {
                text = context.s(Str.MS_BACKUP_TITLE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(skin.textColor)
            })
            addView(TextView(context).apply {
                text = context.s(Str.BK_INTRO)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(skin.subtitleColor)
                setPadding(0, skin.dp(4), 0, skin.dp(10))
            })
            addView(View(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = skin.dp(2).toFloat()
                    setColor(skin.accent)
                }
                layoutParams = LinearLayout.LayoutParams(skin.dp(48), skin.dp(3))
            })
        })

        add(TextView(context).apply {
            text = context.s(Str.BK_FILE_FOLDER, BackupFiles.folderHint(context))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(skin.subtitleColor)
            setPadding(skin.dp(4), skin.dp(10), skin.dp(4), 0)
        })

        // -------------------------------------------------------- tek seferde
        add(skin.section(context.s(Str.BK_SECTION_ONCE)), 4)

        add(
            skin.row(
                title = context.s(Str.BK_BACKUP_ALL),
                subtitle = context.s(Str.BK_BACKUP_ALL_SUB, total, all.size),
                value = context.s(Str.BK_SAVE)
            ) { backup(context, all) }
        )

        add(
            skin.row(
                title = context.s(Str.BK_RESTORE_ALL),
                subtitle = context.s(Str.BK_RESTORE_ALL_SUB),
                value = context.s(Str.BK_RESTORE)
            ) { showFiles(context, all) },
            8
        )

        // ----------------------------------------------------------- gruplar
        for (group in SettingsBackup.Group.values()) {
            val sections = group.sections

            add(skin.section(context.s(group.title)), 6)
            add(TextView(context).apply {
                text = context.s(group.description)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                setTextColor(skin.subtitleColor)
                setPadding(skin.dp(4), 0, skin.dp(4), skin.dp(6))
            })

            sections.forEachIndexed { index, section ->
                val count = counts[section] ?: 0
                val row = skin.rowView(
                    title = context.s(section.title),
                    subtitle = context.s(section.description) + " • " + if (count == 0) {
                        context.s(Str.BK_NO_RECORDS)
                    } else {
                        context.s(Str.BK_RECORDS, count)
                    },
                    value = if (section in selected) "✓" else "—"
                ) {
                    if (section in selected) selected.remove(section) else selected.add(section)
                    refresh()
                }
                valueViews[section] = row.second
                add(row.first, if (index == 0) 0 else 8)
            }

            val groupToggle = skin.rowView(
                title = context.s(Str.BK_SELECT_GROUP),
                subtitle = if (group == SettingsBackup.Group.CLOUDSTREAM) {
                    context.s(Str.BK_GROUP_CLOUD_SUB)
                } else {
                    context.s(Str.BK_GROUP_PLUGIN_SUB)
                },
                value = selectionLabel(group)
            ) {
                if (sections.all { it in selected }) {
                    selected.removeAll(sections.toSet())
                } else {
                    selected.addAll(sections)
                }
                refresh()
            }
            groupViews[group] = groupToggle.second
            add(groupToggle.first, 8)
        }

        // --------------------------------------------------------- secilenler
        add(skin.section(context.s(Str.BK_SECTION_SELECTED)), 4)

        val summary = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTextColor(skin.subtitleColor)
            setPadding(skin.dp(4), 0, skin.dp(4), skin.dp(4))
            gravity = Gravity.START
        }
        selectionSummary = summary
        add(summary)

        add(
            skin.row(
                title = context.s(Str.BK_BACKUP_SELECTED),
                subtitle = context.s(Str.BK_BACKUP_SELECTED_SUB),
                value = context.s(Str.BK_SAVE)
            ) { backup(context, selected) }
        )

        add(
            skin.row(
                title = context.s(Str.BK_RESTORE_SELECTED),
                subtitle = context.s(Str.BK_RESTORE_SELECTED_SUB),
                value = context.s(Str.BK_RESTORE)
            ) { showFiles(context, selected) },
            8
        )

        add(TextView(context).apply {
            text = context.s(Str.BK_NOTE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(skin.subtitleColor)
            setPadding(skin.dp(4), skin.dp(16), skin.dp(4), 0)
        })

        refresh()

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(body)
        }

        AlertDialog.Builder(context)
            .setView(scroll)
            .setNegativeButton(context.s(Str.BK_CLOSE), null)
            .show()
    }

    // ------------------------------------------------------------------ islemler

    private fun backup(context: Context, selected: Collection<SettingsBackup.Section>) {
        val sections = selected.toSet()
        if (sections.isEmpty()) {
            toast(context, context.s(Str.BK_PICK_FIRST))
            return
        }

        val json = runCatching { SettingsBackup.export(context, sections) }.getOrNull()
        if (json == null) {
            toast(context, context.s(Str.BK_CREATE_FAIL))
            return
        }

        val summary = SettingsBackup.preview(context, json, sections)
        val count = summary?.sumOf { it.second } ?: 0
        if (summary == null || count == 0) {
            toast(context, context.s(Str.BK_EMPTY_SELECTION))
            return
        }

        val file = BackupFiles.save(context, json)
        if (file == null) {
            toast(context, context.s(Str.BK_FILE_SAVE_FAIL))
            return
        }

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.BK_FILE_SAVED_TITLE))
            .setMessage(
                context.s(
                    Str.BK_FILE_SAVED_MSG,
                    file.name,
                    count,
                    file.parent.orEmpty(),
                    BackupFiles.sizeLabel(file),
                )
            )
            .setPositiveButton(context.s(Str.BK_CLOSE), null)
            .show()
    }

    /** Kaydedilmis yedek dosyalarini listeler; secilen dosya geri yuklenir. */
    private fun showFiles(context: Context, selected: Collection<SettingsBackup.Section>) {
        val sections = selected.toSet()
        if (sections.isEmpty()) {
            toast(context, context.s(Str.BK_PICK_FIRST))
            return
        }

        val files = BackupFiles.list(context)
        if (files.isEmpty()) {
            toast(context, context.s(Str.BK_FILES_EMPTY))
            return
        }

        val labels = files.map { file ->
            "${file.name}\n${file.parent.orEmpty()} • ${BackupFiles.sizeLabel(file)}"
        }.toTypedArray()

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.BK_FILES_TITLE))
            .setItems(labels) { _, index -> restoreFromFile(context, files[index], sections) }
            .setNegativeButton(context.s(Str.BK_CLOSE), null)
            .show()
    }

    private fun restoreFromFile(
        context: Context,
        file: File,
        sections: Set<SettingsBackup.Section>,
    ) {
        val json = BackupFiles.read(file)
        if (json == null) {
            toast(context, context.s(Str.BK_FILE_READ_FAIL))
            return
        }

        val found = SettingsBackup.preview(context, json, sections)
        if (found == null) {
            toast(context, context.s(Str.BK_NOT_MATCH))
            return
        }

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.BK_CONFIRM_TITLE))
            .setMessage(context.s(Str.BK_CONFIRM_FILE, file.name, detail(context, found), found.size))
            .setPositiveButton(context.s(Str.BK_RESTORE)) { _, _ ->
                applyRestore(context, json, sections)
            }
            .setNegativeButton(context.s(Str.BK_CANCEL), null)
            .show()
    }

    private fun detail(context: Context, found: List<Pair<SettingsBackup.Section, Int>>): String =
        found.groupBy { it.first.group }.entries.joinToString("\n\n") { (group, items) ->
            val lines = items.joinToString("\n") { (section, count) ->
                context.s(Str.BK_LINE, context.s(section.title), count)
            }
            context.s(group.title) + "\n" + lines
        }

    private fun applyRestore(
        context: Context,
        json: String,
        sections: Set<SettingsBackup.Section>,
    ) {
        SettingsBackup.restore(context, json, sections).onSuccess { count ->
            M3UStore.sync()
            runCatching { APIHolder.initAll() }
            runCatching { MainActivity.reloadHomeEvent.invoke(true) }
            runCatching { FontController.refresh() }
            toast(context, context.s(Str.BK_RESTORED, count))
        }.onFailure { error ->
            toast(context, context.s(Str.BK_RESTORE_FAIL, error.message.orEmpty()))
        }
    }

    private fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}
