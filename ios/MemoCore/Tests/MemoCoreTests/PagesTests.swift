import XCTest
@testable import MemoCore

/// The same cases as the Android `PagesTest`, so a text gets the same pages on both phones.
final class PagesTests: XCTestCase {
    /// A made-up line of about `letters` letters, so tests can fill pages.
    private func words(_ letters: Int, _ seed: Int) -> String {
        let pool = ["bugün", "yarın", "kapı", "pencere", "deniz", "rüzgâr", "masa", "mektup", "saat", "yol"]
        var text = ""
        var i = seed
        while (text as NSString).length < letters {
            if !text.isEmpty {
                text += " "
            }
            text += pool[i % pool.count]
            i += 1
        }
        return text + "."
    }

    private func play(_ scenes: Int, _ linesPerScene: Int, _ letters: Int) -> String {
        var text = "BİR OYUN\nKişiler: AYŞE, MEHMET\n\n"
        var seed = 0
        for s in 1...scenes {
            text += "\(s). Sahne\n"
            for l in 0..<linesPerScene {
                text += (l % 2 == 0 ? "AYŞE" : "MEHMET") + ": " + words(letters, seed) + "\n"
                seed += 1
                if l % 5 == 4 {
                    text += "(Bir süre susar.)\n"
                }
            }
            text += "\n"
        }
        return text
    }

    private func assertSameLines(_ expected: ScriptScene, _ actual: ScriptScene,
                                 file: StaticString = #filePath, line: UInt = #line) {
        XCTAssertEqual(expected.lines.count, actual.lines.count, file: file, line: line)
        for (a, b) in zip(expected.lines, actual.lines) {
            XCTAssertEqual(a.role, b.role, file: file, line: line)
            XCTAssertEqual(a.text, b.text, file: file, line: line)
            XCTAssertEqual(a.section, b.section, file: file, line: line)
            XCTAssertEqual(a.notes, b.notes, file: file, line: line)
        }
        XCTAssertEqual(expected.sections.count, actual.sections.count, file: file, line: line)
    }

    private func pages(_ scene: ScriptScene) -> [Int] {
        scene.lines.map(\.page)
    }

    func testNumbersPagesWithoutChangingHowTheTextReads() {
        let text = play(4, 30, 120)
        let numbered = ScriptScene.paginate(text, languageCode: "tr")
        let before = ScriptScene.parse(text)
        let after = ScriptScene.parse(numbered)

        assertSameLines(before, after)
        XCTAssertTrue(after.hasPages)
        XCTAssertFalse(before.hasPages)
        XCTAssertEqual(1, after.lines[0].page)
        XCTAssertTrue(numbered.hasPrefix("Sayfa 1\n"))
        XCTAssertGreaterThan(after.lastPage, 4)
    }

    func testFillsAPageToAboutAPrintedPageAndStartsEveryScene() {
        let scene = ScriptScene.parse(ScriptScene.paginate(play(3, 40, 150), languageCode: "tr"))

        var page = 1
        var letters = 0
        for (i, line) in scene.lines.enumerated() {
            XCTAssertTrue(line.page == page || line.page == page + 1)
            if line.page != page {
                let sceneStart = line.section != scene.lines[i - 1].section
                XCTAssertTrue(sceneStart || letters + ScriptScene.letters(line) > ScriptScene.pageLetters)
                page = line.page
                letters = 0
            }
            letters += ScriptScene.letters(line)
            XCTAssertLessThanOrEqual(letters, ScriptScene.pageLetters)
        }
        for section in scene.sections where section.start > 0 {
            XCTAssertGreaterThan(scene.lines[section.start].page, scene.lines[section.start - 1].page)
        }
    }

    func testCountsAShortLineAsARowOnPaper() {
        var text = ""
        for i in 0..<45 {
            text += (i % 2 == 0 ? "ALİ" : "VELİ") + ": Evet.\n"
        }
        let scene = ScriptScene.parse(ScriptScene.paginate(text, languageCode: "tr"))

        let perPage = ScriptScene.pageLetters / ScriptScene.lineLetters
        XCTAssertEqual(1, scene.lines[perPage - 1].page)
        XCTAssertEqual(2, scene.lines[perPage].page)
        XCTAssertEqual(3, scene.lastPage)
    }

