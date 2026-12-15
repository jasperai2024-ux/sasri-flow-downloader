package com.sasri.downloader.engine

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.sasri.downloader.App
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

object Status {
    const val QUEUED = "queued"
    const val RUNNING = "running"
    const val PAUSED = "paused"
    const val WAITING = "waiting"
    const val DONE = "done"
    const val FAILED = "failed"
}

data class Part(val start: Long, val end: Long, val done: Long)

data class Item(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String,
    val site: Boolean = false,          // true = handled by yt-dlp
    val format: String? = null,         // yt-dlp format selector
    val audioOnly: Boolean = false,
    val subs: Boolean = false,
    val trimFrom: String? = null,
    val trimTo: String? = null,
    val label: String = "",             // e.g. "1080p" / "MP3"
    val status: String = Status.QUEUED,
    val progress: Float = 0f,
    val done: Long = 0,
    val total: Long = 0,
    val speed: Long = 0,
    val eta: Long = -1,
    val fileName: String? = null,
    val mime: String? = null,
    val uri: String? = null,
    val error: String? = null,
    val parts: List<Part> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long = 0,
) {
    val kind: String get() = kindOf(mime, fileName ?: title)

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("url", url); put("title", title); put("site", site)
        put("format", format); put("audioOnly", audioOnly); put("subs", subs)
        put("trimFrom", trimFrom); put("trimTo", trimTo); put("label", label)
        put("status", status); put("progress", progress.toDouble()); put("done", done); put("total", total)
        put("fileName", fileName); put("mime", mime); put("uri", uri); put("error", error)
        put("createdAt", createdAt); put("finishedAt", finishedAt)
        put("parts", JSONArray().apply { parts.forEach { put(JSONArray(listOf(it.start, it.end, it.done))) } })
    }

    companion object {
        fun fromJson(o: JSONObject): Item {
            fun s(k: String) = if (o.isNull(k)) null else o.optString(k)
            val pa = o.optJSONArray("parts") ?: JSONArray()
            return Item(
                id = o.getString("id"), url = o.getString("url"), title = o.optString("title"),
                site = o.optBoolean("site"), format = s("format"), audioOnly = o.optBoolean("audioOnly"),
                subs = o.optBoolean("subs"), trimFrom = s("trimFrom"), trimTo = s("trimTo"), label = o.optString("label"),
                status = o.optString("status", Status.QUEUED), progress = o.optDouble("progress", 0.0).toFloat(),
                done = o.optLong("done"), total = o.optLong("total"), fileName = s("fileName"), mime = s("mime"),
                uri = s("uri"), error = s("error"), createdAt = o.optLong("createdAt"), finishedAt = o.optLong("finishedAt"),
                parts = (0 until pa.length()).map { val p = pa.getJSONArray(it); Part(p.getLong(0), p.getLong(1), p.getLong(2)) },
            )
        }
    }
}

fun kindOf(mime: String?, name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    val m = mime ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: ""
    return when {
        m.startsWith("video") || ext in setOf("mp4", "mkv", "webm", "mov", "m4v") -> "video"
        m.startsWith("audio") || ext in setOf("mp3", "m4a", "opus", "flac", "wav", "aac") -> "music"
        m.startsWith("image") -> "image"
        ext == "apk" -> "app"
        ext in setOf("zip", "rar", "7z", "tar", "gz", "iso") -> "archive"
        ext in setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub") -> "document"
        else -> "file"
    }
}

/** Simple settings store. */
object Prefs {
    private lateinit var sp: SharedPreferences
    val changes = MutableStateFlow(0)
    fun init(c: Context) { sp = c.getSharedPreferences("sasri", Context.MODE_PRIVATE) }
    private fun bump() { changes.value++ }
    var maxFiles: Int get() = sp.getInt("maxFiles", 3); set(v) { sp.edit().putInt("maxFiles", v).apply(); bump() }
    var connections: Int get() = sp.getInt("connections", 16); set(v) { sp.edit().putInt("connections", v).apply(); bump() }
    var wifiOnly: Boolean get() = sp.getBoolean("wifiOnly", false); set(v) { sp.edit().putBoolean("wifiOnly", v).apply(); bump() }
    var autoPaste: Boolean get() = sp.getBoolean("autoPaste", true); set(v) { sp.edit().putBoolean("autoPaste", v).apply(); bump() }
    var quality: Int get() = sp.getInt("quality", 1080); set(v) { sp.edit().putInt("quality", v).apply(); bump() }
    var dataSaver: Boolean get() = sp.getBoolean("dataSaver", true); set(v) { sp.edit().putBoolean("dataSaver", v).apply(); bump() }
    var adBlock: Boolean get() = sp.getBoolean("adBlock", true); set(v) { sp.edit().putBoolean("adBlock", v).apply(); bump() }
    var subsLang: String get() = sp.getString("subsLang", "en") ?: "en"; set(v) { sp.edit().putString("subsLang", v).apply(); bump() }
    var lastClip: String get() = sp.getString("lastClip", "") ?: ""; set(v) { sp.edit().putString("lastClip", v).apply() }
    var shortcuts: String
        get() = sp.getString("shortcuts", "Vimeo|https://vimeo.com\nArchive|https://archive.org/details/movies\nPexels|https://www.pexels.com/videos/") ?: ""
        set(v) { sp.edit().putString("shortcuts", v).apply(); bump() }
}

