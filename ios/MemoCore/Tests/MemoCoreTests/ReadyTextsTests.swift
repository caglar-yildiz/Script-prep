import Foundation
import XCTest
@testable import MemoCore

/// A copy of the site's ready texts, read the way the iPhone app reads them.
final class ReadyTextsTests: XCTestCase {
    private static let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
        .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        .appendingPathComponent("app/src/test/resources/ready")

    private func text(_ path: String) throws -> String {
        String(decoding: try Data(contentsOf: Self.root.appendingPathComponent(path)), as: UTF8.self)
    }

    private func load(_ language: ScriptLanguage) throws -> ReadyTexts {
        try ReadyTexts(language: language) { try Data(contentsOf: Self.root.appendingPathComponent($0)) }
    }

    func testEveryPlayParsesIntoItsScenesLinesAndRoles() throws {
        for language in ReadyTexts.languages {
            let texts = try load(language)
            XCTAssertFalse(texts.plays.isEmpty)
            for play in texts.plays {
                let scene = ScriptScene.parse(try text(texts.path(of: play)))
                XCTAssertEqual(scene.sections.count, play.sections.count, play.slug)
                guard scene.sections.count == play.sections.count else {
                    continue
                }
                for (index, expected) in play.sections.enumerated() {
                    let section = scene.forSection(index)
                    XCTAssertEqual(section.lines.count, expected.lines, "\(play.slug) \(index)")
                    XCTAssertEqual(Set(section.roles), Set(expected.cast), "\(play.slug) \(index)")
                }
            }
        }
    }

    func testEverySceneIsInItsPlayOrHasItsOwnText() throws {
        for language in ReadyTexts.languages {
            let texts = try load(language)
            for scene in texts.scenes {
                if let slug = scene.play {
                    XCTAssertEqual(texts.play(slug)?.sections[scene.section].lines, scene.lines, scene.id)
                } else {
                    let parsed = ScriptScene.parse(try text(texts.path(of: scene)))
                    XCTAssertEqual(parsed.lines.count, scene.lines, scene.id)
                    XCTAssertEqual(parsed.roles, scene.cast, scene.id)
                }
            }
            for play in texts.plays {
                for pick in play.picks {
                    XCTAssertTrue(pick.monologue == nil ? play.sections.indices.contains(pick.section)
                        : texts.monologue(pick.monologue) != nil, play.slug)
                }
            }
        }
    }

    func testEveryMonologueHasPartsToLearn() throws {
        for language in ReadyTexts.languages {
            for monologue in try load(language).monologues {
                let lines = monologue.parts.reduce(0) { $0 + $1.lines.count }
                XCTAssertGreaterThan(lines, 0, monologue.id)
                XCTAssertEqual(TextCategory.poemOrMonologue.parse(monologue.text, narrator: "A").lines.count, lines,
                               monologue.id)
            }
        }
    }

    func testSearchIgnoresAccentsAndTurkishLetters() throws {
        let texts = try load(.turkish)
        XCTAssertEqual(texts.plays("marti", nil).first?.slug, "marti")
        XCTAssertEqual(texts.plays("MARTI çehov", nil).first?.slug, "marti")
        XCTAssertTrue(texts.plays("olmayan oyun", nil).isEmpty)
        XCTAssertEqual(texts.plays("  ", nil).count, texts.plays.count)
    }

    func testEveryFilterFindsSomethingInTurkish() throws {
        let texts = try load(.turkish)
        for filter in ReadyTexts.Filter.of(.plays) {
            XCTAssertFalse(texts.plays("", filter).isEmpty, filter.rawValue)
        }
        for filter in ReadyTexts.Filter.of(.scenes) {
            XCTAssertFalse(texts.scenes("", filter).isEmpty, filter.rawValue)
        }
        for filter in ReadyTexts.Filter.of(.monologues) {
            XCTAssertFalse(texts.monologues("", filter).isEmpty, filter.rawValue)
        }
    }

    func testLibraryIdsLeadBackToTheText() throws {
        let id = try load(.turkish).libraryId("marti")
        XCTAssertEqual(id, "ready-tr-marti")
        XCTAssertEqual(ReadyTexts.parts(ofLibraryId: id)?.textId, "marti")
        XCTAssertEqual(ReadyTexts.parts(ofLibraryId: id)?.language, .turkish)
        XCTAssertNil(ReadyTexts.parts(ofLibraryId: "sample"))
    }
}
