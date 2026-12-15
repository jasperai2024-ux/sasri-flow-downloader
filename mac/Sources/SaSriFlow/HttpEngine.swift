import Foundation

let userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.0 Safari/605.1.15"

struct Head { var fileName: String; var mime: String; var size: Int64; var ranges: Bool; var isPage: Bool }

enum HttpEngine {
    static func head(_ url: URL) async throws -> Head {
        var r = URLRequest(url: url, timeoutInterval: 20)
        r.setValue("bytes=0-0", forHTTPHeaderField: "Range")
        r.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        let (_, resp) = try await URLSession.shared.data(for: r)
        guard let h = resp as? HTTPURLResponse else { throw URLError(.badServerResponse) }
        guard (200..<300).contains(h.statusCode) else { throw NSError(domain: "SaSri", code: h.statusCode, userInfo: [NSLocalizedDescriptionKey: "Server answered \(h.statusCode)"]) }
        let mime = (h.value(forHTTPHeaderField: "Content-Type") ?? "application/octet-stream").components(separatedBy: ";")[0].trimmingCharacters(in: .whitespaces)
        var size: Int64 = -1
        var ranges = false
        if h.statusCode == 206, let cr = h.value(forHTTPHeaderField: "Content-Range"), let t = cr.components(separatedBy: "/").last, let n = Int64(t) { size = n; ranges = true }
        else if h.expectedContentLength > 0 { size = h.expectedContentLength }
        var name = h.suggestedFilename ?? ""
        if name.isEmpty || name == "Unknown" { name = (h.url ?? url).lastPathComponent.removingPercentEncoding ?? "download" }
        if name.isEmpty || name == "/" { name = "download" }
        name = name.replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: ":", with: "_")
        return Head(fileName: String(name.prefix(120)), mime: mime, size: size, ranges: ranges, isPage: mime.contains("html"))
    }

    @MainActor
    static func download(_ id: String) async throws {
        let store = Store.shared
        guard var item = store.get(id), let url = URL(string: item.url) else { return }
        let dir = Store.workDir(id)
        if item.parts.isEmpty || item.fileName == nil {
            let h = try await head(url)
            let n = h.ranges && h.size > 2_000_000 ? max(1, min(Prefs.shared.connections, Int(h.size / 1_000_000))) : 1
            var parts: [Part] = []
            if h.ranges && h.size > 0 {
                let chunk = h.size / Int64(n)
                for i in 0..<n { parts.append(Part(start: Int64(i) * chunk, end: i == n - 1 ? h.size - 1 : Int64(i + 1) * chunk - 1, done: 0)) }
            } else { parts = [Part(start: 0, end: -1, done: 0)] }
            store.update(id, force: true) {
                $0.fileName = h.fileName; $0.total = h.size; $0.parts = parts
                if $0.title.isEmpty || $0.title == $0.url { $0.title = h.fileName }
            }
            item = store.get(id)!
        }
        let file = dir.appendingPathComponent("data.bin")
        if !FileManager.default.fileExists(atPath: file.path) { FileManager.default.createFile(atPath: file.path, contents: nil) }
        let loader = try Loader(url: url, parts: item.parts, file: file, limitMB: Prefs.shared.speedLimitMB)
        let total = item.total
        let ticker = Task { @MainActor in
            var last = loader.snapshot().reduce(0) { $0 + $1.done }
            var lastT = Date(); var avg = 0.0
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 500_000_000)
                let snap = loader.snapshot()
                let got = snap.reduce(0) { $0 + $1.done }
                let now = Date()
                let inst = Double(got - last) / max(0.001, now.timeIntervalSince(lastT))
                avg = avg == 0 ? inst : avg * 0.7 + inst * 0.3
                last = got; lastT = now
                store.update(id) {
                    $0.done = got; $0.speed = Int64(avg); $0.parts = snap
                    $0.progress = total > 0 ? Double(got) / Double(total) : 0
                    $0.eta = total > 0 && avg > 1 ? Int64(Double(total - got) / avg) : -1
                }
            }
        }
        defer { ticker.cancel(); store.update(id, force: true) { $0.parts = loader.snapshot() } }
        try await withTaskCancellationHandler {
            try await loader.run()
        } onCancel: {
            loader.cancel()
        }
        ticker.cancel()
        let snap = loader.snapshot()
        let got = snap.reduce(0) { $0 + $1.done }
        let dest = try store.finish(file, name: store.get(id)?.fileName ?? "download")
        try? FileManager.default.removeItem(at: dir)
        store.update(id, force: true) {
            $0.status = .done; $0.path = dest.path; $0.fileName = dest.lastPathComponent; $0.progress = 1; $0.done = got
            if $0.total <= 0 { $0.total = got }
            $0.speed = 0; $0.eta = -1; $0.parts = []; $0.finishedAt = Date()
        }
    }
}

