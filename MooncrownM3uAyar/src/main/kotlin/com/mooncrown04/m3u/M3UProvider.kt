package com.mooncrown04.m3u

import com.lagradost.cloudstream3.HomePageList
import com.lagradost.cloudstream3.HomePageResponse
import com.lagradost.cloudstream3.LoadResponse
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.MainPageRequest
import com.lagradost.cloudstream3.SearchResponse
import com.lagradost.cloudstream3.SeasonData
import com.lagradost.cloudstream3.SubtitleFile
import com.lagradost.cloudstream3.TvType
import com.lagradost.cloudstream3.newEpisode
import com.lagradost.cloudstream3.newHomePageResponse
import com.lagradost.cloudstream3.newMovieLoadResponse
import com.lagradost.cloudstream3.newMovieSearchResponse
import com.lagradost.cloudstream3.newTvSeriesLoadResponse
import com.lagradost.cloudstream3.newTvSeriesSearchResponse
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.INFER_TYPE
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import com.mooncrown04.fontplugin.I18n
import com.mooncrown04.fontplugin.Lang
import com.mooncrown04.fontplugin.Str
import com.mooncrown04.fontplugin.s
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL

/**
 * Tek bir M3U listesi icin saglayici.
 *
 * Kategoriler "dizi" gibi davranir:
 *  - Ana sayfada her kategori bir dizi kartidir.
 *  - Kategoriye girince listenin kanallari bolum listesi olur (1. bolum, 2. bolum ...).
 *  - Oynat icindeyken kumandanin yukari/asagi tuslari (FontPlugin'de "onceki
 *    bolum / sonraki bolum" olarak atanmis) kanal degistirir.
 */
class M3UProvider(playlist: M3UStore.Playlist) : MainAPI() {

    override var name = playlist.name
    override var mainUrl = playlist.url
    override val hasMainPage = true
    override var lang = "tr"
    override val hasQuickSearch = true
    override val supportedTypes = setOf(TvType.TvSeries, TvType.Movie)

    // Bolume basinca ilk kaynak dogrudan acilsin (canli yayin).
    override val instantLinkLoading = true

    init {
        // Arayuz metinleri cihazin (uygulamanin) diline gore secilir.
        lang = I18n.deviceLanguage(M3UStore.context)
    }

    /** Arayuz metni; baglam yoksa Ingilizce'ye duser. */
    private fun t(str: Str, vararg args: Any?): String {
        val context = M3UStore.context ?: return str.value(Lang.EN)
        return context.s(str, *args)
    }

    private var cached: List<M3UEntry> = emptyList()
    private var cachedAt = 0L

    /** Son indirme/ayristirma hatasi; ana sayfada kullaniciya gosterilir. */
    var lastError: String? = null
        private set

    fun applyPlaylist(playlist: M3UStore.Playlist) {
        name = playlist.name
        mainUrl = playlist.url
        reload()
    }

    /** Onbellegi temizler; sonraki liste isteginde kaynak yeniden indirilir. */
    fun reload() {
        cached = emptyList()
        cachedAt = 0L
        lastError = null
    }

    private fun loadPlaylist(force: Boolean = false): List<M3UEntry> {
        val now = System.currentTimeMillis()
        if (!force && cached.isNotEmpty() && now - cachedAt < CACHE_MS) return cached

        return try {
            // Ayni kanalin birden fazla kaynagi tek girisde birlestirilir.
            val merged = M3UParser.merge(M3UParser.parse(readSource()))
            // "Olu kanallari gizle" aciksa taramada acilmayanlar listelenmez.
            val parsed = if (M3UStore.hideDead()) merged.filterNot { isDeadEntry(it) } else merged
            if (parsed.isEmpty()) {
                lastError = t(Str.M3U_ERR_EMPTY)
                cached
            } else {
                cached = parsed
                cachedAt = now
                lastError = null
                parsed
            }
        } catch (t: Throwable) {
            lastError = describe(t)
            cached
        }
    }

