package com.jalam.asmllm

import android.os.StatFs
import com.jalam.asmllm.protocol.ModelChecks
import com.jalam.asmllm.protocol.ResumeMode
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

class DownloadException(message: String) : IOException(message)

class DownloadCancelled : Exception("Download stopped.")

class ModelDownloader(
    private val client: OkHttpClient,
    private val store: ModelStore,
) {
    fun download(
        spec: ModelSpec,
        onProgress: (read: Long, total: Long) -> Unit,
        onStatus: (String) -> Unit,
        cancelled: () -> Boolean,
    ) {
        var attempt = 0
        var last: Exception? = null
        while (attempt < MAX_ATTEMPTS) {
            if (cancelled()) throw DownloadCancelled()
            attempt++
            try {
                once(spec, onProgress, cancelled)
                return
            } catch (e: DownloadCancelled) {
                throw e
            } catch (e: DownloadException) {
                throw e
            } catch (e: Exception) {
                last = e
                if (attempt >= MAX_ATTEMPTS) break
                val saved = store.partial(spec).let { if (it.isFile) it.length() else 0L }
                onStatus(
                    "The connection dropped. Trying again ($attempt of ${MAX_ATTEMPTS - 1}). " +
                        "Saved so far: ${ModelChecks.formatMegabytes(saved)}.",
                )
                sleepUnlessCancelled(attempt, cancelled)
            }
        }
        throw friendly(last)
    }

    private fun once(
        spec: ModelSpec,
        onProgress: (read: Long, total: Long) -> Unit,
        cancelled: () -> Boolean,
    ) {
        ensureSpace(spec)
        val partial = store.partial(spec)
        val existing = if (partial.isFile) partial.length() else 0L
        val builder = Request.Builder()
            .url(spec.url)
            .header("User-Agent", "AsmChat/1.0 (Android)")
        if (existing > 0L) builder.header("Range", "bytes=$existing-")
        val call = client.newCall(builder.build())
        try {
            if (cancelled()) {
                call.cancel()
                throw DownloadCancelled()
            }
            call.execute().use { response ->
                val code = response.code
                if (code == 416) {
                    partial.delete()
                    throw IOException("The server could not resume. Starting over.")
                }
                if (code == 404) {
                    throw DownloadException("The model file was not found on the server.")
                }
                if (code == 401 || code == 403) {
                    throw DownloadException("The server refused the download (error $code).")
                }
                if (code != 200 && code != 206) {
                    throw IOException("The server returned an error ($code).")
                }
                val body = response.body ?: throw IOException("The server sent an empty reply.")
                val mode = ModelChecks.resumeMode(existing, code)
                val reported = when (mode) {
                    ResumeMode.APPEND -> ModelChecks.contentRangeTotal(response.header("Content-Range"))
                        ?: (existing + body.contentLength()).takeIf { body.contentLength() >= 0 }
                    else -> body.contentLength().takeIf { it >= 0 }
                } ?: spec.approxBytes
                if (mode != ResumeMode.APPEND && partial.exists()) partial.delete()
                var read = if (mode == ResumeMode.APPEND) existing else 0L
                onProgress(read, reported)
                FileOutputStream(partial, mode == ResumeMode.APPEND).use { out ->
                    val input = body.byteStream()
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelled()) {
                            call.cancel()
                            throw DownloadCancelled()
                        }
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        onProgress(read, reported)
                    }
                }
                if (reported > 0 && partial.length() < reported) {
                    throw IOException("The download ended early.")
                }
                val header = ByteArray(4)
                FileInputStream(partial).use { input ->
                    if (input.read(header) != 4 || !ModelChecks.isGguf(header)) {
                        partial.delete()
                        throw DownloadException(
                            "The file that arrived is not a model. Tap Try again.",
                        )
                    }
                }
                val dest = store.file(spec)
                if (dest.exists() && !dest.delete()) {
                    throw DownloadException("Could not replace the old model file.")
                }
                if (!partial.renameTo(dest)) {
                    throw DownloadException("Could not save the model on this phone.")
                }
            }
        } finally {
            if (cancelled()) call.cancel()
        }
    }

    private fun ensureSpace(spec: ModelSpec) {
        val stat = StatFs(store.dir.absolutePath)
        val partial = store.partial(spec).let { if (it.isFile) it.length() else 0L }
        val remaining = (spec.approxBytes - partial).coerceAtLeast(0L)
        val headroom = 64L * 1024L * 1024L
        if (stat.availableBytes < remaining + headroom) {
            throw DownloadException(
                "This phone does not have enough free space. " +
                    "${spec.title} needs about ${ModelChecks.formatMegabytes(spec.approxBytes)}. " +
                    "Free some space, then tap Try again.",
            )
        }
    }

    private fun sleepUnlessCancelled(attempt: Int, cancelled: () -> Boolean) {
        val total = (1 shl (attempt - 1).coerceAtMost(4)) * 1000L
        var slept = 0L
        while (slept < total) {
            if (cancelled()) throw DownloadCancelled()
            Thread.sleep(200)
            slept += 200
        }
    }

    private fun friendly(error: Exception?): Exception {
        val message = when (error) {
            is DownloadException -> error.message
            is java.net.UnknownHostException ->
                "This phone could not reach the download server. Check Wi-Fi, then tap Try again."
            is java.net.SocketTimeoutException ->
                "The download stalled. What was saved is kept. Tap Try again."
            else -> {
                val savedHint = error?.message?.takeIf { it.isNotBlank() }
                if (savedHint != null && savedHint.length < 180) {
                    "Could not finish the download ($savedHint). What was saved is kept. Tap Try again."
                } else {
                    "Could not finish the download. Check Wi-Fi, then tap Try again. What was saved is kept."
                }
            }
        }
        return DownloadException(message ?: "Could not finish the download.")
    }

    companion object {
        private const val MAX_ATTEMPTS = 5
    }
}
