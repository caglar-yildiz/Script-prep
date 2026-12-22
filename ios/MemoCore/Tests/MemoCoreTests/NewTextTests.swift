import Foundation
import XCTest
@testable import MemoCore

final class NewTextTests: XCTestCase {
    private let turkish = Locale(identifier: "tr")
    private let english = Locale(identifier: "en")

    func testCleansNumbersAndDashesOutOfFileNames() {
        XCTAssertEqual(NewText.tidyName("03_hamlet-perde-1_final", locale: turkish), "Hamlet perde 1 final")
        XCTAssertEqual(NewText.tidyName("ikinci_perde (2)", locale: turkish), "İkinci perde")
        XCTAssertEqual(NewText.tidyName("VİŞNE_BAHÇESİ", locale: turkish), "Vişne bahçesi")
    }

    func testKeepsNumbersThatBelongToTheName() {
        XCTAssertEqual(NewText.tidyName("1984", locale: english), "1984")
        XCTAssertEqual(NewText.tidyName("12 Angry Men", locale: english), "12 Angry Men")
        XCTAssertEqual(NewText.tidyName("Act 2 (3–5)", locale: english), "Act 2 (3–5)")
    }

    func testNamesThatSayNothingAreDropped() {
        XCTAssertEqual(NewText.tidyName("IMG_20240101", locale: english), "")
        XCTAssertEqual(NewText.tidyName("scan-20240101", locale: english), "")
        XCTAssertEqual(NewText.tidyName("  ", locale: english), "")
    }

    func testTellsScenesVerseAndSpeechesApart() {
        XCTAssertEqual(NewText.kind("ECE: Merhaba.\nMERT: Merhaba."), .roleRehearsal)
        XCTAssertEqual(NewText.kind("Bir gün\nbir rüzgâr\nesti\nve geçti"), .poemOrMonologue)
        XCTAssertEqual(NewText.kind("Değerli konuklar, bugün burada olmaktan mutluluk duyuyorum ve hepinize "
            + "geldiğiniz için teşekkür ediyorum."), .speech)
    }

    func testReadsRoleNamesByTheRulesOfTheLanguage() {
        XCTAssertEqual(RoleNames.proper("HİKMET EFENDİ", locale: turkish), "Hikmet Efendi")
        XCTAssertEqual(RoleNames.proper("IRINA", locale: english), "Irina")
        XCTAssertEqual(RoleNames.proper("Lady Bracknell", locale: english), "Lady Bracknell")
    }
}
