package com.sasri.downloader.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.sasri.downloader.Tab
import com.sasri.downloader.Ui
import com.sasri.downloader.engine.Prefs
import com.sasri.downloader.engine.UA
import java.io.ByteArrayInputStream
import java.net.URLEncoder

private val AD_HOSTS = listOf(
    "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google", "google-analytics.com",
    "adnxs.com", "taboola.com", "outbrain.com", "popads.net", "popcash.net", "propellerads.com", "adsterra.com",
    "exoclick.com", "juicyads.com", "trafficjunky.net", "onclickads.net", "adcash.com", "mgid.com", "revcontent.com",
    "zedo.com", "criteo.com", "pubmatic.com", "rubiconproject.com", "openx.net", "amazon-adsystem.com", "hilltopads.net",
    "a-ads.com", "clickadu.com", "admaven.com", "monetag.com", "ad-maven.com", "yieldmo.com", "moatads.com", "scorecardresearch.com",
)
private val MEDIA = Regex("\\.(mp4|webm|m4v|mov|m3u8|mp3|m4a)(\\?|$)", RegexOption.IGNORE_CASE)

/** The browser lives for the whole app session so tabs can be switched without losing the page. */
object Web {
    var view: WebView? = null
    val url = mutableStateOf<String?>(null)
    val title = mutableStateOf("")
    val progress = mutableIntStateOf(100)
    val blocked = mutableIntStateOf(0)
    val found = mutableStateOf<List<String>>(emptyList())

    @SuppressLint("SetJavaScriptEnabled")
    fun get(ctx: Context): WebView = view ?: WebView(ctx).also { w ->
        w.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        w.setBackgroundColor(0xFF0C0F33.toInt())
        w.settings.apply {
            javaScriptEnabled = true; domStorageEnabled = true; mediaPlaybackRequiresUserGesture = true
            setSupportMultipleWindows(false); javaScriptCanOpenWindowsAutomatically = false
            userAgentString = UA; loadWithOverviewMode = true; useWideViewPort = true; builtInZoomControls = true; displayZoomControls = false
        }
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false)
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val u = request.url.toString()
                val host = request.url.host ?: ""
                if (Prefs.adBlock && !request.isForMainFrame && AD_HOSTS.any { host == it || host.endsWith(".$it") }) {
                    view.post { blocked.intValue++ }
                    return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
                }
                if (MEDIA.containsMatchIn(u)) view.post { if (u !in found.value) found.value = (found.value + u).takeLast(20) }
                return null
            }
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val s = request.url.scheme ?: ""
                return s != "http" && s != "https" // block intent:// and app-store redirects
            }
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                if (url != Web.url.value) { found.value = emptyList() }
                Web.url.value = url
            }
            override fun onPageFinished(view: WebView, url: String) { Web.url.value = url; title.value = view.title ?: "" }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, p: Int) { progress.intValue = p }
            override fun onReceivedTitle(view: WebView, t: String?) { title.value = t ?: "" }
        }
        view = w
    }

    fun open(ctx: Context, input: String) {
        val t = input.trim()
        val target = when {
            t.startsWith("http://") || t.startsWith("https://") -> t
            t.contains('.') && !t.contains(' ') -> "https://$t"
            else -> "https://duckduckgo.com/?q=" + URLEncoder.encode(t, "UTF-8")
        }
        blocked.intValue = 0; found.value = emptyList()
        url.value = target
        get(ctx).loadUrl(target)
    }
}

