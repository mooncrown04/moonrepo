package com.mooncrown04.mooncrown

import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.mooncrown04.fontplugin.CloudStreamTheme
import com.mooncrown04.fontplugin.ComposeFontApplier
import com.mooncrown04.fontplugin.FontPreferences
import com.mooncrown04.fontplugin.FontLoader
import com.mooncrown04.fontplugin.FontSettingsDialog
import com.mooncrown04.fontplugin.KeySettingsDialog
import com.mooncrown04.fontplugin.PosterLayout
import com.mooncrown04.fontplugin.Str
import com.mooncrown04.fontplugin.s
import com.mooncrown04.m3u.M3UStore
import com.mooncrown04.m3u.M3USettingsDialog
import kotlin.math.roundToInt

/**
- Birlesik eklentinin disli ekrani.
 *
- Kartli (rounded) bolumlerden olusur: Gorunum, Yayin, Yedek. Her satir bir
- islem acar; alt ekranlar kendi dialoglaridir. Renkler uygulamanin temasindan
- alinir; boylece acik/koyu temada ve D-pad odaginda duzgun gorunur.
 */
object MooncrownSettingsDialog {

    private const val PLUGIN_VERSION = "v25"

    fun show(context: Context) {
        val skin = Skin(context)
        var dialog: AlertDialog? = null

        val body = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(skin.dp(20), skin.dp(4), skin.dp(20), skin.dp(14))
        }

        fun add(view: View, topMargin: Int = 0) {
            val params = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            params.topMargin = skin.dp(topMargin)
            body.addView(view, params)
        }

        add(skin.header(PLUGIN_VERSION))

        // Tanilama: Compose yazilari bulunup boyanabiliyor mu (surum testi icin).
        ComposeFontApplier.lastReport?.let { report ->
            add(
                TextView(context).apply {
                    text = "Compose: ${report.views} view · ${report.styled}/${report.texts} text" +
                        (report.error?.let { " · $it" } ?: "")
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
                    setTextColor(skin.subtitleColor)
                    setPadding(skin.dp(4), skin.dp(6), skin.dp(4), 0)
                }
            )
        }

        // ---------------------------------------------------------------- GORUNUM
        add(skin.section(context.s(Str.MS_SECTION_LOOK)), 6)

        add(
            skin.row(
                title = context.s(Str.FD_SECTION_FONT),
                subtitle = context.s(
                    Str.MS_NOW,
                    FontLoader.displayName(context, FontPreferences.spec(context)),
                ),
                value = "›"
            ) {
                dialog?.dismiss()
                FontSettingsDialog.show(context, FontSettingsDialog.Section.FONT)
            }
        )

        add(
            skin.row(
                title = context.s(Str.FD_SECTION_THEME),
                subtitle = context.s(
                    Str.MS_NOW,
                    CloudStreamTheme.label(context, CloudStreamTheme.current(context)),
                ),
                value = "›"
            ) {
                dialog?.dismiss()
                FontSettingsDialog.show(context, FontSettingsDialog.Section.THEME)
            },
            8
        )

        add(
            skin.row(
                title = context.s(Str.MS_KEYS_TITLE),
                subtitle = context.s(Str.MS_KEYS_SUB),
                value = "›"
            ) {
                dialog?.dismiss()
                KeySettingsDialog.show(context)
            },
            8
        )

        add(
            skin.row(
                title = context.s(Str.MS_POSTER_TITLE),
                subtitle = context.s(Str.MS_POSTER_SUB),
                value = shortLayoutLabel(context, PosterLayout.mode(context))
            ) {
                dialog?.dismiss()
                PosterLayout.showModeDialog(context)
            },
            8
        )

        // ------------------------------------------------------------------ YAYIN
        add(skin.section(context.s(Str.MS_SECTION_LIVE)), 6)

        val playlistCount = M3UStore.playlists().size
        add(
            skin.row(
                title = context.s(Str.MS_M3U_TITLE),
                subtitle = if (playlistCount == 0) {
                    context.s(Str.MS_M3U_NONE)
                } else {
                    context.s(Str.MS_M3U_COUNT, playlistCount)
                },
                value = if (playlistCount == 0) null else playlistCount.toString()
            ) {
                dialog?.dismiss()
                M3USettingsDialog.show(context)
            }
        )

        // ------------------------------------------------------------------ TAKIP
        add(skin.section(context.s(Str.MS_SECTION_FOLLOW)), 6)

        val follow = FollowList.load()
        add(
            skin.row(
                title = context.s(Str.MS_FOLLOW_TITLE),
                subtitle = if (follow.isEmpty()) {
                    context.s(Str.MS_FOLLOW_SUB_EMPTY)
                } else {
                    context.s(Str.MS_FOLLOW_SUB, follow.size, follow.count { it.fresh })
                },
                value = if (follow.isEmpty()) null else follow.size.toString()
            ) {
                dialog?.dismiss()
                MooncrownFollowDialog.show(context)
            }
        )

        // ------------------------------------------------------------------- YEDEK
        add(skin.section(context.s(Str.MS_SECTION_BACKUP)), 6)

        add(
            skin.row(
                title = context.s(Str.MS_BACKUP_TITLE),
                subtitle = context.s(Str.MS_BACKUP_SUB),
                value = "›"
            ) {
                dialog?.dismiss()
                MooncrownBackupDialog.show(context)
            }
        )

