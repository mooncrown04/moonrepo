package com.mooncrown04.mooncrown

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.ui.WatchType
import com.lagradost.cloudstream3.utils.DataStoreHelper

/**
 * CloudStream'in kendi kitaplik (takip) verisini okur.
 *
 * Eklenen her dizi/film uygulamanin kendi deposunda (DataStoreHelper) durur;
 * burada yalnizca okunur, hicbir sey yazilmaz. Boylece "takip listem" ekrani
 * uygulamanin kendi kitapligiyla her zaman ayni kalir.
 */
object FollowList {

    private const val TAG = "MooncrownFollow"

    /** Son 7 gun icinde guncellenen kayitlar "yeni" sayilir. */
    private const val FRESH_MS = 7L * 24 * 60 * 60 * 1000

    data class Entry(
        /** Uygulamanin kendi detay sayfasini acmak icin hazir nesne. */
        val response: SearchResponse,
        val name: String,
        val apiName: String,
        val watchType: WatchType?,
        val lastEpisode: Int?,
        val updatedAt: Long,
        /** CloudStream'de takip (subscribe) edilmis mi; yoksa yalniz kitapta. */
        val subscribed: Boolean,
    ) {
        val fresh: Boolean
            get() = updatedAt > 0 && System.currentTimeMillis() - updatedAt < FRESH_MS
    }

    /** Kitapliktaki butun kayitlar; son guncellenen en ustte. */
    fun load(): List<Entry> {
        val entries = ArrayList<Entry>()

        runCatching { DataStoreHelper.getAllSubscriptions() }
            .onFailure { Log.d(TAG, "Takip kayitlari okunamadi: ${it.message}") }
            .getOrDefault(emptyList())
            .forEach { item ->
                val id = item.id
                entries.add(
                    Entry(
                        response = item,
                        name = item.name.ifBlank { "—" },
                        apiName = item.apiName,
                        watchType = watchType(id),
                        lastEpisode = lastEpisode(id),
                        updatedAt = item.latestUpdatedTime,
                        subscribed = true,
                    )
                )
            }

        runCatching { DataStoreHelper.getAllBookmarkedData() }
            .onFailure { Log.d(TAG, "Kitap kayitlari okunamadi: ${it.message}") }
            .getOrDefault(emptyList())
            .forEach { item ->
                val id = item.id
                entries.add(
                    Entry(
                        response = item,
                        name = item.name.ifBlank { "—" },
                        apiName = item.apiName,
                        watchType = watchType(id),
                        lastEpisode = lastEpisode(id),
                        updatedAt = item.latestUpdatedTime,
                        subscribed = false,
                    )
                )
            }

        // Ayni yapit hem takip hem kitapta olabilir: takip kaydi kalsin.
        val unique = LinkedHashMap<String, Entry>()
        entries.sortedByDescending { it.updatedAt }.forEach { entry ->
            val key = "${entry.apiName}|${entry.response.url}"
            val existing = unique[key]
            if (existing == null || (!existing.subscribed && entry.subscribed)) {
                unique[key] = entry
            }
        }
        return unique.values.toList()
    }

    /** Kitapligi olmayan cihazlarda cokme olmasin. */
    private fun watchType(id: Int?): WatchType? {
        if (id == null) return null
        return runCatching {
            DataStoreHelper.getResultWatchState(id).takeIf { it != WatchType.NONE }
        }.getOrNull()
    }

    private fun lastEpisode(id: Int?): Int? {
        if (id == null) return null
        return runCatching { DataStoreHelper.getResultEpisode(id) }.getOrNull()
    }

    /**
     * Yapiti uygulamanin kendi detay sayfasinda acar. CloudStream'in
     * `loadPopup` cagrisi, arama sonucundan detay sayfasina gecisle ayni yolu
     * kullanir; bu yuzden diger saglayicilarin icerigi de sorunsuz acilir.
     */
    fun open(context: Context, entry: Entry): Boolean {
        val activity = findActivity(context)
        if (activity == null) {
            Log.d(TAG, "Detay sayfasi icin ekran bulunamadi")
            return false
        }

        // MainActivity'nin ust siniflari (appcompat) eklentinin derleme yolunda
        // yok; bu yuzden cagri isimle yapilir. Imza:
        // loadPopup(SearchResponse, boolean)
        val method = activity.javaClass.methods.firstOrNull { candidate ->
            candidate.name == "loadPopup" && candidate.parameterTypes.size == 2
        }
        if (method == null) {
            Log.d(TAG, "loadPopup bulunamadi")
            return false
        }

        return runCatching {
            method.invoke(activity, entry.response, true)
            true
        }.onFailure { Log.d(TAG, "Detay sayfasi acilamadi: ${it.message}") }
            .getOrDefault(false)
    }

    /** Dialog'a verilen context bir sarmalayici olabilir; activity'ye kadar in. */
    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }
}
