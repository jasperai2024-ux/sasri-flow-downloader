import SwiftUI

struct SaveSheet: View {
    let url: String
    @EnvironmentObject var ui: UIState
    @EnvironmentObject var store: Store
    @State var probe: Probe? = nil
    @State var pick: QualityOption? = nil
    @State var subs = false
    @State var trim = false
    @State var from = "0:00"
    @State var to = "0:30"
    @State var picked: Set<String> = []
    @State var plQuality = 1080

    func close() { ui.sheetURL = nil }
    func added() { ui.link = ""; ui.sniffed = []; close() }

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            content
            Text("Save only what you own or have permission to keep.").font(.system(size: 11)).foregroundColor(T.muted).frame(maxWidth: .infinity)
        }
        .padding(28).frame(width: 560).background(T.panel)
        .task {
            let p = await Ytdlp.probe(url)
            probe = p
            if case let .video(_, _, _, _, _, options, _) = p {
                let pref = Prefs.shared.quality
                let vids = options.filter { !$0.audioOnly }
                pick = (pref <= 0 ? vids.first : vids.first { $0.height > 0 && $0.height <= pref }) ?? vids.last ?? options.first
            }
            if case let .playlist(_, _, entries) = p { picked = Set(entries.map { $0.url }) }
        }
    }

    func header(_ t: String, _ s: String?) -> some View {
        HStack(spacing: 12) {
            Image(systemName: "arrow.down.to.line").font(.system(size: 18, weight: .bold)).foregroundColor(T.onCyan).frame(width: 40, height: 40).background(RoundedRectangle(cornerRadius: 11).fill(T.cyan))
            VStack(alignment: .leading, spacing: 2) {
                Text(t).font(.system(size: 18, weight: .bold)).lineLimit(2)
                if let s { Text(s).font(.system(size: 12)).foregroundColor(T.muted) }
            }
            Spacer()
            Button { close() } label: { Image(systemName: "xmark").foregroundColor(T.muted) }.buttonStyle(.plain).keyboardShortcut(.cancelAction)
        }
    }

    @ViewBuilder var content: some View {
        switch probe {
        case .none:
            HStack(spacing: 14) { ProgressView().controlSize(.small); Text("Looking at the link…").foregroundColor(T.soft) }.frame(maxWidth: .infinity, minHeight: 120)
        case let .direct(h, u):
            header("File found", h.mime)
            VStack(alignment: .leading, spacing: 4) {
                Text(h.fileName).font(.system(size: 15, weight: .bold)).lineLimit(2)
                Text(h.size > 0 ? fmtSize(h.size) : "Size unknown").font(.system(size: 12)).foregroundColor(T.muted)
                if h.ranges { Text("Fast download: split into up to \(Prefs.shared.connections) parts").font(.system(size: 12)).foregroundColor(T.mint) }
            }.frame(maxWidth: .infinity, alignment: .leading).glass(pad: 16)
            Button {
                store.add(Item(url: u, title: h.fileName, label: fmtSize(h.size), total: h.size, fileName: h.fileName)); added()
            } label: { Label("Download\(h.size > 0 ? " · " + fmtSize(h.size) : "")", systemImage: "arrow.down.to.line").frame(maxWidth: .infinity) }
                .buttonStyle(GradButtonStyle(height: 50)).keyboardShortcut(.defaultAction)
        case let .video(u, title, _, duration, site, options, hasSubs):
            header(title, [site, duration > 0 ? String(format: "%d:%02d", duration / 60, duration % 60) : ""].filter { !$0.isEmpty }.joined(separator: " · "))
            VStack(spacing: 8) {
                ForEach(options, id: \.self) { o in
                    Button { pick = o } label: {
                        HStack(spacing: 12) {
                            Circle().strokeBorder(pick == o ? T.cyan : T.muted, lineWidth: pick == o ? 5 : 2).frame(width: 18, height: 18)
                            Text(o.label).font(.system(size: 14, weight: .bold))
                            Spacer()
                            Text(o.size > 0 ? "≈ \(fmtSize(o.size))" : "").font(.system(size: 12)).foregroundColor(T.muted)
                        }.padding(.horizontal, 14).frame(height: 46)
                        .background(RoundedRectangle(cornerRadius: 11).fill(pick == o ? T.cyan.opacity(0.10) : Color.clear))
                        .overlay(RoundedRectangle(cornerRadius: 11).stroke(pick == o ? T.cyan : T.border)).contentShape(Rectangle())
                    }.buttonStyle(.plain)
                }
            }
            if hasSubs && pick?.audioOnly == false { Switch(label: "Subtitles", sub: "Adds \(Prefs.shared.subsLang) subtitles when available", on: $subs) }
            Switch(label: "Trim a clip", sub: "Save only part of the video", on: $trim)
            if trim {
                HStack(spacing: 12) {
                    Text("From").foregroundColor(T.muted); TextField("0:00", text: $from).frame(width: 80)
                    Text("To").foregroundColor(T.muted); TextField("0:30", text: $to).frame(width: 80)
                }
            }
            Button {
                guard let o = pick else { return }
                store.add(Item(url: u, title: title, site: true, format: o.format, audioOnly: o.audioOnly, subs: subs,
                               trimFrom: trim ? from : nil, trimTo: trim ? to : nil, label: o.audioOnly ? "MP3" : o.label, total: o.size))
                added()
            } label: { Label("Download\((pick?.size ?? 0) > 0 && !trim ? " · ≈ " + fmtSize(pick!.size) : "")", systemImage: "arrow.down.to.line").frame(maxWidth: .infinity) }
                .buttonStyle(GradButtonStyle(height: 50)).keyboardShortcut(.defaultAction).disabled(pick == nil)
        case let .playlist(_, title, entries):
            header(title, "\(entries.count) videos")
            HStack(spacing: 8) {
                ForEach([(0, "Best"), (1080, "1080p"), (720, "720p"), (-1, "MP3")], id: \.0) { v in Pill(text: v.1, selected: plQuality == v.0) { plQuality = v.0 } }
                Spacer()
                Button(picked.count == entries.count ? "Clear all" : "Select all") {
                    picked = picked.count == entries.count ? [] : Set(entries.map { $0.url })
                }.buttonStyle(.plain).foregroundColor(T.cyanText)
            }
            ScrollView {
                VStack(alignment: .leading, spacing: 4) {
                    ForEach(Array(entries.enumerated()), id: \.offset) { i, e in
                        Toggle(isOn: Binding(get: { picked.contains(e.url) }, set: { if $0 { picked.insert(e.url) } else { picked.remove(e.url) } })) {
                            Text("\(i + 1). \(e.title)").lineLimit(1).foregroundColor(T.soft)
                        }.toggleStyle(.checkbox)
                    }
                }.frame(maxWidth: .infinity, alignment: .leading)
            }.frame(height: 260)
            Button {
                let fmt = plQuality > 0 ? "bv*[height<=\(plQuality)]+ba/b[height<=\(plQuality)]/b" : "bv*+ba/b"
                let label = plQuality == -1 ? "MP3" : plQuality == 0 ? "Best" : "\(plQuality)p"
                for (i, e) in entries.enumerated() where picked.contains(e.url) {
                    store.add(Item(url: e.url, title: e.title, site: true, format: fmt, audioOnly: plQuality == -1, label: label, createdAt: Date().addingTimeInterval(Double(i) * 0.001)))
                }
                added()
            } label: { Label("Download \(picked.count) \(picked.count == 1 ? "video" : "videos")", systemImage: "arrow.down.to.line").frame(maxWidth: .infinity) }
                .buttonStyle(GradButtonStyle(height: 50)).disabled(picked.isEmpty)
        case let .failed(msg):
            header("Nothing to save here", nil)
            Text(msg).foregroundColor(T.soft)
            if !ui.sniffed.isEmpty {
                Text("Media files seen on this page").font(.system(size: 14, weight: .bold)).padding(.top, 6)
                ForEach(ui.sniffed, id: \.self) { f in
                    HStack {
                        Text(URL(string: f)?.lastPathComponent ?? f).lineLimit(1).foregroundColor(T.soft)
                        Spacer()
                        Button("Save") { store.add(Item(url: f, title: URL(string: f)?.lastPathComponent ?? "video")); added() }.buttonStyle(GhostButtonStyle())
                    }
                }
            }
            Button("Close") { close() }.buttonStyle(GhostButtonStyle())
        }
    }
}
