package com.sasri.downloader.ui

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FileOpen
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sasri.downloader.App
import com.sasri.downloader.Tab
import com.sasri.downloader.Ui
import com.sasri.downloader.engine.Downloads
import com.sasri.downloader.engine.Item
import com.sasri.downloader.engine.Net
import com.sasri.downloader.engine.Prefs
import java.io.File
import java.net.URLDecoder
import java.util.UUID

/** Adding torrents from a magnet link or a .torrent file. */
object TorrentAdd {
    fun magnet(m: String): Boolean {
        if (!m.trim().startsWith("magnet:?")) return false
        val name = Regex("[?&]dn=([^&]+)").find(m)?.groupValues?.get(1)?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrNull() }
        Downloads.add(Item(url = m.trim(), title = name ?: "Torrent", torrent = true, label = "Torrent"))
        return true
    }

    fun file(ctx: Context, uri: Uri): Boolean = runCatching {
        var name = "Torrent"
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) name = c.getString(0) ?: name }
        val dir = File(ctx.filesDir, "torrents").apply { mkdirs() }
        val dest = File(dir, UUID.randomUUID().toString() + ".torrent")
        ctx.contentResolver.openInputStream(uri)!!.use { inp -> dest.outputStream().use { inp.copyTo(it) } }
        Downloads.add(Item(url = dest.absolutePath, title = name.removeSuffix(".torrent"), torrent = true, label = "Torrent"))
        true
    }.getOrDefault(false)
}

@Composable
fun NewDownloadCard() {
    val ctx = LocalContext.current
    val link by Ui.linkField.collectAsState()
    val engineErr by App.engineError.collectAsState()
    var mode by rememberSaveable { mutableIntStateOf(0) }  // 0 link or file · 1 torrent · 2 many links
    var magnet by rememberSaveable { mutableStateOf("") }
    var many by rememberSaveable { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            if (TorrentAdd.file(ctx, uri)) Toast.makeText(ctx, "Torrent added to downloads", Toast.LENGTH_SHORT).show()
            else Toast.makeText(ctx, "That file couldn't be opened as a torrent", Toast.LENGTH_SHORT).show()
        }
    }

    fun go() {
        val u = link.trim()
        if (u.isEmpty()) return
        if (u.startsWith("magnet:")) { TorrentAdd.magnet(u); Ui.linkField.value = ""; Toast.makeText(ctx, "Torrent added to downloads", Toast.LENGTH_SHORT).show(); return }
        Ui.sheetUrl.value = if (u.startsWith("http")) u else "https://$u"
    }

    Glass(pad = 16.dp) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Link or file", selected = mode == 0, onClick = { mode = 0 })
            Pill("Torrent", selected = mode == 1, onClick = { mode = 1 })
            Pill("Many links", selected = mode == 2, onClick = { mode = 2 })
        }
        Spacer(Modifier.height(14.dp))
        when (mode) {
            0 -> {
                Field(link, { Ui.linkField.value = it }, "Paste a video, file or playlist link", onGo = { go() }) {
                    if (link.isNotEmpty()) Icon(Icons.Outlined.Close, "Clear", tint = C.Muted, modifier = Modifier.size(36.dp).clip(CircleShape).clickable { Ui.linkField.value = "" }.padding(8.dp))
                    else PasteChip { Ui.linkField.value = it }
                }
                Spacer(Modifier.height(12.dp))
                GradButton("Download", Modifier.fillMaxWidth(), icon = Icons.Outlined.Download, enabled = link.isNotBlank()) { go() }
                Spacer(Modifier.height(10.dp))
                Text("Works for any file (PDF, ZIP, APK, music, images…) and for video pages and playlists.", style = Small)
            }
            1 -> {
                Field(magnet, { magnet = it }, "Paste a magnet link", onGo = {}) {
                    if (magnet.isNotEmpty()) Icon(Icons.Outlined.Close, "Clear", tint = C.Muted, modifier = Modifier.size(36.dp).clip(CircleShape).clickable { magnet = "" }.padding(8.dp))
                    else PasteChip { magnet = it }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GradButton("Download", Modifier.weight(1f), icon = Icons.Outlined.Download, enabled = magnet.trim().startsWith("magnet:")) {
                        if (TorrentAdd.magnet(magnet)) { magnet = ""; Toast.makeText(ctx, "Torrent added to downloads", Toast.LENGTH_SHORT).show() }
                    }
                    Row(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(14.dp)).border(1.5.dp, C.Cyan, RoundedCornerShape(14.dp))
                        .clickable { picker.launch(arrayOf("application/x-bittorrent", "application/octet-stream", "*/*")) },
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.FileOpen, null, tint = C.Text, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp))
                        Text("Open .torrent", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Torrents save to Downloads › SaSri. They don't go through the VPN. Download only legal content.", style = Small)
            }
            else -> {
                Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x8C080C28)).border(1.dp, Color(0x59A0AFFF), RoundedCornerShape(12.dp)).padding(14.dp)) {
                    if (many.isEmpty()) Text("Paste several links, one per line", color = C.Muted, fontSize = 15.sp)
                    BasicTextField(many, { many = it }, textStyle = TextStyle(color = C.Text, fontSize = 14.sp), cursorBrush = SolidColor(C.Cyan), modifier = Modifier.fillMaxWidth().heightIn(min = 92.dp))
                }
                val links = Regex("(https?://\\S+|magnet:\\?\\S+)").findAll(many).map { it.value }.distinct().toList()
                Spacer(Modifier.height(12.dp))
                GradButton(if (links.isEmpty()) "Download" else "Download ${links.size} link${if (links.size == 1) "" else "s"}", Modifier.fillMaxWidth(), icon = Icons.Outlined.Download, enabled = links.isNotEmpty()) {
                    links.forEachIndexed { i, l ->
                        if (l.startsWith("magnet:")) TorrentAdd.magnet(l)
                        else Downloads.add(Item(url = l, title = l, auto = true, createdAt = System.currentTimeMillis() + i))
                    }
                    many = ""
                    Toast.makeText(ctx, "${links.size} added to downloads", Toast.LENGTH_SHORT).show()
                }
                Spacer(Modifier.height(10.dp))
                Text("Each link is checked when it starts: files download directly, video pages use your usual quality.", style = Small)
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val q = Net.preferredHeight()
            Pill("Smart · ${if (q <= 0) "Best" else "${q}p"}${if (Prefs.dataSaver && Net.metered()) " on data" else ""}", onClick = { Ui.tab.value = Tab.Settings })
            Pill("Wi-Fi only", selected = Prefs.wifiOnly, onClick = { Prefs.wifiOnly = !Prefs.wifiOnly; Downloads.schedule() })
            Pill("${Prefs.maxFiles} at a time", onClick = { Ui.tab.value = Tab.Settings })
        }
        if (engineErr != null) { Spacer(Modifier.height(10.dp)); Text("Video sites are unavailable: $engineErr", style = Small.copy(color = C.Red)) }
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String, onGo: () -> Unit, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x8C080C28)).border(1.dp, Color(0x59A0AFFF), RoundedCornerShape(12.dp)).padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, color = C.Muted, fontSize = 15.sp, maxLines = 1)
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 15.sp),
                cursorBrush = SolidColor(C.Cyan), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onGo() }), modifier = Modifier.fillMaxWidth())
        }
        trailing()
    }
}

@Composable
private fun PasteChip(onPaste: (String) -> Unit) {
    val ctx = LocalContext.current
    Box(Modifier.height(40.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x1FFFFFFF)).clickable {
        ctx.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()?.let { onPaste(it.trim()) }
    }.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) { Text("Paste", color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
}

