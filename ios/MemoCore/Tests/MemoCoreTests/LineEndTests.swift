import MemoCore
import XCTest

/// The same cases as the Android LineEndTest, so both apps move on at the same moments.
final class LineEndTests: XCTestCase {
    private let line = "Bu kapıyı bir daha açarsan seni burada istemem."

    private func after(_ line: String, _ heard: String) -> Int? {
        LineEnd.pauseAfter(line: line, heard: heard, locale: Locale(identifier: "tr-TR"))
    }

    func testAPauseInsideTheLineNeverEndsIt() {
        var heard = ""
        for word in ["bu", "kapıyı", "bir", "daha", "açarsan", "seni", "burada"] {
            heard += word + " "
            XCTAssertNil(after(line, heard), heard)
        }
    }

    func testTheLastWordsEndTheLine() {
        XCTAssertEqual(LineEnd.sureMillis, after(line, "bu kapıyı bir daha açarsan seni burada istemem"))
        // Words lost on the way do not matter once the end is heard.
        XCTAssertEqual(LineEnd.sureMillis, after(line, "kapıyı bir daha seni burada istemem"))
        XCTAssertEqual(LineEnd.sureMillis, after("Işık söndü mü?", "isik sondu mu"))
    }

    func testAMisheardEndingWaitsLonger() {
        XCTAssertEqual(LineEnd.likelyMillis, after(line, "bu kapıyı bir daha açarsan seni burada iste mem"))
        XCTAssertEqual(LineEnd.sureMillis, after(line, "bu kapıyı bir daha açarsan seni burada istemen"))
    }

    func testTheLastWordAloneIsNotTheEnd() {
        XCTAssertNil(after(line, "istemem"))
        XCTAssertNil(after("Dün gece seni düşündüm sonra da ben", "dün gece seni ben"))
    }

    func testRepeatedWordsAreTakenForTheFirstOnes() {
        XCTAssertNil(after("Git. Git dedim. Git!", "git"))
        XCTAssertNil(after("Git. Git dedim. Git!", "git git dedim"))
        XCTAssertEqual(LineEnd.sureMillis, after("Git. Git dedim. Git!", "git git dedim git"))
        XCTAssertNil(after("Hayır, hayır, hayır!", "hayır hayır"))
    }

    func testShortLines() {
        XCTAssertEqual(LineEnd.sureMillis, after("Evet.", "evet"))
        XCTAssertNil(after("Evet.", "şey"))
        XCTAssertNil(after("Tamam anne.", "tamam"))
        XCTAssertEqual(LineEnd.likelyMillis, after("Tamam anne.", "anne"))
        XCTAssertNil(after("Evet.", ""))
    }

    func testDirectionsAreNotSpoken() {
        XCTAssertEqual(LineEnd.sureMillis, after("Seni özledim. (kapıya doğru yürür)", "seni özledim"))
    }

    func testTextHeardBeforeAPauseIsKept() {
        var heard = HeardText()
        XCTAssertTrue(heard.partial("bu kapıyı"))
        XCTAssertFalse(heard.partial("bu kapıyı"))
        XCTAssertTrue(heard.partial("bu kapıyı bir daha"))
        XCTAssertTrue(heard.partial("açarsan seni"))
        XCTAssertEqual("bu kapıyı bir daha açarsan seni", heard.all)
        heard.result("açarsan seni burada")
        XCTAssertTrue(heard.partial("istemem"))
        XCTAssertEqual("bu kapıyı bir daha açarsan seni burada istemem", heard.all)
    }

    func testACorrectionReplacesTheRunningText() {
        var heard = HeardText()
        heard.partial("bu kapı bir")
        heard.partial("bu kapıyı bir daha")
        XCTAssertEqual("bu kapıyı bir daha", heard.all)
        heard.keepRunning()
        XCTAssertEqual("bu kapıyı bir daha", heard.all)
    }
}
