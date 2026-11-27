package com.mooncrown04.m3u

import android.content.Context
import android.content.SharedPreferences
import com.lagradost.cloudstream3.APIHolder
import com.lagradost.cloudstream3.plugins.Plugin
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Ayarlardan eklenen M3U listelerini saklar ve her liste icin ayri bir
 * saglayiciyi (provider) CloudStream'e kaydeder.
 *
 * Boylece CloudStream'in saglayici listesinde "Spor", "Haber" gibi ayri
 * eklenti girdileri olusur; her M3U ayri bir eklenti gibi davranir.
 */
object M3UStore {

    private const val PREFS_NAME = "m3u_plugin_store"
    private const val KEY_PLAYLISTS = "playlists"
    private const val KEY_FAVORITES = "favorites"
    private const val KEY_RECENT = "recent"
    private const val KEY_CURRENT = "current_channel"
    private const val KEY_DEAD = "dead_channels"
    private const val KEY_HEALTH_AT = "health_checked_at"
    private const val KEY_HIDE_DEAD = "hide_dead"
    private const val MAX_RECENT = 20
    private const val MAX_FAVORITES = 100

    data class Playlist(
        val id: String = "",
        val name: String = "",
        val url: String = "",
    )

    @Volatile
    private var prefs: SharedPreferences? = null

    /** Uygulama baglami; saglayicilar arayuz metinlerini bununla cevirir. */
    @Volatile
    private var appContext: Context? = null

    val context: Context?
        get() = appContext

    private var plugin: Plugin? = null

    /** Kayitli saglayicilar: playlist id -> provider */
    private val active = LinkedHashMap<String, M3UProvider>()