    func testKeepsAMonologueLongerThanAPageWhole() {
        let text = "HAMLET: " + words(4000, 0) + "\nOPHELIA: Efendim?\n"
        let scene = ScriptScene.parse(ScriptScene.paginate(text, languageCode: "tr"))

        XCTAssertEqual([1, 2], pages(scene))
    }

    func testPutsAPageThatOpensAnActBeforeItsHeadings() {
        let text = "I. PERDE\n1. Sahne\nAYŞE: Bir.\n(Çıkar.)\nII. PERDE\n1. Sahne\nYer: Bahçe\nMEHMET: İki."

        XCTAssertEqual("Sayfa 1\nI. PERDE\n1. Sahne\nAYŞE: Bir.\n(Çıkar.)\nSayfa 2\nII. PERDE\n1. Sahne\nYer: Bahçe\n"
            + "MEHMET: İki.", ScriptScene.paginate(text, languageCode: "tr"))
    }

    func testKeepsTheNumbersWhenTheTextChanges() {
        let numbered = ScriptScene.paginate(play(2, 30, 120), languageCode: "tr")
        let first = ScriptScene.parse(numbered)
        // A long line added on page 1 makes it longer than a page; nothing after it moves.
        let range = numbered.range(of: "\nMEHMET: ")!
        let edited = numbered.replacingCharacters(in: range, with: "\nAYŞE: " + words(1400, 3) + "\nMEHMET: ")

        XCTAssertEqual(edited, ScriptScene.withPages(edited, languageCode: "tr"))
        let second = ScriptScene.parse(edited)
        XCTAssertEqual(first.lines.count + 1, second.lines.count)
        XCTAssertEqual(first.lastPage, second.lastPage)
        XCTAssertEqual(first.lines.last?.page, second.lines.last?.page)
    }

    func testWritesThePagesBackWithTheLines() {
        let scene = ScriptScene.parse(ScriptScene.paginate(play(2, 30, 120), languageCode: "de"))
        var lines = scene.lines
        let second = lines[1]
        // An inserted line takes the page of the line before it.
        lines.insert(ScriptScene.Line(role: "AYŞE", text: "Neu.", section: second.section, notes: [], page: second.page),
                     at: 2)

        let text = ScriptScene.toText(lines, languageCode: "de")
        let again = ScriptScene.parse(text)

        XCTAssertTrue(text.hasPrefix("Seite 1\n"))
        XCTAssertEqual(lines.map(\.page), pages(again))
        XCTAssertEqual(lines.map(\.text), again.lines.map(\.text))
    }

    func testWritesAndReadsTheMarkerInEveryLanguage() {
        XCTAssertEqual("Sayfa 3", ScriptScene.pageMarker("tr", 3))
        XCTAssertEqual("Page 3", ScriptScene.pageMarker("en", 3))
        XCTAssertEqual("Page 3", ScriptScene.pageMarker("fr", 3))
        XCTAssertEqual("Seite 3", ScriptScene.pageMarker("de", 3))
        XCTAssertEqual("Página 3", ScriptScene.pageMarker("es", 3))
        XCTAssertEqual("Página 3", ScriptScene.pageMarker("pt", 3))
        XCTAssertEqual("Pagina 3", ScriptScene.pageMarker("it", 3))
        for row in ["Sayfa 3", "PAGE 3", "seite 3", "Página 3", "Pagina 3", " Sayfa  3 "] {
            XCTAssertEqual(3, ScriptScene.pageMarkerNumber(row), row)
        }
        for row in ["3", "Sayfa", "Sayfa 3/9", "Sayfa 3.", "Sayfa üç", "AYŞE: Sayfa 3"] {
            XCTAssertEqual(0, ScriptScene.pageMarkerNumber(row), row)
        }
    }

