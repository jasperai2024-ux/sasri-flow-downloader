import SwiftUI
import WebKit

/** One browser that lives for the whole session, so switching pages keeps your place. */
final class Browser: NSObject, ObservableObject, WKNavigationDelegate, WKScriptMessageHandler, WKUIDelegate {
    static let shared = Browser()
    @Published var url: String? = nil
    @Published var title = ""
    @Published var loading = false
    @Published var found: [String] = []
    @Published var blocked = 0
    let web: WKWebView

    private static let adHosts = ["doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com", "adnxs.com", "taboola.com",
        "outbrain.com", "popads.net", "popcash.net", "propellerads.com", "adsterra.com", "exoclick.com", "juicyads.com", "trafficjunky.net",
        "onclickads.net", "adcash.com", "mgid.com", "revcontent.com", "criteo.com", "pubmatic.com", "rubiconproject.com", "openx.net",
        "amazon-adsystem.com", "hilltopads.net", "a-ads.com", "clickadu.com", "admaven.com", "monetag.com", "moatads.com", "scorecardresearch.com"]

    override init() {
        let cfg = WKWebViewConfiguration()
        let uc = WKUserContentController()
        // Report media files the page plays or loads, so the Save panel can offer them.
        let js = """
        (function(){
          var seen = {};
          function report(u){ if(!u || seen[u] || u.indexOf('blob:')===0) return; seen[u]=1; window.webkit.messageHandlers.media.postMessage(u); }
          function scan(){
            document.querySelectorAll('video,audio,source').forEach(function(v){ report(v.currentSrc || v.src); });
            (performance.getEntriesByType('resource')||[]).forEach(function(e){ if(/\\.(mp4|webm|m4v|mov|m3u8|mp3|m4a)(\\?|$)/i.test(e.name)) report(e.name); });
          }
          setInterval(scan, 2000); document.addEventListener('play', scan, true);
        })();
        """
        uc.addUserScript(WKUserScript(source: js, injectionTime: .atDocumentEnd, forMainFrameOnly: false))
        cfg.userContentController = uc
        cfg.preferences.javaScriptCanOpenWindowsAutomatically = false
        web = WKWebView(frame: .zero, configuration: cfg)
        web.customUserAgent = userAgent
        web.allowsBackForwardNavigationGestures = true
        super.init()
        uc.add(self, name: "media")
        web.navigationDelegate = self
        web.uiDelegate = self
        installAdBlock()
    }

    private func installAdBlock() {
        guard Prefs.shared.adBlock else { return }
        let rules2 = Browser.adHosts.map { host -> String in
            let h = host.replacingOccurrences(of: ".", with: "\\\\.")
            return "{\"trigger\":{\"url-filter\":\"^https?://([^/]+\\\\.)?" + h + "/\"},\"action\":{\"type\":\"block\"}}"
        }
        let json = "[" + rules2.joined(separator: ",") + "]"
        WKContentRuleListStore.default().compileContentRuleList(forIdentifier: "sasri-ads", encodedContentRuleList: json) { [weak self] list, _ in
            guard let self, let list else { return }
            DispatchQueue.main.async { self.web.configuration.userContentController.add(list) }
        }
    }

    func open(_ input: String) {
        let t = input.trimmingCharacters(in: .whitespacesAndNewlines)
        var target = t
        if !(t.hasPrefix("http://") || t.hasPrefix("https://")) {
            target = (t.contains(".") && !t.contains(" ")) ? "https://" + t : "https://duckduckgo.com/?q=" + (t.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? t)
        }
        guard let u = URL(string: target) else { return }
        found = []; blocked = 0; url = target
        web.load(URLRequest(url: u))
    }

    func home() { url = nil; found = []; web.stopLoading() }

    func userContentController(_ c: WKUserContentController, didReceive m: WKScriptMessage) {
        guard let s = m.body as? String, !found.contains(s) else { return }
        found = Array((found + [s]).suffix(20))
    }

    func webView(_ w: WKWebView, didStartProvisionalNavigation n: WKNavigation!) { loading = true }
    func webView(_ w: WKWebView, didCommit n: WKNavigation!) {
        if w.url?.absoluteString != url { found = [] }
        url = w.url?.absoluteString ?? url
    }
    func webView(_ w: WKWebView, didFinish n: WKNavigation!) { loading = false; title = w.title ?? ""; url = w.url?.absoluteString ?? url }
    func webView(_ w: WKWebView, didFail n: WKNavigation!, withError e: Error) { loading = false }
    func webView(_ w: WKWebView, decidePolicyFor a: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        let scheme = a.request.url?.scheme ?? ""
        decisionHandler(scheme == "http" || scheme == "https" || scheme == "about" || scheme == "blob" || scheme == "data" ? .allow : .cancel)
    }
    // Pop-up windows open in the same view only when the person clicked; scripted pop-ups are dropped.
    func webView(_ w: WKWebView, createWebViewWith c: WKWebViewConfiguration, for a: WKNavigationAction, windowFeatures f: WKWindowFeatures) -> WKWebView? {
        if a.navigationType == .linkActivated, let u = a.request.url { w.load(URLRequest(url: u)) } else { DispatchQueue.main.async { self.blocked += 1 } }
        return nil
    }
}

