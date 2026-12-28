import Foundation

/// The ready texts of memostage.com: whole plays, scenes and monologues, in Turkish, English and
/// Italian. The files are written by tools/ready-texts/export.mjs and are the ones the Android app
/// ships; ReadyStore keeps them up to date.
public final class ReadyTexts: @unchecked Sendable {
    /// The languages that have ready texts, in the order they are offered.
    public static let languages: [ScriptLanguage] = [.turkish, .english, .italian]
    /// Library ids of ready texts: opening the same text again goes back to the same copy.
    public static let idPrefix = "ready-"

    public enum Kind: String, CaseIterable, Sendable {
        case plays, scenes, monologues
    }

    public enum Filter: String, CaseIterable, Sendable {
        case comedy, drama, tragedy, short, fewActors, mixed, men, women, forWoman, forMan

        public static func of(_ kind: Kind) -> [Filter] {
            switch kind {
            case .plays: return [.comedy, .drama, .tragedy, .short, .fewActors]
            case .scenes: return [.comedy, .drama, .mixed, .men, .women]
            case .monologues: return [.forWoman, .forMan, .drama, .comedy, .short]
            }
        }
    }

    public let language: ScriptLanguage
    public let plays: [Play]
    public let scenes: [ShortScene]
    public let monologues: [Monologue]
    private let file: (String) throws -> Data

    /// Reads the texts of one language; `file` gives the content of a path like "tr/catalog.json".
    public init(language: ScriptLanguage, file: @escaping (String) throws -> Data) throws {
        self.language = language
        self.file = file
        let decoder = JSONDecoder()
        let catalog = try decoder.decode(Catalog.self, from: file(language.code + "/catalog.json"))
        plays = catalog.plays
        scenes = catalog.scenes
        monologues = try decoder.decode([Monologue].self, from: file(language.code + "/speeches.json"))
    }

    private struct Catalog: Decodable {
        let plays: [Play]
        let scenes: [ShortScene]
    }

    /// The texts for someone who reads a language: in that language, or in English where there are none.
    public static func language(for wanted: ScriptLanguage) -> ScriptLanguage {
        languages.contains(wanted) ? wanted : .english
    }

    /// The whole text of a play, the way the app reads it: headings, ROLE: line, (directions).
    public func text(of play: Play) throws -> String {
        String(decoding: try file("\(language.code)/plays/\(play.slug).txt"), as: UTF8.self)
    }

    /// The text of a scene that is not part of a play here.
    public func text(of scene: ShortScene) throws -> String {
        String(decoding: try file("\(language.code)/scenes/\(scene.id).txt"), as: UTF8.self)
    }

    /// Whether everything in the lists leads somewhere, so that a broken update is never shown.
    func isComplete(_ paths: Set<String>) -> Bool {
        let goodPlays = plays.allSatisfy { play in
            !play.sections.isEmpty && paths.contains("\(language.code)/plays/\(play.slug).txt")
                && play.picks.allSatisfy { pick in
                    pick.monologue == nil ? play.sections.indices.contains(pick.section) : monologue(pick.monologue) != nil
                }
        }
        let goodScenes = scenes.allSatisfy { scene in
            guard let slug = scene.play else {
                return paths.contains("\(language.code)/scenes/\(scene.id).txt")
            }
            return play(slug)?.sections.indices.contains(scene.section) == true
        }
        let goodMonologues = monologues.allSatisfy { monologue in
            !monologue.parts.isEmpty && (monologue.how + monologue.words).allSatisfy { $0.count == 2 }
        }
        return !plays.isEmpty && !monologues.isEmpty && goodPlays && goodScenes && goodMonologues
    }

    public func play(_ slug: String?) -> Play? {
        plays.first { $0.slug == slug }
    }

    public func monologue(_ id: String?) -> Monologue? {
        monologues.first { $0.id == id }
    }

    public func libraryId(_ textId: String) -> String {
        Self.idPrefix + language.code + "-" + textId
    }

    /// The language and the text of a library id made by `libraryId`; nil for other texts.
    public static func parts(ofLibraryId id: String?) -> (language: ScriptLanguage, textId: String)? {
        guard let id else {
            return nil
        }
        for language in languages {
            let prefix = idPrefix + language.code + "-"
            if id.hasPrefix(prefix) {
                return (language, String(id.dropFirst(prefix.count)))
            }
        }
        return nil
    }

    public func plays(_ query: String, _ filter: Filter?) -> [Play] {
        plays.filter { $0.passes(filter) && Self.matches(query, [$0.title, $0.author, $0.brief]) }
    }

    public func scenes(_ query: String, _ filter: Filter?) -> [ShortScene] {
        scenes.filter { $0.passes(filter) && Self.matches(query, [$0.title, $0.by, $0.detail] + $0.cast) }
    }

    public func monologues(_ query: String, _ filter: Filter?) -> [Monologue] {
        monologues.filter { $0.passes(filter) && Self.matches(query, [$0.title, $0.quote, $0.by]) }
    }