    /** Hata metnini kullaniciya anlasilir hale getirir. */
    private fun describe(throwable: Throwable): String {
        generateSequence(throwable) { it.cause }.forEach { cause ->
            when (cause) {
                is java.net.UnknownHostException -> return t(Str.M3U_ERR_DNS)
                is java.net.SocketTimeoutException -> return t(Str.M3U_ERR_TIMEOUT)
                is java.net.ConnectException -> return t(Str.M3U_ERR_CONNECT)
            }
        }
        val message = throwable.message?.trim().orEmpty()
        return if (message.isEmpty()) throwable.javaClass.simpleName else message
    }

    private fun readSource(): String {
        val source = mainUrl.trim()
        val bytes: ByteArray
        val contentType: String?

        if (source.startsWith("/") || source.startsWith("file://")) {
            bytes = if (source.startsWith("file://")) File(URI(source)).readBytes() else File(source).readBytes()
            contentType = null
        } else {
            val connection = (URL(source).openConnection() as HttpURLConnection).apply {
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "*/*")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                bytes = connection.inputStream.use { it.readBytes() }
                contentType = connection.contentType
            } finally {
                connection.disconnect()
            }
        }

        return decode(bytes, contentType)
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val groups = grouped()

        if (groups.isEmpty()) {
            val title = lastError?.let { t(Str.M3U_LOAD_FAIL, it) } ?: t(Str.M3U_EMPTY_LIST)
            return newHomePageResponse(
                listOf(HomePageList(title, emptyList(), true)),
                hasNext = false
            )
        }

        val cards = ArrayList<SearchResponse>(groups.size + 3)
        // Favoriler ve son izlenenler her zaman en ustte.
        M3UStore.favorites().takeIf { it.isNotEmpty() }?.let { stored ->
            cards.add(virtualCard(t(Str.M3U_CARD_FAVORITES), VIRTUAL_FAVORITES, stored))
        }
        M3UStore.recent().takeIf { it.isNotEmpty() }?.let { stored ->
            cards.add(virtualCard(t(Str.M3U_CARD_RECENT), VIRTUAL_RECENT, stored))
        }
        // Tum kanallar tek dizide: kanal degistirme kategori sinirinda durmaz.
        if (groups.size > 1) cards.add(allChannelsCard(allEntries()))
        groups.forEach { (group, items) -> cards.add(categoryCard(group, items)) }

        return newHomePageResponse(
                            listOf(HomePageList(t(Str.M3U_CATEGORIES), cards, true)),
            hasNext = false
        )
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val needle = query.trim()
        if (needle.isEmpty()) return emptyList()

        // 0) Sadece sayi yazildiysa: o numarali kanal (liste sirasina gore).
        val number = needle.toIntOrNull()
        if (number != null && number > 0) {
            val entry = allEntries().getOrNull(number - 1)
            if (entry != null) return listOf(channelResult(entry, number))
        }

        // 1) Kanal adi eslesmeleri: sonuca dokununca dogrudan oynar.
        val channels = allEntries().withIndex()
            .filter { (_, entry) -> entry.name.contains(needle, ignoreCase = true) }
            .take(MAX_SEARCH_RESULTS)
            .map { (index, entry) -> channelResult(entry, index + 1) }

        // 2) Kategori eslesmeleri: dizi karti olarak listelenir.
        val categories = grouped()
            .filter { (group, items) ->
                group.contains(needle, ignoreCase = true) ||
                    groupLabel(group).contains(needle, ignoreCase = true) ||
                    items.any { it.name.contains(needle, ignoreCase = true) }
            }
            .map { (group, items) -> categoryCard(group, items) }

