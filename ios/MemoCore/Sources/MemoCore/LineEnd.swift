import Foundation

/// Tells from the words heard so far whether the actor has reached the end of a line, so that a
/// pause in the middle of it never moves the scene on. The same rules as Android's LineEnd.
public enum LineEnd {
    /// The last words were heard: only a breath to be sure nothing follows.
    public static let sureMillis = 400
    /// Something was said where the last words belong, but it was not quite them.
    public static let likelyMillis = 900

    /// Share of the line that must have been heard, in order, before its end counts.
    private static let enough = 0.6
    /// How many of the last words are looked at, and how many of those must have been heard.
    private static let lastWords = 3
    private static let lastWordsHeard = 2
    /// From this many words on, up to two misheard words at the very end are forgiven.
    private static let longLine = 5
    private static let forgiven = 2

    private static let directions = JRegex("\\([^)]*\\)|\\[[^\\]]*\\]")

    /// How long to wait, with no new words, before moving on; nil while the actor is still inside
    /// the line.
    public static func pauseAfter(line: String, heard: String, locale: Locale) -> Int? {
        let said = LineCoverage.words(heard, locale)
        if said.isEmpty {
            return nil
        }
        // Directions inside a line, such as (gülerek), are not spoken.
        var wanted = LineCoverage.words(directions.replaceAll(line, " "), locale)
        if wanted.isEmpty {
            wanted = LineCoverage.words(line, locale)
        }
        if wanted.isEmpty {
            return likelyMillis
        }
        let count = wanted.count
        let spoken = said.map(Array.init)
        var matches = [[Int]](repeating: [Int](repeating: 0, count: said.count + 1), count: count + 1)
        for i in 1...count {
            let word = Array(wanted[i - 1])
            for j in 1...said.count {
                matches[i][j] = max(matches[i - 1][j], matches[i][j - 1])
                if alike(word, spoken[j - 1]) {
                    matches[i][j] = max(matches[i][j], matches[i - 1][j - 1] + 1)
                }
            }
        }
        let best = matches[count][said.count]
        if best == 0 {
            return nil
        }
        // The earliest place in the line that explains what was heard: a repeated word is taken for
        // its first occurrence, so the end is not assumed too soon.
        var reached = count
        while matches[reached - 1][said.count] == best {
            reached -= 1
        }
        var lastMatch = said.count
        while matches[reached][lastMatch - 1] == best {
            lastMatch -= 1
        }
        let missing = count - reached
        let unknown = said.count - lastMatch
        if missing == 0 && count == 2 && best == 1 {
            return likelyMillis
        }
        if Double(best) < enough * Double(count) {
            return nil
        }
        if missing == 0 {
            let atEnd = best - matches[max(0, count - lastWords)][lastMatch]
            return atEnd >= min(lastWordsHeard, count) ? sureMillis : nil
        }
        return count >= longLine && missing <= forgiven && unknown >= missing ? likelyMillis : nil
    }

    /// The same word, give or take a letter in four (two at most) for recognition slips.
    private static func alike(_ wanted: [Character], _ said: [Character]) -> Bool {
        if wanted == said {
            return true
        }
        let allowed = min(2, min(wanted.count, said.count) / 4)
        return allowed > 0 && abs(wanted.count - said.count) <= allowed && distance(wanted, said) <= allowed
    }

    private static func distance(_ a: [Character], _ b: [Character]) -> Int {
        var previous = Array(0...b.count)
        for i in 1...a.count {
            var row = [i] + [Int](repeating: 0, count: b.count)
            for j in 1...b.count {
                let change = a[i - 1] == b[j - 1] ? 0 : 1
                row[j] = min(previous[j - 1] + change, min(previous[j], row[j - 1]) + 1)
            }
            previous = row
        }
        return previous[b.count]
    }
}

/// What has been heard of one line, over any number of listening rounds. Some recognisers begin
/// their running text again after a pause; what they had before it is kept.
public struct HeardText {
    private var kept = ""
    private var running = ""

    public init() {}

    public mutating func clear() {
        kept = ""
        running = ""
    }

    /// The recogniser's running text; true when it says something new.
    @discardableResult
    public mutating func partial(_ text: String) -> Bool {
        let next = JText.trim(text)
        if next.isEmpty || next == running {
            return false
        }
        if Self.startsOver(running, next) {
            keepRunning()
        }
        running = next
        return true
    }

    /// The recogniser's last word on what was said since the running text began.
    public mutating func result(_ text: String) {
        partial(text)
        keepRunning()
    }

    /// Listening ended without a result: the running text is all there is.
    public mutating func keepRunning() {
        kept = all
        running = ""
    }

    public var all: String {
        JText.trim(kept + " " + running)
    }

    /// A much shorter text with another beginning is a new one, not a correction.
    private static func startsOver(_ before: String, _ now: String) -> Bool {
        let old = before.split(whereSeparator: \.isWhitespace)
        let fresh = now.split(whereSeparator: \.isWhitespace)
        return old.count >= 3 && fresh.count * 2 <= old.count && old[0].lowercased() != fresh[0].lowercased()
    }
}
