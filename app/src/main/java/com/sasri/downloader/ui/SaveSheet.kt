package com.sasri.downloader.ui

import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.sasri.downloader.Tab
import com.sasri.downloader.Ui
import com.sasri.downloader.engine.Downloads
import com.sasri.downloader.engine.Item
import com.sasri.downloader.engine.Net
import com.sasri.downloader.engine.Prefs
import com.sasri.downloader.engine.Probe
import com.sasri.downloader.engine.Ytdlp
import com.sasri.downloader.engine.fmtSize
import com.sasri.downloader.engine.kindOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveSheet(url: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var probe by remember(url) { mutableStateOf<Probe?>(null) }
    val web = remember(url) { Ui.sheetWeb.value }
    LaunchedEffect(url) { probe = withContext(Dispatchers.IO) { Ytdlp.probe(url, web?.first, web?.second) } }
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    fun added(n: Int) {
        Toast.makeText(ctx, if (n == 1) "Added to downloads" else "$n downloads added", Toast.LENGTH_SHORT).show()
        Ui.linkField.value = ""; Ui.sniffed.value = emptyList()
        if (Ui.tab.value != Tab.Browser) Ui.tab.value = Tab.Home
        onClose()
    }

    ModalBottomSheet(onDismissRequest = onClose, sheetState = state, containerColor = C.Panel, contentColor = C.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            when (val p = probe) {
                null -> Row(Modifier.fillMaxWidth().padding(vertical = 40.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = C.Cyan, modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.width(16.dp)); Text("Looking at the link…", style = Body)
                }
                is Probe.Direct -> {
                    Header("File found", p.head.mime)
                    Glass(Modifier.fillMaxWidth()) {
                        Text(p.head.fileName, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (p.head.size > 0) fmtSize(p.head.size) else "Size unknown", style = Small)
                        if (p.head.ranges) Text("Fast download: split into up to ${Prefs.connections} parts", style = Small.copy(color = C.Mint))
                    }
                    Spacer(Modifier.height(16.dp))
                    GradButton("Download${if (p.head.size > 0) " · " + fmtSize(p.head.size) else ""}", Modifier.fillMaxWidth(), icon = Icons.Outlined.Download) {
                        Downloads.add(Item(url = p.url, title = p.head.fileName, fileName = p.head.fileName, mime = p.head.mime, total = p.head.size, label = fmtSize(p.head.size), session = web?.first, referer = web?.second))
                        added(1)
                    }
                }
                is Probe.Video -> VideoPart(p) { added(1) }
                is Probe.Playlist -> PlaylistPart(p) { added(it) }
                is Probe.Failed -> {
                    Header("Nothing to save here", null)
                    Text(p.message, style = Body)
                    val found = Ui.sniffed.value
                    if (found.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp)); Text("Media files seen on this page", style = H2); Spacer(Modifier.height(8.dp))
                        found.forEach { f ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(f.substringBefore('?').substringAfterLast('/'), style = Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                GhostButton("Save") { // An .m3u8 is only a list of pieces: the video engine has to join them.
                                    val stream = f.substringBefore('?').endsWith(".m3u8", true)
                                    Downloads.add(Item(url = f, title = f.substringBefore('?').substringAfterLast('/'), site = stream, session = web?.first, referer = web?.second)); added(1) }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    GhostButton("Close", Modifier.fillMaxWidth()) { onClose() }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Save only what you own or have permission to keep.", style = Small, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}

/** "Save this file?" for a file tapped in the browser. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebFileSheet(f: WebFile, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Panel, contentColor = C.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Thumb(kindOf(f.mime, f.name), Modifier.size(48.dp))
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(f.name, style = H2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (f.size > 0) fmtSize(f.size) else "Size unknown", style = Small)
                }
            }
            Spacer(Modifier.height(24.dp))
            GradButton("Download", Modifier.fillMaxWidth(), icon = Icons.Outlined.Download) { f.start(); onClose() }
            Spacer(Modifier.height(16.dp))
            Text("Saves to Downloads › SaSri. Save only what you own or have permission to keep.", style = Small)
        }
    }
}

@Composable
private fun Header(title: String, sub: String?) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 16.dp)) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(16.dp)).background(C.Cyan), contentAlignment = Alignment.Center) {
            Icon(Icons.Outlined.Download, null, tint = C.OnCyan, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column { Text(title, style = H2); if (sub != null) Text(sub, style = Small) }
    }
}

@Composable
private fun Radio(selected: Boolean, label: String, right: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(16.dp))
            .background(if (selected) Color(0x1F4FD1C5) else Color.Transparent)
            .border(1.dp, if (selected) C.Cyan else C.Border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(16.dp).clip(CircleShape).border(if (selected) 5.dp else 2.dp, if (selected) C.Cyan else C.Muted, CircleShape))
        Spacer(Modifier.width(16.dp))
        Text(label, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(right, style = Small)
    }
}

@Composable
private fun VideoPart(p: Probe.Video, done: () -> Unit) {
    val pref = Net.preferredHeight()
    val initial = remember(p) {
        val vids = p.options.filter { !it.audioOnly }
        (if (pref <= 0) vids.firstOrNull() else vids.firstOrNull { it.height in 1..pref }) ?: vids.lastOrNull() ?: p.options.first()
    }
    var pick by remember(p) { mutableStateOf(initial) }
    var subs by remember { mutableStateOf(false) }
    var trim by remember { mutableStateOf(false) }
    var from by remember { mutableStateOf("0:00") }
    var to by remember { mutableStateOf("0:30") }
    Column(Modifier.heightIn(max = 620.dp).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 16.dp)) {
            Box(Modifier.size(96.dp, 56.dp).clip(RoundedCornerShape(8.dp)).background(Color(0x22FFFFFF))) {
                if (p.thumb != null) AsyncImage(p.thumb, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(56.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOf(p.site, if (p.duration > 0) "%d:%02d".format(p.duration / 60, p.duration % 60) else "").filter { it.isNotBlank() }.joinToString(" · "), style = Small)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            p.options.forEach { o ->
                Radio(pick == o, o.label + if (o == initial && !o.audioOnly) "  · your usual" else "", if (o.size > 0) "≈ " + fmtSize(o.size) else "") { pick = o }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (p.hasSubs && !pick.audioOnly) Toggle("Subtitles", subs, "Adds ${Prefs.subsLang} subtitles when available") { subs = it }
        Toggle("Trim a clip", trim, "Save only part of the video") { trim = it }
        if (trim) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TimeBox("From", from) { from = it }; TimeBox("To", to) { to = it }
        }
        Spacer(Modifier.height(16.dp))
        GradButton("Download${if (pick.size > 0 && !trim) " · ≈ " + fmtSize(pick.size) else ""}", Modifier.fillMaxWidth(), icon = Icons.Outlined.Download) {
            Downloads.add(Item(url = p.url, title = p.title, site = true, format = pick.format, audioOnly = pick.audioOnly, subs = subs,
                trimFrom = if (trim) from else null, trimTo = if (trim) to else null, label = pick.label.substringBefore(" ·").let { if (pick.audioOnly) "MP3" else it }, total = pick.size))
            done()
        }
    }
}

@Composable
private fun TimeBox(label: String, value: String, onChange: (String) -> Unit) {
    Row(Modifier.width(150.dp).height(48.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, C.Border, RoundedCornerShape(8.dp)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Small); Spacer(Modifier.width(8.dp))
        BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 16.sp), cursorBrush = SolidColor(C.Cyan))
    }
}

@Composable
private fun PlaylistPart(p: Probe.Playlist, done: (Int) -> Unit) {
    val picked = remember(p) { mutableStateListOf<Boolean>().apply { repeat(p.entries.size) { add(true) } } }
    var q by remember { mutableStateOf(if (Net.preferredHeight() in 1..720) 720 else 1080) }
    Header(p.title, "${p.entries.size} videos")
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(0 to "Best", 1080 to "1080p", 720 to "720p", -1 to "MP3").forEach { (v, l) -> Pill(l, selected = q == v, onClick = { q = v }) }
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("${picked.count { it }} selected", style = Body, modifier = Modifier.weight(1f))
        Text(if (picked.all { it }) "Clear all" else "Select all", color = C.CyanText, fontWeight = FontWeight.SemiBold, fontSize = 14.sp,
            modifier = Modifier.clickable { val v = !picked.all { it }; for (i in picked.indices) picked[i] = v })
    }
    LazyColumn(Modifier.heightIn(max = 340.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(p.entries) { i, e ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { picked[i] = !picked[i] }.padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(24.dp).clip(RoundedCornerShape(8.dp)).background(if (picked[i]) C.Cyan else Color.Transparent).border(2.dp, if (picked[i]) C.Cyan else C.Muted, RoundedCornerShape(8.dp)), contentAlignment = Alignment.Center) {
                    if (picked[i]) Text("✓", color = C.OnCyan, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(16.dp))
                Text("${i + 1}. ${e.title}", style = Body, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    val n = picked.count { it }
    GradButton("Download $n ${if (n == 1) "video" else "videos"}", Modifier.fillMaxWidth(), icon = Icons.Outlined.Download, enabled = n > 0) {
        val fmt = if (q > 0) "bv*[height<=$q]+ba/b[height<=$q]/b" else "bv*+ba/b"
        val label = when (q) { -1 -> "MP3"; 0 -> "Best"; else -> "${q}p" }
        var added = 0
        p.entries.forEachIndexed { i, e ->
            if (picked[i]) { Downloads.add(Item(url = e.url, title = e.title, site = true, format = fmt, audioOnly = q == -1, label = label, createdAt = System.currentTimeMillis() + i)); added++ }
        }
        done(added)
    }
}