    /// Every word of the search is somewhere in the text; accents and Turkish dots do not matter.
    static func matches(_ query: String, _ values: [String]) -> Bool {
        let words = fold(query).split(whereSeparator: \.isWhitespace)
        if words.isEmpty {
            return true
        }
        let text = fold(values.joined(separator: " "))
        return words.allSatisfy { text.contains($0) }
    }

    private static let marks = JRegex("\\p{M}+")

    private static func fold(_ value: String) -> String {
        marks.replaceAll(JText.lowerRoot(value.replacingOccurrences(of: "ı", with: "i"))
            .decomposedStringWithCanonicalMapping, "").replacingOccurrences(of: "’", with: "'")
    }

    // MARK: - Texts

    public struct Play: Decodable, Identifiable, Sendable {
        public let slug: String
        public let title: String
        public let author: String
        /// One sentence about the play.
        public let brief: String
        public let lead: String
        public let tags: [String]
        public let tone: String
        public let isShort: Bool
        public let fewActors: Bool
        /// The cover's colours: "", "day" or "night".
        public let look: String
        /// The cover's line drawing in a 64 by 64 box: absolute M, L, C and Z commands.
        public let mark: String
        public let source: String
        /// Names of the acts where the play has its own, otherwise empty.
        public let acts: [String]
        public let sections: [Section]
        public let picks: [Pick]

        public var id: String {
            slug
        }

        private enum Key: String, CodingKey {
            case slug, title, author, short, lead, tags, tone, brief, few, look, mark, source, parts, sections, picks
        }

        public init(from decoder: Decoder) throws {
            let entry = try decoder.container(keyedBy: Key.self)
            slug = try entry.decode(String.self, forKey: .slug)
            title = try entry.decode(String.self, forKey: .title)
            author = try entry.decodeIfPresent(String.self, forKey: .author) ?? ""
            brief = try entry.decodeIfPresent(String.self, forKey: .short) ?? ""
            lead = try entry.decodeIfPresent(String.self, forKey: .lead) ?? ""
            tags = try entry.decodeIfPresent([String].self, forKey: .tags) ?? []
            tone = try entry.decodeIfPresent(String.self, forKey: .tone) ?? ""
            isShort = try entry.decodeIfPresent(Bool.self, forKey: .brief) ?? false
            fewActors = try entry.decodeIfPresent(Bool.self, forKey: .few) ?? false
            look = try entry.decodeIfPresent(String.self, forKey: .look) ?? ""
            mark = try entry.decodeIfPresent(String.self, forKey: .mark) ?? ""
            source = try entry.decodeIfPresent(String.self, forKey: .source) ?? ""
            acts = try entry.decodeIfPresent([String].self, forKey: .parts) ?? []
            sections = try entry.decode([Section].self, forKey: .sections)
            picks = try entry.decodeIfPresent([Pick].self, forKey: .picks) ?? []
        }

        public var actCount: Int {
            sections.map(\.act).max() ?? 0
        }

        /// The whole of a short play; the first suggested scene of a longer one, which is a better start.
        public var firstSection: Int {
            if sections.count < 2 {
                return -1
            }
            return picks.first { $0.monologue == nil && $0.section >= 0 }?.section ?? 0
        }

        func passes(_ filter: Filter?) -> Bool {
            switch filter {
            case nil: return true
            case .short: return isShort
            case .fewActors: return fewActors
            case let filter?: return tone.lowercased() == filter.rawValue
            }
        }
    }

    /// One scene of a play, in the order the app finds them in its text.
    public struct Section: Decodable, Sendable {
        public let act: Int
        public let number: Int
        public let title: String
        public let lines: Int
        public let cast: [String]

        private enum Key: String, CodingKey {
            case act, number, title, lines, cast
        }

        public init(from decoder: Decoder) throws {
            let entry = try decoder.container(keyedBy: Key.self)
            act = try entry.decode(Int.self, forKey: .act)
            number = try entry.decode(Int.self, forKey: .number)
            title = try entry.decodeIfPresent(String.self, forKey: .title) ?? ""
            lines = try entry.decode(Int.self, forKey: .lines)
            cast = try entry.decode([String].self, forKey: .cast)
        }
    }

    /// A good place to start in a play: one of its scenes, or a monologue with notes.
    public struct Pick: Decodable, Sendable {
        public let section: Int
        public let monologue: String?
        public let title: String
        public let detail: String
        public let meta: String

        private enum Key: String, CodingKey {
            case section, speech, title, text, meta
        }

        public init(from decoder: Decoder) throws {
            let entry = try decoder.container(keyedBy: Key.self)
            section = try entry.decodeIfPresent(Int.self, forKey: .section) ?? -1
            monologue = try entry.decodeIfPresent(String.self, forKey: .speech)
            title = try entry.decodeIfPresent(String.self, forKey: .title) ?? ""
            detail = try entry.decodeIfPresent(String.self, forKey: .text) ?? ""
            meta = try entry.decodeIfPresent(String.self, forKey: .meta) ?? ""
        }
    }

