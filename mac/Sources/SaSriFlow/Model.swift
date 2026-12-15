import Foundation
import AppKit
import Network

enum Status: String, Codable { case queued, running, paused, waiting, done, failed }

struct Part: Codable { var start: Int64; var end: Int64; var done: Int64 }

struct Item: Codable, Identifiable, Equatable {
    var id = UUID().uuidString
    var url: String
    var title: String
    var site = false
    var format: String? = nil
    var audioOnly = false
    var subs = false
    var trimFrom: String? = nil
    var trimTo: String? = nil
    var label = ""
    var status: Status = .queued
    var progress: Double = 0
    var done: Int64 = 0
    var total: Int64 = 0
    var speed: Int64 = 0
    var eta: Int64 = -1
    var fileName: String? = nil
    var path: String? = nil
    var error: String? = nil
    var parts: [Part] = []
    var createdAt = Date()
    var finishedAt: Date? = nil

    static func == (a: Item, b: Item) -> Bool { a.id == b.id && a.status == b.status && a.progress == b.progress && a.error == b.error && a.speed == b.speed }

    var kind: String { Item.kindOf(fileName ?? title) }
    static func kindOf(_ name: String) -> String {
        let ext = (name as NSString).pathExtension.lowercased()
        switch ext {
        case "mp4", "mkv", "webm", "mov", "m4v": return "video"
        case "mp3", "m4a", "opus", "flac", "wav", "aac": return "music"
        case "jpg", "jpeg", "png", "gif", "webp", "heic": return "image"
        case "dmg", "pkg", "app", "apk", "exe": return "app"
        case "zip", "rar", "7z", "tar", "gz", "iso": return "archive"
        case "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "epub", "pages", "key", "numbers": return "document"
        default: return "file"
        }
    }
}

/** Settings, stored in UserDefaults. */
final class Prefs: ObservableObject {
    static let shared = Prefs()
    private let d = UserDefaults.standard
    @Published var maxFiles: Int { didSet { d.set(maxFiles, forKey: "maxFiles") } }
    @Published var connections: Int { didSet { d.set(connections, forKey: "connections") } }
    @Published var quality: Int { didSet { d.set(quality, forKey: "quality") } }
    @Published var autoPaste: Bool { didSet { d.set(autoPaste, forKey: "autoPaste") } }
    @Published var adBlock: Bool { didSet { d.set(adBlock, forKey: "adBlock") } }
    @Published var subsLang: String { didSet { d.set(subsLang, forKey: "subsLang") } }
    @Published var speedLimitMB: Int { didSet { d.set(speedLimitMB, forKey: "speedLimitMB") } }
    @Published var folder: String { didSet { d.set(folder, forKey: "folder") } }
    init() {
        d.register(defaults: ["maxFiles": 3, "connections": 16, "quality": 1080, "autoPaste": true, "adBlock": true, "subsLang": "en", "speedLimitMB": 0,
                              "folder": (FileManager.default.urls(for: .downloadsDirectory, in: .userDomainMask).first!.appendingPathComponent("SaSri").path)])
        maxFiles = d.integer(forKey: "maxFiles"); connections = d.integer(forKey: "connections"); quality = d.integer(forKey: "quality")
        autoPaste = d.bool(forKey: "autoPaste"); adBlock = d.bool(forKey: "adBlock"); subsLang = d.string(forKey: "subsLang") ?? "en"
        speedLimitMB = d.integer(forKey: "speedLimitMB"); folder = d.string(forKey: "folder") ?? ""
    }
    var folderURL: URL {
        let u = URL(fileURLWithPath: folder)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }
}

@MainActor
final class Store: ObservableObject {
    static let shared = Store()
    @Published var items: [Item] = []
    @Published var online = true
    private var tasks: [String: Task<Void, Never>] = [:]
    private let file: URL
    private var lastSave = Date.distantPast
    private let monitor = NWPathMonitor()

    init() {
        let dir = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!.appendingPathComponent("SaSri Flow")
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        file = dir.appendingPathComponent("downloads.json")
        if let data = try? Data(contentsOf: file), let list = try? JSONDecoder().decode([Item].self, from: data) {
            items = list.map { var i = $0; if i.status == .running || i.status == .waiting { i.status = .queued }; return i }
        }
        monitor.pathUpdateHandler = { path in
            Task { @MainActor in
                let was = Store.shared.online
                Store.shared.online = path.status == .satisfied
                if !was && Store.shared.online { Store.shared.requeueWaiting() }
            }
        }
        monitor.start(queue: DispatchQueue(label: "net"))
        DispatchQueue.main.asyncAfter(deadline: .now() + 1) { self.schedule() }
    }

