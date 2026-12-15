import Foundation

struct QualityOption: Hashable { var label: String; var format: String?; var audioOnly: Bool; var size: Int64; var height: Int }
struct Entry: Hashable { var title: String; var url: String }

enum Probe {
    case direct(Head, String)
    case video(url: String, title: String, thumb: String?, duration: Int, site: String, options: [QualityOption], hasSubs: Bool)
    case playlist(url: String, title: String, entries: [Entry])
    case failed(String)
}

/** Runs the bundled yt-dlp and ffmpeg tools. */
enum Ytdlp {
    private static var running: [String: Process] = [:]
    private static let lock = NSLock()

    static var binDir: URL {
        FileManager.default.urls(for: .applicationSupportDirectory, in: .userDomainMask).first!.appendingPathComponent("SaSri Flow/bin")
    }
    static var ytdlp: URL { binDir.appendingPathComponent("yt-dlp") }
    static var ffmpeg: URL { binDir.appendingPathComponent("ffmpeg") }

    /** Copy the tools out of the app, make them runnable, and clear the download quarantine flag. */
    static func install() {
        let fm = FileManager.default
        try? fm.createDirectory(at: binDir, withIntermediateDirectories: true)
        guard let res = Bundle.main.resourceURL?.appendingPathComponent("bin") else { return }
        let stamp = binDir.appendingPathComponent(".version")
        let version = (Bundle.main.infoDictionary?["CFBundleVersion"] as? String) ?? "0"
        if (try? String(contentsOf: stamp)) == version, fm.fileExists(atPath: ytdlp.path) { return }
        for name in ["yt-dlp", "ffmpeg", "ffprobe"] {
            let src = res.appendingPathComponent(name), dst = binDir.appendingPathComponent(name)
            guard fm.fileExists(atPath: src.path) else { continue }
            try? fm.removeItem(at: dst)
            try? fm.copyItem(at: src, to: dst)
            try? fm.setAttributes([.posixPermissions: 0o755], ofItemAtPath: dst.path)
            let x = Process(); x.executableURL = URL(fileURLWithPath: "/usr/bin/xattr"); x.arguments = ["-cr", dst.path]
            try? x.run(); x.waitUntilExit()
        }
        try? version.write(to: stamp, atomically: true, encoding: .utf8)
    }

    /** Run yt-dlp, streaming each output line. Returns all of standard output. */
    static func run(_ args: [String], id: String? = nil, line: ((String) -> Void)? = nil) async throws -> String {
        try await withCheckedThrowingContinuation { (c: CheckedContinuation<String, Error>) in
            let p = Process()
            p.executableURL = ytdlp
            p.arguments = ["--ffmpeg-location", ffmpeg.path, "--no-warnings"] + args
            var env = ProcessInfo.processInfo.environment; env["PYTHONUNBUFFERED"] = "1"; p.environment = env
            let out = Pipe(), err = Pipe()
            p.standardOutput = out; p.standardError = err
            var all = Data(), errData = Data(), buf = ""
            let q = DispatchQueue(label: "ytdlp")
            out.fileHandleForReading.readabilityHandler = { h in
                let d = h.availableData
                q.sync {
                    all.append(d)
                    if let line, let s = String(data: d, encoding: .utf8) {
                        buf += s
                        while let r = buf.firstIndex(where: { $0 == "\n" || $0 == "\r" }) {
                            let l = String(buf[..<r]); buf = String(buf[buf.index(after: r)...])
                            if !l.isEmpty { line(l) }
                        }
                    }
                }
            }
            err.fileHandleForReading.readabilityHandler = { h in let d = h.availableData; q.sync { errData.append(d) } }
            p.terminationHandler = { proc in
                out.fileHandleForReading.readabilityHandler = nil; err.fileHandleForReading.readabilityHandler = nil
                let rest = out.fileHandleForReading.readDataToEndOfFile(); let erest = err.fileHandleForReading.readDataToEndOfFile()
                q.sync { all.append(rest); errData.append(erest) }
                if let id { lock.lock(); running[id] = nil; lock.unlock() }
                if proc.terminationStatus == 0 { c.resume(returning: String(decoding: all, as: UTF8.self)) }
                else if proc.terminationReason == .uncaughtSignal { c.resume(throwing: CancellationError()) }
                else { c.resume(throwing: NSError(domain: "yt-dlp", code: Int(proc.terminationStatus), userInfo: [NSLocalizedDescriptionKey: friendly(String(decoding: errData, as: UTF8.self))])) }
            }
            do {
                try p.run()
                if let id { lock.lock(); running[id] = p; lock.unlock() }
            } catch { c.resume(throwing: NSError(domain: "yt-dlp", code: -1, userInfo: [NSLocalizedDescriptionKey: "The video engine is missing. Please reinstall SaSri."])) }
        }
    }

