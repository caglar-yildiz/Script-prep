import Foundation

/// When to ask for a store review: once the actor has run a few rehearsals to their last line over
/// a few days, and then not again for months. The store decides whether its review sheet appears
/// at all and never says whether the actor rated, so asking only marks the time.
///
/// A port of the Android `ReviewPrompt`, with the same numbers.
public enum ReviewPrompt {
    /// Rehearsals run to the last line since the app last asked.
    public static let completedRehearsals = 3
    /// Days since the app was first used.
    public static let firstUseDays = 3
    /// Days between two requests, well inside the stores' own limits.
    public static let daysBetweenAsks = 120
    static let day: TimeInterval = 24 * 60 * 60

    /// Whether to ask now. Without a known first use it never asks; a nil last request is never asked.
    public static func shouldAsk(completed: Int, firstUse: Date?, lastAsked: Date?, now: Date) -> Bool {
        guard completed >= completedRehearsals, let firstUse,
              now.timeIntervalSince(firstUse) >= Double(firstUseDays) * day else {
            return false
        }
        guard let lastAsked else {
            return true
        }
        return now.timeIntervalSince(lastAsked) >= Double(daysBetweenAsks) * day
    }
}