@Composable
fun BrowserScreen() {
    val ctx = LocalContext.current
    val focus = LocalFocusManager.current
    val url by Web.url
    var field by remember { mutableStateOf("") }
    LaunchedEffect(url) { field = url ?: "" }
    LaunchedEffect(Unit) { Ui.browserUrl.collect { it?.let { u -> Web.open(ctx, u); Ui.browserUrl.value = null } } }

    BackHandler {
        val w = Web.view
        when {
            url != null && w?.canGoBack() == true -> w.goBack()
            url != null -> { Web.url.value = null; w?.loadUrl("about:blank") }
            else -> Ui.tab.value = Tab.Home
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().background(Color(0xF2141A48)).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (url != null) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back", tint = C.Soft, modifier = Modifier.size(40.dp).clip(CircleShape).clickable { Web.view?.let { if (it.canGoBack()) it.goBack() else { Web.url.value = null } } }.padding(9.dp))
            }
            AddressBar(field, { field = it }, url != null, Modifier.weight(1f)) { focus.clearFocus(); Web.open(ctx, field) }
            if (url != null) {
                Icon(Icons.Outlined.Refresh, "Reload", tint = C.Soft, modifier = Modifier.size(40.dp).clip(CircleShape).clickable { Web.view?.reload() }.padding(9.dp))
                Icon(Icons.Outlined.Home, "Start page", tint = C.Soft, modifier = Modifier.size(40.dp).clip(CircleShape).clickable { Web.url.value = null; Web.view?.loadUrl("about:blank") }.padding(9.dp))
            }
        }
        if (url != null && Web.progress.intValue < 100) LinearProgressIndicator(progress = { Web.progress.intValue / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp), color = C.Cyan, trackColor = Color.Transparent)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (url == null) StartPage(ctx, focus) else AndroidView({ Web.get(it) }, Modifier.fillMaxSize(), onRelease = { (it.parent as? ViewGroup)?.removeView(it) })
        }
        if (url != null) {
            Row(Modifier.fillMaxWidth().background(Color(0xF2070B28)).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    val n = Web.found.value.size
                    Text(if (n > 0) "Video found on this page" else Web.title.value.ifBlank { "This page" }, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                    Text("${Web.blocked.intValue} ads blocked", style = Small)
                }
                GradButton("Save", height = 44.dp, icon = Icons.Outlined.Download) {
                    Ui.sniffed.value = Web.found.value
                    Ui.sheetUrl.value = url
                }
            }
        }
    }
}

@Composable
private fun AddressBar(value: String, onChange: (String) -> Unit, secure: Boolean, modifier: Modifier, onGo: () -> Unit) {
    Row(modifier.height(44.dp).clip(CircleShape).background(Color(0xB3080C28)).border(1.dp, Color(0x4DA0AFFF), CircleShape).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (secure) Icons.Outlined.Lock else Icons.Outlined.Search, null, tint = if (secure) C.Mint else C.Muted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search or enter a website", color = C.Muted, fontSize = 14.sp)
            BasicTextField(value, onChange, singleLine = true, textStyle = TextStyle(color = C.Text, fontSize = 14.sp), cursorBrush = SolidColor(C.Cyan),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { onGo() }), modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun StartPage(ctx: Context, focus: FocusManager) {
    var q by remember { mutableStateOf("") }
    val shortcuts = Prefs.shortcuts.lines().mapNotNull { l -> l.split('|').takeIf { it.size == 2 } }
    val tints = listOf(Color(0x3322D3EE), Color(0x33A78BFA), Color(0x3334D399), Color(0x33F0ABFC))
    Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("What will you discover?", style = Title.copy(fontSize = 26.sp), textAlign = TextAlign.Center)
        Spacer(Modifier.height(22.dp))
        AddressBar(q, { q = it }, false, Modifier.fillMaxWidth()) { focus.clearFocus(); if (q.isNotBlank()) Web.open(ctx, q) }
        Spacer(Modifier.height(22.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            shortcuts.take(4).forEachIndexed { i, (name, link) ->
                Column(
                    Modifier.weight(1f).height(92.dp).clip(RoundedCornerShape(16.dp)).background(tints[i % tints.size]).border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(16.dp))
                        .clickable { Web.open(ctx, link) }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    Box(Modifier.size(36.dp).clip(CircleShape).background(Color(0x33FFFFFF)), contentAlignment = Alignment.Center) {
                        Text(name.take(1).uppercase(), color = C.Text, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(name, color = C.Text, fontSize = 13.sp, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(18.dp))
        Text("Ads and pop-ups are blocked. Tap Save on any page to find its video.", style = Small, textAlign = TextAlign.Center)
    }
}

@Suppress("unused") private fun hostOf(u: String) = runCatching { Uri.parse(u).host }.getOrNull()
