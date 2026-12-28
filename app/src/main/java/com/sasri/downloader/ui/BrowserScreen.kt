package com.sasri.downloader.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import com.sasri.downloader.App
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.sasri.downloader.Tab
import com.sasri.downloader.Ui
import com.sasri.downloader.engine.Downloads
import com.sasri.downloader.engine.Http
import com.sasri.downloader.engine.Item
import com.sasri.downloader.engine.Prefs
import com.sasri.downloader.engine.UA
import com.sasri.downloader.engine.Vpn
import com.sasri.downloader.engine.WebSession
import java.io.ByteArrayInputStream
import java.net.URLEncoder

private val MEDIA = Regex("\\.(mp4|webm|m4v|mov|m3u8|mp3|m4a)(\\?|$)", RegexOption.IGNORE_CASE)

/** Never accepted from a pop-up, only from a link the person tapped. */
private val PROGRAM = Regex("\\.(apk|apks|xapk|exe|msi|dmg|pkg|bat|cmd|scr|jar|js|sh)$", RegexOption.IGNORE_CASE)

private val FILE = Regex("\\.(zip|rar|7z|apk|pdf|epub|docx?|xlsx?|pptx?|iso|exe|dmg|mp3|m4a|flac|wav|mp4|mkv|webm|mov|torrent)$", RegexOption.IGNORE_CASE)

/** One browser tab. Private tabs keep no cookies, cache or history after they close. */
class WebTab(val id: Int, val incognito: Boolean, val view: WebView) {
    var url by mutableStateOf<String?>(null)
    var title by mutableStateOf("")
    var progress by mutableIntStateOf(100)
    var blocked by mutableIntStateOf(0)
    var popup by mutableStateOf<String?>(null) // the last pop-up stopped on this page
    var poppedAt = 0L // when the page last tried to open a window
    var loaded = false // true once a real page has been shown
    val found = mutableStateListOf<String>()
    /** Whose sign-in downloads from this tab use. */
    var session = WebSession.NORMAL
}

object Web {
    val tabs = mutableStateListOf<WebTab>()
    var current by mutableIntStateOf(-1)
    private var nextId = 1

    fun tab(): WebTab? = tabs.firstOrNull { it.id == current }

