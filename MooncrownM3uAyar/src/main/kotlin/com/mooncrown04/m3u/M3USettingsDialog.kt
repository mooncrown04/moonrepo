package com.mooncrown04.m3u

import android.app.AlertDialog
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.MainActivity
import com.mooncrown04.fontplugin.Str
import com.mooncrown04.fontplugin.s
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Eklenti ayarlari: M3U listesi ekleme / silme.
 *
 * CloudStream'de "Ayarlar -> Eklentiler -> M3UPlugin -> disli" yolundan acilir.
 * XML layout kullanmaz (requiresResources = false ile de calisir).
 */
object M3USettingsDialog {

    fun show(context: Context) {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
        }

        fun render() {
            body.removeAllViews()

            body.addView(
                TextView(context).apply {
                    text = context.s(Str.M3U_INTRO)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setPadding(0, 0, 0, dp(10))
                },
                matchWidth()
            )

            body.addView(
                Button(context).apply {
                    text = context.s(Str.M3U_ADD)
                    setOnClickListener {
                        addDialog(context) { render() }
                    }
                },
                matchWidth()
            )

            val saved = M3UStore.playlists()
            if (saved.isNotEmpty()) {
                body.addView(
                    Button(context).apply {
                        text = context.s(Str.M3U_REFRESH)
                        setOnClickListener {
                            M3UStore.refreshAll()
                            refreshHost()
                            toast(context, context.s(Str.M3U_REFRESHED))
                        }
                    },
                    matchWidth()
                )
            }

            if (saved.isEmpty()) {
                body.addView(
                    TextView(context).apply {
                        text = context.s(Str.M3U_EMPTY)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        setPadding(0, dp(14), 0, 0)
                    },
                    matchWidth()
                )
            }

            saved.forEach { playlist ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(12), 0, 0)
                }

                row.addView(
                    TextView(context).apply {
                        text = "${playlist.name}\n${playlist.url}"
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    }
                )

                row.addView(
                    Button(context).apply {
                        text = context.s(Str.M3U_DELETE)
                        setOnClickListener {
                            M3UStore.remove(playlist.id)
                            M3UStore.sync()
                            refreshHost()
                            toast(context, context.s(Str.M3U_DELETED, playlist.name))
                            render()
                        }
                    }
                )