        return channels + categories
    }

    /** Arama sonucundaki tek kanal; load() bunu dogrudan oynatilabilir film yapar. */
    private fun channelResult(entry: M3UEntry, number: Int): SearchResponse =
        newMovieSearchResponse(
            "${numberLabel(number)} · ${markedName(entry.name.ifBlank { t(Str.M3U_CHANNEL) }, isDeadEntry(entry))}",
            ChannelJson.encode(entry.toChannelRef()),
            TvType.Movie,
        ) {
            this.posterUrl = entry.logo
        }

    override suspend fun quickSearch(query: String): List<SearchResponse> = search(query)

    override suspend fun load(url: String): LoadResponse {
        // Arama sonucundan gelen tek kanal: dogrudan oynatilabilir film olarak acilir.
        val direct = ChannelJson.decode(url)?.takeIf { it.url.isNotBlank() }
        if (direct != null) {
            return newMovieLoadResponse(
                direct.name.ifBlank { t(Str.M3U_CHANNEL) },
                url,
                TvType.Movie,
                url,
            ) {
                this.posterUrl = direct.poster
                this.plot = direct.group
            }
        }

        val ref = CategoryJson.decode(url) ?: CategoryRef(group = url.trim())
        val virtual = ref.virtual

        val title: String
        val items: List<ChannelItem>

        if (virtual != null) {
            title = if (virtual == VIRTUAL_FAVORITES) {
                t(Str.M3U_CARD_FAVORITES)
            } else {
                t(Str.M3U_CARD_RECENT)
            }
            items = storedChannels(
                if (virtual == VIRTUAL_FAVORITES) M3UStore.favorites() else M3UStore.recent()
            )
        } else {
            val group = ref.group.ifBlank { M3UParser.DEFAULT_GROUP }
            val allChannels = group == ALL_CHANNELS
            val entries = if (allChannels) allEntries() else grouped()[group].orEmpty()
            title = if (allChannels) t(Str.M3U_GROUP_ALL) else groupLabel(group)
            items = entries.map { entry ->
                ChannelItem(
                    name = markedName(entry.name.ifBlank { t(Str.M3U_CHANNEL) }, isDeadEntry(entry)),
                    group = if (allChannels) entry.group.ifBlank { M3UParser.DEFAULT_GROUP } else group,
                    poster = entry.logo,
                    data = ChannelJson.encode(entry.toChannelRef()),
                )
            }
        }

        val poster = ref.poster ?: items.firstNotNullOfOrNull { it.poster }

        val episodes = items.mapIndexed { index, item ->
            newEpisode(item.data) {
                // Numara, kumandadaki sayi tuslariyla dogrudan atlamayi saglar.
                this.name = "${numberLabel(index + 1)} · ${item.name}"
                this.episode = index + 1
                this.season = 1
                this.posterUrl = item.poster
                this.description = item.group
            }
        }

        return newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes) {
            this.posterUrl = poster
            this.plot = if (items.isEmpty()) {
                t(Str.M3U_PLOT_EMPTY)
            } else {
                t(Str.M3U_PLOT_COUNT, items.size)
            }
            this.seasonNames = listOf(SeasonData(1, title))
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit,
    ): Boolean {
        val ref = ChannelJson.decode(data) ?: return false

        // Birincil adres + yedek adresler tek listede toplanir.
        val candidates = ArrayList<ChannelSource>(ref.alternates.size + 1)
        if (ref.url.isNotBlank()) candidates.add(ChannelSource(ref.url.trim(), ref.headers))
        ref.alternates.forEach { alt -> if (alt.url.isNotBlank()) candidates.add(alt) }
        if (candidates.isEmpty()) return false

        // "Favoriye ekle" tusu ve "Son izlenenler" bu kaydi kullanir.
        runCatching { M3UStore.recordWatched(data) }

        // Once taramada acik oldugu bilinen adres; hicbiri bilinmiyorsa adres
        // denenmeden ilk kaynak kullanilir (gecikme olmasin).
        val ordered = candidates.sortedBy { if (ChannelHealth.isDead(it.url)) 1 else 0 }
        val source = ordered.firstOrNull { !ChannelHealth.isDead(it.url) }
            ?: ordered.firstOrNull { ChannelHealth.probe(it.url, it.headers) }
            ?: ordered.first()

        val linkUrl = source.url
        val type = when {
            linkUrl.contains(".m3u8", ignoreCase = true) -> ExtractorLinkType.M3U8
            linkUrl.contains(".mpd", ignoreCase = true) -> ExtractorLinkType.DASH
            linkUrl.contains(".mp4", ignoreCase = true) -> ExtractorLinkType.VIDEO
            else -> INFER_TYPE
        }

        val link = newExtractorLink(
            source = this.name,
            name = ref.name.ifBlank { this.name },
            url = linkUrl,
            type = type,
        ) {
            this.referer = source.headers["Referer"].orEmpty()
            this.quality = Qualities.Unknown.value
            this.headers = source.headers
        }
        callback.invoke(link)
        return true
    }

    /** Tum listedeki kanallar (liste sirasi korunur). */
    private fun allEntries(): List<M3UEntry> = loadPlaylist()

    /** Kanal taramasi icin: listenin kanallari (onbellek varsa oradan). */
    fun entries(): List<M3UEntry> = allEntries()

    /** Butun adresleri taramada acilmadiysa kanal olu sayilir. */
    private fun isDeadEntry(entry: M3UEntry): Boolean {
        val urls = (listOf(entry.url) + entry.alternates.map { it.url }).filter { it.isNotBlank() }
        return urls.isNotEmpty() && urls.all { ChannelHealth.isDead(it) }
    }

    /** Acilmayan kanallar listede goze carpsin. */
    private fun markedName(name: String, dead: Boolean): String = if (dead) "⚠ $name" else name

    /** Favori / son izlenen karti: kanallar dogrudan saklanan JSON'dan gelir. */
    private fun virtualCard(title: String, kind: String, stored: List<String>): SearchResponse {
        val items = storedChannels(stored)
        val poster = items.firstNotNullOfOrNull { it.poster }
        return newTvSeriesSearchResponse(
            title,
            CategoryJson.encodeVirtual(kind, poster),
            TvType.TvSeries,
            false,
        ) {
            this.posterUrl = poster
            this.episodes = items.size
        }
    }

    /** Saklanan kanal JSON'larini liste ogelerine cevirir; bozuk kayitlar atlanir. */
    private fun storedChannels(stored: List<String>): List<ChannelItem> = stored.mapNotNull { data ->
        val ref = ChannelJson.decode(data) ?: return@mapNotNull null
        if (ref.url.isBlank()) return@mapNotNull null
        ChannelItem(
            name = ref.name.ifBlank { t(Str.M3U_CHANNEL) },
            group = ref.group.ifBlank { M3UParser.DEFAULT_GROUP },
            poster = ref.poster,
            data = ChannelJson.encode(ref),
        )
    }

    /** "Tum kanallar" karti: butun kanallar tek dizi gibi gorunur. */
    private fun allChannelsCard(items: List<M3UEntry>): SearchResponse {
        val poster = items.firstNotNullOfOrNull { it.logo }
        return newTvSeriesSearchResponse(
            t(Str.M3U_GROUP_ALL),
            CategoryJson.encode(ALL_CHANNELS, poster),
            TvType.TvSeries,
            false,
        ) {
            this.posterUrl = poster
            this.episodes = items.size
        }
    }

    private fun numberLabel(number: Int): String = number.toString().padStart(3, '0')

    /** Listede kategori adi bos olan kanallar "Diger" olarak gosterilir. */
    private fun groupLabel(group: String): String =
        if (group == M3UParser.DEFAULT_GROUP) t(Str.M3U_GROUP_OTHER) else group

    /** Kategori adi -> o kategorideki kanallar (liste sirasi korunur). */
    private fun grouped(): LinkedHashMap<String, List<M3UEntry>> {
        val groups = LinkedHashMap<String, MutableList<M3UEntry>>()
        loadPlaylist().forEach { entry ->
            val group = entry.group.ifBlank { M3UParser.DEFAULT_GROUP }
            groups.getOrPut(group) { mutableListOf() }.add(entry)
        }
        return LinkedHashMap(groups)
    }

    private fun categoryCard(group: String, items: List<M3UEntry>): SearchResponse {
        val poster = items.firstNotNullOfOrNull { it.logo }
        return newTvSeriesSearchResponse(
            groupLabel(group),
            CategoryJson.encode(group, poster),
            TvType.TvSeries,
            false,
        ) {
            this.posterUrl = poster
            this.episodes = items.size
        }
    }

    private fun M3UEntry.toChannelRef(): ChannelRef = ChannelRef(
        url = url,
        name = name.ifBlank { t(Str.M3U_CHANNEL) },
        group = group.ifBlank { M3UParser.DEFAULT_GROUP },
        poster = logo,
        headers = headers,
        alternates = alternates,
    )

    private fun decode(bytes: ByteArray, contentType: String?): String {
        val declared = Regex("""charset=([A-Za-z0-9_\-]+)""", RegexOption.IGNORE_CASE)
            .find(contentType.orEmpty())
            ?.groupValues
            ?.getOrNull(1)

        if (declared != null) {
            runCatching { return String(bytes, charset(declared.trim())) }
        }

        val utf8 = String(bytes, Charsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8

        return runCatching { String(bytes, charset("windows-1254")) }.getOrDefault(utf8)
    }

    /** Liste icindeki tek kanal (kategori ve favori listeleri bunu kullanir). */
    private data class ChannelItem(
        val name: String,
        val group: String,
        val poster: String?,
        val data: String,
    )

    companion object {
        /** Ana sayfadaki sanal kategori: listenin tamami tek dizi gibi. */
        const val ALL_CHANNELS = "Tüm kanallar"

        /** Ana sayfadaki favori ve son izlenen kartlari. */
        const val FAVORITES_CARD = "⭐ Favoriler"
        const val RECENT_CARD = "🕘 Son izlenenler"
        const val VIRTUAL_FAVORITES = "favorites"
        const val VIRTUAL_RECENT = "recent"

        private const val MAX_SEARCH_RESULTS = 60
        private const val CACHE_MS = 10 * 60 * 1000L
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val USER_AGENT = "Mozilla/5.0 (Linux; Android 14) CloudStream"
    }
}

