import Foundation

/// A scanned page after tidying: whether it is part of the play, its rows, and whether the tidying
/// answered for it (false when the phone's own reading was kept).
public struct TidiedPage: Equatable, Sendable {
    public var play: Bool
    public var rows: [String]
    public var tidied: Bool

    public init(play: Bool, rows: [String], tidied: Bool) {
        self.play = play
        self.rows = rows
        self.tidied = tidied
    }
}

/// The last step of tidying scanned pages, the same as the Android `TidyCast`: the names that start
/// speeches are checked once more, against each other and the play's list of characters, so a
/// misread name ("WARR3N") joins the right character and a heading ("SAHNE"), words of a sentence
/// ("husus var") or a direction about several characters ("BLORE ve VERA aynı anda") never becomes
/// a role. Collecting the names and applying the answer live here; the app asks the Worker.
public enum TidyCast {
    /// The Worker takes up to 150 names; a play has far fewer speakers.
    public static let maxNames = 150
    private static let examples = 2
    private static let exampleLength = 150
    private static let castRows = 40
    private static let sentenceMark = JRegex(".*[.;!?\"“”].*")
    private static let spaces = JRegex("\\s+")
    private static let separators = JRegex("[\\s,;]+")

    public enum Kind: String, Sendable {
        case character, same, heading, sentence, direction

        /// An unknown kind keeps the name as a character.
        public init(answer: String?) {
            self = Kind(rawValue: answer ?? "") ?? .character
        }
    }

    /// A name that starts speeches, how often, and the start of its first speeches.
    public struct Name: Equatable, Sendable {
        public let name: String
        public var count: Int
        public var examples: [String]
    }

    /// What the check said about one name: the name to use for a character, or what it is instead.
    public struct Decision: Equatable, Sendable {
        public let kind: Kind
        public let use: String

        public init(kind: Kind, use: String) {
            self.kind = kind
            self.use = use
        }
    }

    /// The name a tidied row starts with ("ORGON: text"), or nil for a heading, a direction, the
    /// list of characters or plain text. Loose on purpose: whatever looks like a speaker is checked.
    public static func speaker(_ row: String) -> String? {
        if row.hasPrefix("*") || row.hasPrefix("(") {
            return nil
        }
        let colon = JText.indexOf(row, ": ")
        if colon < 1 || colon > 40 {
            return nil
        }
        let name = JText.trim(JText.sub(row, 0, colon))
        guard let first = name.unicodeScalars.first, JText.isLetter(first) else {
            return nil
        }
        if sentenceMark.isMatch(name) || spaces.split(name).count > 6 {
            return nil
        }
        return name
    }

    private static func speech(_ row: String) -> String {
        JText.trim(JText.sub(row, JText.indexOf(row, ": ") + 2))
    }

    /// The role names that rows start with, as "ROLE: text" writes them, for the next pages to
    /// write the same way; a heading or a direction about several characters is left out, so the
    /// next pages do not repeat it.
    public static func rolesOf(_ rows: [String]) -> [String] {
        var roles: [String] = []
        for row in rows {
            let colon = JText.indexOf(row, ": ")
            if colon > 1 && colon <= 40 && !row.hasPrefix("*") && !row.hasPrefix("(") {
                let name = JText.trim(JText.sub(row, 0, colon))
                if ScriptScene.isRoleName(name) && !ScriptScene.notACharacter(name)
                    && !ScriptScene.isJointCue(name) && !roles.contains(name) {
                    roles.append(name)
                }
            }
        }
        return roles
    }

    /// Every name that starts a speech on a tidied play page, in the order they first speak.
    public static func names(_ pages: [TidiedPage]) -> [Name] {
        var found: [Name] = []
        var index: [String: Int] = [:]
        for page in pages where page.tidied && page.play {
            for row in page.rows {
                guard let name = speaker(row) else {
                    continue
                }
                var at = index[name]
                if at == nil {
                    if found.count >= maxNames {
                        continue
                    }
                    found.append(Name(name: name, count: 0, examples: []))
                    at = found.count - 1
                    index[name] = at
                }
                let i = at!
                found[i].count += 1
                let text = speech(row)
                if found[i].examples.count < examples && !text.isEmpty {
                    found[i].examples.append(JText.length(text) > exampleLength ? JText.sub(text, 0, exampleLength) : text)
                }
            }
        }
        return found
    }

    /// The rows the tidying wrapped in asterisks: the list of characters and who is on stage.
    public static func castList(_ pages: [TidiedPage]) -> [String] {
        var rows: [String] = []
        for page in pages where page.tidied && page.play {
            for row in page.rows where JText.length(row) > 2 && row.hasPrefix("*") && row.hasSuffix("*") {
                let text = JText.trim(JText.sub(row, 1, JText.length(row) - 1))
                rows.append(JText.length(text) > 300 ? JText.sub(text, 0, 300) : text)
                if rows.count == castRows {
                    return rows
                }
            }
        }
        return rows
    }

    /// The pages with the check's answer applied: a misread name takes the right one, a heading
    /// becomes a heading row (with what followed it as a direction), words of a sentence go back
    /// onto the speech they were cut from, and a direction about several characters becomes that
    /// direction followed by the speech once for each of them. Pages the tidying did not touch, and
    /// names the answer does not mention, stay as they are.
    public static func apply(_ pages: [TidiedPage], _ decisions: [String: Decision]) -> [TidiedPage] {
        var characters: [String] = []
        for decision in decisions.values.sorted(by: { $0.use < $1.use })
        where decision.kind == .character && !characters.contains(decision.use) {
            characters.append(decision.use)
        }
        var result = pages
        var previous: Int?
        for p in result.indices where result[p].tidied && result[p].play {
            var rows: [String] = []
            for row in result[p].rows {
                guard let name = speaker(row), let decision = decisions[name] else {
                    rows.append(row)
                    continue
                }
                let text = speech(row)
                switch decision.kind {
                case .character, .same:
                    rows.append(decision.use + ": " + text)
                case .heading:
                    rows.append(name)
                    if !text.isEmpty {
                        rows.append("(" + text + ")")
                    }
                case .sentence:
                    if let last = rows.indices.last {
                        if speaker(rows[last]) != nil {
                            rows[last] += " " + row
                        } else {
                            rows.append(row)
                        }
                    } else if let before = previous, let last = result[before].rows.indices.last,
                              speaker(result[before].rows[last]) != nil {
                        result[before].rows[last] += " " + row
                    } else {
                        rows.append(row)
                    }
                case .direction:
                    let speakers = speakersIn(name, characters)
                    rows.append("(" + name + ")")
                    if speakers.isEmpty {
                        if !text.isEmpty {
                            rows.append("(" + text + ")")
                        }
                    } else {
                        for speaker in speakers {
                            rows.append(speaker + ": " + text)
                        }
                    }
                }
            }
            result[p].rows = rows
            previous = p
        }
        return result
    }

    /// The characters a direction names, in its order: "BLORE ve VERA aynı anda" gives BLORE, VERA.
    public static func speakersIn(_ direction: String, _ characters: [String]) -> [String] {
        let text = " " + separators.replaceAll(JText.upperTurkish(direction), " ") + " "
        var places: [(Int, Int)] = []
        for (i, character) in characters.enumerated() {
            let name = " " + spaces.replaceAll(JText.upperTurkish(character), " ") + " "
            let at = JText.indexOf(text, name)
            if at >= 0 {
                places.append((at, i))
            }
        }
        places.sort { $0.0 != $1.0 ? $0.0 < $1.0 : $0.1 < $1.1 }
        return places.map { characters[$0.1] }
    }
}
