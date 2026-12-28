package com.sasri.downloader.ui

import android.net.Uri
import android.util.Base64
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.Toast
import com.sasri.downloader.App
import com.sasri.downloader.engine.Downloads
import com.sasri.downloader.engine.Http
import com.sasri.downloader.engine.Item
import com.sasri.downloader.engine.Status
import com.sasri.downloader.engine.fmtSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** A file the browser was asked to download, waiting for the person to confirm. */
data class WebFile(val name: String, val mime: String, val size: Long, val start: () -> Unit)

/**
 * Files a page builds itself (blob: and data: links, such as "Export" buttons).
 * They have no address to download from, so the page hands the bytes over in small pieces.
 */
object PageFiles {
    const val BRIDGE = "SaSriFiles"

    /** Runs before each page's own scripts: remembers generated files and their names until they are saved. */
    const val SCRIPT = """
        (function(){
          if (window.__sasriBlobs) return;
          var blobs = window.__sasriBlobs = {}, make = URL.createObjectURL, drop = URL.revokeObjectURL;
          URL.createObjectURL = function(o){ var u = make.apply(URL, arguments); if (o instanceof Blob) blobs[u] = o; return u; };
          URL.revokeObjectURL = function(u){ setTimeout(function(){ delete blobs[u]; drop.call(URL, u); }, 120000); };
          function note(a){ if (a && a.hasAttribute && a.hasAttribute('download')) window.__sasriDl = { get u(){ return a.href; }, get n(){ return a.getAttribute('download'); } }; }
          document.addEventListener('click', function(e){ note(e.target && e.target.closest && e.target.closest('a[download]')); }, true);
          var click = HTMLElement.prototype.click;
          HTMLElement.prototype.click = function(){ if (this.tagName === 'A') note(this); return click.call(this); };
        })();
    """

    private class Job(val file: File, var name: String, var mime: String, val from: String)
    private val jobs = ConcurrentHashMap<String, Job>()

    /** Called by the page. Every call needs the one-time token of a download the person confirmed. */
    class Bridge {
        @JavascriptInterface
        fun begin(token: String, name: String, mime: String) {
            val j = jobs[token] ?: return
            if (name.isNotBlank()) j.name = name
            if (mime.isNotBlank()) j.mime = mime.substringBefore(';')
        }

        @JavascriptInterface
        fun chunk(token: String, data: String): Boolean {
            val j = jobs[token] ?: return false
            return runCatching { j.file.appendBytes(Base64.decode(data, Base64.DEFAULT)) }.onFailure { fail(token) }.isSuccess
        }

        @JavascriptInterface
        fun end(token: String) { jobs.remove(token)?.let { finish(it) } }

        @JavascriptInterface
        fun fail(token: String) {
            val j = jobs.remove(token) ?: return
            j.file.delete()
            say("This page didn't hand over the file. Try the download button again.")
        }
    }

    fun saveBlob(view: WebView, url: String, name: String, mime: String) {
        val token = UUID.randomUUID().toString()
        jobs[token] = Job(temp(), name, mime, view.url ?: "")
        view.evaluateJavascript("""
            (function(t, u){
              var b = window.$BRIDGE;
              function send(f){
                var d = window.__sasriDl, at = 0, step = 786432;
                b.begin(t, d && d.u === u ? d.n || '' : '', f.type || '');
                (function next(){
                  if (at >= f.size) { b.end(t); return; }
                  var r = new FileReader();
                  r.onload = function(){ var s = r.result; if (b.chunk(t, s.substring(s.indexOf(',') + 1))) { at += step; next(); } };
                  r.onerror = function(){ b.fail(t); };
                  r.readAsDataURL(f.slice(at, at + step));
                })();
              }
              var kept = window.__sasriBlobs && window.__sasriBlobs[u];
              if (kept) { send(kept); return; }
              fetch(u).then(function(r){ return r.blob(); }).then(send).catch(function(){ b.fail(t); });
            })(${JSONObject.quote(token)}, ${JSONObject.quote(url)})
        """, null)
    }

    fun saveData(url: String, name: String, mime: String) {
        val bytes = runCatching {
            val head = url.substringBefore(',')
            val body = Uri.decode(url.substringAfter(','))
            if (head.endsWith(";base64", true)) Base64.decode(body, Base64.DEFAULT) else body.toByteArray()
        }.getOrNull()
        if (bytes == null) { say("This file couldn't be read."); return }
        val f = temp()
        App.appScope.launch(Dispatchers.IO) { f.writeBytes(bytes); finish(Job(f, name, mime, "")) }
    }

    private fun temp() = File(File(App.instance.cacheDir, "pagefiles").apply { mkdirs() }, UUID.randomUUID().toString())

    private fun finish(j: Job) {
        App.appScope.launch(Dispatchers.IO) {
            try {
                if (!j.file.exists()) j.file.createNewFile()
                val size = j.file.length()
                val name = Http.cleanName(j.name, j.mime)
                val mime = j.mime.ifBlank { Downloads.mimeFor(name) }
                val uri = Downloads.publish(j.file, name, mime)
                Downloads.add(Item(url = j.from, title = name, fileName = name, mime = mime, uri = uri, status = Status.DONE, progress = 1f,
                    done = size, total = size, label = "Browser", finishedAt = System.currentTimeMillis()))
                say("Saved $name · ${fmtSize(size)}")
            } catch (e: Exception) {
                j.file.delete()
                say("Couldn't save the file: ${e.message}")
            }
        }
    }

    private fun say(text: String) {
        App.appScope.launch { withContext(Dispatchers.Main) { Toast.makeText(App.instance, text, Toast.LENGTH_LONG).show() } }
    }
}
