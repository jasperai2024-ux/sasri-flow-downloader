package com.sasri.downloader.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sasri.downloader.engine.Downloads
import com.sasri.downloader.engine.Item
import com.sasri.downloader.engine.Status
import com.sasri.downloader.engine.fmtSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun openItem(ctx: Context, it: Item) {
    val u = it.uri ?: return
    try {
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(u), it.mime ?: "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        Toast.makeText(ctx, "No app on this phone can open this file", Toast.LENGTH_SHORT).show()
    }
}

fun shareItem(ctx: Context, it: Item) {
    val u = it.uri ?: return
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(it.mime ?: "*/*").putExtra(Intent.EXTRA_STREAM, Uri.parse(u))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}

@Composable
fun LibraryScreen() {
    val ctx = LocalContext.current
    val all by Downloads.items.collectAsState()
    val saved = all.filter { it.status == Status.DONE }.sortedByDescending { it.finishedAt }
    var filter by remember { mutableStateOf("all") }
    var q by remember { mutableStateOf("") }
    var toDelete by remember { mutableStateOf<Item?>(null) }
    val kinds = listOf("all" to "All", "video" to "Videos", "music" to "Music", "document" to "Documents", "app" to "Apps", "archive" to "Archives", "image" to "Images", "file" to "Other")
    val shown = saved.filter { (filter == "all" || it.kind == filter) && (q.isBlank() || (it.fileName ?: it.title).contains(q, true) || it.url.contains(q, true)) }
    val fmt = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }

    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("LIBRARY", style = Eyebrow)
            Spacer(Modifier.height(6.dp))
            Text("Everything you saved", style = Title.copy(fontSize = 26.sp))
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).background(Color(0x99080C28)).border(1.dp, Color(0x4DA0AFFF), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Search, null, tint = C.Muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Box(Modifier.weight(1f)) {
                    if (q.isEmpty()) Text("Search by name or site", color = C.Muted, fontSize = 14.sp)
                    BasicTextField(q, { q = it }, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 14.sp), cursorBrush = SolidColor(C.Cyan), modifier = Modifier.fillMaxWidth())
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                kinds.forEach { (k, label) ->
                    val n = if (k == "all") saved.size else saved.count { it.kind == k }
                    if (k == "all" || n > 0) Pill("$label · $n", selected = filter == k, onClick = { filter = k })
                }
            }
        }
        if (shown.isEmpty()) item {
            Glass { Text(if (saved.isEmpty()) "Nothing saved yet. Paste a link on Home or find a video in the Browser." else "No files match.", style = Body) }
        }
        items(shown, key = { it.id }) { it ->
            Glass(pad = 12.dp, modifier = Modifier.clickable { openItem(ctx, it) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Thumb(it.kind, Modifier.size(64.dp, 46.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(it.fileName ?: it.title, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOf(it.label, fmtSize(it.total), fmt.format(Date(it.finishedAt))).filter { s -> s.isNotBlank() }.joinToString(" · "), style = Small)
                    }
                    Icon(Icons.Outlined.Share, "Share", tint = C.Soft, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).clickable { shareItem(ctx, it) }.padding(10.dp))
                    Icon(Icons.Outlined.Delete, "Delete", tint = C.Soft, modifier = Modifier.size(40.dp).clip(RoundedCornerShape(10.dp)).clickable { toDelete = it }.padding(10.dp))
                }
            }
        }
    }
    toDelete?.let { d ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this file?") },
            text = { Text(d.fileName ?: d.title) },
            confirmButton = { TextButton({ Downloads.remove(d.id, true); toDelete = null }) { Text("Delete file", color = C.Red) } },
            dismissButton = { TextButton({ Downloads.remove(d.id, false); toDelete = null }) { Text("Remove from list only") } },
            containerColor = C.Panel
        )
    }
}
