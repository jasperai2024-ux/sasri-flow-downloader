package com.sasri.downloader

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.sasri.downloader.engine.Downloads
import com.sasri.downloader.engine.Prefs
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        Prefs.init(this)
        Downloads.init(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW)
        )
        if (Prefs.vpnAuto) com.sasri.downloader.engine.Vpn.start()
        appScope.launch(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().init(this@App)
                FFmpeg.getInstance().init(this@App)
                engineReady.value = true
            } catch (e: Throwable) {
                engineError.value = e.message ?: "Video engine could not start"
            }
            // Keep the site support fresh; quietly ignore failures (offline etc.)
            try {
                YoutubeDL.getInstance().updateYoutubeDL(this@App, YoutubeDL.UpdateChannel.STABLE)
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        const val CHANNEL = "downloads"
        lateinit var instance: App
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val engineReady = MutableStateFlow(false)
        val engineError = MutableStateFlow<String?>(null)
    }
}