                body.addView(row, matchWidth())
            }

            if (saved.isNotEmpty()) {
                body.addView(healthSection(context) { render() }, matchWidth())
            }

            body.addView(
                TextView(context).apply {
                    text = context.s(Str.M3U_NOTE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                    setPadding(0, dp(16), 0, 0)
                },
                matchWidth()
            )
        }

        val scroll = ScrollView(context).apply { addView(body) }
        render()

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.M3U_TITLE))
            .setView(scroll)
            .setNegativeButton(context.s(Str.M3U_CLOSE), null)
            .show()
    }

    private fun addDialog(context: Context, onSaved: () -> Unit) {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val nameInput = EditText(context).apply {
            hint = context.s(Str.M3U_NAME_HINT)
            inputType = InputType.TYPE_CLASS_TEXT
        }

        val urlInput = EditText(context).apply {
            hint = "https://ornek.com/liste.m3u"
            inputType = InputType.TYPE_CLASS_TEXT
        }

        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clipboardText = clipboard?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
        if (!clipboardText.isNullOrBlank() && isSupportedSource(clipboardText.trim())) {
            urlInput.setText(clipboardText.trim())
        }

        val layout = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(8))
            addView(TextView(context).apply {
                text = context.s(Str.M3U_NAME_LABEL)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            })
            addView(nameInput, matchWidth())
            addView(TextView(context).apply {
                text = context.s(Str.M3U_URL_LABEL)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(0, dp(10), 0, 0)
            })
            addView(urlInput, matchWidth())
        }

        AlertDialog.Builder(context)
            .setTitle(context.s(Str.M3U_NEW_TITLE))
            .setView(layout)
            .setPositiveButton(context.s(Str.M3U_SAVE)) { _, _ ->
                val name = nameInput.text.toString().trim()
                val url = urlInput.text.toString().trim()

                when {
                    name.isEmpty() -> toast(context, context.s(Str.M3U_NAME_EMPTY))

                    !isSupportedSource(url) -> toast(context, context.s(Str.M3U_URL_INVALID))

                    M3UStore.playlists().any { it.name.equals(name, ignoreCase = true) } ->
                        toast(context, context.s(Str.M3U_EXISTS))

                    else -> {
                        M3UStore.add(name, url)
                        M3UStore.sync()
                        refreshHost()
                        toast(context, context.s(Str.M3U_ADDED, name))
                        onSaved()
                    }
                }
            }
            .setNegativeButton(context.s(Str.M3U_CANCEL), null)
            .show()
    }

    /** Kanal saglik taramasi bolumu: ozet, tarama dugmesi, gizleme anahtari. */
    private fun healthSection(context: Context, onChanged: () -> Unit): LinearLayout {
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).roundToInt()

        val deadCount = M3UStore.deadUrls().size
        val checkedAt = M3UStore.healthCheckedAt()

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(18), 0, 0)

            addView(TextView(context).apply {
                text = context.s(Str.M3U_HEALTH_TITLE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            })

            addView(TextView(context).apply {
                text = if (checkedAt <= 0L) {
                    context.s(Str.M3U_HEALTH_NEVER)
                } else {
                    context.s(Str.M3U_HEALTH_SUMMARY, deadCount, formatDate(checkedAt))
                }
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding(0, dp(4), 0, 0)
            })

            addView(Button(context).apply {
                text = context.s(Str.M3U_HEALTH_SCAN)
                setOnClickListener { startScan(context, onChanged) }
            }, matchWidth())

            addView(CheckBox(context).apply {
                text = context.s(Str.M3U_HEALTH_HIDE)
                isChecked = M3UStore.hideDead()
                setOnCheckedChangeListener { _, checked ->
                    M3UStore.setHideDead(checked)
                    M3UStore.refreshAll()
                    refreshHost()
                    onChanged()
                }
            }, matchWidth())

            if (deadCount > 0) {
                addView(Button(context).apply {
                    text = context.s(Str.M3U_HEALTH_CLEAR)
                    setOnClickListener {
                        M3UStore.clearHealth()
                        M3UStore.refreshAll()
                        refreshHost()
                        toast(context, context.s(Str.M3U_HEALTH_CLEARED))
                        onChanged()
                    }
                }, matchWidth())
            }

            addView(TextView(context).apply {
                text = context.s(Str.M3U_HEALTH_NOTE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(0, dp(6), 0, 0)
            }, matchWidth())
        }
    }

    /** Tum listelerin kanallarini arka planda dener; ilerleme penceresi gosterir. */
    private fun startScan(context: Context, onChanged: () -> Unit) {
        val progress = AlertDialog.Builder(context)
            .setTitle(context.s(Str.M3U_HEALTH_SCANNING))
            .setMessage(context.s(Str.M3U_HEALTH_PROGRESS, 0, 0))
            .setNegativeButton(context.s(Str.M3U_CANCEL), null)
            .create()

        val handler = Handler(Looper.getMainLooper())
        val cancelled = AtomicBoolean(false)
        progress.setOnDismissListener { cancelled.set(true) }
        progress.show()

        Thread {
            val entries = runCatching { M3UStore.scanEntries() }
                .getOrDefault(emptyList())

            if (entries.isEmpty()) {
                handler.post {
                    progress.dismiss()
                    toast(context, context.s(Str.M3U_HEALTH_EMPTY))
                }
                return@Thread
            }

            val result = ChannelHealth.scan(
                entries = entries,
                onProgress = { done, total ->
                    handler.post {
                        if (progress.isShowing) {
                            progress.setMessage(context.s(Str.M3U_HEALTH_PROGRESS, done, total))
                        }
                    }
                },
                isCancelled = { cancelled.get() },
            )

            handler.post {
                val wasCancelled = cancelled.get()
                progress.dismiss()

                if (wasCancelled) {
                    toast(context, context.s(Str.M3U_HEALTH_CANCELLED))
                    return@post
                }

                M3UStore.saveHealth(result.deadUrls)
                M3UStore.refreshAll()
                refreshHost()
                toast(context, context.s(Str.M3U_HEALTH_DONE, result.alive, result.dead))
                onChanged()
            }
        }.start()
    }

    private fun formatDate(time: Long): String =
        SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(time))

    private fun isSupportedSource(source: String): Boolean {
        if (source.isBlank()) return false
        return source.startsWith("http://", ignoreCase = true) ||
            source.startsWith("https://", ignoreCase = true) ||
            source.startsWith("file://", ignoreCase = true) ||
            source.startsWith("/")
    }

    /** Yeni saglayici listesinin ana sayfaya yansimasi icin. */
    private fun refreshHost() {
        runCatching { APIHolder.initAll() }
        runCatching { MainActivity.reloadHomeEvent.invoke(true) }
    }

    private fun toast(context: Context, message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    private fun matchWidth() = LinearLayout.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.WRAP_CONTENT
    )
}