    static func stop(_ id: String) { lock.lock(); let p = running[id]; lock.unlock(); p?.interrupt(); p?.terminate() }

    static func friendly(_ m: String) -> String {
        if m.contains("Unsupported URL") { return "No video or file found at this link." }
        if m.localizedCaseInsensitiveContains("private") || m.localizedCaseInsensitiveContains("sign in") || m.localizedCaseInsensitiveContains("login") { return "This video is private or needs a sign-in." }
        if m.contains("DRM") { return "This video is copy-protected (DRM) and can't be saved." }
        if let l = m.split(separator: "\n").last(where: { $0.contains("ERROR") }) { return String(l.replacingOccurrences(of: "ERROR:", with: "").trimmingCharacters(in: .whitespaces).prefix(160)) }
        return "Couldn't read this link."
    }

    private static let fileExt = try! NSRegularExpression(pattern: "\\.(mp4|m4v|mkv|webm|mov|mp3|m4a|aac|flac|wav|ogg|opus|zip|rar|7z|apk|pdf|iso|exe|dmg|pkg|jpg|jpeg|png|gif|epub|docx?|xlsx?|pptx?|torrent)$", options: .caseInsensitive)

    static func probe(_ raw: String) async -> Probe {
        let s = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let url = URL(string: s), url.scheme?.hasPrefix("http") == true else { return .failed("That doesn't look like a web link.") }
        let path = url.path
        if fileExt.firstMatch(in: path, range: NSRange(path.startIndex..., in: path)) != nil, let h = try? await HttpEngine.head(url) { return .direct(h, s) }
        if let h = try? await HttpEngine.head(url), !h.isPage { return .direct(h, s) }
        do {
            let out = try await run(["-J", "--flat-playlist", s])
            guard let start = out.firstIndex(of: "{"), let data = String(out[start...]).data(using: .utf8),
                  let j = try JSONSerialization.jsonObject(with: data) as? [String: Any] else { return .failed("Couldn't read this link.") }
            if (j["_type"] as? String) == "playlist" {
                let es = (j["entries"] as? [[String: Any]] ?? []).compactMap { e -> Entry? in
                    let u = (e["url"] as? String) ?? (e["webpage_url"] as? String) ?? ""
                    return u.isEmpty ? nil : Entry(title: (e["title"] as? String) ?? "Video", url: u)
                }
                return .playlist(url: s, title: (j["title"] as? String) ?? "Playlist", entries: Array(es.prefix(1000)))
            }
            return video(s, j)
        } catch { return .failed(error.localizedDescription) }
    }

    private static func video(_ url: String, _ j: [String: Any]) -> Probe {
        var bestAudio: Int64 = 0
        var byHeight: [Int: Int64] = [:]
        for f in j["formats"] as? [[String: Any]] ?? [] {
            let size = (f["filesize"] as? NSNumber)?.int64Value ?? (f["filesize_approx"] as? NSNumber)?.int64Value ?? 0
            let v = f["vcodec"] as? String ?? "none", a = f["acodec"] as? String ?? "none"
            let h = (f["height"] as? NSNumber)?.intValue ?? 0
            if v == "none" && a != "none" { bestAudio = max(bestAudio, size) }
            if v != "none" && h > 0 { byHeight[h] = max(byHeight[h] ?? 0, size) }
        }
        var opts: [QualityOption] = []
        for s in [2160, 1440, 1080, 720, 480, 360] {
            guard let m = byHeight.keys.filter({ $0 >= Int(Double(s) * 0.8) && $0 <= s }).max() else { continue }
            let label = s == 2160 ? "4K · 2160p" : s == 1440 ? "2K · 1440p" : "\(s)p"
            opts.append(QualityOption(label: label, format: "bv*[height<=\(s)]+ba/b[height<=\(s)]/b", audioOnly: false, size: (byHeight[m] ?? 0) + bestAudio, height: s))
        }
        if opts.isEmpty { opts.append(QualityOption(label: "Best quality", format: "bv*+ba/b", audioOnly: false, size: 0, height: 0)) }
        opts.append(QualityOption(label: "Sound only · MP3", format: "ba/b", audioOnly: true, size: bestAudio, height: -1))
        let subs = ((j["subtitles"] as? [String: Any])?.isEmpty == false) || ((j["automatic_captions"] as? [String: Any])?.isEmpty == false)
        return .video(url: url, title: (j["title"] as? String) ?? "Video", thumb: j["thumbnail"] as? String,
                      duration: (j["duration"] as? NSNumber)?.intValue ?? 0, site: (j["extractor_key"] as? String) ?? "", options: opts, hasSubs: subs)
    }