struct WebHost: NSViewRepresentable {
    func makeNSView(context: Context) -> WKWebView { Browser.shared.web }
    func updateNSView(_ v: WKWebView, context: Context) {}
}

struct BrowserView: View {
    @ObservedObject var b = Browser.shared
    @EnvironmentObject var ui: UIState
    @State var field = ""
    @State var q = ""

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                if b.url != nil {
                    iconBtn("chevron.left", "Back") { b.web.goBack() }
                    iconBtn("chevron.right", "Forward") { b.web.goForward() }
                    iconBtn(b.loading ? "xmark" : "arrow.clockwise", "Reload") { b.loading ? b.web.stopLoading() : b.web.reload() }
                }
                HStack(spacing: 8) {
                    Image(systemName: b.url?.hasPrefix("https") == true ? "lock.fill" : "magnifyingglass").foregroundColor(b.url?.hasPrefix("https") == true ? T.mint : T.muted).font(.system(size: 12))
                    TextField("Search or enter a website", text: $field).textFieldStyle(.plain).onSubmit { b.open(field) }
                }.padding(.horizontal, 16).frame(height: 40).background(Capsule().fill(Color(hex: 0x080C28, 0.7))).overlay(Capsule().stroke(Color(hex: 0xA0AFFF, 0.3)))
                Pill(text: "\(b.blocked) blocked", dot: T.cyanText)
                if b.url != nil { iconBtn("house", "Start page") { b.home() } }
            }
            .padding(.horizontal, 16).padding(.vertical, 12).background(Color(hex: 0x141A48, 0.85))
            .onChange(of: b.url) { v in field = v ?? "" }

            ZStack {
                WebHost().opacity(b.url == nil ? 0 : 1)
                if b.url == nil { start }
            }

            if b.url != nil {
                HStack(spacing: 16) {
                    Image(systemName: b.found.isEmpty ? "doc.text.magnifyingglass" : "play.rectangle.fill").font(.system(size: 22)).foregroundColor(b.found.isEmpty ? T.muted : T.cyan)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(b.found.isEmpty ? (b.title.isEmpty ? "This page" : b.title) : "Video found on this page").font(.system(size: 14, weight: .bold)).lineLimit(1)
                        Text("Click Save to see what can be downloaded").font(.system(size: 12)).foregroundColor(T.muted)
                    }
                    Spacer()
                    Button { ui.sniffed = b.found; ui.sheetURL = b.url } label: { Label("Save this", systemImage: "arrow.down.to.line") }.buttonStyle(GradButtonStyle(height: 42))
                }.padding(.horizontal, 20).padding(.vertical, 12).background(Color(hex: 0x070B28, 0.92))
            }
        }
        .onAppear { if let u = ui.browserOpen { b.open(u); ui.browserOpen = nil } }
    }

    var start: some View {
        VStack(spacing: 28) {
            Spacer()
            Text("What will you discover?").font(.system(size: 44, weight: .heavy)).tracking(-0.8)
            HStack(spacing: 12) {
                Image(systemName: "magnifyingglass").foregroundColor(T.muted)
                TextField("Search the web or paste a link", text: $q).textFieldStyle(.plain).font(.system(size: 16)).onSubmit { if !q.isEmpty { b.open(q) } }
            }.padding(.horizontal, 22).frame(width: 640, height: 54).background(Capsule().fill(Color(hex: 0x080C28, 0.6))).overlay(Capsule().stroke(Color(hex: 0xA0AFFF, 0.35)))
            HStack(spacing: 18) {
                shortcut("Vimeo", "https://vimeo.com", T.cyan)
                shortcut("Archive", "https://archive.org/details/movies", T.violet)
                shortcut("Pexels", "https://www.pexels.com/videos/", T.green)
                shortcut("Wikimedia", "https://commons.wikimedia.org/wiki/Category:Videos", T.pink)
            }
            Text("Ads and pop-ups are blocked. Click Save on any page to find its video.").font(.system(size: 13)).foregroundColor(T.muted)
            Spacer()
        }.frame(maxWidth: .infinity)
    }

    func shortcut(_ name: String, _ link: String, _ c: Color) -> some View {
        Button { b.open(link) } label: {
            VStack(spacing: 10) {
                Text(String(name.prefix(1))).font(.system(size: 20, weight: .bold)).frame(width: 44, height: 44).background(Circle().fill(Color.white.opacity(0.18)))
                Text(name).font(.system(size: 14, weight: .medium))
            }.frame(width: 160, height: 104).background(RoundedRectangle(cornerRadius: 18).fill(c.opacity(0.16))).overlay(RoundedRectangle(cornerRadius: 18).stroke(Color.white.opacity(0.25)))
        }.buttonStyle(.plain)
    }
}
