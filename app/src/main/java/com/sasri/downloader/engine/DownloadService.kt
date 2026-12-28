package com.sasri.downloader.engine

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.sasri.downloader.App
import com.sasri.downloader.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keeps downloads running when the app is in the background, with one progress notification. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wake: PowerManager.WakeLock? = null
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = build("Starting downloads…", 0, true)
        if (Build.VERSION.SDK_INT >= 29) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else startForeground(ID, n)
        if (!started) {
            started = true
            wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "sasri:dl").apply { acquire(6 * 60 * 60 * 1000L) }
            scope.launch {
                var idle = 0
                while (true) {
                    delay(1000)
                    val list = Downloads.items.value
                    val active = list.filter { it.status == Status.RUNNING }
                    val queued = list.count { it.status == Status.QUEUED }
                    if (active.isEmpty() && queued == 0) {
                        if (++idle >= 3) break
                        continue
                    }
                    idle = 0
                    val total = active.sumOf { it.total }.coerceAtLeast(1)
                    val pct = if (active.all { it.total > 0 }) (active.sumOf { it.done } * 100 / total).toInt() else (active.map { it.progress }.average() * 100).toInt()
                    val speed = active.sumOf { it.speed }
                    val title = if (active.size == 1) active[0].title else "Downloading ${active.size} files"
                    getSystemService(NotificationManager::class.java).notify(ID, build("$title", pct, false, "${fmtSpeed(speed)}${if (queued > 0) " · $queued waiting" else ""}"))
                }
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun build(title: String, pct: Int, indeterminate: Boolean, text: String = ""): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, App.CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title).setContentText(text)
            .setProgress(100, pct, indeterminate)
            .setOngoing(true).setOnlyAlertOnce(true).setContentIntent(open).build()
    }

    override fun onDestroy() {
        scope.cancel()
        runCatching { if (wake?.isHeld == true) wake?.release() }
        super.onDestroy()
    }

    companion object { const val ID = 7 }
}

fun fmtSize(b: Long): String = when {
    b <= 0 -> "—"
    b < 1024 -> "$b B"
    b < 1024 * 1024 -> "%.0f KB".format(b / 1024.0)
    b < 1024L * 1024 * 1024 -> "%.1f MB".format(b / 1048576.0)
    else -> "%.2f GB".format(b / 1073741824.0)
}

fun fmtSpeed(b: Long): String = if (b <= 0) "" else fmtSize(b) + "/s"

fun fmtEta(s: Long): String = when {
    s < 0 -> ""
    s < 60 -> "${s}s left"
    s < 3600 -> "${s / 60} min ${s % 60} s left"
    else -> "${s / 3600} h ${(s % 3600) / 60} min left"
}
