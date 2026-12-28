package com.sasri.downloader.engine

import com.sasri.downloader.App
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.io.File

data class QualityOption(val label: String, val format: String?, val audioOnly: Boolean, val size: Long, val height: Int)
data class Entry(val title: String, val url: String, val duration: Long)

sealed class Probe {
    data class Direct(val head: Head, val url: String) : Probe()
    data class Video(val url: String, val title: String, val thumb: String?, val duration: Long, val site: String,
                     val options: List<QualityOption>, val hasSubs: Boolean) : Probe()
    data class Playlist(val url: String, val title: String, val entries: List<Entry>) : Probe()
    data class Failed(val message: String) : Probe()
}

object Ytdlp {
    private val fileExt = Regex("\\.(mp4|m4v|mkv|webm|mov|mp3|m4a|aac|flac|wav|ogg|opus|zip|rar|7z|apk|pdf|iso|exe|dmg|jpg|jpeg|png|gif|epub|docx?|xlsx?|pptx?|torrent)$", RegexOption.IGNORE_CASE)

    /** Work out what a link is: a plain file, a video page, or a playlist. */
    suspend fun probe(url: String, session: String? = null, referer: String? = null): Probe {
        val clean = url.trim()
        val path = clean.substringBefore('?').substringBefore('#')
        if (fileExt.containsMatchIn(path)) {
            runCatching { return Probe.Direct(Http.head(clean, session, referer), clean) }
        } else {
            runCatching { Http.head(clean, session, referer) }.getOrNull()?.let { if (!it.isPage) return Probe.Direct(it, clean) }
        }
        if (!App.engineReady.value) {
            App.engineError.value?.let { return Probe.Failed(it) }
            App.engineReady.first { it }
        }
        return try {
            val req = YoutubeDLRequest(clean).apply {
                addOption("-J"); addOption("--flat-playlist"); addOption("--no-warnings")
                if (Vpn.isOn) addOption("--proxy", "socks5://127.0.0.1:${Vpn.SOCKS_PORT}")
            }
            val out = YoutubeDL.getInstance().execute(req).out
            val j = JSONObject(out.substring(out.indexOf('{')))
            if (j.optString("_type") == "playlist") {
                val es = j.optJSONArray("entries")
                val entries = (0 until (es?.length() ?: 0)).mapNotNull { i ->
                    val e = es!!.optJSONObject(i) ?: return@mapNotNull null
                    val u = e.optString("url").ifBlank { e.optString("webpage_url") }
                    if (u.isBlank()) null else Entry(e.optString("title", "Video ${i + 1}"), u, e.optLong("duration"))
                }.take(1000)
                Probe.Playlist(clean, j.optString("title", "Playlist"), entries)
            } else video(clean, j)
        } catch (e: Throwable) {
            Probe.Failed(friendly(e.message))
        }
    }

    private fun video(url: String, j: JSONObject): Probe.Video {
        val fs = j.optJSONArray("formats")
        var bestAudio = 0L
        val byHeight = HashMap<Int, Long>()
        for (i in 0 until (fs?.length() ?: 0)) {
            val f = fs!!.getJSONObject(i)
            val size = f.optLong("filesize").takeIf { it > 0 } ?: f.optLong("filesize_approx")
            val v = f.optString("vcodec", "none"); val a = f.optString("acodec", "none")
            val h = f.optInt("height", 0)
            if (v == "none" && a != "none") bestAudio = maxOf(bestAudio, size)
            if (v != "none" && h > 0) byHeight[h] = maxOf(byHeight[h] ?: 0, size)
        }
        val steps = listOf(2160, 1440, 1080, 720, 480, 360)
        val heights = byHeight.keys
        val opts = mutableListOf<QualityOption>()
        for (s in steps) {
            val match = heights.filter { it in (s * 0.8).toInt()..s }.maxOrNull() ?: continue
            val label = when (s) { 2160 -> "4K · 2160p"; 1440 -> "2K · 1440p"; else -> "${s}p" }
            opts += QualityOption(label, "bv*[height<=$s]+ba/b[height<=$s]/b", false, (byHeight[match] ?: 0) + bestAudio, s)
        }
        if (opts.isEmpty()) opts += QualityOption("Best quality", "bv*+ba/b", false, j.optLong("filesize_approx"), 0)
        opts += QualityOption("Sound only · MP3", "ba/b", true, bestAudio, -1)
        val subs = (j.optJSONObject("subtitles")?.length() ?: 0) > 0 || (j.optJSONObject("automatic_captions")?.length() ?: 0) > 0
        return Probe.Video(url, j.optString("title", "Video"), j.optString("thumbnail").ifBlank { null },
            j.optLong("duration"), j.optString("extractor_key", j.optString("extractor", "")), opts, subs)
    }

