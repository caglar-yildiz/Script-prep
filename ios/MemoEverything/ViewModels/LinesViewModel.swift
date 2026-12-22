import Combine
import MemoCore

/// Correcting the open text: line by line, its characters, or as plain text; every change can be undone.
final class LinesViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    /// Where the line editor goes back to.
    var linesReturn: Screen = .setup

    /// The page of the editor that shows the characters instead of the lines.
    @Published var editingRoles = false
    /// The text and the role before each change made since the editor opened.
    @Published var edits: [(text: String, role: String?)] = []

    /// Role texts open line by line; speeches and poems keep the plain text editor.
    func editLines() {
        edits.removeAll()
        editingRoles = false
        if !session.category.hasRoles {
            editor.editCurrent()
            return
        }
        linesReturn = screen
        show(.lines)
    }

    /// Lines, characters and plain text: three ways to correct the same text.
    func openTab(_ index: Int) {
        if screen == .editor && editor.editorChanged && !editor.keepEditorText() {
            return
        }
        app.hideKeyboard()
        editingRoles = index == 1
        if index == 2 {
            editor.openTextTab(return: linesReturn)
        } else {
            show(.lines, remember: false)
        }
    }

    func undo() {
        guard let before = edits.popLast() else {
            return
        }
        if let role = before.role {
            session.pickRole(role)
        }
        session.saveText(before.text)
    }

    /// Saves changed lines and keeps the text as it was for undo.
    @discardableResult
    private func save(_ lines: [ScriptScene.Line]) -> Bool {
        edits.append((session.script, session.role))
        if !session.saveLines(lines) {
            edits.removeLast()
            return false
        }
        return true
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
        if save(all) {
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
        save(all)
    }

    func deleteLine(_ index: Int) {
        guard var all = session.fullScene?.lines else {
            return
        }
        all.remove(at: index)
        if save(all) {
            showSnackbar(L("line_deleted"), action: L("undo")) { self.undo() }
        }
    }

    // MARK: - Characters

    /// Renames a character of the open text or joins it with another; its voice stays.
    func renameSavedRole(_ name: String) {
        guard let fullScene = session.fullScene else {
            return
        }
        dialog = DialogItem(kind: .renameRole(scene: fullScene, from: name) { lines, from, to in
            let session = self.session
            let previousRole = session.role
            let merged = session.fullScene?.roles.contains(to) ?? false
            let voice = self.cast.currentCast()[from]
            self.edits.append((session.script, previousRole))
            if from == session.role {
                session.pickRole(to)
            }
            if !session.saveLines(lines) {
                self.edits.removeLast()
                session.pickRole(previousRole)
                return
            }
            if !merged, let voice {
                var parts = self.cast.currentCast()
                parts[to] = voice
                self.cast.saveCast(parts)
            }
            self.showSnackbar(L("role_renamed", from, to), action: L("undo")) { self.undo() }
        })
    }

    /// Returns the problem with the new name, or nil when the character has it now.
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
        dialog = nil
        if to == from {
            return nil
        }
        edit(parsed.lines.map { line in
            line.role == from ? ScriptScene.Line(role: to, text: line.text, section: line.section, notes: line.notes) : line
        }, from, to)
        return nil
    }
}
