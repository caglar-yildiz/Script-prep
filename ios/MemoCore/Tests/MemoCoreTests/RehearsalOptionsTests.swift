import XCTest
@testable import MemoCore

/// The same cases as the Android `RehearsalOptionsTest`, so both apps skip ahead alike.
final class RehearsalOptionsTests: XCTestCase {
    private let scene = ScriptScene.parse("ECE: Bir.\nMERT: İki.\nMERT: Üç.\nDOKTOR: Dört.\nMERT: Beş.\nECE: Altı.")

    func testFindsTheActorsNextLineAfterTheCurrentOne() {
        XCTAssertEqual(5, RehearsalOptions.nextOwnLine(scene.lines, selectedRole: "ECE", after: 0))
        XCTAssertEqual(5, RehearsalOptions.nextOwnLine(scene.lines, selectedRole: "ECE", after: 2))
        XCTAssertEqual(2, RehearsalOptions.nextOwnLine(scene.lines, selectedRole: "MERT", after: 1))
    }

    func testHasNoNextLineAfterTheActorsLast() {
        XCTAssertEqual(-1, RehearsalOptions.nextOwnLine(scene.lines, selectedRole: "ECE", after: 5))
        XCTAssertEqual(-1, RehearsalOptions.nextOwnLine(scene.lines, selectedRole: "DOKTOR", after: 3))
        XCTAssertEqual(-1, RehearsalOptions.nextOwnLine(scene.lines, selectedRole: nil, after: 0))
    }

    func testListeningReadsEveryLineAndPractisingWaitsForTheActors() {
        XCTAssertTrue(RehearsalOptions.shouldSpeak(mode: .listen, selectedRole: "ECE", lineRole: "ECE"))
        XCTAssertTrue(RehearsalOptions.shouldSpeak(mode: .practice, selectedRole: "ECE", lineRole: "MERT"))
        XCTAssertFalse(RehearsalOptions.shouldSpeak(mode: .practice, selectedRole: "ECE", lineRole: "ECE"))
    }
}