    fun init(context: Context) {
        appContext = context.applicationContext
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun bind(plugin: Plugin) {
        this.plugin = plugin
    }

    fun playlists(): List<Playlist> {
        val raw = prefs?.getString(KEY_PLAYLISTS, null)
        if (raw.isNullOrBlank()) return emptyList()

        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val url = item.optString("url").trim()
                val name = item.optString("name").trim()
                if (url.isEmpty() || name.isEmpty()) {
                    null
                } else {
                    Playlist(
                        id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                        name = name,
                        url = url,
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun add(name: String, url: String) {
        val playlist = Playlist(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            url = url.trim(),
        )
        save(playlists() + playlist)
    }

    fun remove(id: String) {
        save(playlists().filterNot { it.id == id })
    }

    /** Tum eklenti verisini siler (liste + favori + son izlenen). */
    fun clearFavorites() {
        prefs?.edit()?.remove(KEY_FAVORITES)?.remove(KEY_RECENT)?.remove(KEY_CURRENT)?.apply()
    }

    // ------------------------------------------------------- kanal sagligi

    /** Son taramada acilmayan kanal adresleri. */
    fun deadUrls(): Set<String> {
        val raw = prefs?.getString(KEY_DEAD, null)
        if (raw.isNullOrBlank()) return emptySet()

        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optString(index).ifBlank { null }
            }.toSet()
        }.getOrDefault(emptySet())
    }

    /** Son taramanin zamani (0 = hic taranmadi). */
    fun healthCheckedAt(): Long = prefs?.getLong(KEY_HEALTH_AT, 0L) ?: 0L

    /** Acilmayan kanallar listelerden gizlensin mi? */
    fun hideDead(): Boolean = prefs?.getBoolean(KEY_HIDE_DEAD, false) ?: false

    fun setHideDead(value: Boolean) {
        prefs?.edit()?.putBoolean(KEY_HIDE_DEAD, value)?.apply()
    }

    /** Tarama sonucunu kaydeder (onceki sonucun yerine gecer). */
    fun saveHealth(dead: Set<String>) {
        val array = JSONArray()
        dead.forEach { url -> array.put(url) }
        prefs?.edit()
            ?.putString(KEY_DEAD, array.toString())
            ?.putLong(KEY_HEALTH_AT, System.currentTimeMillis())
            ?.apply()
        ChannelHealth.invalidateCache()
    }

    fun clearHealth() {
        prefs?.edit()?.remove(KEY_DEAD)?.remove(KEY_HEALTH_AT)?.apply()
        ChannelHealth.invalidateCache()
    }

    /** Tarama icin: tum listelerin kanallari (onbellekte varsa oradan). */
    fun scanEntries(): List<M3UEntry> = active.values.flatMap { provider ->
        runCatching { provider.entries() }.getOrDefault(emptyList())
    }

    /**
     * Tum saglayicilarin onbellegini temizler; bir sonraki ana sayfa isteginde
     * listeler yeniden indirilir. "Listeleri yenile" dugmesi bunu kullanir.
     */
    fun refreshAll() {
        active.values.forEach { provider -> runCatching { provider.reload() } }
    }

    /** Son indirme hatalari: liste adi -> hata metni (henuz yuklenmemisse yok). */
    fun errors(): Map<String, String> = active.values
        .mapNotNull { provider -> provider.lastError?.let { provider.name to it } }
        .toMap()

    /**
     * Favori kanallar (en yeni once). Her oge, kanal bilgisini tasiyan JSON'dur
     * (ChannelJson) ve dogrudan oynatilabilir.
     */
    fun favorites(): List<String> = readChannels(KEY_FAVORITES)

    /** Son izlenen kanallar (en yeni once, en fazla [MAX_RECENT]). */
    fun recent(): List<String> = readChannels(KEY_RECENT)

    /** En son oynatilan kanalin JSON'u; favori tusu bunu kullanir. */
    fun currentChannel(): String? = prefs?.getString(KEY_CURRENT, null)?.ifBlank { null }

    fun currentChannelName(): String? = currentChannel()
        ?.let { ChannelJson.decode(it) }
        ?.name
        ?.ifBlank { null }

    /** Kanal zaten favorilerde mi? Kanal adresi (url) kimlik olarak kullanilir. */
    fun isFavorite(data: String): Boolean {
        val url = ChannelJson.decode(data)?.url ?: return false
        return favorites().any { ChannelJson.decode(it)?.url == url }
    }

    /** Favorilere ekler/cikarir; eklendiyse true doner. */
    fun toggleFavorite(data: String): Boolean {
        val channel = ChannelJson.decode(data) ?: return false
        val list = favorites()
        val exists = list.any { ChannelJson.decode(it)?.url == channel.url }

        val next = if (exists) {
            list.filterNot { ChannelJson.decode(it)?.url == channel.url }
        } else {
            (listOf(data) + list).take(MAX_FAVORITES)
        }
        writeChannels(KEY_FAVORITES, next)
        return !exists
    }

    /** Bir kanal oynatildiginda cagrilir: "son izlenenler" listesini gunceller. */
    fun recordWatched(data: String) {
        val channel = ChannelJson.decode(data) ?: return
        prefs?.edit()?.putString(KEY_CURRENT, data)?.apply()

        val next = (listOf(data) + recent()
            .filterNot { ChannelJson.decode(it)?.url == channel.url })
            .take(MAX_RECENT)
        writeChannels(KEY_RECENT, next)
    }

    private fun readChannels(key: String): List<String> {
        val raw = prefs?.getString(key, null)
        if (raw.isNullOrBlank()) return emptyList()

        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                array.optString(index).ifBlank { null }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeChannels(key: String, values: List<String>) {
        val array = JSONArray()
        values.forEach { value -> array.put(value) }
        prefs?.edit()?.putString(key, array.toString())?.apply()
    }

    private fun save(list: List<Playlist>) {
        val array = JSONArray()
        list.forEach { playlist ->
            array.put(
                JSONObject()
                    .put("id", playlist.id)
                    .put("name", playlist.name)
                    .put("url", playlist.url)
            )
        }
        prefs?.edit()?.putString(KEY_PLAYLISTS, array.toString())?.apply()
    }

    /**
     * Kayitli listelerle calisan saglayicilari esitler:
     * yeni listeleri kaydeder, silinenlerin saglayicisini kaldirir.
     */
    fun sync() {
        val host = plugin ?: return
        val saved = playlists()
        val savedIds = saved.map { it.id }.toSet()

        active.entries.filter { it.key !in savedIds }.toList().forEach { (id, provider) ->
            runCatching { APIHolder.allProviders.remove(provider) }
            runCatching { APIHolder.removePluginMapping(provider) }
            active.remove(id)
        }

        saved.forEach { playlist ->
            val existing = active[playlist.id]
            if (existing == null) {
                val provider = M3UProvider(playlist)
                active[playlist.id] = provider
                runCatching { host.registerMainAPI(provider) }
            } else {
                existing.applyPlaylist(playlist)
            }
        }
    }
}