    static var workRoot: URL {
        let u = FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!.appendingPathComponent("SaSri Flow/work")
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }
    static func workDir(_ id: String) -> URL {
        let u = workRoot.appendingPathComponent(id)
        try? FileManager.default.createDirectory(at: u, withIntermediateDirectories: true)
        return u
    }

    func get(_ id: String) -> Item? { items.first { $0.id == id } }

    func update(_ id: String, force: Bool = false, _ f: (inout Item) -> Void) {
        guard let i = items.firstIndex(where: { $0.id == id }) else { return }
        f(&items[i])
        if force || Date().timeIntervalSince(lastSave) > 2 { save() }
    }

    func save() {
        lastSave = Date()
        if let data = try? JSONEncoder().encode(items) { try? data.write(to: file, options: .atomic) }
    }

    func add(_ item: Item) { items.insert(item, at: 0); save(); schedule() }

    func pause(_ id: String) {
        update(id, force: true) { $0.status = .paused; $0.speed = 0 }
        if get(id)?.site == true { Ytdlp.stop(id) }
        tasks[id]?.cancel(); tasks[id] = nil
        schedule()
    }

    func resume(_ id: String) { update(id, force: true) { $0.status = .queued; $0.error = nil }; schedule() }

    func remove(_ id: String, deleteFile: Bool) {
        guard let it = get(id) else { return }
        if it.site { Ytdlp.stop(id) }
        tasks[id]?.cancel(); tasks[id] = nil
        try? FileManager.default.removeItem(at: Store.workRoot.appendingPathComponent(id))
        if deleteFile, let p = it.path { try? FileManager.default.trashItem(at: URL(fileURLWithPath: p), resultingItemURL: nil) }
        items.removeAll { $0.id == id }
        save(); schedule()
    }

    func requeueWaiting() {
        for w in items where w.status == .waiting { update(w.id) { $0.status = .queued; $0.error = nil } }
        schedule()
    }

    func schedule() {
        let running = items.filter { $0.status == .running }.count
        let free = Prefs.shared.maxFiles - running
        guard free > 0 else { return }
        let queued = items.filter { $0.status == .queued }.sorted { $0.createdAt < $1.createdAt }.prefix(free)
        guard !queued.isEmpty else { return }
        if !online { for q in queued { update(q.id) { $0.status = .waiting; $0.error = "Waiting for internet" } }; return }
        for q in queued {
            update(q.id, force: true) { $0.status = .running; $0.error = nil }
            let id = q.id, site = q.site
            tasks[id] = Task {
                do {
                    if site { try await Ytdlp.download(id) } else { try await HttpEngine.download(id) }
                } catch is CancellationError {
                } catch {
                    if let cur = self.get(id), cur.status == .running {
                        let off = !self.online
                        self.update(id, force: true) {
                            $0.status = off ? .waiting : .failed; $0.speed = 0
                            $0.error = off ? "Waiting for internet" : String(error.localizedDescription.prefix(160))
                        }
                    }
                }
                self.tasks[id] = nil
                self.schedule()
            }
        }
    }

    /** Move a finished file into the downloads folder, without overwriting. */
    func finish(_ src: URL, name: String) throws -> URL {
        let fm = FileManager.default
        var dest = Prefs.shared.folderURL.appendingPathComponent(name)
        let base = (name as NSString).deletingPathExtension, ext = (name as NSString).pathExtension
        var n = 2
        while fm.fileExists(atPath: dest.path) {
            dest = Prefs.shared.folderURL.appendingPathComponent(ext.isEmpty ? "\(base) (\(n))" : "\(base) (\(n)).\(ext)"); n += 1
        }
        try fm.moveItem(at: src, to: dest)
        return dest
    }
}

func fmtSize(_ b: Int64) -> String {
    if b <= 0 { return "—" }
    return ByteCountFormatter.string(fromByteCount: b, countStyle: .file)
}
func fmtSpeed(_ b: Int64) -> String { b <= 0 ? "" : fmtSize(b) + "/s" }
func fmtEta(_ s: Int64) -> String {
    if s < 0 { return "" }
    if s < 60 { return "\(s) s left" }
    if s < 3600 { return "\(s / 60) min \(s % 60) s left" }
    return "\(s / 3600) h \((s % 3600) / 60) min left"
}