/** Downloads all parts of one file at the same time and writes each straight into place. */
final class Loader: NSObject, URLSessionDataDelegate {
    private let url: URL
    private var parts: [Part]
    private let fh: FileHandle
    private let lock = NSLock()
    private var session: URLSession!
    private var taskPart: [Int: Int] = [:]
    private var attempts: [Int: Int] = [:]
    private var remaining = 0
    private var cont: CheckedContinuation<Void, Error>?
    private var finished = false
    private let limit: Int64
    private var windowStart = Date(); private var windowBytes: Int64 = 0

    init(url: URL, parts: [Part], file: URL, limitMB: Int) throws {
        self.url = url; self.parts = parts
        self.fh = try FileHandle(forWritingTo: file)
        self.limit = Int64(limitMB) * 1_048_576
        super.init()
        let q = OperationQueue(); q.maxConcurrentOperationCount = 1
        let cfg = URLSessionConfiguration.default
        cfg.httpMaximumConnectionsPerHost = 32
        cfg.timeoutIntervalForRequest = 40
        session = URLSession(configuration: cfg, delegate: self, delegateQueue: q)
    }

    func snapshot() -> [Part] { lock.lock(); defer { lock.unlock() }; return parts }

    func run() async throws {
        try await withCheckedThrowingContinuation { (c: CheckedContinuation<Void, Error>) in
            lock.lock()
            cont = c
            let todo = parts.indices.filter { parts[$0].end < 0 || parts[$0].start + parts[$0].done <= parts[$0].end }
            remaining = todo.count
            lock.unlock()
            if todo.isEmpty { finish(nil); return }
            for i in todo { start(i) }
        }
    }

    private func start(_ i: Int) {
        lock.lock(); let p = parts[i]; let single = parts.count == 1; lock.unlock()
        var r = URLRequest(url: url)
        r.setValue(userAgent, forHTTPHeaderField: "User-Agent")
        let from = p.start + p.done
        if !single && p.end >= 0 { r.setValue("bytes=\(from)-\(p.end)", forHTTPHeaderField: "Range") }
        else if from > 0 { r.setValue("bytes=\(from)-", forHTTPHeaderField: "Range") }
        let t = session.dataTask(with: r)
        lock.lock(); taskPart[t.taskIdentifier] = i; lock.unlock()
        t.resume()
    }

    func cancel() { finish(CancellationError()); session.invalidateAndCancel() }

    private func finish(_ e: Error?) {
        lock.lock()
        if finished { lock.unlock(); return }
        finished = true
        let c = cont; cont = nil
        lock.unlock()
        try? fh.synchronize(); try? fh.close()
        if let e { c?.resume(throwing: e) } else { c?.resume() }
        if e == nil { session.finishTasksAndInvalidate() }
    }

    func urlSession(_ s: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse, completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        guard let h = response as? HTTPURLResponse, (200..<300).contains(h.statusCode) else { completionHandler(.cancel); return }
        lock.lock()
        if let i = taskPart[dataTask.taskIdentifier], parts[i].done > 0, h.statusCode != 206 { parts[i].done = 0 }
        lock.unlock()
        completionHandler(.allow)
    }

    func urlSession(_ s: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        lock.lock()
        guard !finished, let i = taskPart[dataTask.taskIdentifier] else { lock.unlock(); return }
        let off = UInt64(parts[i].start + parts[i].done)
        parts[i].done += Int64(data.count)
        lock.unlock()
        do { try fh.seek(toOffset: off); try fh.write(contentsOf: data) } catch { finish(error); return }
        if limit > 0 {
            windowBytes += Int64(data.count)
            let el = Date().timeIntervalSince(windowStart)
            if el >= 1 { windowStart = Date(); windowBytes = 0 }
            else if windowBytes > limit { Thread.sleep(forTimeInterval: 1 - el); windowStart = Date(); windowBytes = 0 }
        }
    }

    func urlSession(_ s: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        lock.lock()
        guard !finished, let i = taskPart.removeValue(forKey: task.taskIdentifier) else { lock.unlock(); return }
        let status = (task.response as? HTTPURLResponse)?.statusCode ?? 0
        let failed = error != nil || !(200..<300).contains(status)
        let a = (attempts[i] ?? 0) + 1
        if failed { attempts[i] = a }
        lock.unlock()
        if failed {
            if a <= 4 {
                DispatchQueue.global().asyncAfter(deadline: .now() + Double(a) * 1.5) { [weak self] in self?.start(i) }
            } else {
                finish(error ?? NSError(domain: "SaSri", code: status, userInfo: [NSLocalizedDescriptionKey: "Server answered \(status)"]))
            }
            return
        }
        lock.lock(); remaining -= 1; let left = remaining; lock.unlock()
        if left == 0 { finish(nil) }
    }
}
