import SwiftUI
import AppKit

struct Header: View {
    var eyebrow: String; var title: String; var sub: String? = nil
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Eyebrow(t: eyebrow)
            Text(title).font(.system(size: 38, weight: .heavy)).tracking(-0.8).foregroundColor(.white)
            if let sub { Text(sub).font(.system(size: 16)).foregroundColor(T.muted) }
        }
    }
}

// MARK: Home

struct HomeView: View {
    @EnvironmentObject var ui: UIState
    @EnvironmentObject var store: Store
    @EnvironmentObject var prefs: Prefs

    func go() {
        var u = ui.link.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !u.isEmpty else { return }
        if !u.hasPrefix("http") { u = "https://" + u }
        ui.sheetURL = u
    }

    var body: some View {
        let active = store.items.filter { $0.status != .done }
        let saved = store.items.filter { $0.status == .done }
        ScrollView {
            VStack(alignment: .leading, spacing: 26) {
                Header(eyebrow: "WORKSPACE", title: "Your files. One click away.", sub: "Links, videos, playlists and sound, in one place.")
                VStack(alignment: .leading, spacing: 16) {
                    Text("New download").font(.system(size: 20, weight: .bold))
                    HStack(spacing: 12) {
                        HStack(spacing: 10) {
                            Image(systemName: "link").foregroundColor(T.muted)
                            TextField("Paste a URL or playlist link", text: $ui.link).textFieldStyle(.plain).font(.system(size: 15)).onSubmit { go() }
                            Button("Paste") { if let s = NSPasteboard.general.string(forType: .string) { ui.link = s.trimmingCharacters(in: .whitespacesAndNewlines) } }
                                .buttonStyle(.plain).font(.system(size: 13, weight: .semibold)).padding(.horizontal, 14).frame(height: 34)
                                .background(RoundedRectangle(cornerRadius: 9).fill(Color.white.opacity(0.12)))
                        }
                        .padding(.leading, 16).padding(.trailing, 8).frame(height: 52)
                        .background(RoundedRectangle(cornerRadius: 12).fill(Color(hex: 0x080C28, 0.55)))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color(hex: 0xA0AFFF, 0.35)))
                        Button(action: go) { Label("Download", systemImage: "arrow.down.to.line") }.buttonStyle(GradButtonStyle(height: 52))
                            .disabled(ui.link.trimmingCharacters(in: .whitespaces).isEmpty).keyboardShortcut(.defaultAction)
                    }
                    HStack(spacing: 10) {
                        Pill(text: "Quality · \(prefs.quality == 0 ? "Best" : "\(prefs.quality)p")") { ui.page = .settings }
                        Pill(text: "Save to · \(URL(fileURLWithPath: prefs.folder).lastPathComponent)") { NSWorkspace.shared.open(prefs.folderURL) }
                        Pill(text: "\(prefs.maxFiles) files at a time") { ui.page = .settings }
                        Pill(text: prefs.speedLimitMB > 0 ? "Speed limit · \(prefs.speedLimitMB) MB/s" : "No speed limit") { ui.page = .settings }
                        if prefs.autoPaste { Text("Auto-paste is on").font(.system(size: 12)).foregroundColor(T.muted) }
                    }
                }.glass(pad: 26)

                HStack(spacing: 16) {
                    stat("arrow.down.to.line", T.cyan, "\(store.items.filter { $0.status == .running }.count)", "Active downloads")
                    stat("checkmark.circle", T.cyanText, "\(saved.count)", "Saved files")
                    stat("chart.line.uptrend.xyaxis", T.violet, fmtSize(saved.filter { ($0.finishedAt ?? .distantPast) > Calendar.current.date(byAdding: .month, value: -1, to: Date())! }.reduce(0) { $0 + $1.total }), "Downloaded this month")
                }

                if !active.isEmpty {
                    VStack(alignment: .leading, spacing: 14) {
                        HStack {
                            Text("In progress").font(.system(size: 18, weight: .bold))
                            Spacer()
                            Text("Total \(fmtSpeed(active.reduce(0) { $0 + $1.speed }))").font(.system(size: 12)).foregroundColor(T.muted)
                        }
                        ForEach(active) { ActiveRow(item: $0) }
                    }.glass(pad: 22)
                }
                if !saved.isEmpty {
                    VStack(alignment: .leading, spacing: 12) {
                        HStack {
                            Text("Recently saved").font(.system(size: 20, weight: .bold))
                            Spacer()
                            Button("View library →") { ui.page = .library }.buttonStyle(.plain).foregroundColor(T.cyanText).font(.system(size: 14, weight: .semibold))
                        }
                        ForEach(saved.sorted { ($0.finishedAt ?? .distantPast) > ($1.finishedAt ?? .distantPast) }.prefix(3)) { SavedRow(item: $0) }
                    }
                }
                if store.items.isEmpty {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Tip").font(.system(size: 15, weight: .bold))
                        Text("Copy a link anywhere and come back: SaSri pastes it for you. Or open the Browser to find videos on any page.").font(.system(size: 14)).foregroundColor(T.soft)
                    }.glass(pad: 18, border: T.violet.opacity(0.35), bg: T.violet.opacity(0.12))
                }
                Text("Download only what you own or have permission to save. Private and copy-protected videos are not supported.").font(.system(size: 12)).foregroundColor(T.muted)
            }.padding(.horizontal, 44).padding(.vertical, 40).frame(maxWidth: 1200, alignment: .leading)
        }
    }

    func stat(_ icon: String, _ c: Color, _ v: String, _ l: String) -> some View {
        HStack(spacing: 14) {
            Image(systemName: icon).font(.system(size: 24)).foregroundColor(c)
            VStack(alignment: .leading, spacing: 2) {
                Text(v).font(.system(size: 26, weight: .bold))
                Text(l).font(.system(size: 13)).foregroundColor(T.muted)
            }
            Spacer()
        }.glass(pad: 18).frame(maxWidth: .infinity)
    }
}

