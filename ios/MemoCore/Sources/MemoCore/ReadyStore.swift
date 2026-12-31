import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

/// Where the ready texts are read from: the files that come with the app, and on top of them what
/// memostage.com has changed since. index.json names every file with its SHA-256, so only changed
/// files are downloaded, and nothing is used before all of them are there and can be read. Without a
/// connection, or when anything is wrong, the texts stay as they are.
public final class ReadyStore: @unchecked Sendable {
    static let largestFile = 8 << 20
    private static let indexName = "index.json"
    private static let format = 1

    /// Gets a file of the site by its path.
    public typealias Site = (String) async throws -> Data

    public enum Failure: Error {
        case badIndex, wrongFile(String), notComplete
    }

    struct Index: Decodable {
        let format: Int
        /// When the site last changed, in seconds.
        let made: Int
        let files: [String: String]

        init(_ data: Data) throws {
            self = try JSONDecoder().decode(Index.self, from: data)
            let path = JRegex("[a-z]{2}/(catalog\\.json|speeches\\.json|(plays|scenes)/[a-z0-9-]+\\.txt)")
            let hash = JRegex("[0-9a-f]{64}")
            guard format == ReadyStore.format, files.allSatisfy({ path.isMatch($0.key) && hash.isMatch($0.value) }) else {
                throw Failure.badIndex
            }
        }
    }

    private let app: URL
    private let folder: URL
    private let hash: (Data) -> String
    private let own: Index
    private let lock = NSLock()
    private var current: Index
    private var next: Index?

    /// `app` holds the files that come with the app; `folder` is for the downloaded ones.
    public init(app: URL, folder: URL, hash: @escaping (Data) -> String = ReadyStore.sha256) throws {
        self.app = app
        self.folder = folder
        self.hash = hash
        let own = try Index(Data(contentsOf: app.appendingPathComponent(Self.indexName)))
        self.own = own
        current = own
        // What was downloaded earlier counts when it is newer than what came with the app and still complete.
        var saved = try? Index(Data(contentsOf: folder.appendingPathComponent(Self.indexName)))
        if let index = saved, index.made <= own.made || !missing(index).isEmpty {
            saved = nil
        }
        current = saved ?? own
        clean(saved)
    }

    /// One complete set of texts. It stays readable until the app starts again, also after an update.
    public func texts(_ language: ScriptLanguage) throws -> ReadyTexts {
        try texts(language, lock.withLock { current })
    }

    private func texts(_ language: ScriptLanguage, _ index: Index) throws -> ReadyTexts {
        let app = app, folder = folder, own = own.files
        return try ReadyTexts(language: language) { path in
            guard let hash = index.files[path] else {
                throw Failure.wrongFile(path)
            }
            return try Data(contentsOf: own[path] == hash ? app.appendingPathComponent(path)
                : folder.appendingPathComponent(hash))
        }
    }

    /// Starts using texts that were downloaded meanwhile. True when there were any.
    public func adopt() -> Bool {
        lock.withLock {
            guard let index = next else {
                return false
            }
            current = index
            next = nil
            return true
        }
    }

    /// Downloads what is new. The texts in use only change with the next `adopt`.
    @discardableResult
    public func refresh(_ site: Site) async throws -> Bool {
        let data = try await site(Self.indexName)
        let index = try Index(data)
        guard index.made > lock.withLock({ (next ?? current).made }) else {
            return false
        }
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var place = folder
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? place.setResourceValues(values)
        for (path, expected) in missing(index) {
            let content = try await site(path)
            guard content.count <= Self.largestFile, hash(content) == expected else {
                throw Failure.wrongFile(path)
            }
            try content.write(to: folder.appendingPathComponent(expected), options: .atomic)
        }
        let paths = Set(index.files.keys)
        for language in ReadyTexts.languages {
            guard try texts(language, index).isComplete(paths) else {
                throw Failure.notComplete
            }
        }
        try data.write(to: folder.appendingPathComponent(Self.indexName), options: .atomic)
        lock.withLock { next = index }
        return true
    }

    /// The files of an index that are neither in the app nor downloaded.
    private func missing(_ index: Index) -> [String: String] {
        index.files.filter { path, hash in
            own.files[path] != hash && !FileManager.default.fileExists(atPath: folder.appendingPathComponent(hash).path)
        }
    }

    /// Deletes what the texts in use do not need. Files of an unfinished download stay for a week, so
    /// that it can go on where it stopped.
    private func clean(_ index: Index?) {
        let used = Set(index.map { Array($0.files.values) + [Self.indexName] } ?? [])
        let files = (try? FileManager.default.contentsOfDirectory(
            at: folder, includingPropertiesForKeys: [.contentModificationDateKey])) ?? []
        for file in files where !used.contains(file.lastPathComponent) {
            let changed = (try? file.resourceValues(forKeys: [.contentModificationDateKey]))?.contentModificationDate
            let recent = changed.map { -$0.timeIntervalSinceNow < 7 * 24 * 60 * 60 } ?? false
            if !recent || file.lastPathComponent.count != 64 {
                try? FileManager.default.removeItem(at: file)
            }
        }
    }

    public static func sha256(_ data: Data) -> String {
        #if canImport(CryptoKit)
        return SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
        #else
        return ""
        #endif
    }
}