        add(
            TextView(context).apply {
                text = context.s(Str.MS_BACKUP_NOTE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(skin.subtitleColor)
                setPadding(skin.dp(4), skin.dp(14), skin.dp(4), 0)
            }
        )

        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(body)
        }

        dialog = AlertDialog.Builder(context)
            .setView(scroll)
            .setNegativeButton(context.s(Str.MS_CLOSE), null)
            .create()

        dialog.show()
    }

    /** Kart uzerinde kisa etiket (uzun aciklamayi tekrar etmemek icin). */
    private fun shortLayoutLabel(context: Context, mode: PosterLayout.Mode): String = when (mode) {
        PosterLayout.Mode.WIDE -> "16:9"
        PosterLayout.Mode.NORMAL -> context.s(Str.MS_POSTER_NORMAL_SHORT)
        PosterLayout.Mode.DEFAULT -> context.s(Str.MS_POSTER_DEFAULT_SHORT)
    }

    // --------------------------------------------------------------------- tema

    /**
- Ekranin renk/olcu yardimcisi. Renkler uygulamanin temasindan okunur;
- boylece acik ve koyu temada (ve ozel paletlerde) tutarli gorunur.
     */
    internal class Skin(private val context: Context) {

        private val density = context.resources.displayMetrics.density

        fun dp(value: Int): Int = (value * density).roundToInt()
        private fun dpf(value: Float): Float = value * density

        val textColor: Int
        val subtitleColor: Int
        val accent: Int

        private val cardFill: Int
        private val focusFill: Int
        private val rippleColor: Int

        init {
            textColor = resolveThemeColor(android.R.attr.textColorPrimary, Color.WHITE)
            accent = resolveThemeColor(android.R.attr.colorAccent, textColor)

            subtitleColor = Color.argb(
                0x9E, Color.red(textColor), Color.green(textColor), Color.blue(textColor)
            )
            cardFill = Color.argb(
                0x14, Color.red(textColor), Color.green(textColor), Color.blue(textColor)
            )
            focusFill = Color.argb(
                0x26, Color.red(accent), Color.green(accent), Color.blue(accent)
            )
            rippleColor = Color.argb(
                0x33, Color.red(accent), Color.green(accent), Color.blue(accent)
            )
        }

        private fun resolveThemeColor(attrResId: Int, fallback: Int): Int {
            val tv = TypedValue()
            if (!context.theme.resolveAttribute(attrResId, tv, true)) return fallback
            return if (tv.type in TypedValue.TYPE_FIRST_COLOR_INT..TypedValue.TYPE_LAST_COLOR_INT) {
                tv.data
            } else {
                context.getColor(tv.resourceId)
            }
        }

        fun header(version: String): View = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(14), dp(4), dp(4))

            addView(TextView(context).apply {
                text = "MooncrownPlugin"
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 21f)
                setTypeface(typeface, Typeface.BOLD)
                setTextColor(textColor)
            })

            addView(TextView(context).apply {
                text = context.s(Str.MS_HEADER_SUB, version)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(subtitleColor)
                setPadding(0, dp(3), 0, dp(12))
            })

            addView(View(context).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dpf(2f)
                    setColor(accent)
                }
                layoutParams = LinearLayout.LayoutParams(dp(48), dp(3))
            })
        }

        fun section(title: String): TextView = TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            setTextColor(accent)
            letterSpacing = 0.14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(4), dp(18), 0, dp(8))
        }

        fun row(
            title: String,
            subtitle: String?,
            value: String?,
            onClick: () -> Unit
        ): View = rowView(title, subtitle, value, onClick).first

        /**
- [row] ile ayni kart; sagdaki deger yazisi da dondurulur. Cagiran taraf
- (or. yedekleme ekrani) isareti guncellemek icin bu yaziyi tutabilir.
         */
        fun rowView(
            title: String,
            subtitle: String?,
            value: String?,
            onClick: () -> Unit
        ): Pair<View, TextView> {
            val container = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(16), dp(14), dp(14), dp(14))
                background = rowBackground()
                isClickable = true
                isFocusable = true
                setOnClickListener { onClick() }
            }

            val texts = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                )

                addView(TextView(context).apply {
                    text = title
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                    setTextColor(textColor)
                })

                if (!subtitle.isNullOrBlank()) {
                    addView(TextView(context).apply {
                        text = subtitle
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setTextColor(subtitleColor)
                        setPadding(0, dp(3), 0, 0)
                    })
                }
            }
            container.addView(texts)

            val valueView = TextView(context).apply {
                text = value ?: ""
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setTextColor(accent)
                setPadding(dp(10), 0, 0, 0)
            }
            if (!value.isNullOrBlank()) container.addView(valueView)

            return container to valueView
        }

        /** Yuvarlak kart; odakta ince aksan cercevesi, dokunusta dalga efekti. */
        private fun rowBackground(): Drawable {
            fun shape(fill: Int, stroke: Int?): GradientDrawable = GradientDrawable().apply {
                cornerRadius = dpf(16f)
                setColor(fill)
                if (stroke != null) setStroke(dpf(1.5f).roundToInt().coerceAtLeast(1), stroke)
            }

            val states = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), shape(focusFill, accent))
                addState(intArrayOf(), shape(cardFill, null))
            }

            return RippleDrawable(ColorStateList.valueOf(rippleColor), states, null)
        }
    }
}