    func testNumbersAfreshATextWhosePageNumbersCameFromItsSource() {
        let text = "AYŞE: Bir.\nSayfa 7\nMEHMET: İki.\n12\nAYŞE: Üç."

        XCTAssertFalse(ScriptScene.parse(text).hasPages)
        let numbered = ScriptScene.withPages(text, languageCode: "tr")

        XCTAssertEqual("Sayfa 1\nAYŞE: Bir.\nMEHMET: İki.\n12\nAYŞE: Üç.", numbered)
        XCTAssertEqual([1, 1, 1], pages(ScriptScene.parse(numbered)))
    }

    func testFindsTheFirstLineOfAPage() {
        let scene = ScriptScene.parse("Sayfa 1\nA: Bir.\nB: İki.\nSayfa 2\nA: Üç.\nSayfa 4\nB: Dört.")

        XCTAssertEqual(0, scene.firstLine(ofPage: 1))
        XCTAssertEqual(2, scene.firstLine(ofPage: 2))
        // Page 3 lost its lines to an edit: the next page with lines stands in for it.
        XCTAssertEqual(3, scene.firstLine(ofPage: 3))
        XCTAssertEqual(3, scene.firstLine(ofPage: 4))
        XCTAssertNil(scene.firstLine(ofPage: 5))
        XCTAssertEqual(4, scene.lastPage)
        XCTAssertNil(ScriptScene.parse("A: Bir.").firstLine(ofPage: 1))
    }

    func testKeepsPagesInAScene() {
        let scene = ScriptScene.parse(ScriptScene.paginate(play(3, 30, 120), languageCode: "tr"))
        let second = scene.forSection(1)

        XCTAssertTrue(second.hasPages)
        XCTAssertEqual(scene.lines[scene.sections[1].start].page, second.lines[0].page)
    }

    func testLeavesATextWithoutLinesAlone() {
        XCTAssertEqual("", ScriptScene.paginate("", languageCode: "tr"))
        XCTAssertEqual("Sadece bir başlık", ScriptScene.withPages("Sadece bir başlık", languageCode: "tr"))
    }

    func testReadsASoloTextWithoutItsPageMarkers() {
        let scene = ScriptScene.parseSolo("Sayfa 1\nBir dize\nSayfa 2\nİki dize", narrator: "Sen", byLine: true)

        XCTAssertEqual(2, scene.lines.count)
        XCTAssertEqual("İki dize", scene.lines[1].text)
    }

    /// Texts the parser reads in tricky ways: cues on their own row, open brackets, dashes, labels.
    static let tricky = [
        "AYŞE: Merhaba.\nMEHMET — Selam.\n\nDOKTOR\nNasılsınız?",
        "ORGON. — Sormayın.\nM. LOYAL. — Günaydın.",
        "ALİ: Gitti. — Peki dedim.\nVELİ: Tamam.",
        "I. PERDE\n1. Sahne\nAYŞE: Bir\niki üç.\n(Çıkar.)\nMEHMET: Dört.",
        "SAHNE I\nAYŞE: Bir (güler) iki.\nMEHMET: Üç.\n(Işıklar söner.)",
        "- AHMET: Gel buraya.\n— AYŞE — Geliyorum.\n– Ahmet: Çabuk ol.\n— AYŞE\nTamam.",
        "AHMET: Bak.\n— Gel buraya.\n— Bak: şurada.",
        "ALİ: Yarın\nSaat 12:30'da gel.\nASKER 2: 3 kişi geldi.",
        "I. PERDE\nYer: Bir köy kahvesi.\nAHMET: Çay!\nNot: Işık azalır.\nAYŞE: Geldi.",
        "Ali - Merhaba.\nVeli - Selam.\nAli - Nasılsın?\nVeli - İyiyim.",
        "Orgon. — Bir.\nCleante. — İki.\nOrgon. — Üç.\nCleante. — Dört.\nDorine. — Beş.",
        "Ali - Merhaba.\nAli - Nasılsın?\nASKER 2: 3 kişi geldi.\n- VELİ: Gel.",
        "AYŞE: Peki.\nİç çeker.\nAHMET: Ne oldu?",
        "SAHNE 1\nAHMET: Bir (güler\nSAHNE 2\nAYŞE: İki (oturur\nAHMET: Üç.",
        "AYŞE\n(fısıldar)\nGel.\n\nMEHMET\nGeliyorum.\n12\nAYŞE\nÇabuk.\nPERDE SONU\nII. PERDE\nMEHMET: Tamam.",
        "**AYŞE** Bir.\n*Kapı çalar.*\n**MEHMET:** İki.\nINT. MUTFAK - GECE\nAYŞE: Üç.\nSON",
    ]

