import Combine
import MemoCore
import SwiftUI

/// The ready plays, scenes and monologues: the lists, a play's page, picking a role in it, a
/// monologue's page and learning it part by part. What someone starts with is put in the library.
final class ReadyViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    enum Action {
        case add, practise, listen, film
    }

    private static let languageKey = "ready_language"
    /// The part of a monologue to go on with.
    private static let partPrefix = "memorize_part_"

    // The lists.
    @Published private(set) var kind = ReadyTexts.Kind.plays
    @Published private(set) var filters: [ReadyTexts.Kind: ReadyTexts.Filter] = [:]
    @Published var query = ""

    // The open play, or a short scene that is not in one of the plays.
    @Published private(set) var play: ReadyTexts.Play?
    @Published private(set) var scene: ReadyTexts.ShortScene?
    @Published var openAct = -1
    @Published var section = -1
    @Published var role: String?

    // The open monologue.
    @Published private(set) var monologue: ReadyTexts.Monologue?
    @Published var openNote: String? = "happening"
    @Published private(set) var part = 0
    @Published var visibility = LineVisibility.full
    @Published var peek = false

    private var loaded: [ScriptLanguage: ReadyTexts] = [:]
    /// The lists are being downloaded, or that did not work.
    @Published private(set) var loading = false
    @Published private(set) var failed = false
    /// The same for the text of the open play or scene.
    @Published private var textLoading = false
    @Published private(set) var textFailed = false
    /// What someone tapped before the text was there.
    private var afterText: (() -> Void)?
    /// Coming back to the app looks again after 15 minutes; a new start always looks.
    private var checked: Date?
    private let store = ReadyStore(folder: FileManager.default
        .urls(for: .applicationSupportDirectory, in: .userDomainMask)[0].appendingPathComponent("ready"))
    private var parsed: (key: String, scene: ScriptScene)?

    // MARK: - The texts

    /// The language of the ready texts: the one picked here, otherwise the app's own where there are texts.
    var language: ScriptLanguage {
        if let saved = defaults.string(forKey: Self.languageKey),
           let picked = ReadyTexts.languages.first(where: { $0.code == saved }) {
            return picked
        }
        return ReadyTexts.language(for: Strings.interfaceLanguage)
    }

    /// The lists in the language they are shown in; nil while they are not on the phone yet.
    var texts: ReadyTexts? {
        load(language)
    }

    private func load(_ language: ScriptLanguage) -> ReadyTexts? {
        if let texts = loaded[language] {
            return texts
        }
        guard let texts = store.texts(language) else {
            return nil
        }
        loaded[language] = texts
        return texts
    }

    /// Gets the newest lists from memostage.com: when the app opens, and when a list is missing.
    func refresh() {
        let recent = checked.map { abs($0.timeIntervalSinceNow) < 15 * 60 } ?? false
        guard !loading, texts == nil || !recent else {
            return
        }
        loading = true
        failed = false
        let wanted = language
        Task { @MainActor in
            let worked = (try? await self.store.refresh(wanted, Self.download)) != nil
            if worked {
                self.checked = Date()
            }
            if self.texts == nil, self.store.adopt() {
                self.loaded.removeAll()
            }
            self.loading = false
            self.failed = !worked && wanted == self.language
            if wanted != self.language, self.texts == nil {
                self.refresh()
            }
        }
    }

    private var textPath: String? {
        guard let texts else {
            return nil
        }
        return play.map(texts.path(of:)) ?? scene.map(texts.path(of:))
    }

    /// Whether the text of the open play or scene is on the phone.
    var hasText: Bool {
        textPath.map(store.has) ?? false
    }

    func loadText() {
        guard !textLoading, !hasText, let path = textPath else {
            return
        }
        textLoading = true
        textFailed = false
        let wanted = language
        Task { @MainActor in
            try? await self.store.fetch(path, wanted, Self.download)
            self.textLoading = false
            let onPlay = self.screen == .readyPlay || self.screen == .readyRole
            if path != self.textPath, onPlay, !self.hasText {
                // Another text was opened meanwhile, and its page waits for its own.
                self.loadText()
                return
            }
            if !self.hasText, onPlay, self.store.adopt() {
                // The site changed since the lists were read.
                self.loaded.removeAll()
                self.parsed = nil
                self.play = self.texts?.play(self.play?.slug)
                self.scene = self.texts?.scenes.first { $0.id == self.scene?.id }
                if self.play == nil && self.scene == nil || self.section >= self.play?.sections.count ?? 1 {
                    self.show(.ready)
                    return
                }
            }
            self.textFailed = !self.hasText
            let then = self.afterText
            self.afterText = nil
            if onPlay, let then {
                if self.textFailed {
                    self.notifyKey("ready_failed")
                } else {
                    then()
                }
            }
        }
    }

    /// Puts the open play in the library, once its text is there.
    func add() {
        if hasText {
            start(.add, role: nil)
        } else {
            afterText = { self.start(.add, role: nil) }
            loadText()
        }
    }

    private static func download(_ path: String) async throws -> Data {
        guard let url = URL(string: "https://memostage.com/app/ready/" + path) else {
            throw URLError(.badURL)
        }
        let request = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 30)
        let (data, response) = try await URLSession.shared.data(for: request)
        guard (response as? HTTPURLResponse)?.statusCode == 200 else {
            throw URLError(.badServerResponse)
        }
        return data
    }

    /// Shows texts that were downloaded meanwhile; only while no page of a ready text is open.
    func adoptNewTexts() {
        // Opening a list without texts tries again by itself.
        failed = false
        guard store.adopt() else {
            return
        }
        loaded.removeAll()
        parsed = nil
        play = nil
        scene = nil
        monologue = nil
    }

    /// The ready play a text in the library was made from.
    func readyPlay(ofLibraryId id: String) -> ReadyTexts.Play? {
        guard let parts = ReadyTexts.parts(ofLibraryId: id) else {
            return nil
        }
        return load(parts.language)?.play(parts.textId)
    }

    /// The author without the translator, who is named on the text's own page.
    static func credit(_ by: String) -> String {
        by.replacingOccurrences(
            of: "\\s*[.·,(]\\s*(Çeviren|Çeviri|Translated|Translation|Traduzione|Tradotto|Traduttore)\\b.*", with: "",
            options: .regularExpression)
    }

    func properName(_ role: String) -> String {
        RoleNames.proper(role, locale: language.locale)
    }

    // MARK: - Lists

    static func kindName(_ kind: ReadyTexts.Kind) -> String {
        switch kind {
        case .plays: return L("ready_plays")
        case .scenes: return L("ready_scenes")
        case .monologues: return L("ready_monologues")
        }
    }

    /// How many there are of each kind; nil while the lists are not on the phone.
    var counts: [Int]? {
        texts.map { [$0.plays.count, $0.scenes.count, $0.monologues.count] }
    }

    /// Opens the list on one kind, with nothing searched or filtered.
    func openList(_ value: ReadyTexts.Kind) {
        filters[value] = nil
        pick(value)
        show(.ready)
    }

    func pick(_ value: ReadyTexts.Kind) {
        kind = value
        query = ""
    }

    func toggle(_ filter: ReadyTexts.Filter) {
        filters[kind] = filters[kind] == filter ? nil : filter
    }

    func clearSearch() {
        query = ""
        filters[kind] = nil
    }

    func chooseLanguage() {
        let options = ReadyTexts.languages
        choose(L("ready_language"), options.map { L($0.labelKey) }, selected: options.firstIndex(of: language)) { index in
            self.defaults.set(options[index].code, forKey: Self.languageKey)
            self.query = ""
            self.filters.removeAll()
            self.failed = false
            self.refresh()
            self.objectWillChange.send()
        }
    }

    // MARK: - A play

    func open(_ value: ReadyTexts.Play) {
        play = value
        scene = nil
        role = nil
        section = -1
        openAct = -1
        textFailed = false
        afterText = nil
        show(.readyPlay)
    }

    func open(_ value: ReadyTexts.ShortScene) {
        role = nil
        textFailed = false
        afterText = nil
        if let slug = value.play, let whole = texts?.play(slug) {
            play = whole
            scene = nil
            section = value.section
        } else {
            play = nil
            scene = value
            section = -1
        }
        show(.readyRole)
    }

    func open(_ pick: ReadyTexts.Pick) {
        if let monologue = texts?.monologue(pick.monologue) {
            open(monologue)
        } else {
            pickRole(in: pick.section)
        }
    }

    func pickRole(in index: Int) {
        section = index
        scene = nil
        role = nil
        show(.readyRole)
    }

    static func actName(_ play: ReadyTexts.Play, _ act: Int) -> String {
        act >= 1 && act <= play.acts.count ? play.acts[act - 1] : L("act_number", act)
    }

    static func sectionName(_ entry: ReadyTexts.Section) -> String {
        entry.title.isEmpty ? L("scene_number", entry.number) : entry.title
    }

    /// A scene's name with its act, for the places that do not show the acts.
    static func fullName(_ play: ReadyTexts.Play, _ index: Int) -> String {
        guard play.sections.indices.contains(index) else {
            return L("ready_whole_play")
        }
        let entry = play.sections[index]
        return play.actCount > 1 ? actName(play, entry.act) + " · " + sectionName(entry) : sectionName(entry)
    }

    func chooseSection() {
        guard let play else {
            return
        }
        choose(L("ready_section"), (-1..<play.sections.count).map { Self.fullName(play, $0) }, selected: section + 1) { index in
            self.section = index - 1
        }
    }

    // MARK: - Picking a role

    private var openText: String {
        textPath.flatMap(store.text) ?? ""
    }

    /// The part of the open play or scene that will be rehearsed, as the rehearsal reads it.
    var target: ScriptScene {
        guard hasText else {
            return .empty
        }
        let key = language.code + "/" + (play?.slug ?? "") + "/" + (scene?.id ?? "")
        if parsed?.key != key {
            parsed = (key, ScriptScene.parse(openText))
        }
        return parsed?.scene.forSection(section) ?? .empty
    }

    /// The roles of the scene with their number of lines, the largest first.
    var roles: [(name: String, lines: Int)] {
        let scene = target
        var counts: [String: Int] = [:]
        for line in scene.lines {
            counts[line.role, default: 0] += 1
        }
        // Spelled out step by step: as one chained expression it takes the compiler too long.
        var ranked: [(index: Int, name: String, lines: Int)] = []
        for (index, name) in scene.roles.enumerated() {
            ranked.append((index: index, name: name, lines: counts[name] ?? 0))
        }
        ranked.sort { first, second in
            if first.lines != second.lines {
                return first.lines > second.lines
            }
            return first.index < second.index
        }
        return ranked.map { entry in (name: entry.name, lines: entry.lines) }
    }

    func start(_ action: Action, role: String?) {
        guard let texts, let title = play?.title ?? scene?.title,
              let textId = play?.slug ?? scene.map({ "scene-" + $0.id }) else {
            return
        }
        open(Choice(action: action, id: texts.libraryId(textId), title: title, text: openText, category: .roleRehearsal,
                    language: texts.language, section: action == .add ? -1 : section, sections: play?.sections.count ?? 1,
                    role: role))
    }

    // MARK: - A monologue

    func open(_ value: ReadyTexts.Monologue) {
        monologue = value
        openNote = "happening"
        show(.readyMonologue)
    }

    func start(_ action: Action, _ monologue: ReadyTexts.Monologue) {
        guard let texts else {
            return
        }
        open(Choice(action: action, id: texts.libraryId("speech-" + monologue.id), title: monologue.title,
                    text: monologue.text, category: .poemOrMonologue, language: texts.language, section: -1, sections: 1,
                    role: nil))
    }

    private func partKey(_ monologue: ReadyTexts.Monologue) -> String {
        Self.partPrefix + (texts?.libraryId("speech-" + monologue.id) ?? monologue.id)
    }

    func savedPart(_ monologue: ReadyTexts.Monologue) -> Int {
        max(0, min(defaults.integer(forKey: partKey(monologue)), monologue.parts.count - 1))
    }

    func memorize(_ monologue: ReadyTexts.Monologue) {
        part = savedPart(monologue)
        visibility = .full
        peek = false
        start(.add, monologue)
        show(.memorize)
    }

    func move(to target: Int) {
        guard let monologue else {
            return
        }
        part = target
        peek = false
        defaults.set(target >= monologue.parts.count ? 0 : target, forKey: partKey(monologue))
    }

    /// Once more from the first part, with less of the text to see.
    func harder() {
        let levels = LineVisibility.allCases
        let next = min((levels.firstIndex(of: visibility) ?? 0) + 1, levels.count - 1)
        visibility = levels[next]
        move(to: 0)
    }

    // MARK: - Into the library

    private struct Choice {
        let action: Action
        let id: String
        let title: String
        let text: String
        let category: TextCategory
        let language: ScriptLanguage
        let section: Int
        /// How many scenes the text has on the site.
        let sections: Int
        let role: String?
    }

    /// Puts a ready text in the library and starts with it. A copy that is already there is kept as
    /// it is, with the user's own edits; when its scenes changed, they pick the scene themselves.
    private func open(_ choice: Choice) {
        if library.find(choice.id) == nil {
            guard !choice.text.isEmpty else {
                return
            }
            library.put(id: choice.id, title: choice.title, text: choice.text, category: choice.category,
                        language: choice.language)
        }
        guard let entry = library.find(choice.id) else {
            return
        }
        if choice.action == .add {
            // The memorising screen adds its text quietly on the way.
            if screen != .readyMonologue {
                notifyKey("ready_added")
            }
            return
        }
        session.category = entry.category
        session.language = entry.language
        let parsed = session.parseScript(entry.text)
        if parsed.roles.isEmpty {
            editor.openEditor(id: entry.id, title: entry.title, text: entry.text)
            return
        }
        session.scriptId = entry.id
        session.scriptTitle = entry.title
        session.script = entry.text
        session.fullScene = parsed
        rehearsal.reviewBase = nil
        let sameScenes = choice.section < 0 || parsed.sections.count == choice.sections
        session.sectionIndex = sameScenes && choice.section < parsed.sections.count ? choice.section : -1
        session.scene = parsed.forSection(session.sectionIndex)
        session.rememberSection()
        if let role = choice.role, session.scene.roles.contains(role) {
            session.pickRole(role)
        }
        session.ensureRole()
        if choice.action == .film {
            rehearsal.film()
        } else if !sameScenes {
            app.openFresh(.sections)
        } else {
            app.startOver()
            rehearsal.run(choice.action == .listen ? .listen : .practice)
        }
    }
}
