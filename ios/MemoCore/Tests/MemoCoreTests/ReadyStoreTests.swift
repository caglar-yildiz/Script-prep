import Foundation
import XCTest
@testable import MemoCore

/// The ready texts are downloaded from the site, kept on the phone and renewed when the site changes.
final class ReadyStoreTests: XCTestCase {
    private var root: URL!
    private var downloaded: [String] = []

    override func setUpWithError() throws {
        root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        downloaded = []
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
            let plays = ["play", other].map { ["slug": $0, "title": $0 + language, "sections": [section]] as [String: Any] }
            for slug in ["play", other] {
                files["\(language)/plays/\(slug).txt"] = Data("ANNA: \(slug == "play" ? words : slug)".utf8)
            }
            files["\(language)/catalog.json"] = try json(["plays": plays, "scenes": [Any]()] as [String: Any])
            files["\(language)/speeches.json"] = try json([["id": "speech", "title": "Speech " + language, "parts": [["lines": ["Line"]]]] as [String: Any]])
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

    /// The app as it starts, with what it downloaded before.
    private func start() -> ReadyStore {
        ReadyStore(folder: root, hash: Self.hash)
    }

    private func site(_ files: [String: Data]) -> ReadyStore.Site {
        { path in
            self.downloaded.append(path)
            guard let data = files[path] else {
                throw URLError(.fileDoesNotExist)
            }
            return data
        }
    }

    private static let play = "tr/plays/play.txt"
    private static let gone = "tr/plays/gone.txt"

    /// A phone that has the old lists and one old play.
    private func used() async throws -> ReadyStore {
        let store = start()
        let old = try files(100, "Old words.")
        try await store.refresh(.turkish, site(old))
        XCTAssertTrue(store.adopt())
        try await store.fetch(Self.play, .turkish, site(old))
        downloaded = []
        return store
    }

    func testTheFirstStartGetsOnlyTheListsOfTheLanguage() async throws {
        let store = start()
        let old = try files(100, "Old words.")
        XCTAssertNil(store.texts(.turkish))
        let first = try await store.refresh(.turkish, site(old))
        XCTAssertTrue(first)
        XCTAssertEqual(downloaded, ["index.json", "tr/catalog.json", "tr/speeches.json"])
        XCTAssertTrue(store.adopt())
        XCTAssertEqual(store.texts(.turkish)?.plays.count, 2)
        XCTAssertNil(store.texts(.english))
        // Another language is picked: nothing new on the site, but its lists come along.
        let second = try await store.refresh(.english, site(old))
        XCTAssertFalse(second)
        XCTAssertEqual(store.texts(.english)?.plays.count, 2)
    }

    func testATextIsDownloadedOnceAndStaysWithoutAConnection() async throws {
        let store = try await used()
        XCTAssertEqual(store.text(Self.play), "ANNA: Old words.")
        XCTAssertNil(store.text(Self.gone))
        try await store.fetch(Self.play, .turkish, site(try files(100, "Old words.")))
        XCTAssertEqual(downloaded, [])

        let offline = start()
        await assertRefused { try await offline.refresh(.turkish, self.site([:])) }
        XCTAssertEqual(offline.texts(.turkish)?.plays.count, 2)
        XCTAssertEqual(offline.text(Self.play), "ANNA: Old words.")
        await assertRefused { try await offline.fetch(Self.gone, .turkish, self.site([:])) }
        XCTAssertNil(offline.text(Self.gone))
    }

    func testNewerListsAreUsedAfterAdoptingAndAfterTheNextStart() async throws {
        let store = try await used()
        let changed = try await store.refresh(.turkish, site(try files(200, "New words.")))
        XCTAssertTrue(changed)
        XCTAssertNil(store.texts(.turkish)?.play("new"))
        XCTAssertEqual(store.text(Self.play), "ANNA: Old words.")
        XCTAssertTrue(store.adopt())
        XCTAssertFalse(store.adopt())
        for now in [store, start()] {
            XCTAssertNil(now.texts(.turkish)?.play("gone"))
            XCTAssertNotNil(now.texts(.turkish)?.play("new"))
            // The changed text is not the one on the phone any more.
            XCTAssertFalse(now.has(Self.play))
        }
    }

    func testOnlyWhatChangedIsDownloadedAgain() async throws {
        let store = try await used()
        try await store.refresh(.turkish, site(try files(200, "Old words.")))
        XCTAssertEqual(downloaded, ["index.json", "tr/catalog.json"])
        XCTAssertTrue(store.adopt())
        XCTAssertEqual(store.text(Self.play), "ANNA: Old words.")
        downloaded = []
        let again = try await store.refresh(.turkish, site(try files(200, "Old words.")))
        XCTAssertFalse(again)
        XCTAssertEqual(downloaded, ["index.json"])
    }

    func testTheListsOfEveryLanguageInUseAreRenewed() async throws {
        let store = try await used()
        try await store.refresh(.italian, site(try files(100, "Old words.")))
        try await store.refresh(.turkish, site(try files(200, "New words.")))
        XCTAssertTrue(store.adopt())
        XCTAssertNotNil(store.texts(.italian)?.play("new"))
        XCTAssertNil(store.texts(.english))
    }

    func testATextThatChangedSinceTheListsWereReadBringsTheNewLists() async throws {
        let store = try await used()
        var changed = try files(200, "New words.")
        changed[Self.gone] = Data("ANNA: changed".utf8)
        changed["tr/catalog.json"] = try files(100, "Old words.")["tr/catalog.json"]
        try await store.fetch(Self.gone, .turkish, site(try indexed(changed, 200)))
        XCTAssertNil(store.text(Self.gone))
        XCTAssertTrue(store.adopt())
        XCTAssertEqual(store.text(Self.gone), "ANNA: changed")
    }

    func testBrokenTextsAreNeverUsed() async throws {
        _ = try await used()
        let good = try files(200, "New words.")
        var wrongFile = good
        wrongFile["tr/catalog.json"] = Data("<html>".utf8)
        var withoutPlay = good
        withoutPlay["tr/plays/new.txt"] = nil
        var outside = good
        outside["../outside.txt"] = Data("x".utf8)
        for bad in [wrongFile, try indexed(good, 200, format: 2), try indexed(withoutPlay, 200), try indexed(outside, 200),
                    ["index.json": Data("<html>".utf8)]] {
            let store = start()
            await assertRefused { try await store.refresh(.turkish, self.site(bad)) }
            XCTAssertFalse(store.adopt())
            XCTAssertEqual(store.text(Self.play), "ANNA: Old words.")
        }
        var wrongText = try files(100, "Old words.")
        wrongText[Self.gone] = Data("<html>".utf8)
        let store = start()
        let bad = wrongText
        await assertRefused { try await store.fetch(Self.gone, .turkish, self.site(bad)) }
        XCTAssertNil(store.text(Self.gone))
    }

    private func assertRefused(line: UInt = #line, _ download: () async throws -> Any) async {
        do {
            _ = try await download()
            XCTFail("Used broken texts", line: line)
        } catch {}
    }

    func testDamagedListsAreDownloadedAgain() async throws {
        _ = try await used()
        let old = try files(100, "Old words.")
        let catalog = root.appendingPathComponent(Self.hash(try XCTUnwrap(old["tr/catalog.json"])))
        try Data("{".utf8).write(to: catalog)
        let store = start()
        XCTAssertNil(store.texts(.turkish))
        try await store.refresh(.turkish, site(old))
        XCTAssertEqual(store.texts(.turkish)?.plays.count, 2)
    }

    func testTextsTheSiteNoLongerHasAreDeletedAtTheNextStart() async throws {
        let store = try await used()
        let play = root.appendingPathComponent(Self.hash(Data("ANNA: Old words.".utf8)))
        XCTAssertTrue(FileManager.default.fileExists(atPath: play.path))
        try await store.refresh(.turkish, site(try files(200, "New words.")))
        _ = start()
        XCTAssertFalse(FileManager.default.fileExists(atPath: play.path))
    }

    #if canImport(CryptoKit)
    func testHashesAreTheOnesOfTheIndex() {
        XCTAssertEqual(ReadyStore.sha256(Data("abc".utf8)), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    }
    #endif
}
