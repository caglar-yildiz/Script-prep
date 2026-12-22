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
        var parts: [String] = []
        if entry.id.hasPrefix(EnsembleRules.localPrefix) {
            parts.append(L("ensemble_title"))
        } else if !entry.category.hasRoles {
            parts.append(L(categoryTitle(entry.category)))
        }
        if entry.language != Strings.interfaceLanguage {
            parts.append(L(entry.language.labelKey))
        }
        if let play = ready.readyPlay(ofLibraryId: entry.id) {
            // A whole play is long to read through just for its counts.
            parts.append(ReadyViewModel.credit(play.author))
        } else {
            parts.append(P(entry.category.hasRoles ? "line_count" : "part_count", parsed(entry).lines.count))
        }
        if entry.category.hasRoles, let role = session.savedRole(entry.id) {
            parts.append(L("home_resume_role", RoleNames.proper(role, locale: entry.language.locale)))
        }
        return parts.joined(separator: " · ")
    }

    /// The text someone stopped in the middle of, to go on with one tap.
    struct Resume {
        let entry: Script?
        let title: String
        let detail: String
        let line: Int
        let total: Int
    }

    var resume: Resume? {
        guard let id = rehearsal.lastRehearsed, let saved = rehearsal.savedPlace(id) else {
            return nil
        }
        let entry = library.find(id)
        let sample = id == "sample"
        guard entry != nil || sample else {
            return nil
        }
        let roles = sample || entry?.category.hasRoles == true
        var parts: [String] = []
        if let scene = saved["title"] as? String, !scene.isEmpty {
            parts.append(scene)
        }
        if roles, let role = saved["role"] as? String, !role.isEmpty, saved["mode"] as? String != "LISTEN" {
            let language = entry?.language ?? Strings.interfaceLanguage
            parts.append(L("home_resume_role", RoleNames.proper(role, locale: language.locale)))
        }
        let line = ((saved["position"] as? NSNumber)?.intValue ?? 0) + 1
        let total = max(1, (saved["total"] as? NSNumber)?.intValue ?? 1)
        parts.append(L(roles ? "home_resume_lines" : "line_progress", line, total))
        return Resume(entry: entry, title: entry?.title ?? L("sample_title"), detail: parts.joined(separator: " · "),
                      line: line, total: total)
    }

    func goOn(_ resume: Resume) {
        if let entry = resume.entry {
            openSavedScript(entry)
        } else {
            openSample()
        }
        if let saved = rehearsal.savedPosition {
            rehearsal.resume(saved)
        }
    }

    func categoryTitle(_ value: TextCategory) -> String {
        switch value {
        case .roleRehearsal: return "category_role"
        case .speech: return "category_speech"
        case .poemOrMonologue: return "category_poem"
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

    /// Adds a text: how it comes in is asked first, what kind it is follows from what was read.
    func startNewText() {
        session.category = .roleRehearsal
        session.language = Strings.interfaceLanguage
        show(.source)
    }

    func pasteFromClipboard() {
        let text = JText.trim(UIPasteboard.general.string ?? "")
        if text.isEmpty {
            notifyKey("empty_clipboard")
            return
        }
        if JText.length(text) > EditorViewModel.maxScriptLength {
            notifyKey("import_too_long")
            return
        }
        editor.clearImportNotes()
        editor.openNewText(title: "", text: text, kind: NewText.kind(text))
    }

    func writeNewText() {
        editor.clearImportNotes()
        session.category = .roleRehearsal
        editor.openEditor(id: nil, title: "", text: "")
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
        app.ensembleGroup = group
        show(.team)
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
        if let full = session.fullScene, section >= 0, section < full.sections.count {
            session.selectSection(section)
        }
        app.cameFromGroup(String(id.dropFirst(EnsembleRules.localPrefix.count)))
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
