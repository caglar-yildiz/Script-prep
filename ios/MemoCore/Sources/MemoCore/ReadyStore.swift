import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

/// The ready texts of memostage.com. None of them come with the app: the lists of a language are
/// downloaded when the app opens, and the text of a play or a scene when someone opens it. All of it
/// stays on the phone, so what was opened once also works without a connection. index.json names
/// every file with its SHA-256: a file is only downloaded when it changed, and only used when it is
/// the one of the index.
public final class ReadyStore: @unchecked Sendable {
    static let largestFile = 8 << 20
    private static let indexName = "index.json"
    private static let format = 1

    /// Gets a file of the site by its path.
    public typealias Site = (String) async throws -> Data

    public enum Failure: Error {
        case badIndex, wrongFile(String), notComplete, noLists
    }

    /// What the site has: the hash of every file by its path.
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

    private let folder: URL
    private let hash: (Data) -> String
    private let lock = NSLock()
    /// Nil until the first download.
    private var current: Index?
    private var next: Index?

    /// `folder` is where the downloaded files are kept.
    public init(folder: URL, hash: @escaping (Data) -> String = ReadyStore.sha256) {
        self.folder = folder
        self.hash = hash
        current = try? Index(Data(contentsOf: folder.appendingPathComponent(Self.indexName)))
        clean()
    }

    /// Deletes what the texts in use do not have any more.
    private func clean() {
        let used = Set(current.map { Array($0.files.values) + [Self.indexName] } ?? [])
        let files = (try? FileManager.default.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil)) ?? []
        for file in files where !used.contains(file.lastPathComponent) {
            try? FileManager.default.removeItem(at: file)
        }
    }

    /// The lists of a language, or nil while they are not on the phone.
    public func texts(_ language: ScriptLanguage) -> ReadyTexts? {
        guard let index = lock.withLock({ current }), hasLists(language, index) else {
            return nil
        }
        if let texts = try? read(language, index) {
            return texts
        }
        // A damaged file: without it the lists are downloaded again.
        for path in Self.lists(language) {
            file(path, index).map { try? FileManager.default.removeItem(at: $0) }
        }
        return nil
    }

    /// Whether the text of a play or a scene is on the phone.
    public func has(_ path: String) -> Bool {
        lock.withLock({ current }).map { has(path, $0) } ?? false
    }

    /// The text of a play or a scene, or nil while it is not on the phone.
    public func text(_ path: String) -> String? {
        guard let index = lock.withLock({ current }), let file = file(path, index),
              let data = try? Data(contentsOf: file) else {
            return nil
        }
        return String(decoding: data, as: UTF8.self)
    }

    /// Starts using lists that were downloaded meanwhile. True when there were any.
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

    /// Downloads what is new in the lists of a language, and of the others that are on the phone. Lists
    /// in use only change with the next `adopt`. True when there is something to adopt.
    @discardableResult
    public func refresh(_ language: ScriptLanguage, _ site: Site) async throws -> Bool {
        let data = try await site(Self.indexName)
        let index = try Index(data)
        let known = newest
        let languages = ReadyTexts.languages.filter { other in
            other == language || known.map { hasLists(other, $0) } ?? false
        }
        try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        var place = folder
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try? place.setResourceValues(values)
        let paths = Set(index.files.keys)
        for wanted in languages {
            for path in Self.lists(wanted) {
                try await get(path, index, site)
            }
            guard try read(wanted, index).isComplete(paths) else {
                throw Failure.notComplete
            }
        }
        // The site is always right, also when it went back to an earlier version.
        if known?.files == index.files {
            return false
        }
        try data.write(to: folder.appendingPathComponent(Self.indexName), options: .atomic)
        lock.withLock { next = index }
        return true
    }

    /// Downloads one text. When the site changed since the lists were read, the new lists come along to adopt.
    public func fetch(_ path: String, _ language: ScriptLanguage, _ site: Site) async throws {
        do {
            guard let index = lock.withLock({ current }) else {
                throw Failure.noLists
            }
            try await get(path, index, site)
        } catch {
            try await refresh(language, site)
            guard let index = newest else {
                throw Failure.noLists
            }
            try await get(path, index, site)
        }
    }

    private var newest: Index? {
        lock.withLock { next ?? current }
    }

    private func get(_ path: String, _ index: Index, _ site: Site) async throws {
        guard let expected = index.files[path] else {
            throw Failure.wrongFile(path)
        }
        if has(path, index) {
            return
        }
        let content = try await site(path)
        guard content.count <= Self.largestFile, hash(content) == expected else {
            throw Failure.wrongFile(path)
        }
        try content.write(to: folder.appendingPathComponent(expected), options: .atomic)
    }

    private func read(_ language: ScriptLanguage, _ index: Index) throws -> ReadyTexts {
        try ReadyTexts(language: language) { path in
            guard let file = self.file(path, index) else {
                throw Failure.wrongFile(path)
            }
            return try Data(contentsOf: file)
        }
    }

    private static func lists(_ language: ScriptLanguage) -> [String] {
        [language.code + "/catalog.json", language.code + "/speeches.json"]
    }

    private func hasLists(_ language: ScriptLanguage, _ index: Index) -> Bool {
        Self.lists(language).allSatisfy { has($0, index) }
    }

    private func file(_ path: String, _ index: Index) -> URL? {
        index.files[path].map { folder.appendingPathComponent($0) }
    }

    private func has(_ path: String, _ index: Index) -> Bool {
        file(path, index).map { FileManager.default.fileExists(atPath: $0.path) } ?? false
    }

    public static func sha256(_ data: Data) -> String {
        #if canImport(CryptoKit)
        return SHA256.hash(data: data).map { String(format: "%02x", $0) }.joined()
        #else
        return ""
        #endif
    }
}