    public struct ShortScene: Decodable, Identifiable, Sendable {
        public let id: String
        public let title: String
        public let by: String
        public let detail: String
        public let meta: String
        public let tone: String
        /// "mixed", "men", "women", or empty when the scene is for more or other actors.
        public let who: String
        /// The play it is in, and which of its scenes it is; nil when it is a text of its own.
        public let play: String?
        public let section: Int
        public let lines: Int
        public let cast: [String]

        private enum Key: String, CodingKey {
            case id, title, by, text, meta, tone, who, play, section, lines, cast
        }

        public init(from decoder: Decoder) throws {
            let entry = try decoder.container(keyedBy: Key.self)
            id = try entry.decode(String.self, forKey: .id)
            title = try entry.decode(String.self, forKey: .title)
            by = try entry.decodeIfPresent(String.self, forKey: .by) ?? ""
            detail = try entry.decodeIfPresent(String.self, forKey: .text) ?? ""
            meta = try entry.decodeIfPresent(String.self, forKey: .meta) ?? ""
            tone = try entry.decodeIfPresent(String.self, forKey: .tone) ?? ""
            who = try entry.decodeIfPresent(String.self, forKey: .who) ?? ""
            play = try entry.decodeIfPresent(String.self, forKey: .play)
            section = try entry.decodeIfPresent(Int.self, forKey: .section) ?? -1
            lines = try entry.decodeIfPresent(Int.self, forKey: .lines) ?? 0
            cast = try entry.decodeIfPresent([String].self, forKey: .cast) ?? []
        }

        func passes(_ filter: Filter?) -> Bool {
            switch filter {
            case nil: return true
            case .mixed, .men, .women: return who.lowercased() == filter?.rawValue
            case let filter?: return tone.lowercased() == filter.rawValue
            }
        }
    }

    public struct Monologue: Decodable, Identifiable, Sendable {
        public let id: String
        public let title: String
        public let quote: String
        public let by: String
        public let tags: [String]
        /// "woman", "man" or "any".
        public let who: String
        public let tone: String
        public let isShort: Bool
        public let prose: Bool
        public let parts: [Part]
        public let happening: String
        /// Pairs of a heading and its text.
        public let how: [[String]]
        public let words: [[String]]
        public let learn: [String]
        public let source: String

        private enum Key: String, CodingKey {
            case id, title, quote, by, tags, who, tone, short, prose, parts, happening, how, words, learn, source
        }

        public init(from decoder: Decoder) throws {
            let entry = try decoder.container(keyedBy: Key.self)
            id = try entry.decode(String.self, forKey: .id)
            title = try entry.decode(String.self, forKey: .title)
            quote = try entry.decodeIfPresent(String.self, forKey: .quote) ?? title
            by = try entry.decodeIfPresent(String.self, forKey: .by) ?? ""
            tags = try entry.decodeIfPresent([String].self, forKey: .tags) ?? []
            who = try entry.decodeIfPresent(String.self, forKey: .who) ?? ""
            tone = try entry.decodeIfPresent(String.self, forKey: .tone) ?? ""
            isShort = try entry.decodeIfPresent(Bool.self, forKey: .short) ?? false
            prose = try entry.decodeIfPresent(Bool.self, forKey: .prose) ?? false
            parts = try entry.decode([Part].self, forKey: .parts)
            happening = try entry.decodeIfPresent(String.self, forKey: .happening) ?? ""
            how = try entry.decodeIfPresent([[String]].self, forKey: .how) ?? []
            words = try entry.decodeIfPresent([[String]].self, forKey: .words) ?? []
            learn = try entry.decodeIfPresent([String].self, forKey: .learn) ?? []
            source = try entry.decodeIfPresent(String.self, forKey: .source) ?? ""
        }

        func passes(_ filter: Filter?) -> Bool {
            switch filter {
            case nil: return true
            case .forWoman: return who != "man"
            case .forMan: return who != "woman"
            case .short: return isShort
            case let filter?: return tone.lowercased() == filter.rawValue
            }
        }

        /// The speech as a text of the library: verse line by line, prose by paragraph.
        public var text: String {
            parts.map { $0.lines.joined(separator: prose ? "\n\n" : "\n") }.joined(separator: "\n\n")
        }
    }

    /// A named piece of a monologue, learnt one after the other.
    public struct Part: Decodable, Sendable {
        public let name: String
        public let lines: [String]

        private enum Key: String, CodingKey {
            case name, lines
        }

        public init(from decoder: Decoder) throws {
            let entry = try decoder.container(keyedBy: Key.self)
            name = try entry.decodeIfPresent(String.self, forKey: .name) ?? ""
            lines = try entry.decode([String].self, forKey: .lines)
        }
    }
}