struct ActiveRow: View {
    var item: Item
    @EnvironmentObject var store: Store
    var body: some View {
        HStack(spacing: 16) {
            Thumb(kind: item.kind).frame(width: 88, height: 52)
            VStack(alignment: .leading, spacing: 6) {
                HStack {
                    Text(item.title).font(.system(size: 14, weight: .bold)).lineLimit(1)
                    Spacer()
                    Text(item.total > 0 ? "\(fmtSize(item.done)) of \(fmtSize(item.total))" : "\(Int(item.progress * 100))%").font(.system(size: 12)).foregroundColor(T.muted)
                }
                Bar(value: item.progress)
                Text(line).font(.system(size: 12)).foregroundColor(item.status == .failed ? T.red : T.muted).lineLimit(1)
            }
            Group {
                switch item.status {
                case .running, .queued, .waiting: iconBtn("pause.fill", "Pause") { store.pause(item.id) }
                case .failed: iconBtn("arrow.clockwise", "Try again") { store.resume(item.id) }
                default: iconBtn("play.fill", "Resume") { store.resume(item.id) }
                }
            }
            iconBtn("xmark", "Cancel") { store.remove(item.id, deleteFile: false) }
        }
    }
    var line: String {
        switch item.status {
        case .running: return [item.label, fmtSpeed(item.speed), item.error ?? fmtEta(item.eta), item.parts.count > 1 ? "\(item.parts.count) parts" : ""].filter { !$0.isEmpty }.joined(separator: " · ")
        case .paused: return "Paused"
        case .queued: return "Waiting to start"
        case .waiting: return item.error ?? "Waiting"
        default: return item.error ?? "Failed"
        }
    }
}

func iconBtn(_ icon: String, _ help: String, _ action: @escaping () -> Void) -> some View {
    Button(action: action) {
        Image(systemName: icon).font(.system(size: 13, weight: .semibold)).frame(width: 36, height: 36)
            .overlay(RoundedRectangle(cornerRadius: 9).stroke(Color.white.opacity(0.22))).contentShape(Rectangle())
    }.buttonStyle(.plain).help(help)
}

struct SavedRow: View {
    var item: Item
    var body: some View {
        HStack(spacing: 18) {
            Thumb(kind: item.kind).frame(width: 120, height: 68)
            VStack(alignment: .leading, spacing: 4) {
                Text(item.fileName ?? item.title).font(.system(size: 15, weight: .bold)).lineLimit(1)
                Text([((item.fileName ?? "") as NSString).pathExtension.uppercased(), fmtSize(item.total), item.label].filter { !$0.isEmpty }.joined(separator: " · ")).font(.system(size: 13)).foregroundColor(T.muted)
            }
            Spacer()
            Text("✓ Completed").font(.system(size: 13, weight: .semibold)).foregroundColor(Color(hex: 0xD1FAE5)).padding(.horizontal, 12).padding(.vertical, 7)
                .background(RoundedRectangle(cornerRadius: 9).fill(Color(hex: 0x065F46)))
            iconBtn("folder", "Show in Finder") { if let p = item.path { NSWorkspace.shared.activateFileViewerSelecting([URL(fileURLWithPath: p)]) } }
        }
        .glass(pad: 12)
        .onTapGesture(count: 2) { if let p = item.path { NSWorkspace.shared.open(URL(fileURLWithPath: p)) } }
    }
}