object Net {
    fun cm(): ConnectivityManager = App.instance.getSystemService(ConnectivityManager::class.java)
    fun online(): Boolean = cm().getNetworkCapabilities(cm().activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    fun metered(): Boolean = cm().isActiveNetworkMetered
    /** Quality to pick by default for this network. */
    fun preferredHeight(): Int = if (Prefs.dataSaver && metered()) minOf(720, Prefs.quality.takeIf { it > 0 } ?: 720) else Prefs.quality
}

object Downloads {
    val items = MutableStateFlow<List<Item>>(emptyList())
    private val jobs = HashMap<String, Job>()
    private lateinit var store: File
    private var lastSave = 0L

    fun init(c: Context) {
        store = File(c.filesDir, "downloads.json")
        if (store.exists()) runCatching {
            val a = JSONArray(store.readText())
            items.value = (0 until a.length()).map { Item.fromJson(a.getJSONObject(it)) }
                .map { if (it.status == Status.RUNNING || it.status == Status.WAITING) it.copy(status = Status.QUEUED) else it }
        }
        Net.cm().registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { App.appScope.launch { delay(1500); requeueWaiting(); schedule() } }
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) { App.appScope.launch { requeueWaiting(); schedule() } }
        })
        App.appScope.launch { delay(1000); schedule() }
    }

    fun get(id: String) = items.value.firstOrNull { it.id == id }

    fun update(id: String, force: Boolean = false, f: (Item) -> Item) {
        items.update { list -> list.map { if (it.id == id) f(it) else it } }
        val now = System.currentTimeMillis()
        if (force || now - lastSave > 2000) { lastSave = now; save() }
    }

    @Synchronized fun save() {
        runCatching { store.writeText(JSONArray().apply { items.value.forEach { put(it.toJson()) } }.toString()) }
    }

    fun add(item: Item) {
        items.update { listOf(item) + it }
        save(); schedule()
    }

    fun pause(id: String) {
        update(id, true) { it.copy(status = Status.PAUSED, speed = 0) }
        if (get(id)?.site == true) Ytdlp.stop(id)
        jobs.remove(id)?.cancel()
        schedule()
    }

    fun resume(id: String) { update(id, true) { it.copy(status = Status.QUEUED, error = null) }; schedule() }

    fun remove(id: String, deleteFile: Boolean) {
        val it = get(id) ?: return
        if (it.site) Ytdlp.stop(id)
        jobs.remove(id)?.cancel()
        workDir(id).deleteRecursively()
        if (deleteFile) it.uri?.let { u -> runCatching { App.instance.contentResolver.delete(Uri.parse(u), null, null) } }
        items.update { l -> l.filterNot { x -> x.id == id } }
        save(); schedule()
    }

    private fun requeueWaiting() {
        items.value.filter { it.status == Status.WAITING }.forEach { w -> update(w.id) { it.copy(status = Status.QUEUED, error = null) } }
    }

    @Synchronized fun schedule() {
        val running = items.value.count { it.status == Status.RUNNING }
        val free = Prefs.maxFiles - running
        if (free <= 0) return
        val queued = items.value.filter { it.status == Status.QUEUED }.sortedBy { it.createdAt }.take(free)
        if (queued.isEmpty()) return
        if (!Net.online()) { queued.forEach { q -> update(q.id) { it.copy(status = Status.WAITING, error = "Waiting for internet") } }; return }
        if (Prefs.wifiOnly && Net.metered()) { queued.forEach { q -> update(q.id) { it.copy(status = Status.WAITING, error = "Waiting for Wi-Fi") } }; return }
        val ctx = App.instance
        ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
        for (q in queued) {
            update(q.id, true) { it.copy(status = Status.RUNNING, error = null) }
            jobs[q.id] = App.appScope.launch(Dispatchers.IO) {
                try {
                    if (q.site) Ytdlp.download(q.id) else Http.download(q.id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    val cur = get(q.id)
                    if (cur != null && cur.status == Status.RUNNING) {
                        val offline = !Net.online()
                        update(q.id, true) {
                            it.copy(status = if (offline) Status.WAITING else Status.FAILED, speed = 0,
                                error = if (offline) "Waiting for internet" else (e.message ?: "Download failed").take(160))
                        }
                    }
                } finally {
                    jobs.remove(q.id)
                    schedule()
                }
            }
        }
    }

    fun workDir(id: String): File = File(App.instance.getExternalFilesDir(null) ?: App.instance.filesDir, "work/$id").apply { mkdirs() }

    /** Move a finished file into the phone's Downloads/SaSri folder. Returns a content Uri. */
    fun publish(file: File, name: String, mime: String): String {
        val ctx = App.instance
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SaSri")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Could not save to Downloads")
            ctx.contentResolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out, 1 shl 16) } }
            values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            ctx.contentResolver.update(uri, values, null, null)
            file.delete()
            return uri.toString()
        } else {
            val dir = File(ctx.getExternalFilesDir(null), "SaSri").apply { mkdirs() }
            val dest = File(dir, name)
            if (!file.renameTo(dest)) { file.copyTo(dest, true); file.delete() }
            return FileProvider.getUriForFile(ctx, "com.sasri.downloader.files", dest).toString()
        }
    }

    fun mimeFor(name: String): String =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "application/octet-stream"
}
