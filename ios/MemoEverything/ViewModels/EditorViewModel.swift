import Combine
import MemoCore
import UIKit

/// A new text with its role and name, and the plain text editor with the check of unsure scanned lines.
final class EditorViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    static let maxScriptLength = ScriptImport.maxScriptLength
    static let maxTitleLength = 80

    /// The editor's fields, kept here so a redraw keeps what was typed.
    @Published var editorTitle = ""
    @Published var editorText = ""
    @Published var titleError: String?
    @Published var textError: String?
    var editorReturn: Screen = .home
    /// Where the editor's cursor is, for finding unsure lines in order.
    var editorCursor = 0
    /// Unsure lines of the text open in the editor, and how many of them were already checked.
    @Published var reviewItems: [OcrReview.Item] = []
    @Published var reviewIndex = 0
    /// Pages left after an import that reached the text limit; offered in the editor.
    @Published var remainingPages: RemainingPages?

    // MARK: - A new text: the role and its name

    /// What there is to know about the import, such as pages read from a scan.
    @Published var newTextNotice = ""
    /// The name was made from the file's name.
    @Published var nameTidied = false

    /// A text that is not in the library yet: which role is yours, and what is it called?
    func openNewText(title: String, text: String, kind: TextCategory) {
        session.scriptId = nil
        session.scriptTitle = title
        session.script = text
        session.category = kind
        session.sectionIndex = -1
        rehearsal.reviewBase = nil
        session.languagePicked = false
        titleError = nil
        if let detected = LanguageGuess.guess(text) {
            session.language = detected
        }
        readNewText()
        // Back from here never returns to the page the text was written on.
        show(.newText, remember: screen != .editor)
    }

    private func readNewText() {
        let parsed = session.parseScript(session.script)
        session.fullScene = parsed
        session.scene = parsed
        session.ensureRole()
    }

    func clearImportNotes() {
        remainingPages = nil
        reviewItems = []
        reviewIndex = 0
        newTextNotice = ""
        nameTidied = false
    }

    func editNewText() {
        session.savedTitle = session.scriptTitle
        session.savedScript = session.script
        fillEditor()
        editorReturn = .newText
        show(.editor)
    }

    func pickKind(_ kind: TextCategory) {
        session.category = kind
        readNewText()
    }

    func leaveNewText() {
        alert(L("discard_title"), L("discard_message"), [
            DialogButton(label: L("discard_confirm"), role: .destructive) {
                self.clearImportNotes()
                self.returnToLibrary()
            },
            DialogButton(label: L("keep_editing"), role: .cancel),
        ])
    }

    func saveNewText() {
        let title = JText.trim(session.scriptTitle)
        titleError = nil
        if title.isEmpty {
            titleError = L("script_name_required")
            return
        }
        guard let parsed = session.fullScene, !parsed.roles.isEmpty else {
            notifyKey("invalid_scene")
            return
        }
        clearImportNotes()
        let script = session.script
        let id = library.save(id: nil, title: title, text: script, category: session.category, language: session.language)
        session.scriptId = id
        session.scriptTitle = title
        session.savedTitle = title
        session.savedScript = script
        app.hideKeyboard()
        if session.category.hasRoles {
            session.pickRole(session.role)
        }
        if session.shareAfterSave {
            session.shareAfterSave = false
            home.openEnsemble(share: id)
            return
        }
        if session.severalSections {
            app.openFresh(.sections)
            return
        }
        session.rememberSection()
        app.startOver()
        rehearsal.run(.practice)
    }

    // MARK: - The editor

    func openEditor(id: String?, title: String, text: String) {
        session.scriptId = id
        session.scriptTitle = title
        session.script = text
        session.savedTitle = title
        session.savedScript = text
        editorTitle = title
        editorText = text
        titleError = nil
        textError = nil
        editorReturn = .home
        session.languagePicked = id != nil
        let detected = id == nil ? LanguageGuess.guess(text) : nil
        if let detected {
            session.language = detected
        }
        show(.editor)
        if let detected, detected != Strings.interfaceLanguage {
            notify(L("language_detected", L(detected.labelKey)))
        }
    }

    /// Edits the open text and comes back to the current screen afterwards.
    func editCurrent() {
        session.savedTitle = session.scriptTitle
        session.savedScript = session.script
        fillEditor()
        editorReturn = screen
        show(.editor)
    }

    /// The plain text page of the line editor.
    func openTextTab(return target: Screen) {
        session.savedTitle = session.scriptTitle
        session.savedScript = session.script
        fillEditor()
        editorReturn = target
        show(.editor, remember: false)
    }

    private func fillEditor() {
        editorTitle = session.scriptTitle
        editorText = session.script
        titleError = nil
        textError = nil
    }

    /// Saves what was typed as plain text before another way of editing it opens.
    func keepEditorText() -> Bool {
        let typed = JText.trim(editorText)
        if session.parseScript(typed).roles.isEmpty {
            textError = L("invalid_scene")
            return false
        }
        let title = JText.trim(editorTitle)
        if !title.isEmpty {
            session.scriptTitle = title
        }
        lines.edits.append((session.savedScript, session.role))
        return session.saveText(typed)
    }

    func pickEditorLanguage() {
        settings.chooseLanguage(session.language) { picked in
            self.session.language = picked
            self.session.languagePicked = true
        }
    }

    var editorChanged: Bool {
        editorText != session.savedScript || editorTitle != session.savedTitle
    }

    func leaveEditor() {
        if !editorChanged {
            exitEditor()
            return
        }
        alert(L("discard_title"), L("discard_message"), [
            DialogButton(label: L("discard_confirm"), role: .destructive) { self.exitEditor() },
            DialogButton(label: L("keep_editing"), role: .cancel),
        ])
    }

    private func exitEditor() {
        if editorReturn == .newText {
            // The text itself stays; only what was typed here is dropped.
            session.script = session.savedScript
            readNewText()
        } else {
            clearImportNotes()
        }
        app.hideKeyboard()
        app.back()
    }

    func clearEditorText() {
        let previous = editorText
        if previous.isEmpty {
            return
        }
        editorText = ""
        showSnackbar(L("text_cleared"), action: L("undo")) {
            self.editorText = previous
        }
    }

    // MARK: - Unsure lines

    /// Shows an unsure line next to its picture from the page, to correct it in the text.
    func reviewLine(_ index: Int) {
        if screen == .newText {
            editNewText()
        }
        guard screen == .editor else {
            return
        }
        if index >= reviewItems.count {
            reviewIndex = reviewItems.count
            notifyKey("ocr_review_done")
            return
        }
        reviewIndex = index
        dialog = DialogItem(kind: .review(index: index))
    }

    /// Where an unsure line is in the editor text, from the cursor on.
    func locateReview(_ item: OcrReview.Item) -> (Int, Int)? {
        OcrText.locate(editorText, item.text, from: max(0, editorCursor))
    }

    func reviewSave(_ index: Int, found: (Int, Int)?, original: String, fixed: String) {
        if let found {
            let clean = JRegex("[ \\t]+").replaceAll(JText.trim(fixed), " ")
            if !clean.isEmpty && editorText == original {
                editorText = (editorText as NSString).replacingCharacters(in: NSRange(location: found.0,
                                                                                    length: found.1 - found.0),
                                                                          with: clean)
                editorCursor = found.0 + JText.length(clean)
            }
        }
        then { self.reviewLine(index + 1) }
    }

    func reviewSkip(_ index: Int, found: (Int, Int)?) {
        if let found {
            editorCursor = found.1
        }
        then { self.reviewLine(index + 1) }
    }

    // MARK: - Saving

    /// Saves the pages read so far as a text of its own, then reads the ones that did not fit.
    func saveAndImportRest() {
        let title = JText.trim(session.scriptTitle)
        guard let rest = remainingPages, !title.isEmpty else {
            saveNewText()
            return
        }
        library.save(id: nil, title: title, text: session.script, category: session.category, language: session.language)
        notifyKey("saved")
        clearImportNotes()
        session.scriptId = nil
        show(.source)
        importer.startImport(rest.url, pdf: true, firstPage: rest.firstPage, lastPage: rest.lastPage)
    }

    func saveEditor() {
        titleError = nil
        textError = nil
        let candidate = JText.trim(editorText)
        if candidate.isEmpty {
            textError = L("script_text_required")
            return
        }
        guard let id = session.scriptId else {
            // Written here or corrected after an import: next come the role and the name.
            app.hideKeyboard()
            if editorReturn == .newText {
                session.script = candidate
                readNewText()
                show(.newText)
            } else {
                openNewText(title: session.scriptTitle, text: candidate, kind: NewText.kind(candidate))
            }
            return
        }
        let title = JText.trim(editorTitle)
        if title.isEmpty {
            titleError = L("script_name_required")
            return
        }
        let parsed = session.parseScript(candidate)
        if editorReturn != .home && parsed.roles.isEmpty {
            textError = L(session.category.hasRoles ? "invalid_scene" : "script_text_required")
            return
        }
        library.save(id: id, title: title, text: candidate, category: session.category, language: session.language)
        session.scriptTitle = title
        session.script = candidate
        session.savedTitle = title
        session.savedScript = candidate
        editorTitle = title
        editorText = candidate
        app.hideKeyboard()
        notifyKey("saved")
        if editorReturn == .home {
            returnToLibrary()
        } else {
            session.beginScript(parsed)
        }
    }
}
