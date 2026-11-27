package com.mooncrown04.mooncrown

import android.app.AlertDialog
import android.content.Context
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.lagradost.cloudstream3.ui.WatchType
import com.mooncrown04.fontplugin.Str
import com.mooncrown04.fontplugin.s
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Takip listesi: CloudStream kitapligindaki diziler/filmler.
 *
 * Bir satira basinca uygulamanin kendi detay sayfasi acilir; boylece yeni
 * bolumler, kaynaklar ve oynatma ekrani degismeden calismaya devam eder.
 */
object MooncrownFollowDialog {

    fun show(context: Context) {
        val skin = MooncrownSettingsDialog.Skin(context)
        val entries = FollowList.load()

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(skin.dp(20), skin.dp(4), skin.dp(20), skin.dp(14))

            addView(TextView(context).apply {
                text = context.s(Str.FL_NOTE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(skin.subtitleColor)
                setPadding(skin.dp(4), skin.dp(12), skin.dp(4), skin.dp(10))
            })

            if (entries.isEmpty()) {
                addView(TextView(context).apply {
                    text = context.s(Str.FL_EMPTY)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                    setTextColor(skin.textColor)
                    setPadding(skin.dp(4), skin.dp(10), skin.dp(4), skin.dp(4))
                })
            } else {
                entries.forEach { entry ->
                    val (row, _) = skin.rowView(
                        title = entry.name,
                        subtitle = subtitle(context, entry),
                        value = if (entry.fresh) "🆕" else null,
                    ) {
                        if (!FollowList.open(context, entry)) {
                            toast(context, context.s(Str.FL_OPEN_FAIL))
                        }
                    }
                    val params = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    params.topMargin = skin.dp(6)
                    addView(row, params)
                }
            }
        }

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.FL_TITLE))
            .setView(ScrollView(context).apply { addView(body) })
            .setNegativeButton(context.s(Str.MS_CLOSE), null)
            .show()
    }

    /** "Saglayici • durum • bolum N • guncellendi: tarih" */
    private fun subtitle(context: Context, entry: FollowList.Entry): String {
        val parts = ArrayList<String>(4)

        if (entry.apiName.isNotBlank()) parts.add(entry.apiName)
        stateLabel(context, entry.watchType)?.let { parts.add(it) }
        entry.lastEpisode?.takeIf { it > 0 }?.let {
            parts.add(context.s(Str.FL_EPISODE, it))
        }
        if (entry.updatedAt > 0) {
            parts.add(context.s(Str.FL_UPDATED, formatDate(entry.updatedAt)))
        }

        return parts.joinToString(" • ")
    }

    private fun stateLabel(context: Context, type: WatchType?): String? = when (type) {
        WatchType.WATCHING -> context.s(Str.WT_WATCHING)
        WatchType.COMPLETED -> context.s(Str.WT_COMPLETED)
        WatchType.ONHOLD -> context.s(Str.WT_ONHOLD)
        WatchType.DROPPED -> context.s(Str.WT_DROPPED)
        WatchType.PLANTOWATCH -> context.s(Str.WT_PLANTOWATCH)
        else -> null
    }

    private fun formatDate(time: Long): String =
        SimpleDateFormat("dd.MM.yyyy", Locale.getDefault()).format(Date(time))

    private fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }
}
