package com.mooncrown04.mooncrown

import android.content.Context
import android.content.SharedPreferences
import com.mooncrown04.fontplugin.Str
import org.json.JSONArray
import org.json.JSONObject

/**
 * Ayarlari iki ayri grupta bolum bolum yedekler ve geri yukler.
 *
 *  - MOONCROWN: bu eklentinin kendi ayarlari (M3U listeleri, favoriler, font,
 *    tema, kumanda tuslari, afis duzeni).
 *  - CLOUDSTREAM: uygulamanin orijinal ayarlari (depo adresleri, yuklu depolar
 *    ve eklentiler, oynatici, altyazi, gorunum, indirme ve geri kalanlar).
 *
 * CloudStream ayarlari iki tercih dosyasindadir: depolar/eklentiler
 * "rebuild_preference" dosyasinda (REPOSITORIES_KEY, PLUGINS_KEY,
 * PLUGINS_KEY_LOCAL), klasik ayar ekraninin secenekleri ise
 * "<paket>_preferences" dosyasindadir. Ikisi de okunur.
 *
 * Dosya bicimi:
 * {
 *   "plugin": "MooncrownPlugin", "format": 3, "date": ..., "count": ...,
 *   "sections": { "repos": { "count": 1, "prefs": { "<dosya>": { ... } } } },
 *   "prefs": { ... }            // eski surumlerin okuyabildigi birlesik blok
 * }
 *
 * Hesap/oturum bilgileri (token, kullanici adi), sifreleme anahtari ve dosya
 * yollari guvenlik/cihaz uyumu icin yedege alinmaz; CloudStream'in kendi
 * yedegi de bu anahtarlari disarida birakir.
 */
object SettingsBackup {

    private const val FORMAT = 3
    private const val PLUGIN = "MooncrownPlugin"

    /** CloudStream'in depolar ve eklentiler icin kullandigi tercih dosyasi. */
    private const val CLOUD_PREFS = "rebuild_preference"

    /** Yedek ekranindaki iki ana grup. */
    enum class Group(val title: Str, val description: Str) {
        PLUGIN(
            Str.SB_GROUP_PLUGIN_TITLE,
            Str.SB_GROUP_PLUGIN_DESC,
        ),
        CLOUDSTREAM(
            Str.SB_GROUP_CLOUD_TITLE,
            Str.SB_GROUP_CLOUD_DESC,
        );

        val sections: List<Section>
            get() = Section.values().filter { it.group == this }
    }

    /** Yedeklenebilen ayar bolumleri. */
    enum class Section(
        val id: String,
        val group: Group,
        val title: Str,
        val description: Str,
    ) {
        // ------------------------------------------------------ Mooncrown
        PLAYLISTS(
            "playlists",
            Group.PLUGIN,
            Str.SB_PLAYLISTS_TITLE,
            Str.SB_PLAYLISTS_DESC,
        ),
        CHANNELS(
            "channels",
            Group.PLUGIN,
            Str.SB_CHANNELS_TITLE,
            Str.SB_CHANNELS_DESC,
        ),
        FONT(
            "font",
            Group.PLUGIN,
            Str.SB_FONT_TITLE,
            Str.SB_FONT_DESC,
        ),
        THEME(
            "theme",
            Group.PLUGIN,
            Str.SB_THEME_TITLE,
            Str.SB_THEME_DESC,
        ),
        KEYS(
            "keys",
            Group.PLUGIN,
            Str.SB_KEYS_TITLE,
            Str.SB_KEYS_DESC,
        ),
        POSTERS(
            "posters",
            Group.PLUGIN,
            Str.SB_POSTERS_TITLE,
            Str.SB_POSTERS_DESC,
        ),

        // ----------------------------------------------------- CloudStream
        REPOS(
            "repos",
            Group.CLOUDSTREAM,
            Str.SB_REPOS_TITLE,
            Str.SB_REPOS_DESC,
        ),
        EXTENSIONS(
            "extensions",
            Group.CLOUDSTREAM,
            Str.SB_EXT_TITLE,
            Str.SB_EXT_DESC,
        ),
        PLAYER(
            "player",
            Group.CLOUDSTREAM,
            Str.SB_PLAYER_TITLE,
            Str.SB_PLAYER_DESC,
        ),
        LOOK(
            "look",
            Group.CLOUDSTREAM,
            Str.SB_LOOK_TITLE,
            Str.SB_LOOK_DESC,
        ),
        DOWNLOADS(
            "downloads",
            Group.CLOUDSTREAM,
            Str.SB_DOWNLOADS_TITLE,
            Str.SB_DOWNLOADS_DESC,
        ),
        OTHER(
            "other",
            Group.CLOUDSTREAM,
            Str.SB_OTHER_TITLE,
            Str.SB_OTHER_DESC,
        );

        companion object {
            fun fromId(id: String?): Section? = values().firstOrNull { it.id == id }
        }
    }

