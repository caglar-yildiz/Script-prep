import XCTest
@testable import MemoCore

/// The same cases as the Android `RecordingChoiceTest`, so both apps play the same take.
final class EnsembleVoiceTests: XCTestCase {
    func testNewActorReplacesTheOneWhoGaveUpTheRole() {
        // X recorded the whole role first; Y took the role over and recorded it again.
        XCTAssertEqual(EnsembleRules.preferredVoice(["x": 100, "y": 200], holders: ["y"]), "y")
    }

    func testCurrentActorWinsEvenWithOlderTakes() {
        XCTAssertEqual(EnsembleRules.preferredVoice(["x": 300, "y": 200], holders: ["y"]), "y")
    }

    func testNewestTakeWinsWhenTheCastIsUnknown() {
        XCTAssertEqual(EnsembleRules.preferredVoice(["x": 100, "y": 200], holders: nil), "y")
        XCTAssertEqual(EnsembleRules.preferredVoice(["x": 300, "y": 200], holders: []), "x")
    }

    func testNewestTakeWinsAmongActorsSharingARole() {
        XCTAssertEqual(EnsembleRules.preferredVoice(["a": 100, "b": 200, "c": 900], holders: ["a", "b"]), "b")
    }

    func testTiesGoToTheSameVoiceOnEveryDevice() {
        XCTAssertEqual(EnsembleRules.preferredVoice(["b": 100, "a": 100], holders: nil), "a")
    }

    func testReadsTheUidFromAFileName() {
        XCTAssertEqual(EnsembleRules.uidOf("0a1b2c_uid123.m4a"), "uid123")
        XCTAssertNil(EnsembleRules.uidOf("0a1b2c_uid123.m4a.part"))
        XCTAssertNil(EnsembleRules.uidOf("nouid.m4a"))
        XCTAssertNil(EnsembleRules.uidOf("_x.m4a"))
    }
}
