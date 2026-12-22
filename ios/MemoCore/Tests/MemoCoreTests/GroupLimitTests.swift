import XCTest
@testable import MemoCore

/// The same cases as the Android `GroupLimitTest`.
final class GroupLimitTests: XCTestCase {
    func testFirstGroupIsFree() {
        XCTAssertTrue(EnsembleRules.mayAddGroup(premium: false, current: [], target: nil))
        XCTAssertTrue(EnsembleRules.mayAddGroup(premium: false, current: [], target: "a"))
    }

    func testSecondGroupNeedsPremium() {
        XCTAssertFalse(EnsembleRules.mayAddGroup(premium: false, current: ["a"], target: nil))
        XCTAssertFalse(EnsembleRules.mayAddGroup(premium: false, current: ["a"], target: "b"))
        XCTAssertTrue(EnsembleRules.mayAddGroup(premium: true, current: ["a", "b", "c"], target: "d"))
    }

    func testOpeningAGroupYouAreInIsAlwaysAllowed() {
        XCTAssertTrue(EnsembleRules.mayAddGroup(premium: false, current: ["a", "b"], target: "b"))
    }
}