    /**
     * Bir bolumun hangi tercih dosyasindan hangi anahtarlari alacagi.
     * [all] true ise dosyadaki geri kalan butun anahtarlar alinir.
     */
    private class Slot(
        val section: Section,
        val prefsName: String,
        val exact: Set<String> = emptySet(),
        val prefixes: List<String> = emptyList(),
        val all: Boolean = false,
        /** CloudStream bolumleri eklentinin kendi anahtarlarini almaz. */
        val skipOwnKeys: Boolean = false,
    ) {
        fun accepts(key: String): Boolean {
            if (key in SENSITIVE_KEYS) return false
            if (SENSITIVE_PREFIXES.any { key.startsWith(it) }) return false
            if (skipOwnKeys && isOwnKey(key)) return false
            return all || key in exact || prefixes.any { key.startsWith(it) }
        }
    }

    /** Hesap, oturum ve cihaza ozel yollar: tasinmaz. */
    private val SENSITIVE_KEYS = setOf(
        "auth_tokens",
        "auth_ids",
        "access_token",
        "refresh_token",
        "biometric_key",
        "nginx_user",
        "download_path_key",
        "download_path_key_visual",
        "backup_path_key",
        "backup_dir_path_key",
        "backup_dir_key",
        "anilist_token",
        "anilist_user",
        "mal_user",
        "mal_token",
        "mal_refresh_token",
        "mal_unixtime",
        "open_subtitles_user",
        "subdl_user",
        "simkl_token",
        "BACKUP_download_episode_cache",
        "download_episode_cache",
        "download_info",
        "download_resume_queue_key",
        "download_resume_2",
        "download_queue_key",
        "auto_download_plugins_key2",
    )

    private val SENSITIVE_PREFIXES = listOf(
        "anilist_",
        "mal_",
        "simkl_",
        "auth_",
        "open_subtitles_",
        "subdl_",
    )

    /** Eklentinin kendi anahtarlari (CloudStream grubunda tekrarlanmasin). */
    private val OWN_KEYS = setOf(
        "app_theme_key",
        "font_plugin_custom_theme",
        "font_plugin_digit_jump",
        "font_plugin_custom_keys",
    )

    private val OWN_PREFIXES = listOf(
        "font_plugin_key_action_",
        "font_plugin_key_enabled_",
        "font_plugin_key_icon_",
    )

    private fun isOwnKey(key: String): Boolean =
        key in OWN_KEYS || OWN_PREFIXES.any { key.startsWith(it) }

    // CloudStream ayar anahtarlarini konuya gore ayiran onekler.
    private val PLAYER_PREFIXES = listOf(
        "player_", "quality_", "video_", "speedup", "autoplay", "subtitle",
        "subtitles_", "sub_", "opensubtitles", "resume_", "seek_", "pip_",
        "picture_in_picture", "chromecast", "cast_", "hardware_", "software_decoding",
        "audio_", "decoder", "buffer", "next_episode", "skip_", "watch_quality",
        "start_paused", "preview_seekbar", "hide_player_control", "rotate_video",
        "auto_rotate_video", "double_tap", "swipe_", "aspect_ratio",
    )

    private val LOOK_PREFIXES = listOf(
        "app_theme", "app_layout", "app_language", "locale_", "poster_",
        "primary_color", "title_", "overscan", "bottom_title", "tv_layout",
        "themes_", "theme_", "show_", "nsfw", "custom_site", "user_custom_sites",
        "legal_notice", "navigation_", "random_button", "episode_sync",
        "confirm_exit", "pop_exit", "ui_",
    )

    private val DOWNLOAD_PREFIXES = listOf(
        "download", "dns_", "jsdelivr", "concurrent", "wifi_", "network",
        "proxy_", "torrent_", "parallel_downloads", "auto_download",
        "automatic_", "manual_", "update_", "install_prerelease",
        "check_for_update", "apk_installer", "battery_", "logcat", "show_logcat",
    )

