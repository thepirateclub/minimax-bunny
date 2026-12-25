package ru.thepirate.bunny.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

internal data class HttpResponse(val status: Int, val body: String)

internal class NetworkFailure(cause: Throwable) : Exception(cause)

/** Открытый поток ответа сервера (SSE): чтение строк и закрытие из любого потока. */
internal class StreamHandle(
    val status: Int,
    val errorBody: String?,
    private val connection: HttpURLConnection,
    private val input: InputStream?,
) : Closeable {
    fun reader(): BufferedReader {
        val source = input ?: throw IOException("stream input is not available")
        return BufferedReader(InputStreamReader(source, Charsets.UTF_8))
    }

    private val closed = AtomicBoolean(false)

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try {
            input?.close()
        } catch (e: Exception) {
            // Поток уже закрыт, оборван или закрывается из другого потока.
        }
        try {
            connection.disconnect()
        } catch (e: Exception) {
            // Разрыв соединения при отмене не должен ронять вызывающий код.
        }
    }
}

internal object Http {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val STREAM_READ_TIMEOUT_MS = 120_000

    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
    ): HttpResponse = withContext(Dispatchers.IO) {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                headers.forEach { (name, value) -> setRequestProperty(name, value) }
            }
        } catch (e: IOException) {
            throw NetworkFailure(e)
        }
        try {
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            HttpResponse(status, text)
        } catch (e: IOException) {
            throw NetworkFailure(e)
        } finally {
            connection.disconnect()
        }
    }

    /** Скачивание вложения с ограничением по размеру: превышение обрывает чтение. */
    suspend fun download(
        url: String,
        headers: Map<String, String> = emptyMap(),
        maxBytes: Long,
    ): ByteArray = withContext(Dispatchers.IO) {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                useCaches = false
                headers.forEach { (name, value) -> setRequestProperty(name, value) }
            }
        } catch (e: IOException) {
            throw NetworkFailure(e)
        }
        try {
            val status = connection.responseCode
            if (status !in 200..299) throw CloudApiException(status, null, null, null)
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(32 * 1024)
            var total = 0L
            connection.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) throw AttachmentTooLargeException()
                    out.write(buffer, 0, read)
                }
            }
            out.toByteArray()
        } catch (e: IOException) {
            throw NetworkFailure(e)
        } finally {
            connection.disconnect()
        }
    }

    /** Открывает соединение для потокового чтения; тело ошибки читается сразу, поток остаётся открытым. */
    suspend fun openStream(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): StreamHandle = withContext(Dispatchers.IO) {
        val connection = try {
            (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = STREAM_READ_TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                headers.forEach { (name, value) -> setRequestProperty(name, value) }
            }
        } catch (e: IOException) {
            throw NetworkFailure(e)
        }
        try {
            if (body != null) {
                val bytes = body.toByteArray(Charsets.UTF_8)
                connection.doOutput = true
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            if (status in 200..299) {
                StreamHandle(status, null, connection, connection.inputStream)
            } else {
                val errorText = try {
                    connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                } catch (e: IOException) {
                    null
                }.orEmpty()
                StreamHandle(status, errorText, connection, null)
            }
        } catch (e: IOException) {
            connection.disconnect()
            throw NetworkFailure(e)
        } catch (e: Exception) {
            connection.disconnect()
            throw e
        }
    }
}