// MARK: Library

struct LibraryView: View {
    @EnvironmentObject var store: Store
    @State var filter = "all"
    @State var q = ""
    @State var selected: String? = nil
    let kinds = [("all", "All"), ("video", "Videos"), ("music", "Music"), ("document", "Documents"), ("app", "Apps"), ("archive", "Archives"), ("image", "Images"), ("file", "Other")]

    var body: some View {
        let saved = store.items.filter { $0.status == .done }.sorted { ($0.finishedAt ?? .distantPast) > ($1.finishedAt ?? .distantPast) }
        let shown = saved.filter { (filter == "all" || $0.kind == filter) && (q.isEmpty || ($0.fileName ?? $0.title).localizedCaseInsensitiveContains(q) || $0.url.localizedCaseInsensitiveContains(q)) }
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                HStack(alignment: .bottom) {
                    Header(eyebrow: "LIBRARY", title: "Everything you saved")
                    Spacer()
                    HStack {
                        Image(systemName: "magnifyingglass").foregroundColor(T.muted)
                        TextField("Search by name or site", text: $q).textFieldStyle(.plain)
                    }.padding(.horizontal, 14).frame(width: 320, height: 44).background(RoundedRectangle(cornerRadius: 12).fill(Color(hex: 0x080C28, 0.6)))
                        .overlay(RoundedRectangle(cornerRadius: 12).stroke(Color(hex: 0xA0AFFF, 0.3)))
                }
                HStack(spacing: 10) {
                    ForEach(kinds, id: \.0) { k in
                        let n = k.0 == "all" ? saved.count : saved.filter { $0.kind == k.0 }.count
                        if k.0 == "all" || n > 0 { Pill(text: "\(k.1) · \(n)", selected: filter == k.0) { filter = k.0 } }
                    }
                    Spacer()
                    Button("Open folder") { NSWorkspace.shared.open(Prefs.shared.folderURL) }.buttonStyle(GhostButtonStyle())
                }
                if shown.isEmpty {
                    Text(saved.isEmpty ? "Nothing saved yet. Paste a link on Home or find a video in the Browser." : "No files match.").foregroundColor(T.soft).glass()
                }
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 220), spacing: 16)], spacing: 16) {
                    ForEach(shown) { it in
                        VStack(alignment: .leading, spacing: 0) {
                            ZStack(alignment: .topLeading) {
                                Thumb(kind: it.kind).frame(height: 120)
                                Text(it.kind.uppercased()).font(.system(size: 10, weight: .bold)).padding(.horizontal, 7).padding(.vertical, 3)
                                    .background(RoundedRectangle(cornerRadius: 5).fill(Color.black.opacity(0.55))).padding(10)
                            }
                            VStack(alignment: .leading, spacing: 4) {
                                Text(it.fileName ?? it.title).font(.system(size: 13, weight: .bold)).lineLimit(1)
                                Text([fmtSize(it.total), it.finishedAt.map { $0.formatted(date: .abbreviated, time: .omitted) } ?? ""].filter { !$0.isEmpty }.joined(separator: " · "))
                                    .font(.system(size: 11)).foregroundColor(T.muted)
                            }.padding(12)
                        }
                        .background(RoundedRectangle(cornerRadius: 16).fill(T.card))
                        .clipShape(RoundedRectangle(cornerRadius: 16))
                        .overlay(RoundedRectangle(cornerRadius: 16).stroke(selected == it.id ? T.cyan : T.border, lineWidth: selected == it.id ? 2 : 1))
                        .onTapGesture { selected = it.id }
                        .onTapGesture(count: 2) { if let p = it.path { NSWorkspace.shared.open(URL(fileURLWithPath: p)) } }
                        .contextMenu {
                            Button("Open") { if let p = it.path { NSWorkspace.shared.open(URL(fileURLWithPath: p)) } }
                            Button("Show in Finder") { if let p = it.path { NSWorkspace.shared.activateFileViewerSelecting([URL(fileURLWithPath: p)]) } }
                            Button("Copy link") { NSPasteboard.general.clearContents(); NSPasteboard.general.setString(it.url, forType: .string) }
                            Divider()
                            Button("Remove from list") { store.remove(it.id, deleteFile: false) }
                            Button("Move file to Trash") { store.remove(it.id, deleteFile: true) }
                        }
                    }
                }
            }.padding(.horizontal, 44).padding(.vertical, 40)
        }
    }
}

// MARK: VPN

