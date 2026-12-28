package com.sasri.downloader.ui

import androidx.compose.foundation.layout.statusBarsPadding
import android.content.ClipboardManager
import android.os.Environment
import android.os.StatFs
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sasri.downloader.App
import com.sasri.downloader.R
import com.sasri.downloader.Tab
import com.sasri.downloader.Ui
import com.sasri.downloader.engine.Downloads
import com.sasri.downloader.engine.Item
import com.sasri.downloader.engine.Net
import com.sasri.downloader.engine.Prefs
import com.sasri.downloader.engine.Status
import com.sasri.downloader.engine.fmtEta
import com.sasri.downloader.engine.fmtSize
import com.sasri.downloader.engine.fmtSpeed
import com.sasri.downloader.engine.Vpn

@Composable
fun HomeScreen() {
    val ctx = LocalContext.current
    val link by Ui.linkField.collectAsState()
    val items by Downloads.items.collectAsState()
    val prefsTick by Prefs.changes.collectAsState()
    val engineErr by App.engineError.collectAsState()
    val active = items.filter { it.status != Status.DONE }
    val saved = items.filter { it.status == Status.DONE }
    val free = remember(items.size) { runCatching { StatFs(Environment.getExternalStorageDirectory().path).availableBytes }.getOrDefault(0L) }

    fun go() { val u = link.trim(); if (u.isNotEmpty()) Ui.sheetUrl.value = if (u.startsWith("http")) u else "https://$u" }

    Column(Modifier.verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 24.dp).padding(top = 16.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.logo_compact), "SaSri", Modifier.height(32.dp))
            Spacer(Modifier.weight(1f))
            val vpn by Vpn.state.collectAsState()
            Pill(when (vpn) { Vpn.State.ON -> "VPN on"; Vpn.State.CONNECTING -> "VPN…"; else -> "VPN off" },
                dot = when (vpn) { Vpn.State.ON -> C.Green; Vpn.State.CONNECTING -> C.Violet; else -> C.Muted },
                color = if (vpn == Vpn.State.ON) C.Mint else C.Soft, onClick = { Ui.tab.value = Tab.Vpn })
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(40.dp).clip(CircleShape).background(Color(0x14FFFFFF)).border(1.dp, Color(0x2EFFFFFF), CircleShape).clickable { Ui.tab.value = Tab.Settings }, contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Settings, "Settings", tint = C.Text, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.padding(top = 64.dp)) {
            Text("Your files.\nOne tap away.", style = Hero)
            Spacer(Modifier.height(8.dp))
            Text("Links, videos, playlists and sound, in one place.", style = Lead)
        }
        NewDownloadCard()
        if (active.isNotEmpty()) {
            Text("In progress", style = H2)
            Glass(pad = 0.dp) { active.forEachIndexed { n, it -> if (n > 0) Rule(); ActiveRow(it) } }
        }
        if (saved.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recently saved", style = H2, modifier = Modifier.weight(1f))
                Text("View library", color = C.CyanText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.clickable { Ui.tab.value = Tab.Library })
            }
            Glass(pad = 0.dp) { saved.sortedByDescending { it.finishedAt }.take(4).forEachIndexed { n, it -> if (n > 0) Rule(); SavedRow(it) } }
        }
        if (items.isEmpty()) {
            Glass {
                Text("Nothing here yet", style = Lead.copy(color = C.Text, fontWeight = FontWeight.SemiBold))
                Spacer(Modifier.height(4.dp))
                Text("Copy a link in any app and come back: SaSri pastes it for you. You can also share a link straight to SaSri, or open the Browser tab and tap any file.", style = Body)
            }
        }
        Glass(pad = 0.dp) {
            Row {
                Stat("${items.count { it.status == Status.RUNNING }}", "Downloading", Modifier.weight(1f))
                Stat("${saved.size}", "Saved files", Modifier.weight(1f))
                Stat(fmtSize(free).replace(".00", ""), "Free space", Modifier.weight(1f))
            }
        }
        Text("Download only what you own or have permission to save. Private and copy-protected videos are not supported.", style = Small)
    }
}

@Composable
fun Stat(value: String, label: String, modifier: Modifier) {
    Column(modifier.padding(16.dp)) {
        Text(value, style = H2, maxLines = 1)
        Text(label, style = Small, maxLines = 1)
    }
}

@Composable
fun ActiveRow(it: Item) {
    Box(Modifier.fillMaxWidth().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(it.kind, Modifier.size(40.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(it.title, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Bar(it.progress)
                val line = when (it.status) {
                    Status.RUNNING -> listOf(if (it.total > 0) "${fmtSize(it.done)} of ${fmtSize(it.total)}" else "${(it.progress * 100).toInt()}%", fmtSpeed(it.speed), it.error ?: fmtEta(it.eta)).filter { s -> s.isNotBlank() }.joinToString(" · ")
                    Status.PAUSED -> "Paused · ${(it.progress * 100).toInt()}%"
                    Status.QUEUED -> "Waiting to start"
                    Status.WAITING -> it.error ?: "Waiting"
                    else -> it.error ?: "Failed"
                }
                Text(line, style = Small.copy(color = if (it.status == Status.FAILED) C.Red else C.Muted), maxLines = 2)
            }
            Spacer(Modifier.width(8.dp))
            when (it.status) {
                Status.RUNNING, Status.QUEUED, Status.WAITING -> RoundIcon(Icons.Outlined.Pause, "Pause") { Downloads.pause(it.id) }
                Status.FAILED -> RoundIcon(Icons.Outlined.Refresh, "Try again") { Downloads.resume(it.id) }
                else -> RoundIcon(Icons.Outlined.PlayArrow, "Resume") { Downloads.resume(it.id) }
            }
            Spacer(Modifier.width(8.dp))
            RoundIcon(Icons.Outlined.Close, "Cancel") { Downloads.remove(it.id, false) }
        }
    }
}

@Composable
fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x14D6F5F2)).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, label, tint = C.Text, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun SavedRow(it: Item) {
    val ctx = LocalContext.current
    Box(Modifier.fillMaxWidth().clickable { openItem(ctx, it) }.padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Thumb(it.kind, Modifier.size(40.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(it.fileName ?: it.title, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${it.fileName?.substringAfterLast('.', "")?.uppercase() ?: ""} · ${fmtSize(it.total)}", style = Small)
            }
        }
    }
}