    /** Butun bolumlerin tercih dosyasi/anahtar eslesmeleri (sirayla). */
    private fun slots(context: Context): List<Slot> {
        val app = "${context.packageName}_preferences"
        val result = ArrayList<Slot>()

        // ------------------------------------------------------- Mooncrown
        result += Slot(Section.PLAYLISTS, "m3u_plugin_store", setOf("playlists"))
        result += Slot(
            Section.CHANNELS,
            "m3u_plugin_store",
            setOf("favorites", "recent", "current_channel"),
        )
        result += Slot(Section.FONT, "cloudstream_font_plugin", setOf("font_spec"))
        result += Slot(Section.POSTERS, "cloudstream_font_plugin", setOf("poster_layout_mode"))
        result += Slot(Section.THEME, app, setOf("app_theme_key", "font_plugin_custom_theme"))
        result += Slot(
            Section.KEYS,
            app,
            setOf("font_plugin_digit_jump", "font_plugin_custom_keys"),
            listOf(
                "font_plugin_key_action_",
                "font_plugin_key_enabled_",
                "font_plugin_key_icon_",
            ),
        )

        // ---------------------------------------------------- CloudStream
        val cloudFiles = listOf(CLOUD_PREFS, app)

        for (name in cloudFiles) {
            result += Slot(Section.REPOS, name, setOf("REPOSITORIES_KEY"))
            result += Slot(Section.EXTENSIONS, name, setOf("PLUGINS_KEY", "PLUGINS_KEY_LOCAL"))
        }
        for (name in cloudFiles) {
            result += Slot(Section.PLAYER, name, prefixes = PLAYER_PREFIXES, skipOwnKeys = true)
            result += Slot(Section.LOOK, name, prefixes = LOOK_PREFIXES, skipOwnKeys = true)
            result += Slot(Section.DOWNLOADS, name, prefixes = DOWNLOAD_PREFIXES, skipOwnKeys = true)
        }
        // "Diger" her zaman en sonda: kalan anahtarlari toplar.
        for (name in cloudFiles) {
            result += Slot(Section.OTHER, name, all = true, skipOwnKeys = true)
        }
        return result
    }

    /**
     * Secilen bolumlerin dolu kayitlarini toplar (bolum -> dosya -> anahtar).
     * Her anahtar yalnizca bir bolume yazilir; "Diger" kalanlari alir.
     */
    private fun collect(
        context: Context,
        sections: Set<Section>,
    ): LinkedHashMap<Section, JSONObject> {
        val all = LinkedHashMap<Section, JSONObject>()
        val claimed = HashMap<String, MutableSet<String>>()

        for (slot in slots(context)) {
            val stored = prefs(context, slot.prefsName).all
            val taken = claimed.getOrPut(slot.prefsName) { HashSet() }
            val encoded = JSONObject()
            var hasAny = false

            for (key in stored.keys.sorted()) {
                if (key in taken) continue
                if (!slot.accepts(key)) continue

                val value = encode(stored[key]) ?: continue
                encoded.put(key, value)
                taken.add(key)
                hasAny = true
            }
            if (!hasAny) continue

            all.getOrPut(slot.section) { JSONObject() }.put(slot.prefsName, encoded)
        }

        val result = LinkedHashMap<Section, JSONObject>()
        for (section in Section.values()) {
            val entry = all[section] ?: continue
            if (section in sections) result[section] = entry
        }
        return result
    }

    /** Secilen bolumleri JSON metni olarak dondurur. */
    fun export(
        context: Context,
        sections: Collection<Section> = Section.values().toList(),
    ): String {
        val data = collect(context, sections.toSet())

        val sectionJson = JSONObject()
        val merged = JSONObject()
        var total = 0

        for ((section, files) in data) {
            var count = 0
            for (name in files.keys()) {
                val block = files.optJSONObject(name) ?: continue
                count += block.length()

                val target = merged.optJSONObject(name)
                    ?: JSONObject().also { merged.put(name, it) }
                for (key in block.keys()) target.put(key, block.get(key))
            }

            total += count
            sectionJson.put(
                section.id,
                JSONObject().put("count", count).put("prefs", files),
            )
        }

        return JSONObject()
            .put("plugin", PLUGIN)
            .put("format", FORMAT)
            .put("date", System.currentTimeMillis())
            .put("count", total)
            .put("sections", sectionJson)
            // Eski surumler (v12 ve oncesi) tek "prefs" blogunu okur.
            .put("prefs", merged)
            .toString(2)
    }

    /** Yedegi geri yukler; geri yuklenen ayar sayisini dondurur. */
    fun restore(
        context: Context,
        json: String,
        sections: Collection<Section> = Section.values().toList(),
    ): Result<Int> = runCatching {
        val root = JSONObject(json)
        require(root.optString("plugin") == PLUGIN) {
            "Bu metin bir MooncrownPlugin yedeği değil"
        }

        val chosen = collectFromBackup(context, root, sections.toSet())
        require(chosen.isNotEmpty()) { "Seçilen bölümler için yedekte ayar yok" }

        val slots = slots(context)
        var restored = 0

        for ((section, files) in chosen) {
            for (slot in slots.filter { it.section == section }) {
                val data = files.optJSONObject(slot.prefsName) ?: continue
                val editor = prefs(context, slot.prefsName).edit()

                val keys = data.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (!slot.accepts(key)) continue

                    val item = data.optJSONObject(key) ?: continue
                    if (apply(editor, key, item)) restored++
                }

                editor.apply()
            }
        }