    private static let progressRe = try! NSRegularExpression(pattern: "\\[download\\]\\s+([\\d.]+)%\\s+of\\s+~?\\s*([\\d.]+)([KMG]i?B)(?:\\s+at\\s+([\\d.]+)([KMG]i?B)/s)?(?:\\s+ETA\\s+([\\d:]+))?")

    private static func bytes(_ v: String, _ u: String) -> Int64 {
        let n = Double(v) ?? 0
        switch u.first { case "K": return Int64(n * 1024); case "M": return Int64(n * 1_048_576); case "G": return Int64(n * 1_073_741_824); default: return Int64(n) }
    }

    @MainActor
    static func download(_ id: String) async throws {
        let store = Store.shared
        guard let item = store.get(id) else { return }
        let dir = Store.workDir(id)
        var args = ["-o", dir.appendingPathComponent("%(title).90B.%(ext)s").path, "--no-playlist", "--no-mtime", "--newline", "-N", "\(min(8, Prefs.shared.connections))"]
        if Prefs.shared.speedLimitMB > 0 { args += ["-r", "\(Prefs.shared.speedLimitMB)M"] }
        if item.audioOnly { args += ["-f", "ba/b", "-x", "--audio-format", "mp3", "--audio-quality", "0", "--embed-metadata"] }
        else {
            args += ["-f", item.format ?? "bv*+ba/b", "--merge-output-format", "mp4"]
            if item.subs { args += ["--write-subs", "--write-auto-subs", "--sub-langs", "\(Prefs.shared.subsLang).*", "--embed-subs"] }
        }
        if let a = item.trimFrom, let b = item.trimTo, !a.isEmpty, !b.isEmpty { args += ["--download-sections", "*\(a)-\(b)", "--force-keyframes-at-cuts"] }
        args.append(item.url)
        var last = Date.distantPast
        _ = try await run(args, id: id) { l in
            let finishing = l.contains("[Merger]") || l.contains("[ExtractAudio]") || l.contains("[FixupM3u8]")
            guard let m = progressRe.firstMatch(in: l, range: NSRange(l.startIndex..., in: l)) else {
                if finishing { Task { @MainActor in store.update(id) { $0.error = "Finishing…" } } }
                return
            }
            if Date().timeIntervalSince(last) < 0.4 { return }
            last = Date()
            func g(_ i: Int) -> String? { Range(m.range(at: i), in: l).map { String(l[$0]) } }
            let pct = (Double(g(1) ?? "0") ?? 0) / 100
            let total = bytes(g(2) ?? "0", g(3) ?? "B")
            let speed = g(4).map { bytes($0, g(5) ?? "B") } ?? 0
            var eta: Int64 = -1
            if let e = g(6) { eta = e.split(separator: ":").reduce(0) { $0 * 60 + (Int64($1) ?? 0) } }
            Task { @MainActor in
                store.update(id) { $0.progress = pct; $0.total = total; $0.done = Int64(Double(total) * pct); $0.speed = speed; $0.eta = eta; $0.error = nil }
            }
        }
        let files = (try? FileManager.default.contentsOfDirectory(at: dir, includingPropertiesForKeys: [.fileSizeKey])) ?? []
        guard let out = files.filter({ !["part", "ytdl", "vtt", "srt", "json"].contains($0.pathExtension) })
            .max(by: { ((try? $0.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) < ((try? $1.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0) })
        else { throw NSError(domain: "SaSri", code: 1, userInfo: [NSLocalizedDescriptionKey: "Nothing was downloaded"]) }
        let size = Int64((try? out.resourceValues(forKeys: [.fileSizeKey]).fileSize) ?? 0)
        let dest = try store.finish(out, name: out.lastPathComponent)
        try? FileManager.default.removeItem(at: dir)
        store.update(id, force: true) {
            $0.status = .done; $0.path = dest.path; $0.fileName = dest.lastPathComponent; $0.progress = 1
            $0.done = size; $0.total = size; $0.speed = 0; $0.eta = -1; $0.error = nil; $0.finishedAt = Date()
        }
    }
}
