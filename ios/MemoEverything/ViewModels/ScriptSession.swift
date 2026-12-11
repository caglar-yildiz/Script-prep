import Combine
import Foundation
import MemoCore

/// The text that is open: what it is, its scenes, the scene being practised and the actor's role.
/// The editor, the line editor, the rehearsal and the voices all work on this text.
final class ScriptSession: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    private static let rolePrefix = "role_"

    @Published var category: TextCategory = .roleRehearsal
    /// Language of the open text.
    @Published var language: ScriptLanguage = .turkish
    /// Whether the user chose the text language, so it is not guessed again.
    var languagePicked = false
    @Published var scriptId: String?
    @Published var scriptTitle = ""
    @Published var script = ""
    /// The text as last saved, to tell whether the editor changed it.
    var savedTitle = ""
    var savedScript = ""
    @Published var fullScene: ScriptScene?
    /// The scene being practised: the whole text, one section, or the struggled lines of a review.
    @Published var scene: ScriptScene = .empty
    @Published var sectionIndex = -1
    @Published var role: String?
    /// The text being created goes to ensemble rehearsal to be shared once it is saved.
    var shareAfterSave = false

    func parseScript(_ value: String) -> ScriptScene {
        category.parse(value, narrator: narrator)
    }

    /// Forgets the open text, after it was deleted.
    func close() {
        scriptId = nil
        scriptTitle = ""
        script = ""
        savedTitle = ""
        savedScript = ""
        fullScene = nil
        editor.editorReturn = .home
    }

    // MARK: - Sections

    func beginScript(_ parsed: ScriptScene) {
        fullScene = parsed
        sectionIndex = -1
        scene = parsed
        // The role picked the last time this text was open, rather than its first role.
        if let savedRole = defaults.string(forKey: roleKey), parsed.roles.contains(savedRole) {
            role = savedRole
        }
        ensureRole()
        show(hasNamedSections ? .sections : .setup)
    }

    var hasNamedSections: Bool {
        fullScene?.sections.contains { !$0.title.isEmpty } ?? false
    }

    func selectSection(_ index: Int) {
        sectionIndex = index
        scene = fullScene?.forSection(index) ?? .empty
        ensureRole()
        show(.setup)
    }

    func ensureRole() {
        if !scene.roles.isEmpty && !(role.map(scene.roles.contains) ?? false) {
            role = scene.roles[0]
        }
    }

    func sectionTitle(_ index: Int) -> String {
        guard let fullScene, index >= 0, index < fullScene.sections.count else {
            return L("entire_script")
        }
        let title = fullScene.sections[index].title
        return title.isEmpty ? L("untitled_scene", index + 1) : title
    }

    var currentSectionTitle: String {
        sectionTitle(sectionIndex)
    }

    // MARK: - Role

    /// Where this text's character voices, role and studio voices are kept.
    var castKey: String {
        scriptId ?? "sample"
    }

    private var roleKey: String {
        Self.rolePrefix + castKey
    }

    /// The role whose scenes the scene list marks; it is also the role practised next.
    func chooseSectionsRole() {
        guard let full = fullScene else {
            return
        }
        choose(L("choose_practice_role"), full.roles, selected: role.flatMap(full.roles.firstIndex(of:))) { index in
            self.pickRole(full.roles[index])
        }
    }

    func showRoleOptions() {
        choose(L("choose_practice_role"), scene.roles, selected: role.flatMap(scene.roles.firstIndex(of:))) { index in
            self.pickRole(self.scene.roles[index])
        }
    }

    /// Picks the actor's role and remembers it for this text, so it is still picked next time.
    func pickRole(_ value: String?) {
        role = value
        if let value {
            defaults.set(value, forKey: roleKey)
        } else {
            defaults.removeObject(forKey: roleKey)
        }
    }

    /// An ensemble's role for one of its texts wins over the one last picked on this device.
    func rememberRole(_ value: String, for id: String) {
        role = value
        defaults.set(value, forKey: Self.rolePrefix + id)
    }

    // MARK: - Saving

    /// Writes edited lines back as the text, saves it and keeps the rehearsal state in step.
    @discardableResult
    func saveLines(_ lines: [ScriptScene.Line]) -> Bool {
        if lines.isEmpty {
            notifyKey("invalid_scene")
            return false
        }
        return saveText(ScriptScene.toText(lines))
    }

    @discardableResult
    func saveText(_ text: String) -> Bool {
        if JText.length(text) > EditorViewModel.maxScriptLength {
            notifyKey("import_too_long")
            return false
        }
        let title = JText.trim(scriptTitle).isEmpty ? L("sample_title") : scriptTitle
        scriptId = library.save(id: scriptId, title: title, text: text, category: category, language: language)
        scriptTitle = title
        script = text
        savedTitle = title
        savedScript = text
        let parsed = parseScript(text)
        fullScene = parsed
        if sectionIndex >= parsed.sections.count {
            sectionIndex = -1
        }
        scene = parsed.forSection(sectionIndex)
        rehearsal.reviewBase = nil
        rehearsal.position = min(rehearsal.position, scene.lines.count)
        ensureRole()
        home.clearParsedCache()
        return true
    }
}
