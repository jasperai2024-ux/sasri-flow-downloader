package com.sasri.downloader.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sasri.downloader.Tab
import com.sasri.downloader.Ui
import com.sasri.downloader.engine.Downloads
import com.sasri.downloader.engine.Item
import com.sasri.downloader.engine.Status

/** Downloads waiting for an answer because some of them are already here. */
class DuplicateAsk(val all: List<Item>, val fresh: List<Item>, val have: Item, val after: (Int) -> Unit)

/** Adds downloads, asking first about any that are already saved or on their way. [after] gets the number added. */
fun addDownloads(list: List<Item>, after: (Int) -> Unit = {}) {
    val have = list.map { Downloads.duplicateOf(it) }
    val first = have.firstOrNull { it != null }
    if (first == null) { list.forEach { Downloads.add(it) }; if (list.isNotEmpty()) after(list.size); return }
    Ui.duplicate.value = DuplicateAsk(list, list.filterIndexed { i, _ -> have[i] == null }, first, after)
}

fun toastAdded(ctx: Context, n: Int) = Toast.makeText(ctx, if (n == 1) "Added to downloads" else "$n downloads added", Toast.LENGTH_SHORT).show()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateSheet(ask: DuplicateAsk, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val saved = ask.have.status == Status.DONE
    val one = ask.all.size == 1
    fun add(list: List<Item>) { onClose(); list.forEach { Downloads.add(it) }; if (list.isNotEmpty()) ask.after(list.size) }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = C.Panel, contentColor = C.Text,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
            if (one) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Thumb(ask.have.kind, Modifier.size(48.dp))
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(if (saved) "You already have this file" else "This is already downloading", style = H2)
                        Text(ask.have.fileName ?: ask.have.title, style = Small, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(24.dp))
                GradButton(if (saved) "Open the saved file" else "Show downloads", Modifier.fillMaxWidth()) {
                    onClose(); Ui.sheetUrl.value = null
                    if (saved) openItem(ctx, ask.have) else Ui.tab.value = Tab.Home
                }
                Spacer(Modifier.height(8.dp))
                GhostButton("Download again", Modifier.fillMaxWidth()) { add(ask.all) }
            } else {
                val n = ask.all.size - ask.fresh.size
                Text("$n of ${ask.all.size} are already here", style = H2)
                Text("They are saved or downloading now.", style = Body)
                Spacer(Modifier.height(24.dp))
                GradButton(if (ask.fresh.isEmpty()) "Skip them" else "Download the other ${ask.fresh.size}", Modifier.fillMaxWidth()) { add(ask.fresh) }
                Spacer(Modifier.height(8.dp))
                GhostButton("Download all ${ask.all.size}", Modifier.fillMaxWidth()) { add(ask.all) }
            }
        }
    }
}
