package ru.thepirate.bunny.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Вложение больше допустимого размера: скачивание прекращается, файл не сохраняется. */
internal class AttachmentTooLargeException : Exception("attachment_too_large")

/** Загрузка вложений сообщений: картинки для показа и файлы для открытия. */
internal object AttachmentFiles {
    const val MAX_IMAGE_BYTES = 15L * 1024L * 1024L
    const val MAX_FILE_BYTES = 20L * 1024L * 1024L
    private const val CACHE_ENTRIES = 6
    private const val RAW_CACHE_ENTRIES = 2
    private const val RAW_CACHE_MAX_BYTES = 8L * 1024L * 1024L
    private const val CACHE_DIR = "attachments"

    private val images = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean =
            size > CACHE_ENTRIES
    }

    private val rawFiles = object : LinkedHashMap<String, ByteArray>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean =
            size > RAW_CACHE_ENTRIES
    }

    /** Байты вложения: документ телефона читается системой, data: декодируется, http(s) скачивается. */
    suspend fun bytes(context: Context, url: String, maxBytes: Long): ByteArray = when {
        url.startsWith("data:") -> decodeDataUrl(url, maxBytes)
        url.startsWith("content://") -> withContext(Dispatchers.IO) {
            LocalAttachments.readContent(context, url, maxBytes)
        }
        else -> Http.download(url, emptyMap(), maxBytes)
    }

    /** Картинка вложения, уменьшенная до maxDimension по длинной стороне. */
    suspend fun image(context: Context, url: String, maxDimension: Int = PREVIEW_MAX_DIMENSION): Bitmap? =
        withContext(Dispatchers.IO) {
            val key = "$url@$maxDimension"
            synchronized(images) { images[key] }?.let { return@withContext it }
            val raw = bytes(context, url, MAX_IMAGE_BYTES)
            val bitmap = decode(raw, maxDimension) ?: return@withContext null
            synchronized(images) { images[key] = bitmap }
            bitmap
        }

    /**
     * Картинка из байтов источника: байты читаются один раз, полноэкранный просмотр их не запрашивает заново.
     * Декодирование то же, что у скачанной по адресу картинки.
     */
    suspend fun imageFromSource(
        key: String,
        maxDimension: Int = PREVIEW_MAX_DIMENSION,
        load: suspend () -> ByteArray?,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "$key@$maxDimension"
        synchronized(images) { images[cacheKey] }?.let { return@withContext it }
        val cached = synchronized(rawFiles) { rawFiles[key] }
        val raw = cached ?: load()?.also { fresh ->
            if (fresh.size.toLong() <= RAW_CACHE_MAX_BYTES) {
                synchronized(rawFiles) { rawFiles[key] = fresh }
            }
        } ?: return@withContext null
        val bitmap = decode(raw, maxDimension) ?: return@withContext null
        synchronized(images) { images[cacheKey] = bitmap }
        bitmap
    }

    /** Размеры картинки без полного декодирования: нужны для честных пропорций. */
    suspend fun imageSize(context: Context, url: String): Pair<Int, Int>? = withContext(Dispatchers.IO) {
        val raw = bytes(context, url, MAX_IMAGE_BYTES)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) null else options.outWidth to options.outHeight
    }

    /** Скачанный файл вложения в кэше приложения: его открывает системный просмотрщик. */
    suspend fun downloadToCache(context: Context, attachment: ChatAttachment): File =
        withContext(Dispatchers.IO) {
            val url = attachment.url ?: throw IOException("no_url")
            save(context, attachment, bytes(context, url, MAX_FILE_BYTES))
        }

    /** Уже полученные байты вложения в кэше приложения: файл открывает системный просмотрщик. */
    suspend fun saveToCache(context: Context, attachment: ChatAttachment, raw: ByteArray): File =
        withContext(Dispatchers.IO) { save(context, attachment, raw) }

    private fun save(context: Context, attachment: ChatAttachment, raw: ByteArray): File {
        val dir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
        val target = File(dir, safeFileName(attachment.displayName))
        val temporary = File(dir, target.name + ".part")
        try {
            temporary.writeBytes(raw)
            if (!temporary.renameTo(target)) {
                temporary.copyTo(target, overwrite = true)
                temporary.delete()
            }
            return target
        } catch (e: IOException) {
            temporary.delete()
            throw e
        }
    }

    internal fun safeFileName(name: String): String {
        val base = name.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = base.replace(Regex("[\\u0000-\\u001f\\\\/:*?\"<>|]"), "_")
        return cleaned.ifBlank { "attachment" }
    }

    private fun decode(raw: ByteArray, maxDimension: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
        }
        return BitmapFactory.decodeByteArray(raw, 0, raw.size, options)
    }

    internal fun sampleSize(width: Int, height: Int, maxDimension: Int): Int {
        if (maxDimension <= 0) return 1
        var sample = 1
        var longest = maxOf(width, height)
        while (longest / 2 >= maxDimension) {
            sample *= 2
            longest /= 2
        }
        return sample
    }

    private fun decodeDataUrl(url: String, maxBytes: Long): ByteArray {
        val comma = url.indexOf(',')
        if (comma < 0) throw IOException("bad_data_url")
        val header = url.substring(0, comma).lowercase()
        val payload = url.substring(comma + 1)
        val raw = if (header.contains(";base64")) {
            Base64.decode(payload, Base64.DEFAULT)
        } else {
            java.net.URLDecoder.decode(payload, "UTF-8").toByteArray(Charsets.UTF_8)
        }
        if (raw.size.toLong() > maxBytes) throw AttachmentTooLargeException()
        return raw
    }

    const val PREVIEW_MAX_DIMENSION = 1440
}
