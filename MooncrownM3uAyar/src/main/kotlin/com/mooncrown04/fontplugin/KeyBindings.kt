package com.mooncrown04.fontplugin

import android.content.Context

/**
 * Tus atamalarinin gecerli oldugu ekran.
 *
 * Video oynarken (oynatici acik) ve ana sayfada (oynatici yok) ayni tusa farkli
 * islem atanabilir; iki profil birbirinden bagimsizdir.
 */
enum class KeyMode(val id: String, val label: Str) {
    VIDEO("video", Str.MODE_VIDEO),
    HOME("home", Str.MODE_HOME);

    companion object {
        fun fromId(id: String?): KeyMode? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Bir kumanda tusuna atanabilecek islemler.
 *
 * Listeler profile gore suzulur: video oynarken "Hesap" veya "Ana sayfa" gibi
 * gezinme islemleri, ana sayfada ise oynaticiya ozgu islemler gosterilmez.
 * Her profilde [ORIGINAL] (uygulamanin kendi davranisi) ve [NONE] (kapali)
 * secenekleri de bulunur.
 */
enum class KeyAction(
    val id: String,
    val label: Str,
    val navId: String? = null,
    val episode: EpisodeDirection? = null,
) {
    /**
     * Tusu eklenti hic ele almaz: uygulamanin kendi (orijinal) davranisi calisir.
     * "Eklentiyle gelen" bir islem atanmadigini belirtir.
     */
    ORIGINAL("original", Str.ACT_ORIGINAL),

    /** Tus eklenti tarafindan yok sayilir; islem yapilmaz. */
    NONE("none", Str.ACT_NONE),

    // ------------------------------------------------- yalniz ana sayfa
    HOME("home", Str.ACT_HOME, "navigation_home"),
    SEARCH("search", Str.ACT_SEARCH, "navigation_search"),
    QUICK_SEARCH("quick_search", Str.ACT_QUICK_SEARCH, "navigation_quick_search"),
    SETTINGS("settings", Str.ACT_SETTINGS, "navigation_settings"),
    GENERAL_SETTINGS("general", Str.ACT_GENERAL_SETTINGS, "navigation_settings_general"),
    EXTENSIONS("extensions", Str.ACT_EXTENSIONS, "navigation_settings_extensions"),
    ACCOUNT("account", Str.ACT_ACCOUNT, "navigation_settings_account"),

    // --------------------------------------------------- yalniz video
    PREV_EPISODE("prev_episode", Str.ACT_PREV_EPISODE, episode = EpisodeDirection.PREV),
    NEXT_EPISODE("next_episode", Str.ACT_NEXT_EPISODE, episode = EpisodeDirection.NEXT),
    FAVORITE("favorite", Str.ACT_FAVORITE),

    /** Yalnız yayında çalışan oynatıcı panelleri. */
    EPISODE_LIST("episode_list", Str.ACT_EPISODE_LIST),
    SOURCE("source", Str.ACT_SOURCE),
    TRACKS("tracks", Str.ACT_TRACKS),
    PLAY_PAUSE("play_pause", Str.ACT_PLAY_PAUSE),
    CHANNEL_PAD("channel_pad", Str.ACT_CHANNEL_PAD);

    /** Yalniz video oynarken anlamli (oynaticiya mudahale eden) islemler. */
    val videoOnly: Boolean
        get() = when (this) {
            PREV_EPISODE, NEXT_EPISODE, FAVORITE,
            EPISODE_LIST, SOURCE, TRACKS, PLAY_PAUSE, CHANNEL_PAD -> true
            else -> false
        }

    /** Yalniz ana sayfada (oynatici kapaliyken) anlamli gezinme islemleri. */
    val homeOnly: Boolean
        get() = when (this) {
            HOME, SEARCH, QUICK_SEARCH, SETTINGS, GENERAL_SETTINGS, EXTENSIONS, ACCOUNT -> true
            else -> false
        }

    /** Bu islem verilen profilde listelenir mi? */
    fun availableIn(mode: KeyMode): Boolean = when (mode) {
        KeyMode.VIDEO -> !homeOnly
        KeyMode.HOME -> !videoOnly
    }

    companion object {
        fun fromId(id: String?): KeyAction? = entries.firstOrNull { it.id == id }

        /** O profilde secilebilecek tum islemler (Orijinal ve Kapali dahil). */
        fun forMode(mode: KeyMode): List<KeyAction> = entries.filter { it.availableIn(mode) }
    }
}

enum class EpisodeDirection { PREV, NEXT }

/**
 * Bir fiziksel tus ve iki profildeki varsayilan davranisi.
 *
 * [videoAction] oynatici acikken, [homeAction] ana sayfada (video yokken) gecerlidir.
 * Bir profildeki varsayilan kapaliysa [videoEnabled]/[homeEnabled] false olur.
 *
 * [custom] true ise tus sonradan kumandadan tanitilmistir (kaldirilabilir).
 */
data class KeySpec(
    val code: Int,
    /** Yerelleştirilmiş adı olmayan tuşlar (kumandadan eklenenler) için yedek ad. */
    val label: String,
    /** Gomulu tuşların çevrilebilir adı; yoksa [label] kullanılır. */
    val labelStr: Str? = null,
    val videoAction: KeyAction,
    val homeAction: KeyAction,
    val videoEnabled: Boolean = true,
    val homeEnabled: Boolean = true,
    val custom: Boolean = false,
) {
    /** Cihaz diline göre tuş adı. */
    fun title(context: Context): String = labelStr?.let { context.s(it) } ?: label

    fun defaultAction(mode: KeyMode): KeyAction =
        if (mode == KeyMode.VIDEO) videoAction else homeAction

    fun defaultEnabled(mode: KeyMode): Boolean =
        if (mode == KeyMode.VIDEO) videoEnabled else homeEnabled
}
