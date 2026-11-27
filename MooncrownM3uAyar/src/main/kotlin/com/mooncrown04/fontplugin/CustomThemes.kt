package com.mooncrown04.fontplugin

import android.content.Context
import android.graphics.Color

/**
 * Eklentinin kendi renk paletleri.
 *
 * CloudStream'in app_theme_key anahtari yalnizca sabit stilleri kabul ettigi icin
 * bu paletler uygulama tarafindan degil, CustomThemeApplier tarafindan View agacina
 * uygulanir. Compose ekranlari bu boyamadan etkilenmez.
 */
object CustomThemes {

    data class Palette(
        val id: String,
        val name: String,
        val background: Int,
        val darker: Int,
        val gray: Int,
        val item: Int,
        val text: Int,
        val secondaryText: Int,
        val icon: Int,
        val light: Boolean,
    )

    private const val PREFIX = "custom:"
    private const val KEY = "font_plugin_custom_theme"

    /** Tek ozel palet: Galatasaray (bordo). */
    val all: List<Palette> = listOf(
        Palette(
            id = "gs",
            name = "Galatasaray",
            background = Color.parseColor("#2B040D"),
            darker = Color.parseColor("#1A0207"),
            gray = Color.parseColor("#A90432"),
            item = Color.parseColor("#800325"),
            text = Color.parseColor("#FDB912"),
            secondaryText = Color.parseColor("#D08D9A"),
            icon = Color.parseColor("#FDB912"),
            light = false,
        ),
    )

    /**
     * Kaldirilan paletlerin eski kimlikleri. Kayitli tercih eski kimlikteyse
     * (gs_bordo / gs_ters / gs_kirmizi) tek kalan Galatasaray paletine cevrilir.
     */
    private val legacyIds = setOf("gs_bordo", "gs_ters", "gs_kirmizi")

    fun customValue(palette: Palette): String = PREFIX + palette.id

    fun isCustom(value: String): Boolean = value.startsWith(PREFIX)

    fun idOf(value: String): String? =
        if (isCustom(value)) value.removePrefix(PREFIX) else null

    fun byId(id: String?): Palette? {
        val direct = all.firstOrNull { it.id == id }
        if (direct != null) return direct
        return if (id != null && legacyIds.contains(id)) all.first() else null
    }

    fun byValue(value: String): Palette? = byId(idOf(value))

    fun active(context: Context): Palette? = byId(storedId(context))

    fun set(context: Context, palette: Palette?) {
        prefs(context).edit().apply {
            if (palette == null) remove(KEY) else putString(KEY, palette.id)
        }.apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY).apply()
    }

    private fun storedId(context: Context): String? =
        prefs(context).getString(KEY, null)

    private fun prefs(context: Context) = context.applicationContext
        .getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)
}
