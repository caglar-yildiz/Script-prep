import MemoCore
import SwiftUI
import UIKit

/// The library of saved texts: listing, opening, deleting and starting a new text.
final class HomeViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    private var parsedCache: [String: ScriptScene] = [:]

    var scripts: [Script] {
        library.list()
    }

    func parsed(_ entry: Script) -> ScriptScene {
        let key = "\(entry.id):\(entry.category.rawValue):\(entry.text.utf16.count):\(entry.text.hashValue)"
        if let cached = parsedCache[key] {
            return cached
        }
        let scene = entry.category.parse(entry.text, narrator: narrator)
        if parsedCache.count > 32 {
            parsedCache.removeAll()
        }
        parsedCache[key] = scene
        return scene
    }

    /// Parsed texts are dropped when the texts or the app language change.
    func clearParsedCache() {
        parsedCache.removeAll()
    }

    func scriptSummary(_ entry: Script) -> String {
        let scene = parsed(entry)
        var summary = L(entry.id.hasPrefix(EnsembleRules.localPrefix) ? "ensemble_title" : categoryTitle(entry.category))
        if entry.language != Strings.interfaceLanguage {
            summary += " · " + L(entry.language.labelKey)
        }
        summary += " · "
        if entry.category.hasRoles {
            summary += P("line_count", scene.lines.count)
            if !scene.roles.isEmpty {
                summary += " · " + P("role_count", scene.roles.count)
            }
        } else {
            summary += P("part_count", scene.lines.count)
        }
        return summary
    }

    func categoryTitle(_ value: TextCategory) -> String {
        switch value {
        case .roleRehearsal: return "category_role"
        case .speech: return "category_speech"
        case .poemOrMonologue: return "category_poem"
        }
    }

    func categoryIcon(_ value: TextCategory) -> String {
        switch value {
        case .roleRehearsal: return "ic_people"
        case .speech: return "ic_mic"
        case .poemOrMonologue: return "ic_quote"
        }
    }

    func categoryColors(_ value: TextCategory) -> (Color, Color) {
        switch value {
        case .roleRehearsal: return (Palette.accent, Palette.accentContainer)
        case .speech: return (Palette.teal, Palette.tealContainer)
        case .poemOrMonologue: return (Palette.violet, Palette.violetContainer)
        }
    }

    // MARK: - Opening a text

    func openSample() {
        session.category = .roleRehearsal
        openSavedScript(Script(id: "", title: L("sample_title"), text: L("sample_script"), category: .roleRehearsal,
                               language: Strings.interfaceLanguage), sample: true)
        if let fullScene = session.fullScene {
            studioVoices.installSample(fullScene, session.language)
            objectWillChange.send()
        }
    }

    func openSavedScript(_ entry: Script, sample: Bool = false) {
        session.category = entry.category
        session.language = entry.language
        let parsed = session.parseScript(entry.text)
        let id: String? = sample ? nil : entry.id
        if parsed.roles.isEmpty {
            editor.openEditor(id: id, title: entry.title, text: entry.text)
            return
        }
        session.scriptId = id
        session.scriptTitle = entry.title
        session.script = entry.text
        session.beginScript(parsed)
    }

    func editSaved(_ entry: Script) {
        session.category = entry.category
        session.language = entry.language
        editor.openEditor(id: entry.id, title: entry.title, text: entry.text)
    }

    // MARK: - New text

    func chooseCategory(_ value: TextCategory) {
        session.category = value
        session.language = Strings.interfaceLanguage
        show(.source)
    }

    func pasteFromClipboard() {
        let value = UIPasteboard.general.string
        if let value, JText.length(value) > EditorViewModel.maxScriptLength {
            notifyKey("import_too_long")
            return
        }
        editor.openEditor(id: nil, title: "", text: value ?? "")
        session.savedScript = ""
        if value?.isEmpty ?? true {
            notifyKey("empty_clipboard")
        }
    }

    // MARK: - Ensemble

    /// Adds a text with characters to share with the cast: paste, type or import it.
    func startTextForEnsemble() {
        session.category = .roleRehearsal
        session.shareAfterSave = true
        show(.source)
    }

    func openEnsemble(share: String? = nil, group: String? = nil) {
        app.ensembleShare = share
        app.ensembleOpenId = group
        app.ensembleOpen = true
    }

    /// Opens the local copy of a shared text, starting with the actor's first role and, when one
    /// was picked in the group, in that scene.
    func openEnsembleCopy(_ id: String, role ensembleRole: String?, section: Int = -1) {
        // The ensemble screen has just synced; read the recordings again.
        rehearsal.forgetCastRecordings()
        guard let entry = library.list().first(where: { $0.id == id }) else {
            return
        }
        if let ensembleRole {
            session.rememberRole(ensembleRole, for: id)
        }
        openSavedScript(entry)
        if let fullScene = session.fullScene, section >= 0, section < fullScene.sections.count {
            session.selectSection(section)
        }
    }

    // MARK: - Delete

    func confirmDelete(_ entry: Script) {
        let name = entry.title.isEmpty ? L("imported_title") : entry.title
        alert(L("delete_title", name), L("delete_message"), [
            DialogButton(label: L("action_delete"), role: .destructive) { self.deleteScript(entry) },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    func deleteCurrent() {
        if let entry = library.list().first(where: { $0.id == session.scriptId }) {
            confirmDelete(entry)
        }
    }

    func deleteScript(_ entry: Script) {
        let index = library.delete(entry.id)
        guard index >= 0 else {
            return
        }
        if entry.id == session.scriptId {
            session.close()
        }
        let name = entry.title.isEmpty ? L("imported_title") : entry.title
        returnToLibrary()
        showSnackbar(L("text_deleted", name), action: L("undo")) {
            self.library.restore(entry, at: index)
            self.objectWillChange.send()
        }
    }
}
