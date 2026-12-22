import XCTest
@testable import MemoCore

/// The same cases as the Android `TidyCastTest` and `ScriptTidyTest`.
final class TidyCastTests: XCTestCase {
    private func page(_ rows: String...) -> TidiedPage {
        TidiedPage(play: true, rows: rows, tidied: true)
    }

    func testFindsSpeakersButNotHeadingsDirectionsOrText() {
        XCTAssertEqual("WARREN", TidyCast.speaker("WARREN: Bunu kim yazdı?"))
        XCTAssertEqual("husus var", TidyCast.speaker("husus var: kimse bilmiyor."))
        XCTAssertNil(TidyCast.speaker("*WARREN, VERA, BLORE*"))
        XCTAssertNil(TidyCast.speaker("(Karanlık: bir salon.)"))
        XCTAssertNil(TidyCast.speaker("Bir zamanlar. Dedi ki: gel"))
        XCTAssertNil(TidyCast.speaker("BİRİNCİ PERDE"))
    }

    func testCollectsNamesWithCountsExamplesAndTheCastList() {
        let pages = [
            page("*WARREN, eski bir yargıç*", "WARREN: Bunu kim yazdı?", "EMMA: Bilmem."),
            TidiedPage(play: false, rows: [], tidied: true),
            TidiedPage(play: true, rows: ["NOT: tidied"], tidied: false),
            page("WARREN: İkinci.", "WARREN: Üçüncü.", "SAHNE: Karanlık bir salon."),
        ]
        let names = TidyCast.names(pages)
        XCTAssertEqual(3, names.count)
        XCTAssertEqual("WARREN", names[0].name)
        XCTAssertEqual(3, names[0].count)
        XCTAssertEqual(["Bunu kim yazdı?", "İkinci."], names[0].examples)
        XCTAssertEqual("SAHNE", names[2].name)
        XCTAssertEqual(["WARREN, eski bir yargıç"], TidyCast.castList(pages))
    }

    func testAppliesTheAnswer() {
        let pages = [
            page("SAHNE: Karanlık bir salon.", "WARREN: Şimdi önemli bir", "husus var: kimse bilmiyor."),
            page("WARR3N: Evet.", "BLORE ve VERA aynı anda: Hayır!", "SES: Sessizlik!"),
            page("husus var: yalnız kaldı."),
        ]
        let decisions: [String: TidyCast.Decision] = [
            "WARREN": .init(kind: .character, use: "WARREN"),
            "BLORE": .init(kind: .character, use: "BLORE"),
            "VERA": .init(kind: .character, use: "VERA"),
            "WARR3N": .init(kind: .same, use: "WARREN"),
            "SAHNE": .init(kind: .heading, use: "SAHNE"),
            "husus var": .init(kind: .sentence, use: "husus var"),
            "BLORE ve VERA aynı anda": .init(kind: .direction, use: "BLORE ve VERA aynı anda"),
        ]
        let fixed = TidyCast.apply(pages, decisions)
        XCTAssertEqual(["SAHNE", "(Karanlık bir salon.)", "WARREN: Şimdi önemli bir husus var: kimse bilmiyor."],
                       fixed[0].rows)
        // Words cut at the top of a page go back onto the last speech of the page before.
        XCTAssertEqual(["WARREN: Evet.", "(BLORE ve VERA aynı anda)", "BLORE: Hayır!", "VERA: Hayır!",
                        "SES: Sessizlik! husus var: yalnız kaldı."], fixed[1].rows)
        XCTAssertEqual([], fixed[2].rows)
    }

    func testFindsTheCharactersADirectionNames() {
        XCTAssertEqual(["MADAM PERNELLE", "ORGON"],
                       TidyCast.speakersIn("Madam Pernelle ile ORGON birlikte", ["ORGON", "MADAM PERNELLE"]))
        XCTAssertEqual([], TidyCast.speakersIn("HEPSİ birlikte", ["ORGON"]))
    }

    func testSendsNoHeadingOrJointDirectionOnAsAKnownRole() {
        XCTAssertEqual(["ORGON", "M. LOYAL"], TidyCast.rolesOf([
            "SAHNE IV",
            "*M. LOYAL, MADAM PERNELLE, ORGON.*",
            "ORGON: Bu adam da ne istiyor?",
            "(Kapı çalınır: biri gelir.)",
            "M. LOYAL: Günaydın, hemşire hanım.",
            "ORGON: Buyurun.",
            "efendiyle görüşmek istiyorum, lûtfen: haber verirmisiniz?",
        ]))
        XCTAssertEqual(["WARREN"], TidyCast.rolesOf([
            "SAHNE: Karanlık bir salon.",
            "FİNAL BÖLÜMÜ: Adada son gün",
            "BLORE ve VERA aynı anda: Hayır!",
            "Arthur Richmond'ı: hatırlıyor musunuz?",
            "WARREN: Bunu kim yazdı?",
        ]))
    }
}