    fun search(q: String): String {
        val t = q.trim()
        return when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains('.') && !t.contains(' ') -> "https://$t"
            else -> "https://www.google.com/search?q=" + URLEncoder.encode(t, "UTF-8")
        }
    }

    fun newTab(ctx: Context, incognito: Boolean, url: String? = null): WebTab {
        val id = nextId++
        val t = WebTab(id, incognito, makeView(ctx, id, incognito))
        if (incognito && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) t.session = "incognito-$id"
        tabs.add(t); current = id
        if (url != null) open(t, url)
        return t
    }

    fun open(t: WebTab, input: String) {
        val target = search(input)
        t.found.clear(); t.url = target
        t.view.loadUrl(target)
    }

    fun close(ctx: Context, id: Int) {
        val t = tabs.firstOrNull { it.id == id } ?: return
        val i = tabs.indexOf(t)
        tabs.remove(t)
        (t.view.parent as? ViewGroup)?.removeView(t.view)
        if (t.incognito) { t.view.clearCache(true); t.view.clearHistory(); t.view.clearFormData() }
        t.view.destroy()
        if (t.incognito && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            WebSession.close("incognito-$id")
            runCatching { ProfileStore.getInstance().deleteProfile("incognito-$id") }
        }
                if (current == id) current = if (tabs.isEmpty()) -1 else tabs[(i - 1).coerceAtLeast(0)].id
        if (tabs.isEmpty()) newTab(ctx, false)
    }

    /**
     * WebView never downloads by itself: without this, tapping a file does nothing at all.
     * Works out what was tapped and asks before saving it.
     */
    private fun offerFile(view: WebView, t: WebTab, url: String, disposition: String?, mime: String?, size: Long, known: String? = null) {
        val type = (mime ?: "").substringBefore(';').trim()
        val page = view.url?.takeIf { it.startsWith("http") }
        when {
            url.startsWith("blob:") -> view.evaluateJavascript("(window.__sasriDl||{}).n||''") { n ->
                val given = runCatching { org.json.JSONArray("[$n]").getString(0) }.getOrNull()
                val name = Http.cleanName(given, type)
                Ui.webFile.value = WebFile(name, type, size) { PageFiles.saveBlob(view, url, name, type) }
            }
            url.startsWith("data:") -> view.evaluateJavascript("(window.__sasriDl||{}).n||''") { n ->
                val given = runCatching { org.json.JSONArray("[$n]").getString(0) }.getOrNull()
                val name = Http.cleanName(given, type)
                Ui.webFile.value = WebFile(name, type, -1) { PageFiles.saveData(url, name, type) }
            }
            url.startsWith("http") -> {
                val name = known ?: Http.fileName(disposition, url, type)
                Ui.webFile.value = WebFile(name, type, size) {
                    addDownloads(listOf(Item(url = url, title = name, fileName = name, mime = type.ifBlank { null }, total = size.coerceAtLeast(0),
                        session = t.session, referer = page, label = "Browser"))) { toastAdded(view.context, it) }
                }
            }
        }
    }

    private fun block(t: WebTab?, url: String) { t?.let { it.blocked++; it.popup = url; it.poppedAt = System.currentTimeMillis() } }

    /** What was tapped just now: the link's address, "" for anything else, null when nothing was tapped. */
    private fun lastTap(view: WebView, then: (String?) -> Unit) =
        view.evaluateJavascript("(function(){var c=window.__sasriClick;return c&&Date.now()-c.t<4000?c.h:null})()") { r ->
            then(runCatching { org.json.JSONArray("[$r]").opt(0) as? String }.getOrNull())
        }

    /**
     * Pages never open tabs by themselves.
     * A link the person tapped opens in the same tab. A script opening a file offers the download.
     * Anything else is a pop-up ad: stopped and counted, nothing appears.
     */
    private fun wantsWindow(view: WebView, t: WebTab, url: String, gesture: Boolean) {
        val uri = Uri.parse(url)
        if (!Prefs.popupBlock) { newTab(view.context, t.incognito, url); return }
        if (AdBlock.isAdHost(uri.host) || !gesture) { block(t, url); return }
        if (url.startsWith("blob:")) { offerFile(view, t, url, null, null, -1); return }
        lastTap(view) { tapped ->
            val file = FILE.containsMatchIn(uri.path ?: "")
            when {
                tapped == url -> if (file) offerFile(view, t, url, null, null, -1) else view.loadUrl(url, mapOf("Referer" to (view.url ?: "")))
                tapped == null -> block(t, url)
                // Download buttons open windows too, so look whether this one is a file.
                else -> App.appScope.launch {
                    val h = withContext(Dispatchers.IO) { runCatching { Http.head(url) }.getOrNull() }
                    withContext(Dispatchers.Main) {
                        if (tabs.none { it === t }) return@withContext
                        if (h != null && !h.isPage && !PROGRAM.containsMatchIn(h.fileName)) offerFile(view, t, url, null, h.mime, h.size, h.fileName) else block(t, url)
                    }
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun makeView(ctx: Context, id: Int, incognito: Boolean): WebView {
        val w = WebView(ctx)
        if (incognito && WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            runCatching {
                val profile = ProfileStore.getInstance().getOrCreateProfile("incognito-$id")
                WebSession.open("incognito-$id", profile.cookieManager)
                WebViewCompat.setProfile(w, "incognito-$id")
            }
        }
        w.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        w.setBackgroundColor(android.graphics.Color.WHITE) // pages that set no colour of their own expect white paper
        w.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(true); javaScriptCanOpenWindowsAutomatically = false
            userAgentString = UA; loadWithOverviewMode = true; useWideViewPort = true
            builtInZoomControls = true; displayZoomControls = false
            if (incognito) cacheMode = WebSettings.LOAD_NO_CACHE
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false)
        w.addJavascriptInterface(PageFiles.Bridge(), PageFiles.BRIDGE)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching { WebViewCompat.addDocumentStartJavaScript(w, PageFiles.SCRIPT, setOf("*")) }
        }
        if (Prefs.popupBlock && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching { WebViewCompat.addDocumentStartJavaScript(w, AdBlock.SCRIPT, setOf("*")) }
        }
        fun tab() = tabs.firstOrNull { it.id == id }

        w.setDownloadListener { url, _, disposition, mime, size ->
            val t = tab() ?: return@setDownloadListener
            offerFile(w, t, url, disposition, mime, size)
            // This tab only existed to deliver a file: go back to where the person was.
            if (!t.loaded) w.post { if (tabs.size > 1 && !t.incognito) close(w.context, id) else t.url = null }
        }

        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val u = request.url.toString()
                if (Prefs.adBlock && !request.isForMainFrame && AdBlock.isAdUrl(u, request.url.host)) {
                    view.post { tab()?.let { it.blocked++ } }
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                if (MEDIA.containsMatchIn(u)) view.post { tab()?.let { t -> if (u !in t.found) { t.found.add(u); if (t.found.size > 20) t.found.removeAt(0) } } }
                return null
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val s = request.url.scheme ?: ""
                if (s == "magnet" && request.hasGesture()) {
                    TorrentAdd.magnet(request.url.toString())
                    return true
                }
                if (s == "blob") return false
                if (s != "http" && s != "https") return true // no jumps to other apps or app stores
                if (Prefs.adBlock && request.isForMainFrame && AdBlock.isAdHost(request.url.host)) { tab()?.let { it.blocked++ }; return true }
                // Some ads open the real page in a pop-up and swap this tab for the ad: stop that jump unless it is the link that was tapped.
                val t = tab()
                if (Prefs.popupBlock && request.isForMainFrame && t != null && System.currentTimeMillis() - t.poppedAt < 2000 &&
                    AdBlock.site(request.url.host) != AdBlock.site(Uri.parse(view.url ?: "").host)) {
                    val u = request.url.toString()
                    lastTap(view) { if (it == u) view.loadUrl(u) else block(t, u) }
                    return true
                }
                return false
            }
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                tab()?.let { t -> if (url != t.url) { t.found.clear(); t.blocked = 0; t.popup = null }; t.url = url }
            }
            override fun onPageCommitVisible(view: WebView, url: String) { if (url != "about:blank") tab()?.loaded = true }
            override fun onPageFinished(view: WebView, url: String) {
                tab()?.let { it.url = url; it.title = view.title ?: "" }
                if (Prefs.popupBlock) view.evaluateJavascript(AdBlock.SCRIPT, null) // for older WebViews that can't run it earlier
                if (Prefs.adBlock) view.evaluateJavascript(
                    "(function(){try{var s=document.createElement('style');s.textContent=\"${AdBlock.CSS}\";document.head.appendChild(s);}catch(e){}})()", null)
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) { tab()?.progress = p }
            override fun onReceivedTitle(view: WebView, t: String?) { tab()?.title = t ?: "" }
            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message): Boolean {
                // Load the pop-up into a hidden view just long enough to see where it goes.
                val probe = WebView(view.context)
                var handled = false
                tab()?.poppedAt = System.currentTimeMillis()
                probe.webViewClient = object : WebViewClient() {
                    fun decide(url: String) {
                        if (handled) return
                        handled = true
                        tab()?.let { wantsWindow(view, it, url, isUserGesture) }
                        probe.post { probe.stopLoading(); probe.destroy() }
                    }
                    override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean { decide(r.url.toString()); return true }
                    override fun onPageStarted(v: WebView, url: String, favicon: Bitmap?) { if (url != "about:blank") decide(url) }
                }
                (resultMsg.obj as WebView.WebViewTransport).webView = probe
                resultMsg.sendToTarget()
                return true
            }
        }
        return w
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowserScreen() {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    LaunchedEffect(Web.tabs.size) {
        if (Web.tabs.isEmpty()) Web.newTab(ctx, false)
        else if (Web.tab() == null) Web.current = Web.tabs.last().id
    }
    val t = Web.tab() ?: Web.tabs.lastOrNull() ?: return
    var field by remember(t.id) { mutableStateOf(t.url ?: "") }
    LaunchedEffect(t.id, t.url) { field = t.url ?: "" }
    LaunchedEffect(Unit) { Ui.browserUrl.collect { it?.let { u -> Web.open(Web.tab() ?: Web.newTab(ctx, false), u); Ui.browserUrl.value = null } } }
    var menu by remember { mutableStateOf(false) }
    var tabsSheet by remember { mutableStateOf(false) }
    val vpn by Vpn.state.collectAsState()

    BackHandler {
        when {
            t.url != null && t.view.canGoBack() -> t.view.goBack()
            t.url != null -> { t.url = null; t.view.loadUrl("about:blank") }
            Web.tabs.size > 1 -> Web.close(ctx, t.id)
            else -> Ui.tab.value = Tab.Home
        }
    }

    val accent = if (t.incognito) C.Violet else C.Cyan
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(if (t.incognito) Color(0xF2241446) else Color(0xF2101E21)).padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (t.url != null) Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = C.Soft, modifier = Modifier.size(48.dp).clip(CircleShape).clickable { if (t.view.canGoBack()) t.view.goBack() else { t.url = null; t.view.loadUrl("about:blank") } }.padding(12.dp))
            AddressBar(field, { field = it }, t.url?.startsWith("https://") == true, t.incognito, Modifier.weight(1f)) { focus.clearFocus(); Web.open(t, field) }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, accent, RoundedCornerShape(8.dp)).clickable { tabsSheet = true }, contentAlignment = Alignment.Center) {
                Text("${Web.tabs.size}", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Box {
                Icon(Icons.Outlined.MoreVert, "Menu", tint = C.Soft, modifier = Modifier.size(48.dp).clip(CircleShape).clickable { menu = true }.padding(12.dp))
                DropdownMenu(menu, { menu = false }, containerColor = C.Panel) {
                    DropdownMenuItem({ Text("New tab") }, { menu = false; Web.newTab(ctx, false) })
                    DropdownMenuItem({ Text("New incognito tab") }, { menu = false; Web.newTab(ctx, true) })
                    if (t.url != null) DropdownMenuItem({ Text("Reload") }, { menu = false; t.view.reload() })
                    t.popup?.let { p -> DropdownMenuItem({ Text("Open blocked: ${Uri.parse(p).host ?: "pop-up"}") }, { menu = false; Web.open(t, p) }) }
                    DropdownMenuItem({ Text("Close tab") }, { menu = false; Web.close(ctx, t.id) })
                    DropdownMenuItem({ Text(if (vpn == Vpn.State.ON) "VPN is on" else "Turn on VPN") }, { menu = false; Ui.tab.value = Tab.Vpn })
                }
            }
        }
        if (t.url != null && t.progress < 100) LinearProgressIndicator(progress = { t.progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp), color = accent, trackColor = Color.Transparent)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (t.url == null) StartPage(ctx, focus, t)
            else key(t.id) { AndroidView({ (t.view.parent as? ViewGroup)?.removeView(t.view); t.view }, Modifier.fillMaxSize()) }
        }
        if (t.url != null) {
            Row(Modifier.fillMaxWidth().background(Color(0xF20A1517)).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (t.found.isNotEmpty()) "Video found on this page" else t.title.ifBlank { "This page" }, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                    Text(listOfNotNull("${t.blocked} ads & pop-ups blocked", if (vpn == Vpn.State.ON) "VPN on" else null, if (t.incognito) "Private" else null).joinToString(" · "), style = Small)
                }
                GradButton("Save", height = 48.dp, icon = Icons.Outlined.Download) {
                    Ui.sniffed.value = t.found.toList()
                    Ui.sheetWeb.value = Pair<String, String?>(t.session, t.url)
                    Ui.sheetUrl.value = t.url
                }
            }
        }
    }

    if (tabsSheet) {
        ModalBottomSheet({ tabsSheet = false }, containerColor = C.Panel) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 24.dp).navigationBarsPadding()) {
                Text("Tabs", style = H2)
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradButton("New tab", Modifier.weight(1f), height = 48.dp) { Web.newTab(ctx, false); tabsSheet = false }
                    Row(Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(16.dp)).background(C.Card).border(1.dp, C.Violet, RoundedCornerShape(16.dp))
                        .clickable { Web.newTab(ctx, true); tabsSheet = false }, horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.VisibilityOff, null, tint = C.Text, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp))
                        Text("Private tab", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                }
                Spacer(Modifier.height(16.dp))
                LazyColumn(Modifier.fillMaxWidth().height(320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Web.tabs.toList(), key = { it.id }) { x ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                            .background(if (x.id == Web.current) Color(0x1F4FD1C5) else C.Card)
                            .border(1.dp, if (x.id == Web.current) (if (x.incognito) C.Violet else C.Cyan) else C.Border, RoundedCornerShape(16.dp))
                            .clickable { Web.current = x.id; tabsSheet = false }.padding(horizontal = 16.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (x.incognito) { Icon(Icons.Outlined.VisibilityOff, "Private", tint = C.Violet, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(8.dp)) }
                            Column(Modifier.weight(1f)) {
                                Text(x.title.ifBlank { if (x.url == null) (if (x.incognito) "Private tab" else "New tab") else x.url!! }, color = C.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (x.url != null) Text(Uri.parse(x.url ?: "").host ?: "", style = Small, maxLines = 1)
                            }
                            Icon(Icons.Outlined.Close, "Close tab", tint = C.Muted, modifier = Modifier.size(48.dp).clip(CircleShape).clickable { Web.close(ctx, x.id) }.padding(12.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddressBar(value: String, onChange: (String) -> Unit, secure: Boolean, incognito: Boolean, modifier: Modifier, onGo: () -> Unit) {
    Row(modifier.height(48.dp).clip(CircleShape).background(C.Field).border(1.dp, if (incognito) Color(0x99A78BFA) else C.Border, CircleShape).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (incognito) Icons.Outlined.VisibilityOff else if (secure) Icons.Outlined.Lock else Icons.Outlined.Search, null, tint = if (incognito) C.Violet else if (secure) C.Mint else C.Muted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search Google or enter a website", color = C.Muted, fontSize = 14.sp, maxLines = 1)
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 14.sp), cursorBrush = SolidColor(C.Cyan),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { onGo() }), modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun StartPage(ctx: Context, focus: FocusManager, t: WebTab) {
    var q by remember(t.id) { mutableStateOf("") }
    val shortcuts = Prefs.shortcuts.lines().mapNotNull { l -> l.split('|').takeIf { it.size == 2 } }
    val tints = listOf(C.Card, C.Card, C.Card, C.Card)
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        if (t.incognito) {
            Icon(Icons.Outlined.VisibilityOff, null, tint = C.Violet, modifier = Modifier.size(48.dp))
            Spacer(Modifier.height(16.dp))
            Text("Private tab", style = Title, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text("Nothing from this tab is kept on your phone: no history, cache or cookies after you close it. Turn on the VPN to hide your browsing from your network too.", style = Small, textAlign = TextAlign.Center)
        } else Text("What will you discover?", style = Title, textAlign = TextAlign.Center)
        Spacer(Modifier.height(24.dp))
        AddressBar(q, { q = it }, false, t.incognito, Modifier.fillMaxWidth()) { focus.clearFocus(); if (q.isNotBlank()) Web.open(t, q) }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            shortcuts.take(4).forEachIndexed { i, (name, link) ->
                Column(
                    Modifier.weight(1f).height(96.dp).clip(RoundedCornerShape(16.dp)).background(tints[i % tints.size]).border(1.dp, C.Border, RoundedCornerShape(16.dp))
                        .clickable { Web.open(t, link) }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) {
                        Text(name.take(1).uppercase(), color = C.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(name, color = C.Text, fontSize = 14.sp, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Ads and pop-ups are blocked. Tap any file to download it, or Save to find a page's video.", style = Small, textAlign = TextAlign.Center)
    }
}
