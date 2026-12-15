import SwiftUI
import AppKit

enum Page: String, CaseIterable { case home = "Home", browser = "Browser", library = "Library", vpn = "VPN", settings = "Settings" }

final class UIState: ObservableObject {
    static let shared = UIState()
    @Published var page: Page = .home
    @Published var link = ""
    @Published var sheetURL: String? = nil
    @Published var sniffed: [String] = []
    @Published var browserOpen: String? = nil
}

final class AppDelegate: NSObject, NSApplicationDelegate {
    func applicationDidFinishLaunching(_ n: Notification) {
        NSApp.setActivationPolicy(.regular)
        NSApp.activate(ignoringOtherApps: true)
        DispatchQueue.global().async {
            Ytdlp.install()
            // keep video-site support fresh
            let p = Process(); p.executableURL = Ytdlp.ytdlp; p.arguments = ["-U"]
            p.standardOutput = FileHandle.nullDevice; p.standardError = FileHandle.nullDevice
            try? p.run()
        }
    }
    func applicationShouldTerminateAfterLastWindowClosed(_ s: NSApplication) -> Bool { true }
}

@main
struct SaSriFlowApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) var delegate
    @StateObject var store = Store.shared
    @StateObject var ui = UIState.shared
    @StateObject var prefs = Prefs.shared
    var body: some Scene {
        WindowGroup("SaSri Flow Downloader") {
            Root().environmentObject(store).environmentObject(ui).environmentObject(prefs)
                .frame(minWidth: 1080, minHeight: 720).preferredColorScheme(.dark)
        }
        .windowStyle(.hiddenTitleBar)
        .commands { CommandGroup(replacing: .newItem) {} }
    }
}

struct Root: View {
    @EnvironmentObject var ui: UIState
    @State var splash = true
    var body: some View {
        ZStack {
            Backdrop()
            HStack(spacing: 0) {
                Sidebar()
                Group {
                    switch ui.page {
                    case .home: HomeView()
                    case .browser: BrowserView()
                    case .library: LibraryView()
                    case .vpn: VPNView()
                    case .settings: SettingsView()
                    }
                }.frame(maxWidth: .infinity, maxHeight: .infinity)
            }
            if splash { SplashView().transition(.opacity).zIndex(2) }
        }
        .sheet(isPresented: Binding(get: { ui.sheetURL != nil }, set: { if !$0 { ui.sheetURL = nil } })) {
            if let u = ui.sheetURL { SaveSheet(url: u) }
        }
        .onAppear { DispatchQueue.main.asyncAfter(deadline: .now() + 1.6) { withAnimation(.easeOut(duration: 0.35)) { splash = false } } }
        .onReceive(NotificationCenter.default.publisher(for: NSApplication.didBecomeActiveNotification)) { _ in autoPaste() }
    }

    func autoPaste() {
        guard Prefs.shared.autoPaste, let s = NSPasteboard.general.string(forType: .string),
              let r = s.range(of: "https?://\\S+", options: .regularExpression) else { return }
        let u = String(s[r])
        if u != UserDefaults.standard.string(forKey: "lastClip") {
            UserDefaults.standard.set(u, forKey: "lastClip")
            if ui.link.isEmpty { ui.link = u }
        }
    }
}

struct SplashView: View {
    @State var on = false
    var body: some View {
        ZStack {
            Backdrop()
            Circle().stroke(T.cyan.opacity(0.35), lineWidth: 1).frame(width: 340, height: 340).scaleEffect(on ? 1 : 0.8).opacity(on ? 1 : 0)
            if let l = T.logo { Image(nsImage: l).resizable().scaledToFit().frame(width: 340).scaleEffect(on ? 1 : 0.6).opacity(on ? 1 : 0) }
            VStack { Spacer(); Text("Version 2.0").font(.system(size: 13)).foregroundColor(T.muted).padding(.bottom, 40) }
        }
        .onAppear { withAnimation(.spring(response: 0.6, dampingFraction: 0.75)) { on = true } }
    }
}

struct Sidebar: View {
    @EnvironmentObject var ui: UIState
    @EnvironmentObject var store: Store
    @EnvironmentObject var prefs: Prefs
    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            if let l = T.logo { Image(nsImage: l).resizable().scaledToFit().frame(width: 190).padding(.horizontal, 8).padding(.top, 30).padding(.bottom, 22) }
            Button { ui.page = .home } label: { Label("Add download", systemImage: "plus").frame(maxWidth: .infinity) }
                .buttonStyle(GradButtonStyle()).padding(.bottom, 16)
            nav(.home, "house"); nav(.browser, "globe"); nav(.library, "square.stack.3d.up")
            nav(.vpn, "shield", badge: "SOON"); nav(.settings, "gearshape")
            Spacer()
            let d = disk()
            Text("\(fmtSize(d.0)) free of \(fmtSize(d.1))").font(.system(size: 13, weight: .semibold)).foregroundColor(.white)
            Bar(value: d.1 > 0 ? 1 - Double(d.0) / Double(d.1) : 0).padding(.vertical, 4)
            Text("Version 2.0 for Mac").font(.system(size: 11)).foregroundColor(T.muted).padding(.bottom, 20)
        }
        .padding(.horizontal, 18).frame(width: 250).background(Color(hex: 0x090E30, 0.78))
        .overlay(Rectangle().fill(Color.white.opacity(0.08)).frame(width: 1), alignment: .trailing)
    }

    func disk() -> (Int64, Int64) {
        let v = try? URL(fileURLWithPath: NSHomeDirectory()).resourceValues(forKeys: [.volumeAvailableCapacityForImportantUsageKey, .volumeTotalCapacityKey])
        return (v?.volumeAvailableCapacityForImportantUsage ?? 0, Int64(v?.volumeTotalCapacity ?? 0))
    }

    func nav(_ p: Page, _ icon: String, badge: String? = nil) -> some View {
        Button { ui.page = p } label: {
            HStack(spacing: 14) {
                Image(systemName: icon).frame(width: 20)
                Text(p.rawValue).font(.system(size: 14, weight: ui.page == p ? .bold : .medium))
                Spacer()
                if let badge { Text(badge).font(.system(size: 9, weight: .bold)).foregroundColor(T.onCyan).padding(.horizontal, 6).padding(.vertical, 2).background(Capsule().fill(T.violet)) }
                if p == .library, store.items.contains(where: { $0.status == .running }) { Circle().fill(T.cyan).frame(width: 7, height: 7) }
            }
            .foregroundColor(ui.page == p ? .white : T.soft).padding(.horizontal, 14).frame(height: 42)
            .background(RoundedRectangle(cornerRadius: 11).fill(ui.page == p ? AnyShapeStyle(LinearGradient(colors: [T.cyan.opacity(0.22), T.blue.opacity(0.10)], startPoint: .leading, endPoint: .trailing)) : AnyShapeStyle(Color.clear)))
            .contentShape(Rectangle())
        }.buttonStyle(.plain)
    }
}
