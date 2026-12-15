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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sasri.downloader.Tab
import com.sasri.downloader.Ui
import com.sasri.downloader.engine.Downloads
import com.sasri.downloader.engine.Prefs

@Composable
fun VpnScreen() {
    val ctx = LocalContext.current
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Text("VPN", style = Title, modifier = Modifier.fillMaxWidth())
        Pill("Coming in a later update", dot = C.Violet)
        Box(
            Modifier.padding(top = 8.dp).size(190.dp).shadow(30.dp, CircleShape, ambientColor = C.Cyan, spotColor = C.Cyan).clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFF475569), Color(0xFF1E293B))))
                .clickable { Toast.makeText(ctx, "The SaSri VPN is being built. It will arrive in an update.", Toast.LENGTH_LONG).show() },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Outlined.PowerSettingsNew, "VPN (coming soon)", tint = Color.White, modifier = Modifier.size(64.dp)) }
        Text("Browse privately, anywhere.", style = H2.copy(fontSize = 22.sp), textAlign = TextAlign.Center)
        Text("Protect yourself on public Wi-Fi and reach sites that your school or office network blocks. Free inside the SaSri browser, with a Pro plan for the whole phone.", style = Body.copy(color = C.Muted), textAlign = TextAlign.Center)
        Glass(Modifier.fillMaxWidth()) {
            listOf("Browser only · Free · 10 GB a month", "Whole phone · Pro · more countries", "Blocks ads and trackers", "We never sell your data").forEach {
                Row(Modifier.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(C.grad)); Spacer(Modifier.width(12.dp)); Text(it, style = Body)
                }
            }
        }
        Text("Meanwhile, the browser’s ad blocker is already on.", style = Small)
    }
}

@Composable
fun SettingsScreen() {
    val tick by Prefs.changes.collectAsState()
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = C.Text, modifier = Modifier.size(40.dp).clip(CircleShape).clickable { Ui.tab.value = Tab.Home }.padding(8.dp))
            Spacer(Modifier.width(6.dp))
            Text("Settings", style = Title.copy(fontSize = 26.sp))
        }
        tick
        Section("Speed") {
            Stepper("Files at the same time", Prefs.maxFiles, 1, 10) { Prefs.maxFiles = it; Downloads.schedule() }
            HorizontalDivider(color = Color(0x12FFFFFF))
            Stepper("Connections per file", Prefs.connections, 1, 32) { Prefs.connections = it }
            HorizontalDivider(color = Color(0x12FFFFFF))
            Toggle("Auto-paste copied links", Prefs.autoPaste) { Prefs.autoPaste = it }
        }
        Section("Quality and data") {
            Text("Usual video quality", style = Body)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Best", 1080 to "1080p", 720 to "720p", 480 to "480p").forEach { (v, l) -> Pill(l, selected = Prefs.quality == v, onClick = { Prefs.quality = v }) }
            }
            Spacer(Modifier.height(4.dp))
            Toggle("Data saver", Prefs.dataSaver, "Use 720p or lower on mobile data") { Prefs.dataSaver = it }
            HorizontalDivider(color = Color(0x12FFFFFF))
            Toggle("Wi-Fi only", Prefs.wifiOnly, "Hotspot guard: wait for Wi-Fi before downloading") { Prefs.wifiOnly = it; Downloads.schedule() }
        }
        Section("Browser") {
            Toggle("Block ads and pop-ups", Prefs.adBlock) { Prefs.adBlock = it }
            HorizontalDivider(color = Color(0x12FFFFFF))
            Text("Subtitle language", style = Body, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("en" to "English", "ta" to "தமிழ்", "hi" to "हिन्दी").forEach { (v, l) -> Pill(l, selected = Prefs.subsLang == v, onClick = { Prefs.subsLang = v }) }
            }
        }
        Section("About") {
            Text("SaSri Flow Downloader 2.0.0", style = Body)
            Text("Files are saved in Downloads › SaSri.", style = Small)
            Spacer(Modifier.height(6.dp))
            Text("Download only what you own or have permission to save. Private and copy-protected videos are not supported.", style = Small)
        }
    }
}

@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    Glass(Modifier.fillMaxWidth(), pad = 18.dp) {
        Text(title, style = H2)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
fun Stepper(label: String, value: Int, min: Int, max: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Body, modifier = Modifier.weight(1f))
        StepBtn("−", value > min) { onChange(value - 1) }
        Text("$value", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp, textAlign = TextAlign.Center, modifier = Modifier.width(40.dp))
        StepBtn("+", value < max) { onChange(value + 1) }
    }
}

@Composable
fun StepBtn(t: String, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(CircleShape).border(1.dp, if (enabled) C.Cyan else Color(0x33FFFFFF), CircleShape).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(t, color = if (enabled) C.Text else C.Muted, fontSize = 20.sp)
    }
}