        require(restored > 0) { "Yedekte tanınan ayar bulunamadı" }
        restored
    }

    /**
     * Yedekte secilen bolumlerden hangilerinin kac kaydi oldugunu dondurur.
     * Gecersiz metinde ya da secilen bolumlerin hicbiri yedekte yoksa null.
     */
    fun preview(
        context: Context,
        json: String,
        sections: Collection<Section> = Section.values().toList(),
    ): List<Pair<Section, Int>>? = runCatching {
        val root = JSONObject(json)
        if (root.optString("plugin") != PLUGIN) {
            null
        } else {
            val chosen = sections.toSet()
            val data = collectFromBackup(context, root, chosen)
            val slots = slots(context)
            val found = ArrayList<Pair<Section, Int>>()

            for (section in Section.values()) {
                if (section !in chosen) continue
                val files = data[section] ?: continue

                var count = 0
                for (slot in slots.filter { it.section == section }) {
                    val block = files.optJSONObject(slot.prefsName) ?: continue
                    count += block.keys().asSequence().count { slot.accepts(it) }
                }
                if (count > 0) found.add(section to count)
            }

            found.ifEmpty { null }
        }
    }.getOrNull()

    /** Her bolumde su an kac kayit oldugunu dondurur. */
    fun counts(context: Context): Map<Section, Int> {
        val data = collect(context, Section.values().toSet())
        return Section.values().associateWith { section ->
            val files = data[section] ?: return@associateWith 0
            files.keys().asSequence().sumOf { name ->
                files.optJSONObject(name)?.length() ?: 0
            }
        }
    }

    /**
     * Yeni bicimde bolum bolum, eski bicimde tek "prefs" blogundan okur.
     * Eski yedekteki her anahtar ilk eslesen bolume yazilir.
     */
    private fun collectFromBackup(
        context: Context,
        root: JSONObject,
        sections: Set<Section>,
    ): LinkedHashMap<Section, JSONObject> {
        val result = LinkedHashMap<Section, JSONObject>()

        val direct = root.optJSONObject("sections")
        if (direct != null) {
            for (section in Section.values()) {
                if (section !in sections) continue
                val entry = direct.optJSONObject(section.id) ?: continue
                val files = entry.optJSONObject("prefs") ?: continue
                if (files.length() > 0) result[section] = files
            }
            return result
        }

        val merged = root.optJSONObject("prefs") ?: return result
        val slots = slots(context)
        val claimed = HashMap<String, MutableSet<String>>()

        for (slot in slots) {
            if (slot.section !in sections) continue
            val block = merged.optJSONObject(slot.prefsName) ?: continue
            if (block.length() == 0) continue

            val taken = claimed.getOrPut(slot.prefsName) { HashSet() }
            val target = result.getOrPut(slot.section) { JSONObject() }
            val files = target.optJSONObject(slot.prefsName)
                ?: JSONObject().also { target.put(slot.prefsName, it) }

            for (key in block.keys()) {
                if (key in taken) continue
                if (!slot.accepts(key)) continue
                files.put(key, block.get(key))
                taken.add(key)
            }
            if (files.length() == 0) target.remove(slot.prefsName)
        }

        val cleaned = LinkedHashMap<Section, JSONObject>()
        for ((section, files) in result) {
            if (files.length() > 0) cleaned[section] = files
        }
        return cleaned
    }

    private fun apply(editor: SharedPreferences.Editor, key: String, item: JSONObject): Boolean {
        when (item.optString("t")) {
            "s" -> editor.putString(key, item.optString("v"))
            "b" -> editor.putBoolean(key, item.optBoolean("v"))
            "i" -> editor.putInt(key, item.optInt("v"))
            "l" -> editor.putLong(key, item.optLong("v"))
            "f" -> editor.putFloat(key, item.optDouble("v").toFloat())
            "set" -> {
                val array = item.optJSONArray("v") ?: JSONArray()
                val set = HashSet<String>(array.length())
                for (index in 0 until array.length()) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let { set.add(it) }
                }
                editor.putStringSet(key, set)
            }
            else -> return false
        }
        return true
    }

    private fun encode(value: Any?): JSONObject? = when (value) {
        null -> null
        is String -> JSONObject().put("t", "s").put("v", value)
        is Boolean -> JSONObject().put("t", "b").put("v", value)
        is Int -> JSONObject().put("t", "i").put("v", value)
        is Long -> JSONObject().put("t", "l").put("v", value)
        is Float -> JSONObject().put("t", "f").put("v", value.toDouble())
        is Set<*> -> JSONObject().put("t", "set").put(
            "v",
            JSONArray(value.mapNotNull { it?.toString() }),
        )
        else -> null
    }

    private fun prefs(context: Context, name: String): SharedPreferences =
        context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
}