/** SearchResponse.url icinde tasinan kategori bilgisinin JSON karsiligi. */
internal data class CategoryRef(
    val group: String = "",
    val poster: String? = null,
    /** Dolu ise kategori degil, eklentinin sakladigi sanal liste (favoriler vb.). */
    val virtual: String? = null,
)

internal object CategoryJson {

    fun encode(group: String, poster: String?): String = JSONObject().apply {
        put("group", group)
        put("poster", poster.orEmpty())
    }.toString()

    /** Favoriler / son izlenenler gibi sanal listeler icin. */
    fun encodeVirtual(kind: String, poster: String?): String = JSONObject().apply {
        put("group", kind)
        put("virtual", kind)
        put("poster", poster.orEmpty())
    }.toString()

    fun decode(json: String): CategoryRef? = runCatching {
        val obj = JSONObject(json)
        CategoryRef(
            group = obj.optString("group"),
            poster = obj.optString("poster").ifBlank { null },
            virtual = obj.optString("virtual").ifBlank { null },
        )
    }.getOrNull()
}

/** SearchResponse.url icinde tasinan kanal bilgisinin JSON karsiligi. */
internal object ChannelJson {

    fun encode(ref: ChannelRef): String = JSONObject().apply {
        put("url", ref.url)
        put("name", ref.name)
        put("group", ref.group)
        put("poster", ref.poster.orEmpty())
        put("headers", JSONObject(ref.headers as Map<*, *>))
        if (ref.alternates.isNotEmpty()) {
            val array = JSONArray()
            ref.alternates.forEach { alt ->
                array.put(
                    JSONObject()
                        .put("url", alt.url)
                        .put("headers", JSONObject(alt.headers as Map<*, *>))
                )
            }
            put("alts", array)
        }
    }.toString()

    fun decode(json: String): ChannelRef? = runCatching {
        val obj = JSONObject(json)
        val headersObj = obj.optJSONObject("headers")
        val headers = if (headersObj == null) {
            emptyMap()
        } else {
            headersObj.keys().asSequence().associateWith { headersObj.optString(it) }
        }

        val altsArray = obj.optJSONArray("alts")
        val alternates = if (altsArray == null) {
            emptyList()
        } else {
            (0 until altsArray.length()).mapNotNull { index ->
                val item = altsArray.optJSONObject(index) ?: return@mapNotNull null
                val url = item.optString("url").ifBlank { return@mapNotNull null }
                val altHeaders = item.optJSONObject("headers")?.let { alt ->
                    alt.keys().asSequence().associateWith { alt.optString(it) }
                }.orEmpty()
                ChannelSource(url, altHeaders)
            }
        }

        ChannelRef(
            url = obj.optString("url"),
            name = obj.optString("name"),
            group = obj.optString("group"),
            poster = obj.optString("poster").ifBlank { null },
            headers = headers,
            alternates = alternates,
        )
    }.getOrNull()
}