struct VPNView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 26) {
                Header(eyebrow: "PRIVACY", title: "Browse privately, anywhere.", sub: "Protect public Wi-Fi and reach sites your network blocks.")
                HStack(alignment: .top, spacing: 22) {
                    VStack(spacing: 22) {
                        Pill(text: "Coming in a later update", dot: T.violet)
                        ZStack {
                            Circle().fill(RadialGradient(colors: [Color(hex: 0x475569), Color(hex: 0x1E293B)], center: UnitPoint(x: 0.35, y: 0.3), startRadius: 0, endRadius: 140))
                                .frame(width: 210, height: 210).shadow(color: T.cyan.opacity(0.25), radius: 30)
                            Image(systemName: "power").font(.system(size: 64, weight: .light)).foregroundColor(.white)
                        }
                        Text("The SaSri VPN is being built").font(.system(size: 24, weight: .heavy))
                        Text("It will arrive in an update: free inside the SaSri browser, with a Pro plan for the whole Mac.").multilineTextAlignment(.center).foregroundColor(T.muted)
                    }.frame(maxWidth: .infinity).glass(pad: 30)
                    VStack(alignment: .leading, spacing: 14) {
                        Text("What you’ll get").font(.system(size: 18, weight: .bold))
                        ForEach(["Browser only · Free · 10 GB a month", "Whole Mac · Pro · more countries", "Kill switch and auto-connect on public Wi-Fi", "Blocks ads and trackers", "We never sell your data"], id: \.self) { t in
                            HStack(spacing: 12) { Circle().fill(T.grad).frame(width: 10, height: 10); Text(t).foregroundColor(T.soft) }
                        }
                        Text("The browser’s ad blocker is already on.").font(.system(size: 12)).foregroundColor(T.muted).padding(.top, 6)
                    }.frame(width: 360, alignment: .leading).glass(pad: 24)
                }
            }.padding(.horizontal, 44).padding(.vertical, 40)
        }
    }
}

// MARK: Settings

struct SettingsView: View {
    @EnvironmentObject var prefs: Prefs
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                Header(eyebrow: "SETTINGS", title: "Make it work your way")
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 360), spacing: 18, alignment: .top)], alignment: .leading, spacing: 18) {
                    card("Speed") {
                        Stepper("Files at the same time: \(prefs.maxFiles)", value: $prefs.maxFiles, in: 1...10).foregroundColor(T.soft)
                        Stepper("Connections per file: \(prefs.connections)", value: $prefs.connections, in: 1...32).foregroundColor(T.soft)
                        Stepper(prefs.speedLimitMB == 0 ? "Speed limit: off" : "Speed limit: \(prefs.speedLimitMB) MB/s", value: $prefs.speedLimitMB, in: 0...100).foregroundColor(T.soft)
                        Switch(label: "Auto-paste copied links", on: $prefs.autoPaste)
                    }
                    card("Quality") {
                        Text("Usual video quality").foregroundColor(T.soft)
                        HStack { ForEach([(0, "Best"), (2160, "4K"), (1080, "1080p"), (720, "720p")], id: \.0) { v in Pill(text: v.1, selected: prefs.quality == v.0) { prefs.quality = v.0 } } }
                        Text("Subtitle language").foregroundColor(T.soft).padding(.top, 6)
                        HStack { ForEach([("en", "English"), ("ta", "தமிழ்"), ("hi", "हिन्दी")], id: \.0) { v in Pill(text: v.1, selected: prefs.subsLang == v.0) { prefs.subsLang = v.0 } } }
                    }
                    card("Saving") {
                        Text(prefs.folder).font(.system(size: 12)).foregroundColor(T.muted).lineLimit(2)
                        HStack {
                            Button("Choose folder…") {
                                let p = NSOpenPanel(); p.canChooseDirectories = true; p.canChooseFiles = false; p.canCreateDirectories = true
                                if p.runModal() == .OK, let u = p.url { prefs.folder = u.path }
                            }.buttonStyle(GhostButtonStyle())
                            Button("Open") { NSWorkspace.shared.open(prefs.folderURL) }.buttonStyle(GhostButtonStyle(color: T.violet))
                        }
                    }
                    card("Browser") {
                        Switch(label: "Block ads and pop-ups", on: $prefs.adBlock)
                    }
                    card("About") {
                        Text("SaSri Flow Downloader 2.0.0 for Mac").foregroundColor(T.soft)
                        Text("Download only what you own or have permission to save. Private and copy-protected videos are not supported.").font(.system(size: 12)).foregroundColor(T.muted)
                    }
                }
            }.padding(.horizontal, 44).padding(.vertical, 40)
        }
    }

    func card<C: View>(_ title: String, @ViewBuilder _ c: () -> C) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(title).font(.system(size: 18, weight: .bold))
            c()
        }.frame(maxWidth: .infinity, alignment: .leading).glass(pad: 22)
    }
}
