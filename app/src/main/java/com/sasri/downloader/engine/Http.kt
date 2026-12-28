package com.sasri.downloader.engine

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.URLDecoder
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLongArray

const val UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"

data class Head(val fileName: String, val mime: String, val size: Long, val ranges: Boolean, val isPage: Boolean)

object Http {
    private val base: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS)
        .followRedirects(true).retryOnConnectionFailure(true).build()
    private val viaVpn: OkHttpClient by lazy {
        base.newBuilder().proxy(Vpn.proxy).connectTimeout(45, TimeUnit.SECONDS).readTimeout(90, TimeUnit.SECONDS).build()
    }
    /** Goes through the SaSri VPN while it is on. */
    val client: OkHttpClient get() = if (Vpn.isOn) viaVpn else base

    /** Same connection, plus the sign-in of the browser tab the download came from. */
    private fun clientFor(session: String?): OkHttpClient =
        if (session == null) client else client.newBuilder().cookieJar(WebSession.Jar(session)).build()

    private fun req(url: String, range: String? = null, referer: String? = null): Request =
        Request.Builder().url(url).header("User-Agent", UA).header("Accept", "*/*").apply {
            if (range != null) header("Range", range)
            if (referer != null) header("Referer", referer)
        }.build()

    /** Ask the server what this link is, without downloading it. */
    fun head(url: String, session: String? = null, referer: String? = null): Head {
        val c = clientFor(session)
        var first = c.newCall(req(url, "bytes=0-0", referer)).execute()
        // Some servers refuse a partial request outright: ask again the plain way.
        if (!first.isSuccessful && first.code != 404) { first.close(); first = c.newCall(req(url, null, referer)).execute() }
        first.use { r ->
            if (!r.isSuccessful) throw IOException("Server answered ${r.code}")
            val mime = (r.header("Content-Type") ?: "application/octet-stream").substringBefore(';').trim()
            val cr = r.header("Content-Range")
            val ranges = r.code == 206 && cr != null
            val size = if (ranges) cr!!.substringAfter('/').toLongOrNull() ?: -1 else r.body?.contentLength() ?: -1
            val name = nameFrom(r, r.request.url.toString(), mime)
            return Head(name, mime, size, ranges, mime.contains("html"))
        }
    }

    private fun nameFrom(r: Response, url: String, mime: String): String {
        return fileName(r.header("Content-Disposition"), url, mime)
    }

    fun fileName(cd: String?, url: String, mime: String): String {
        var n = cd?.let {
            Regex("filename\\*=UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)?.let { v -> runCatching { URLDecoder.decode(v, "UTF-8") }.getOrNull() }
                ?: Regex("filename=\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1)
        }
        if (n.isNullOrBlank()) n = runCatching { URLDecoder.decode(url.substringBefore('?').substringAfterLast('/'), "UTF-8") }.getOrNull()
        return cleanName(n, mime)
    }

    fun cleanName(raw: String?, mime: String): String {
        var name: String = if (raw.isNullOrBlank()) "download" else raw.trim()
        if (!name.contains('.')) {
            val ext = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            if (ext != null) name += ".$ext"
        }
        name = name.replace(Regex("[\\\\/:*?\"<>|\\x00-\\x1f]"), "_")
        if (name.length <= 120) return name
        val ext = name.substringAfterLast('.', "").take(10)
        return name.take(119 - ext.length) + "." + ext // shorten the name, never the file type
    }

    suspend fun download(id: String) = coroutineScope {
        var item = Downloads.get(id) ?: return@coroutineScope
        val dir = Downloads.workDir(id)
        if (item.parts.isEmpty() || item.fileName == null) {
            val h = head(item.url, item.session, item.referer)
            if (item.session != null && h.isPage && item.mime?.contains("html") != true)
                throw IOException("The site asked for a sign-in or the link expired. Open the page and tap the file again.")
            val n = if (h.ranges && h.size > 2_000_000) minOf(Prefs.connections, (h.size / 1_000_000).toInt()).coerceAtLeast(1) else 1
            val parts = if (h.size > 0 && h.ranges) {
                val chunk = h.size / n
                (0 until n).map { i -> Part(i * chunk, if (i == n - 1) h.size - 1 else (i + 1) * chunk - 1, 0) }
            } else listOf(Part(0, -1, 0))
            Downloads.update(id, true) {
                it.copy(fileName = h.fileName, mime = h.mime, total = h.size, parts = parts,
                    title = if (it.title.isBlank() || it.title == it.url) h.fileName else it.title)
            }
            item = Downloads.get(id)!!
        }
        val file = File(dir, "data.bin")
        val parts = item.parts
        val doneArr = AtomicLongArray(parts.size).also { a -> parts.forEachIndexed { i, p -> a.set(i, p.done) } }
        val total = item.total
        val http = clientFor(item.session)
        if (total > 0 && parts.size > 1) RandomAccessFile(file, "rw").use { if (it.length() != total) it.setLength(total) }

        // progress ticker
        val ticker = launch {
            var last = (0 until doneArr.length()).sumOf { doneArr.get(it) }
            var lastT = System.currentTimeMillis()
            var avg = 0.0
            while (isActive) {
                delay(500)
                val now = System.currentTimeMillis()
                val got = (0 until doneArr.length()).sumOf { doneArr.get(it) }
                val inst = (got - last) * 1000.0 / (now - lastT).coerceAtLeast(1)
                avg = if (avg == 0.0) inst else avg * 0.7 + inst * 0.3
                last = got; lastT = now
                Downloads.update(id) {
                    it.copy(done = got, speed = avg.toLong(),
                        progress = if (total > 0) got.toFloat() / total else 0f,
                        eta = if (total > 0 && avg > 1) ((total - got) / avg).toLong() else -1,
                        parts = parts.mapIndexed { i, p -> p.copy(done = doneArr.get(i)) })
                }
            }
        }
        try {
            parts.mapIndexed { i, p ->
                async {
                    var attempt = 0
                    while (true) {
                        val from = p.start + doneArr.get(i)
                        if (p.end >= 0 && from > p.end) break
                        try {
                            val range = if (p.end >= 0 && parts.size > 1) "bytes=$from-${p.end}" else if (from > 0) "bytes=$from-" else null
                            http.newCall(req(item.url, range, item.referer)).execute().use { r ->
                                if (!r.isSuccessful) throw IOException("Server answered ${r.code}")
                                if (from > 0 && r.code != 206) { doneArr.set(i, 0) } // server ignored range: restart part
                                RandomAccessFile(file, "rw").use { raf ->
                                    raf.seek(p.start + doneArr.get(i))
                                    val buf = ByteArray(64 * 1024)
                                    val src = r.body!!.byteStream()
                                    while (true) {
                                        coroutineContext.ensureActive()
                                        val n = src.read(buf)
                                        if (n < 0) break
                                        raf.write(buf, 0, n)
                                        doneArr.addAndGet(i, n.toLong())
                                    }
                                }
                            }
                            break
                        } catch (e: IOException) {
                            attempt++
                            if (attempt > 4 || !Net.online()) throw e
                            delay(1500L * attempt)
                        }
                    }
                }
            }.awaitAll()
        } finally {
            ticker.cancel()
            Downloads.update(id, true) { it.copy(parts = parts.mapIndexed { i, p -> p.copy(done = doneArr.get(i)) }) }
        }
        val got = (0 until doneArr.length()).sumOf { doneArr.get(it) }
        val name = Downloads.get(id)!!.fileName!!
        val mime = Downloads.get(id)!!.mime ?: Downloads.mimeFor(name)
        val uri = Downloads.publish(file, name, mime)
        dir.deleteRecursively()
        Downloads.update(id, true) {
            it.copy(status = Status.DONE, uri = uri, progress = 1f, done = got, total = if (it.total > 0) it.total else got,
                speed = 0, eta = -1, parts = emptyList(), finishedAt = System.currentTimeMillis())
        }
    }
}
