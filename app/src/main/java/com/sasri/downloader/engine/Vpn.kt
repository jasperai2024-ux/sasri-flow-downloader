package com.sasri.downloader.engine

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import androidx.webkit.ProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.sasri.downloader.App
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.torproject.jni.TorService
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.Executor

/**
 * The SaSri VPN: a private connection through the free Tor network.
 * While it is on, the SaSri browser and all downloads (except torrents) go through it.
 */
object Vpn {
    enum class State { OFF, CONNECTING, ON, ERROR }

    const val SOCKS_PORT = 19050
    val state = MutableStateFlow(State.OFF)
    val progress = MutableStateFlow(0)
    val message = MutableStateFlow("")
    val since = MutableStateFlow(0L)

    private var service: TorService? = null
    private var conn: ServiceConnection? = null
    private var job: Job? = null

    val isOn: Boolean get() = state.value == State.ON
    val proxy: Proxy get() = Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved("127.0.0.1", SOCKS_PORT))

    fun toggle() { if (state.value == State.OFF || state.value == State.ERROR) start() else stop() }

    fun start() {
        val ctx = App.instance
        if (state.value == State.CONNECTING || state.value == State.ON) return
        state.value = State.CONNECTING; progress.value = 0; message.value = "Starting…"
        // Fixed local port so the browser and downloads know where to connect.
        runCatching {
            val torrc = TorService.getTorrc(ctx)
            torrc.parentFile?.mkdirs()
            torrc.writeText("SocksPort $SOCKS_PORT\nAvoidDiskWrites 1\n")
        }
        val c = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                service = (binder as? TorService.LocalBinder)?.service
                watch()
            }
            override fun onServiceDisconnected(name: ComponentName?) { service = null }
        }
        conn = c
        try {
            ctx.bindService(Intent(ctx, TorService::class.java), c, Context.BIND_AUTO_CREATE)
        } catch (e: Throwable) {
            fail("Could not start: ${e.message}")
        }
    }

    private fun watch() {
        job?.cancel()
        job = App.appScope.launch(Dispatchers.IO) {
            var tries = 0
            while (tries++ < 240) { // up to 2 minutes
                val ctl = service?.torControlConnection
                if (ctl != null) {
                    val s = runCatching { ctl.getInfo("status/bootstrap-phase") }.getOrNull() ?: ""
                    val p = Regex("PROGRESS=(\\d+)").find(s)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    val summary = Regex("SUMMARY=\"([^\"]+)\"").find(s)?.groupValues?.get(1) ?: ""
                    progress.value = p
                    message.value = summary
                    if (p >= 100) {
                        withContext(Dispatchers.Main) { setBrowserProxy(true) }
                        state.value = State.ON; since.value = System.currentTimeMillis(); message.value = "Connected through the Tor network"
                        return@launch
                    }
                }
                delay(500)
            }
            fail("Couldn't connect. Check your internet connection and try again.")
        }
    }

    private fun fail(m: String) {
        stop()
        state.value = State.ERROR; message.value = m
    }

    fun stop() {
        job?.cancel(); job = null
        val ctx = App.instance
        runCatching { setBrowserProxy(false) }
        conn?.let { runCatching { ctx.unbindService(it) } }
        conn = null; service = null
        runCatching { ctx.stopService(Intent(ctx, TorService::class.java)) }
        state.value = State.OFF; progress.value = 0; message.value = ""; since.value = 0
    }

    private fun setBrowserProxy(on: Boolean) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)) return
        val exec = Executor { it.run() }
        if (on) {
            val cfg = ProxyConfig.Builder().addProxyRule("socks5://127.0.0.1:$SOCKS_PORT").build()
            ProxyController.getInstance().setProxyOverride(cfg, exec) {}
        } else {
            ProxyController.getInstance().clearProxyOverride(exec) {}
        }
    }

    @Suppress("unused") private fun dataDir(ctx: Context) = File(ctx.filesDir, "tor")
}
