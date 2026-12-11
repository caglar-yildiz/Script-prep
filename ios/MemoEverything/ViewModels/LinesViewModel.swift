import Combine
import MemoCore

/// The line by line editor of a role text, and renaming or merging its characters.
final class LinesViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    /// Where the line editor goes back to.
    var linesReturn: Screen = .setup

    /// Role texts open line by line; speeches and poems keep the plain text editor.
    func editLines() {
        if !session.category.hasRoles {
            editor.editCurrent()
            return
        }
        linesReturn = screen
        show(.lines)
    }

    /// A new line most likely belongs to whoever answers the line before it.
    func suggestedRole(_ index: Int) -> String {
        let all = session.fullScene?.lines ?? []
        if index > 0 && index - 2 >= 0 && index - 2 < all.count {
            return all[index - 2].role
        }
        return session.role ?? ""
    }

    /// Reuses the spelling of a character that already exists, whatever case was typed.
    func existingRole(_ name: String) -> String {
        let locale = session.language.locale
        for existing in session.fullScene?.roles ?? [] where existing.lowercased(with: locale)
            == name.lowercased(with: locale) {
            return existing
        }
        return name
    }

    /// Saves a line from the line dialog; returns the problem to show, or nil when it was saved.
    func saveLine(index: Int, near: ScriptScene.Line?, insert: Bool, role typedRole: String, text: String,
                  notes: String) -> (field: Int, message: String)? {
        let name = JText.collapse(JText.trim(typedRole))
        let spoken = JText.collapse(JText.trim(text))
        if !ScriptScene.isRoleName(name) {
            return (0, L("line_role_invalid"))
        }
        if spoken.isEmpty {
            return (1, L("line_text_required"))
        }
        let noteList = notes.components(separatedBy: "\n").map(JText.trim).filter { !$0.isEmpty }
        var all = session.fullScene?.lines ?? []
        let section = near?.section ?? all.last?.section ?? ""
        let changed = ScriptScene.Line(role: existingRole(name), text: spoken, section: section, notes: noteList)
        if insert {
            all.insert(changed, at: max(0, min(index, all.count)))
        } else {
            all[index] = changed
        }
        if session.saveLines(all) {
            dialog = nil
            return nil
        }
        return (2, "")
    }

    func addNote(index: Int, line: ScriptScene.Line, note: String) {
        let clean = JText.collapse(JText.trim(note))
        dialog = nil
        guard !clean.isEmpty, var all = session.fullScene?.lines else {
            return
        }
        all[index] = ScriptScene.Line(role: line.role, text: line.text, section: line.section, notes: line.notes + [clean])
        session.saveLines(all)
    }

    func deleteLine(_ index: Int) {
        let before = session.script
        guard var all = session.fullScene?.lines else {
            return
        }
        all.remove(at: index)
        if session.saveLines(all) {
            showSnackbar(L("line_deleted"), action: L("undo")) {
                _ = self.session.saveText(before)
            }
        }
    }

    // MARK: - Characters

    /// Renames or merges characters in the saved text; the voice of a renamed character stays.
    func editSavedRoles() {
        guard let fullScene = session.fullScene else {
            return
        }
        showRoles(fullScene) { lines, from, to in
            let session = self.session
            let cast = self.cast
            let before = session.script
            let previousRole = session.role
            let merged = session.fullScene?.roles.contains(to) ?? false
            let voice = cast.currentCast()[from]
            if from == session.role {
                session.pickRole(to)
            }
            if !session.saveLines(lines) {
                session.pickRole(previousRole)
                return nil
            }
            if !merged, let voice {
                var parts = cast.currentCast()
                parts[to] = voice
                cast.saveCast(parts)
            }
            self.showSnackbar(L("role_renamed", from, to), action: L("undo")) {
                session.pickRole(previousRole)
                _ = session.saveText(before)
            }
            return session.fullScene
        }
    }

    /// Lists the characters with their line counts; tapping one renames it or merges it into another.
    func showRoles(_ parsed: ScriptScene?, _ edit: @escaping RoleEdit) {
        guard let parsed, !parsed.roles.isEmpty else {
            notifyKey("invalid_scene")
            return
        }
        dialog = DialogItem(kind: .roles(scene: parsed, edit: edit))
    }

    func roleCountLabel(_ parsed: ScriptScene, _ name: String) -> String {
        let count = parsed.lines.filter { $0.role == name }.count
        return name + " · " + P("line_count", count)
    }

    func renameRole(_ parsed: ScriptScene, from: String, typed: String, edit: @escaping RoleEdit) -> String? {
        let clean = JText.collapse(JText.trim(typed))
        if !ScriptScene.isRoleName(clean) {
            return L("line_role_invalid")
        }
        // Typing another character's name in any case merges into that character's spelling.
        let locale = session.language.locale
        var to = clean
        for name in parsed.roles where name != from && name.lowercased(with: locale) == clean.lowercased(with: locale) {
            to = name
        }
        if to == from {
            then { self.showRoles(parsed, edit) }
            return nil
        }
        let renamed = parsed.lines.map { line in
            line.role == from ? ScriptScene.Line(role: to, text: line.text, section: line.section, notes: line.notes) : line
        }
        dialog = nil
        if let updated = edit(renamed, from, to), updated.roles.count > 1 {
            then { self.showRoles(updated, edit) }
        }
        return nil
    }
}
