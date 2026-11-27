package com.mooncrown04.m3u

import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Kanal adreslerinin gercekten acilip acilmadigini denetler.
 *
 * Hem tarama ekrani hem de oynatma (yedek adrese gecis) ayni denetimi kullanir:
 * adrese kisa bir GET istegi atilir, 2xx/3xx (ve 416) yanit "acik" sayilir.
 */
object ChannelHealth {

    private const val PROBE_CONNECT_TIMEOUT_MS = 4_000
    private const val PROBE_READ_TIMEOUT_MS = 6_000
    private const val THREADS = 8

    /** Taramanin kapsadigi en fazla adres sayisi (cok buyuk listelerde sure siniri). */
    const val MAX_CHANNELS = 2000

    data class ScanResult(
        val scanned: Int,
        val alive: Int,
        val dead: Int,
        val deadUrls: Set<String>,
    )

    private const val DEAD_CACHE_MS = 30_000L

    @Volatile
    private var cachedDead: Set<String> = emptySet()

    @Volatile
    private var cachedAt = 0L

    /** Adres son taramada acilmadi mi? (Sonuc 30 saniye onbellekte tutulur.) */
    fun isDead(url: String): Boolean = url.isNotBlank() && deadSet().contains(url)

    fun deadSet(): Set<String> {
        val now = System.currentTimeMillis()
        if (now - cachedAt < DEAD_CACHE_MS) return cachedDead

        val fresh = runCatching { M3UStore.deadUrls() }.getOrDefault(emptySet())
        cachedDead = fresh
        cachedAt = now
        return fresh
    }

    /** Tarama sonucu degistiginde cagrilir. */
    fun invalidateCache() {
        cachedAt = 0L
    }

    /** Tek adresi dener; yayin acilabiliyorsa true. */
    fun probe(
        url: String,
        headers: Map<String, String> = emptyMap(),
        connectTimeout: Int = PROBE_CONNECT_TIMEOUT_MS,
        readTimeout: Int = PROBE_READ_TIMEOUT_MS,
    ): Boolean {
        if (url.isBlank()) return false
        return try {
            val connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                this.connectTimeout = connectTimeout
                this.readTimeout = readTimeout
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", M3UProvider.USER_AGENT)
                setRequestProperty("Accept", "*/*")
                // Yayinin tamamini indirmemek icin tek bayt iste.
                setRequestProperty("Range", "bytes=0-0")
                headers.forEach { (key, value) ->
                    if (value.isNotBlank()) setRequestProperty(key, value)
                }
            }
            try {
                when (connection.responseCode) {
                    // 416: sunucu tek bayt araligini reddetti ama adres yasiyor.
                    in 200..399, 416 -> true
                    else -> false
                }
            } finally {
                connection.disconnect()
            }
        } catch (t: Throwable) {
            false
        }
    }

    /**
     * Butun kanallari (yedek adresleriyle) paralel olarak dener.
     *
     * Engelleyici bir cagridir; arka plan is parcacigindan cagrilmalidir.
     * [onProgress] is parcaciklarindan cagrilabilir, ekran guncellemesi icin
     * ana is parcacigina aktarilmalidir.
     */
    fun scan(
        entries: List<M3UEntry>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ): ScanResult {
        val targets = ArrayList<ChannelSource>()
        for (entry in entries) {
            if (targets.size >= MAX_CHANNELS) break
            if (entry.url.isNotBlank()) targets.add(ChannelSource(entry.url, entry.headers))
            for (alt in entry.alternates) {
                if (targets.size >= MAX_CHANNELS) break
                if (alt.url.isNotBlank()) targets.add(alt)
            }
        }

        if (targets.isEmpty()) return ScanResult(0, 0, 0, emptySet())

        val pool = Executors.newFixedThreadPool(THREADS)
        val dead = Collections.synchronizedSet(LinkedHashSet<String>())
        val alive = AtomicInteger()
        val done = AtomicInteger()
        val latch = CountDownLatch(targets.size)

        targets.forEach { source ->
            pool.execute {
                try {
                    if (!isCancelled()) {
                        if (probe(source.url, source.headers)) {
                            alive.incrementAndGet()
                        } else {
                            dead.add(source.url)
                        }
                    }
                } catch (t: Throwable) {
                    dead.add(source.url)
                } finally {
                    val finished = done.incrementAndGet()
                    latch.countDown()
                    if (finished % 10 == 0 || finished == targets.size) {
                        onProgress(finished, targets.size)
                    }
                }
            }
        }

        latch.await()
        pool.shutdownNow()
        runCatching { pool.awaitTermination(2, TimeUnit.SECONDS) }

        if (isCancelled()) {
            return ScanResult(done.get(), alive.get(), dead.size, emptySet())
        }
        return ScanResult(targets.size, alive.get(), dead.size, dead.toSet())
    }
}
