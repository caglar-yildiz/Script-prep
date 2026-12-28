import Foundation
import XCTest
@testable import MemoCore

/// The texts that come with the app, and newer ones from the site on top of them.
final class ReadyStoreTests: XCTestCase {
    private var root: URL!
    private var downloaded: [String] = []

    override func setUpWithError() throws {
        root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        downloaded = []
        for (path, data) in try files(100, "Old words.") {
            let file = root.appendingPathComponent("app/" + path)
            try FileManager.default.createDirectory(at: file.deletingLastPathComponent(), withIntermediateDirectories: true)
            try data.write(to: file)
        }
    }

    override func tearDown() {
        try? FileManager.default.removeItem(at: root)
    }

    /// CryptoKit is not on every machine these tests run on, and any hash will do here.
    private static func hash(_ data: Data) -> String {
        let value = data.reduce(UInt64(14_695_981_039_346_656_037)) { ($0 ^ UInt64($1)) &* 1_099_511_628_211 }
        let hex = String(value, radix: 16)
        return String(repeating: "0", count: 64 - hex.count) + hex
    }

    /// A small set of texts; "gone" is only in the first one and "new" only in later ones.
    private func files(_ made: Int, _ words: String) throws -> [String: Data] {
        var files: [String: Data] = [:]
        let other = made == 100 ? "gone" : "new"
        for language in ["tr", "en", "it"] {
            let section: [String: Any] = ["act": 1, "number": 1, "lines": 1, "cast": ["ANNA"]]
            let plays = ["play", other].map { ["slug": $0, "title": $0, "sections": [section]] as [String: Any] }
            for slug in ["play", other] {
                files["\(language)/plays/\(slug).txt"] = Data("ANNA: \(slug == "play" ? words : slug)".utf8)
            }
            files["\(language)/catalog.json"] = try json(["plays": plays, "scenes": [Any]()] as [String: Any])
            files["\(language)/speeches.json"] = try json([["id": "speech", "title": "Speech", "parts": [["lines": ["Line"]]]] as [String: Any]])
        }
        return try indexed(files, made)
    }

    private func indexed(_ files: [String: Data], _ made: Int, format: Int = 1) throws -> [String: Data] {
        var files = files
        files["index.json"] = nil
        files["index.json"] = try json(["format": format, "made": made, "files": files.mapValues(Self.hash)] as [String: Any])
        return files
    }

    private func json(_ value: Any) throws -> Data {
        try JSONSerialization.data(withJSONObject: value, options: .sortedKeys)
    }

    private func start() throws -> ReadyStore {
        try ReadyStore(app: root.appendingPathComponent("app"), folder: root.appendingPathComponent("new"), hash: Self.hash)
    }

    private func refresh(_ store: ReadyStore, _ files: [String: Data]) async throws -> Bool {
        try await store.refresh { path in
            self.downloaded.append(path)
            guard let data = files[path] else {
                throw URLError(.fileDoesNotExist)
            }
            return data
        }
    }

    private func words(_ store: ReadyStore) throws -> String {
        let texts = try store.texts(.turkish)
        return try texts.text(of: try XCTUnwrap(texts.play("play")))
    }

    func testNewerTextsAreUsedAfterAdoptingAndAfterTheNextStart() async throws {
        let store = try start()
        let open = try store.texts(.turkish)
        let changed = try await refresh(store, try files(200, "New words."))
        XCTAssertTrue(changed)
        XCTAssertEqual(try words(store), "ANNA: Old words.")
        XCTAssertTrue(store.adopt())
        XCTAssertFalse(store.adopt())
        XCTAssertEqual(try words(store), "ANNA: New words.")
        // A list that was open before still reads its own texts.
        XCTAssertEqual(try open.text(of: try XCTUnwrap(open.play("gone"))), "ANNA: gone")

        let again = try start()
        XCTAssertEqual(try words(again), "ANNA: New words.")
        XCTAssertNil(try again.texts(.turkish).play("gone"))
    }

    func testOnlyChangedFilesAreDownloaded() async throws {
        let store = try start()
        _ = try await refresh(store, try files(200, "Old words."))
        XCTAssertFalse(downloaded.contains("tr/plays/play.txt"))
        XCTAssertFalse(downloaded.contains("tr/speeches.json"))
        XCTAssertTrue(downloaded.contains("tr/plays/new.txt"))
        downloaded = []
        let changed = try await refresh(store, try files(200, "Old words."))
        XCTAssertFalse(changed)
        XCTAssertEqual(downloaded, ["index.json"])
    }

    func testAnUnfinishedDownloadChangesNothing() async throws {
        let store = try start()
        var partly = try files(200, "New words.")
        partly["it/plays/new.txt"] = nil
        await assertRefused(store, partly)
        XCTAssertEqual(try words(try start()), "ANNA: Old words.")
        let later = try start()
        let changed = try await refresh(later, try files(200, "New words."))
        XCTAssertTrue(changed)
        XCTAssertTrue(later.adopt())
        XCTAssertEqual(try words(later), "ANNA: New words.")
    }

    func testBrokenTextsAreNeverUsed() async throws {
        let good = try files(200, "New words.")
        var wrongFile = good
        wrongFile["tr/plays/play.txt"] = Data("<html>".utf8)
        var withoutPlay = good
        withoutPlay["tr/plays/new.txt"] = nil
        var outside = good
        outside["../outside.txt"] = Data("x".utf8)
        for bad in [wrongFile, try indexed(good, 200, format: 2), try indexed(withoutPlay, 200), try indexed(outside, 200),
                    ["index.json": Data("<html>".utf8)]] {
            await assertRefused(try start(), bad)
        }
    }

    private func assertRefused(_ store: ReadyStore, _ files: [String: Data], line: UInt = #line) async {
        do {
            _ = try await refresh(store, files)
            XCTFail("Used broken texts", line: line)
        } catch {
            XCTAssertFalse(store.adopt(), line: line)
        }
    }

    func testAnUpdateOfTheAppReplacesOlderDownloads() async throws {
        _ = try await refresh(try start(), try files(200, "New words."))
        for (path, data) in try files(300, "Newest words.") {
            try data.write(to: root.appendingPathComponent("app/" + path))
        }
        XCTAssertEqual(try words(try start()), "ANNA: Newest words.")
        XCTAssertFalse(FileManager.default.fileExists(atPath: root.appendingPathComponent("new/index.json").path))
    }

    func testALostDownloadFallsBackToTheApp() async throws {
        _ = try await refresh(try start(), try files(200, "New words."))
        try FileManager.default.removeItem(at: root.appendingPathComponent("new/" + Self.hash(Data("ANNA: New words.".utf8))))
        XCTAssertEqual(try words(try start()), "ANNA: Old words.")
    }

    #if canImport(CryptoKit)
    func testHashesAreTheOnesOfTheIndex() {
        XCTAssertEqual(ReadyStore.sha256(Data("abc".utf8)), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    }
    #endif
}
