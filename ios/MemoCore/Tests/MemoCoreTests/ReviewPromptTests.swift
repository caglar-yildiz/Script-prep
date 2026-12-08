import XCTest
@testable import MemoCore

/// The same cases as the Android `ReviewPromptTest`, so both apps ask at the same moments.
final class ReviewPromptTests: XCTestCase {
    private let installed = Date(timeIntervalSince1970: 1_780_000_000)

    private func day(_ days: Double) -> Date {
        installed.addingTimeInterval(days * ReviewPrompt.day)
    }

    func testAsksAfterThreeRehearsalsOverThreeDays() {
        XCTAssertTrue(ReviewPrompt.shouldAsk(completed: 3, firstUse: installed, lastAsked: nil, now: day(3)))
        XCTAssertTrue(ReviewPrompt.shouldAsk(completed: 8, firstUse: installed, lastAsked: nil, now: day(40)))
    }

    func testWaitsForEnoughRehearsals() {
        XCTAssertFalse(ReviewPrompt.shouldAsk(completed: 0, firstUse: installed, lastAsked: nil, now: day(30)))
        XCTAssertFalse(ReviewPrompt.shouldAsk(completed: 2, firstUse: installed, lastAsked: nil, now: day(30)))
    }

    func testWaitsThreeDaysAfterTheFirstUse() {
        XCTAssertFalse(ReviewPrompt.shouldAsk(completed: 5, firstUse: installed, lastAsked: nil, now: installed))
        XCTAssertFalse(ReviewPrompt.shouldAsk(completed: 5, firstUse: installed, lastAsked: nil,
                                              now: day(3).addingTimeInterval(-0.001)))
        // A clock set back before the first use never asks.
        XCTAssertFalse(ReviewPrompt.shouldAsk(completed: 5, firstUse: installed, lastAsked: nil, now: day(-1)))
    }

    func testNeverAsksWithoutAKnownFirstUse() {
        XCTAssertFalse(ReviewPrompt.shouldAsk(completed: 5, firstUse: nil, lastAsked: nil, now: day(30)))
    }

    func testAsksAgainOnlyAfterOneHundredTwentyDays() {
        XCTAssertFalse(ReviewPrompt.shouldAsk(completed: 5, firstUse: installed, lastAsked: day(10), now: day(129)))
        XCTAssertTrue(ReviewPrompt.shouldAsk(completed: 5, firstUse: installed, lastAsked: day(10), now: day(130)))
        // A clock set back before the last request waits.
        XCTAssertFalse(ReviewPrompt.shouldAsk(completed: 5, firstUse: installed, lastAsked: day(10), now: day(5)))
    }
}
