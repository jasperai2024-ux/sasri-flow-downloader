package com.sasri.downloader.engine

import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import org.libtorrent4j.SessionManager
import org.libtorrent4j.TorrentHandle
import org.libtorrent4j.TorrentInfo
import java.io.File
import kotlin.coroutines.coroutineContext

/** Torrent downloads (magnet links and .torrent files), using libtorrent. */
object Torrents {
    private var session: SessionManager? = null
    private val handles = HashMap<String, TorrentHandle>()

    @Synchronized
    private fun session(): SessionManager = session ?: SessionManager(false).also { it.start(); session = it }

    fun stop(id: String) {
        val h = synchronized(handles) { handles.remove(id) } ?: return
        runCatching { session?.remove(h) }
    }

    suspend fun download(id: String) {
        val item = Downloads.get(id) ?: return
        val dir = Downloads.workDir(id)
        val s = session()

        val ti: TorrentInfo = if (item.url.startsWith("magnet:")) {
            Downloads.update(id) { it.copy(error = "Finding peers…") }
            // wait for the DHT network to be ready (up to ~20 s)
            var waited = 0
            while (s.stats().dhtNodes() < 10 && waited < 40) { delay(500); waited++; coroutineContext.ensureActive() }
            Downloads.update(id) { it.copy(error = "Getting torrent details…") }
            val bytes = s.fetchMagnet(item.url, 120, dir) ?: throw IllegalStateException("Couldn't get this torrent's details. Check the magnet link, or try again later.")
            TorrentInfo.bdecode(bytes)
        } else {
            TorrentInfo(File(item.url))
        }
        val name = ti.name().ifBlank { "Torrent" }
        Downloads.update(id, true) { it.copy(title = name, total = ti.totalSize(), label = "${ti.numFiles()} file${if (ti.numFiles() == 1) "" else "s"}", error = null) }

        s.download(ti, dir)
        var h: TorrentHandle? = null
        for (i in 0 until 50) { h = s.find(ti.infoHash()); if (h != null && h.isValid) break; delay(100) }
        val handle = h ?: throw IllegalStateException("Torrent could not start")
        synchronized(handles) { handles[id] = handle }
        handle.resume()

        try {
            while (true) {
                delay(1000)
                coroutineContext.ensureActive()
                if (!handle.isValid) throw IllegalStateException("Torrent stopped")
                val st = handle.status()
                val total = st.totalWanted()
                val done = st.totalWantedDone()
                val rate = st.downloadRate().toLong()
                Downloads.update(id) {
                    it.copy(progress = st.progress(), done = done, total = if (total > 0) total else it.total, speed = rate,
                        eta = if (rate > 0) (total - done) / rate else -1,
                        error = if (rate == 0L) "Looking for peers · ${st.numPeers()} connected" else "${st.numPeers()} peers")
                }
                if (st.isFinished || (total > 0 && done >= total)) break
            }
        } finally {
            stop(id)
        }

        // Move every finished file into Downloads/SaSri/<torrent name>/…
        val root = dir
        var biggest: Pair<Long, String>? = null
        root.walkTopDown().filter { it.isFile && !it.name.endsWith(".parts") && !it.name.startsWith(".") }.forEach { f ->
            val rel = f.parentFile!!.relativeTo(root).path
            val sub = if (ti.numFiles() > 1) rel.ifBlank { name } else ""
            val size = f.length()
            val uri = Downloads.publish(f, f.name, Downloads.mimeFor(f.name), sub.replace('\\', '/'))
            if (biggest == null || size > biggest!!.first) biggest = size to uri
        }
        dir.deleteRecursively()
        Downloads.update(id, true) {
            it.copy(status = Status.DONE, uri = biggest?.second, fileName = if (ti.numFiles() == 1) name else "$name (${ti.numFiles()} files)",
                progress = 1f, done = ti.totalSize(), total = ti.totalSize(), speed = 0, eta = -1, error = null,
                finishedAt = System.currentTimeMillis())
        }
    }
}
