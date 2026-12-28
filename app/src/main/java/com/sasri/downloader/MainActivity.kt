package com.sasri.downloader

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sasri.downloader.engine.Prefs
import com.sasri.downloader.ui.Backdrop
import com.sasri.downloader.ui.BrowserScreen
import com.sasri.downloader.ui.C
import com.sasri.downloader.ui.DuplicateSheet
import com.sasri.downloader.ui.HomeScreen
import com.sasri.downloader.ui.LibraryScreen
import com.sasri.downloader.ui.SaSriTheme
import com.sasri.downloader.ui.SaveSheet
import com.sasri.downloader.ui.SettingsScreen
import com.sasri.downloader.ui.VpnScreen
import com.sasri.downloader.ui.WebFileSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow

enum class Tab { Home, Browser, Library, Vpn, Settings }

/** Small shared UI state. */
object Ui {
    val tab = MutableStateFlow(Tab.Home)
    val sheetUrl = MutableStateFlow<String?>(null)     // open the "Save this" sheet for a link
    val linkField = MutableStateFlow("")               // Home paste box
    val browserUrl = MutableStateFlow<String?>(null)   // open a page in the browser
    val sheetWeb = MutableStateFlow<Pair<String, String?>?>(null) // tab sign-in and page address, when the sheet is for a browser page
    val webFile = MutableStateFlow<com.sasri.downloader.ui.WebFile?>(null) // a file tapped in the browser
    val duplicate = MutableStateFlow<com.sasri.downloader.ui.DuplicateAsk?>(null) // "You already have this file"
    val sniffed = MutableStateFlow<List<String>>(emptyList())
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The app is always dark, so the clock and battery icons must be light whatever the phone's own theme is.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        handle(intent)
        setContent { SaSriTheme { Root() } }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handle(intent) }

    private fun handle(i: Intent?) {
        if (i?.action == Intent.ACTION_VIEW) {
            val d = i.data ?: return
            val ok = if (d.scheme == "magnet") com.sasri.downloader.ui.TorrentAdd.magnet(d.toString()) else com.sasri.downloader.ui.TorrentAdd.file(this, d)
            if (ok) Ui.tab.value = Tab.Home
            return
        }
        if (i?.action == Intent.ACTION_SEND) {
            val shared = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
            Regex("magnet:\\?\\S+").find(shared)?.value?.let { if (com.sasri.downloader.ui.TorrentAdd.magnet(it)) { Ui.tab.value = Tab.Home; return } }
            val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
            val url = Regex("https?://\\S+").find(text)?.value ?: return
            Ui.linkField.value = url; Ui.tab.value = Tab.Home; Ui.sheetUrl.value = url
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus || !Prefs.autoPaste) return
        val clip = getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString() ?: return
        val url = Regex("https?://\\S+").find(clip)?.value ?: return
        if (url != Prefs.lastClip) { Prefs.lastClip = url; if (Ui.linkField.value.isBlank()) Ui.linkField.value = url }
    }
}

@Composable
fun Root() {
    var splash by remember { mutableStateOf(true) }
    var tab by remember { mutableStateOf(Ui.tab.value) }
    LaunchedEffect(Unit) { Ui.tab.collect { tab = it } }
    var sheet by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { Ui.sheetUrl.collect { sheet = it } }
    val webFile by Ui.webFile.collectAsState()
    val duplicate by Ui.duplicate.collectAsState()

    BackHandler(enabled = tab != Tab.Home && tab != Tab.Browser) { Ui.tab.value = Tab.Home }

    // The light follows the work: brighter while files come in, brighter still when they come in fast.
    val items by com.sasri.downloader.engine.Downloads.items.collectAsState()
    val running = items.filter { it.status == com.sasri.downloader.engine.Status.RUNNING }
    val lit = if (running.isEmpty()) .5f else (.7f + running.sumOf { it.speed } / 1048576f / 40f).coerceAtMost(1f)
    val hue = when (tab) { Tab.Home -> C.Cyan; Tab.Browser -> C.Blue; Tab.Library -> C.Saffron; Tab.Vpn -> C.Green; Tab.Settings -> C.Copper }

    Backdrop(hue = hue, lit = lit, hero = tab == Tab.Home) {
        Column(Modifier.fillMaxSize()) {
            // Home runs edge to edge under the status bar; it adds that inset inside its own scroll.
            Box(Modifier.weight(1f).fillMaxWidth().then(if (tab == Tab.Home) Modifier else Modifier.statusBarsPadding())) {
                when (tab) {
                    Tab.Home -> HomeScreen()
                    Tab.Browser -> BrowserScreen()
                    Tab.Library -> LibraryScreen()
                    Tab.Vpn -> VpnScreen()
                    Tab.Settings -> SettingsScreen()
                }
            }
            BottomBar(tab)
        }
        sheet?.let { url -> SaveSheet(url) { Ui.sheetUrl.value = null; Ui.sheetWeb.value = null } }
        webFile?.let { f -> WebFileSheet(f) { Ui.webFile.value = null } }
        duplicate?.let { d -> DuplicateSheet(d) { Ui.duplicate.value = null } }
        AnimatedVisibility(splash, exit = fadeOut(tween(350))) { Splash { splash = false } }
    }
}

@Composable
fun Splash(done: () -> Unit) {
    val s = remember { Animatable(.6f) }
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        a.animateTo(1f, tween(450))
        s.animateTo(1f, tween(500))
        delay(900); done()
    }
    Backdrop(Modifier.clickable(enabled = false) {}) {
        Image(painterResource(R.drawable.logo_full), "SaSri Flow Downloader",
            Modifier.align(Alignment.Center).width(260.dp).scale(s.value).alpha(a.value))
    }
}

@Composable
fun BottomBar(tab: Tab) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xD90A1517)).navigationBarsPadding().height(72.dp),
        horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically
    ) {
        NavItem("Home", Icons.Outlined.Home, tab == Tab.Home || tab == Tab.Settings) { Ui.tab.value = Tab.Home }
        NavItem("Browser", Icons.Outlined.Public, tab == Tab.Browser) { Ui.tab.value = Tab.Browser }
        Box(
            Modifier.offset(y = (-16).dp).size(56.dp).clip(CircleShape).background(C.grad).border(4.dp, C.Navy, CircleShape)
                .clickable { Ui.tab.value = Tab.Home; Ui.linkField.value.takeIf { it.isNotBlank() }?.let { Ui.sheetUrl.value = it } },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.Add, "Add download", tint = C.OnCyan, modifier = Modifier.size(24.dp)) }
        NavItem("Library", Icons.Outlined.Layers, tab == Tab.Library) { Ui.tab.value = Tab.Library }
        NavItem("VPN", Icons.Outlined.Shield, tab == Tab.Vpn) { Ui.tab.value = Tab.Vpn }
    }
}

@Composable
fun NavItem(label: String, icon: ImageVector, active: Boolean, onClick: () -> Unit) {
    Column(Modifier.width(64.dp).clip(CircleShape).clickable(onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = if (active) C.CyanText else C.Muted, modifier = Modifier.size(24.dp))
        Text(label, color = if (active) C.CyanText else C.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
