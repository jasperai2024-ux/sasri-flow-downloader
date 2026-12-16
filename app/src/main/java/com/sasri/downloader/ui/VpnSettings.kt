package com.sasri.downloader.ui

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sasri.downloader.engine.Vpn
import kotlinx.coroutines.delay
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
    val state by Vpn.state.collectAsState()
    val progress by Vpn.progress.collectAsState()
    val msg by Vpn.message.collectAsState()
    val since by Vpn.since.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state) { while (state == Vpn.State.ON) { now = System.currentTimeMillis(); delay(1000) } }
    val on = state == Vpn.State.ON
    val connecting = state == Vpn.State.CONNECTING
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("VPN", style = Title, modifier = Modifier.fillMaxWidth())
        Pill(if (on) "Free · powered by the Tor network" else "Free · no account needed", dot = if (on) C.Green else C.Violet)
        Box(
            Modifier.padding(top = 10.dp).size(196.dp).shadow(if (on) 40.dp else 16.dp, CircleShape, ambientColor = C.Cyan, spotColor = C.Cyan).clip(CircleShape)
                .background(when {
                    on -> Brush.radialGradient(listOf(Color(0xFF5EEAF7), Color(0xFF10B981), Color(0xFF065F46)))
                    connecting -> Brush.radialGradient(listOf(Color(0xFF8B5CF6), Color(0xFF4C1D95)))
                    else -> Brush.radialGradient(listOf(Color(0xFF475569), Color(0xFF1E293B)))
                })
                .clickable { Vpn.toggle() },
            contentAlignment = Alignment.Center
        ) {
            if (connecting) CircularProgressIndicator(progress = { progress / 100f }, color = Color.White, trackColor = Color(0x33FFFFFF), strokeWidth = 5.dp, modifier = Modifier.size(170.dp))
            Icon(Icons.Outlined.PowerSettingsNew, if (on) "Disconnect VPN" else "Connect VPN", tint = Color.White, modifier = Modifier.size(64.dp))
        }
        Text(when { on -> "Protected"; connecting -> "Connecting… $progress%"; state == Vpn.State.ERROR -> "Couldn't connect"; else -> "Not connected" },
            style = H2.copy(fontSize = 24.sp, color = if (on) C.Mint else C.Text))
        Text(when {
            on -> "Connected ${fmtClock((now - since) / 1000)} · ${msg}"
            connecting -> msg.ifBlank { "Building a private route…" } + " (the first connection can take up to a minute)"
            state == Vpn.State.ERROR -> msg
            else -> "Tap the button to connect"
        }, style = Body.copy(color = C.Muted), textAlign = TextAlign.Center)
        Glass(Modifier.fillMaxWidth()) {
            Text("What the VPN does", style = H2.copy(fontSize = 15.sp))
            Spacer(Modifier.height(6.dp))
            listOf(
                "Hides your browsing from your Wi-Fi or mobile network",
                "Opens sites your school, office or network blocks",
                "Covers the SaSri browser and all downloads, except torrents",
                "Free, with no sign-up and no data limit",
            ).forEach {
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(9.dp).clip(CircleShape).background(C.grad)); Spacer(Modifier.width(12.dp)); Text(it, style = Body)
                }
            }
            HorizontalDivider(color = Color(0x12FFFFFF), modifier = Modifier.padding(vertical = 8.dp))
            Toggle("Connect when SaSri opens", Prefs.vpnAuto) { Prefs.vpnAuto = it }
        }
        Text("Pages can load more slowly while the VPN is on. Some sites (banks, some video sites) may block VPN connections. Sites blocked by law stay off-limits: use the VPN only for legal content.", style = Small, textAlign = TextAlign.Center)
    }
}

private fun fmtClock(s: Long) = "%02d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60)

@Composable
fun SettingsScreen() {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = C.Text, modifier = Modifier.size(40.dp).clip(CircleShape).clickable { Ui.tab.value = Tab.Home }.padding(8.dp))
            Spacer(Modifier.width(6.dp))
            Text("Settings", style = Title.copy(fontSize = 26.sp))
        }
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
            Toggle("Block ads and trackers", Prefs.adBlock) { Prefs.adBlock = it }
            HorizontalDivider(color = Color(0x12FFFFFF))
            Toggle("Block pop-ups", Prefs.popupBlock, "Pop-ups to other sites are stopped; you can still open them") { Prefs.popupBlock = it }
            HorizontalDivider(color = Color(0x12FFFFFF))
            Toggle("Connect VPN when SaSri opens", Prefs.vpnAuto) { Prefs.vpnAuto = it }
            HorizontalDivider(color = Color(0x12FFFFFF))
            Text("Subtitle language", style = Body, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("en" to "English", "ta" to "தமிழ்", "hi" to "हिन्दी").forEach { (v, l) -> Pill(l, selected = Prefs.subsLang == v, onClick = { Prefs.subsLang = v }) }
            }
        }
        Section("About") {
            Text("SaSri Flow Downloader 2.0.1", style = Body)
            Text("Search engine: Google", style = Small)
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