    /// The sample scene of every interface language, as the Android app ships it.
    private func sampleScripts() throws -> [String] {
        let root = URL(fileURLWithPath: #filePath).deletingLastPathComponent().deletingLastPathComponent()
            .deletingLastPathComponent().deletingLastPathComponent().deletingLastPathComponent()
        let res = root.appendingPathComponent("app/src/main/res")
        let sample = try NSRegularExpression(pattern: "<string name=\"sample_script\">(.*?)</string>",
                                             options: [.dotMatchesLineSeparators])
        var scripts: [String] = []
        for folder in try FileManager.default.contentsOfDirectory(atPath: res.path) where folder.hasPrefix("values") {
            guard let xml = try? String(contentsOf: res.appendingPathComponent(folder + "/strings.xml"), encoding: .utf8),
                  let found = sample.firstMatch(in: xml, range: NSRange(xml.startIndex..., in: xml)),
                  let range = Range(found.range(at: 1), in: xml) else {
                continue
            }
            scripts.append(String(xml[range]).replacingOccurrences(of: "\\n", with: "\n")
                .replacingOccurrences(of: "\\'", with: "'").replacingOccurrences(of: "\\\"", with: "\"")
                .replacingOccurrences(of: "&amp;", with: "&").replacingOccurrences(of: "&lt;", with: "<")
                .replacingOccurrences(of: "&gt;", with: ">"))
        }
        XCTAssertEqual(7, scripts.count)
        return scripts
    }

    func testReadsEveryTrickyTextTheSameWithAPageOnEveryLine() throws {
        for text in Self.tricky + (try sampleScripts()) {
            // A page of one letter puts a marker before every line: the hardest place for one.
            let numbered = ScriptScene.paginate(text, languageCode: "tr", pageLetters: 1)
            let before = ScriptScene.parse(text)
            let after = ScriptScene.parse(numbered)
            assertSameLines(before, after)
            XCTAssertEqual(Array(stride(from: 1, through: after.lines.count, by: 1)), pages(after), numbered)
            // Writing the lines back keeps every page.
            XCTAssertEqual(pages(after), pages(ScriptScene.parse(ScriptScene.toText(after.lines, languageCode: "tr"))))
        }
    }

    /// The pages Android gives `play(3, 40, 150)`, so both apps number a shared text alike.
    func testNumbersTheSameTextLikeAndroid() {
        let scene = ScriptScene.parse(ScriptScene.paginate(play(3, 40, 150), languageCode: "tr"))

        XCTAssertEqual(PagesTests.androidPages, pages(scene))
    }

    static let androidPages: [Int] = [
        1, 1, 1, 1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 2, 2, 2, 2, 2, 3, 3,
        3, 3, 3, 3, 3, 3, 3, 4, 4, 4, 4, 4, 4, 4, 4, 4, 5, 5, 5, 5,
        6, 6, 6, 6, 6, 6, 6, 6, 6, 7, 7, 7, 7, 7, 7, 7, 7, 7, 8, 8,
        8, 8, 8, 8, 8, 8, 8, 9, 9, 9, 9, 9, 9, 9, 9, 9, 10, 10, 10, 10,
        11, 11, 11, 11, 11, 11, 11, 11, 11, 12, 12, 12, 12, 12, 12, 12, 12, 12, 13, 13,
        13, 13, 13, 13, 13, 13, 13, 14, 14, 14, 14, 14, 14, 14, 14, 14, 15, 15, 15, 15,
    ]
}
