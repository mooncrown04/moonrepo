package com.mooncrown04.mooncrown

import android.content.Context
import android.os.Environment
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Yedek JSON metnini cihazda gercek bir dosyaya yazar.
 *
 * Fire TV / Android TV'de pano pratikte kullanilamadigi icin yedek dosyaya
 * yazilir ve tam yolu ekranda gosterilir. Yazilabilen ilk klasor kullanilir:
 *   1. <dis depolama>/Download/Mooncrown-yedek  (dosya yoneticilerinde gorunur)
 *   2. <dis depolama>/Cloudstream3/yedek
 *   3. uygulamanin kendi dis klasoru (her zaman yazilabilir)
 *   4. uygulamanin ic klasoru (son care)
 *
 * Dosya adi: Mooncrown-yedek-2026-11-26-1432.json
 */
object BackupFiles {

    const val PREFIX = "Mooncrown-yedek-"
    const val SUFFIX = ".json"

    private const val FOLDER = "Mooncrown-yedek"

    /** JSON metnini yeni bir yedek dosyasina yazar; yazilan dosyayi dondurur. */
    fun save(context: Context, json: String): File? {
        val name = PREFIX + SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + SUFFIX

        for (dir in folders(context)) {
            if (!ensureWritable(dir)) continue

            val file = File(dir, name)
            val written = runCatching { file.writeText(json, Charsets.UTF_8) }.isSuccess
            if (written && file.length() > 0L) return file
            runCatching { file.delete() }
        }
        return null
    }

    /** Kaydedilmis yedek dosyalari, en yeniden eskiye. */
    fun list(context: Context): List<File> = folders(context)
        .flatMap { dir ->
            dir.listFiles()
                ?.filter {
                    it.isFile && it.length() > 0L &&
                        it.name.startsWith(PREFIX) && it.name.endsWith(SUFFIX)
                }
                ?: emptyList()
        }
        .distinctBy { it.absolutePath }
        .sortedByDescending { it.lastModified() }

    fun read(file: File): String? =
        runCatching { file.readText(Charsets.UTF_8) }.getOrNull()?.takeIf { it.isNotBlank() }

    fun sizeLabel(file: File): String {
        val kb = file.length() / 1024.0
        return if (kb < 1024.0) {
            String.format(Locale.US, "%.0f KB", kb)
        } else {
            String.format(Locale.US, "%.1f MB", kb / 1024.0)
        }
    }

    /** Ekranda gosterilecek klasor: son yedegin klasoru, yoksa ilk aday. */
    fun folderHint(context: Context): String =
        list(context).firstOrNull()?.parent
            ?: folders(context).first().absolutePath

    private fun folders(context: Context): List<File> {
        val result = ArrayList<File>()

        runCatching {
            @Suppress("DEPRECATION")
            val downloads = Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            )
            result.add(File(downloads, FOLDER))
        }
        runCatching {
            @Suppress("DEPRECATION")
            result.add(File(Environment.getExternalStorageDirectory(), "Cloudstream3/yedek"))
        }
        runCatching { context.getExternalFilesDir(null)?.let { result.add(File(it, FOLDER)) } }
        runCatching { result.add(File(context.filesDir, FOLDER)) }

        return result.distinctBy { it.absolutePath }
    }

    private fun ensureWritable(dir: File): Boolean = runCatching {
        if (!dir.isDirectory) dir.mkdirs()
        dir.isDirectory && dir.canWrite()
    }.getOrDefault(false)
}