    fun friendly(m: String?): String = when {
        m == null -> "Couldn't read this link."
        m.contains("Unsupported URL", true) -> "No video or file found at this link."
        m.contains("Private", true) || m.contains("sign in", true) || m.contains("login", true) -> "This video is private or needs a sign-in."
        m.contains("DRM", true) -> "This video is copy-protected (DRM) and can't be saved."
        m.contains("Unable to resolve", true) || m.contains("network", true) -> "No internet connection."
        else -> m.lines().lastOrNull { it.contains("ERROR") }?.substringAfter("ERROR:")?.trim()?.take(140) ?: "Couldn't read this link."
    }

    fun stop(id: String) { runCatching { YoutubeDL.getInstance().destroyProcessById(id) } }

    suspend fun download(id: String) {
        if (!App.engineReady.value) App.engineReady.first { it }
        val item = Downloads.get(id) ?: return
        val dir = Downloads.workDir(id)
        val req = YoutubeDLRequest(item.url).apply {
            addOption("-o", File(dir, "%(title).90B.%(ext)s").absolutePath)
            addOption("--no-playlist"); addOption("--no-mtime"); addOption("--newline")
            addOption("-N", minOf(8, Prefs.connections).toString())
            if (Vpn.isOn) addOption("--proxy", "socks5://127.0.0.1:${Vpn.SOCKS_PORT}")
            if (item.audioOnly) {
                addOption("-f", "ba/b"); addOption("-x"); addOption("--audio-format", "mp3"); addOption("--audio-quality", "0")
                addOption("--embed-metadata")
            } else {
                addOption("-f", item.format ?: "bv*+ba/b"); addOption("--merge-output-format", "mp4")
                if (item.subs) {
                    addOption("--write-subs"); addOption("--write-auto-subs")
                    addOption("--sub-langs", "${Prefs.subsLang}.*"); addOption("--embed-subs")
                }
            }
            if (!item.trimFrom.isNullOrBlank() && !item.trimTo.isNullOrBlank()) {
                addOption("--download-sections", "*${item.trimFrom}-${item.trimTo}"); addOption("--force-keyframes-at-cuts")
            }
        }
        var lastT = 0L
        YoutubeDL.getInstance().execute(req, processId = id, callback = { p: Float, eta: Long, line: String ->
            val now = System.currentTimeMillis()
            if (now - lastT > 400) {
                lastT = now
                val speed = Regex("at\\s+([\\d.]+)([KMG]i?B)/s").find(line)?.let { m ->
                    val v = m.groupValues[1].toDoubleOrNull() ?: 0.0
                    (v * when (m.groupValues[2].first()) { 'K' -> 1024.0; 'M' -> 1048576.0; 'G' -> 1073741824.0; else -> 1.0 }).toLong()
                } ?: 0L
                val total = Regex("of\\s+~?\\s*([\\d.]+)([KMG]i?B)").find(line)?.let { m ->
                    val v = m.groupValues[1].toDoubleOrNull() ?: 0.0
                    (v * when (m.groupValues[2].first()) { 'K' -> 1024.0; 'M' -> 1048576.0; 'G' -> 1073741824.0; else -> 1.0 }).toLong()
                }
                Downloads.update(id) {
                    it.copy(progress = (p / 100f).coerceIn(0f, 1f), eta = eta, speed = speed,
                        total = total ?: it.total, done = if (total != null) (total * p / 100).toLong() else it.done,
                        error = if (line.contains("Merging") || line.contains("ExtractAudio")) "Finishing…" else null)
                }
            }
        })
        val out = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") && !it.name.endsWith(".vtt") && !it.name.endsWith(".srt") }
            ?.maxByOrNull { it.length() } ?: throw IllegalStateException("Nothing was downloaded")
        val name = out.name
        val size = out.length()
        val uri = Downloads.publish(out, name, Downloads.mimeFor(name))
        dir.deleteRecursively()
        Downloads.update(id, true) {
            it.copy(status = Status.DONE, uri = uri, fileName = name, mime = Downloads.mimeFor(name), progress = 1f,
                done = size, total = size, speed = 0, eta = -1, error = null, finishedAt = System.currentTimeMillis())
        }
    }
}
