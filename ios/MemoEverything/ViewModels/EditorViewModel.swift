import Combine
import MemoCore
import UIKit

/// The text editor: typing or pasting a text, checking the unsure lines of a scan, saving it.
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
        editorTitle = session.scriptTitle
        editorText = session.script
        titleError = nil
        textError = nil
        editorReturn = screen
        show(.editor)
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
        remainingPages = nil
        reviewItems = []
        if editorReturn != .home && session.fullScene != nil {
            show(editorReturn)
        } else {
            returnToLibrary()
        }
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

    func previewEditor() {
        showParsePreview(session.parseScript(editorText))
    }

    func showParsePreview(_ parsed: ScriptScene, notice: String = "") {
        let scanned = notice.isEmpty ? "" : notice + "\n\n"
        if !session.category.hasRoles {
            alert(L("solo_preview_title"), scanned + L("solo_preview_count", parsed.lines.count),
                  [DialogButton(label: L("ok"), role: .cancel)])
            return
        }
        var summary = scanned + L("parse_preview_counts", parsed.sections.count, parsed.lines.count) + "\n\n"
        if parsed.roles.isEmpty {
            summary += L("invalid_scene")
        } else {
            summary += L("parse_preview_roles", parsed.roles.joined(separator: ", "))
        }
        for section in parsed.sections where !section.title.isEmpty {
            summary += "\n" + section.title
        }
        var buttons = [DialogButton(label: L("ok"), role: .cancel)]
        if screen == .editor && !parsed.roles.isEmpty {
            buttons.append(DialogButton(label: L("roles_edit")) {
                self.then { self.editEditorRoles() }
            })
        }
        alert(L("parse_preview"), summary, buttons)
    }

    /// Renames or merges characters in the text open in the editor, before it is saved.
    func editEditorRoles() {
        lines.showRoles(session.parseScript(editorText)) { lines, from, to in
            let before = self.editorText
            let text = ScriptScene.toText(lines)
            if JText.length(text) > Self.maxScriptLength {
                self.notifyKey("import_too_long")
                return nil
            }
            self.editorText = text
            self.session.script = text
            self.showSnackbar(L("role_renamed", from, to), action: L("undo")) {
                self.editorText = before
                self.session.script = before
            }
            return self.session.parseScript(text)
        }
    }

    // MARK: - Unsure lines

    /// Shows an unsure line next to its picture from the page, to correct it in the text.
    func reviewLine(_ index: Int) {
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

    /// Saves this part of a long PDF and imports the pages that did not fit as the next text.
    func saveAndImportRest() {
        let title = JText.trim(editorTitle)
        let candidate = JText.trim(editorText)
        guard let rest = remainingPages, !title.isEmpty, !candidate.isEmpty else {
            saveEditor(rehearse: false)
            return
        }
        if session.scriptId == nil && !session.languagePicked, let detected = LanguageGuess.guess(candidate) {
            session.language = detected
        }
        library.save(id: session.scriptId, title: title, text: candidate, category: session.category,
                     language: session.language)
        notifyKey("saved")
        remainingPages = nil
        reviewItems = []
        session.scriptId = nil
        show(.source)
        importer.startImport(rest.url, pdf: true, firstPage: rest.firstPage, lastPage: rest.lastPage)
    }

    func saveEditor(rehearse: Bool) {
        remainingPages = nil
        reviewItems = []
        titleError = nil
        textError = nil
        let title = JText.trim(editorTitle)
        if title.isEmpty {
            titleError = L("script_name_required")
            return
        }
        let candidate = JText.trim(editorText)
        if candidate.isEmpty {
            textError = L("script_text_required")
            return
        }
        let parsed = session.parseScript(candidate)
        if (rehearse || session.shareAfterSave) && parsed.roles.isEmpty {
            textError = L(session.category.hasRoles ? "invalid_scene" : "script_text_required")
            return
        }
        if session.scriptId == nil && !session.languagePicked, let detected = LanguageGuess.guess(candidate) {
            session.language = detected
        }
        session.scriptId = library.save(id: session.scriptId, title: title, text: candidate,
                                        category: session.category, language: session.language)
        session.scriptTitle = title
        session.script = candidate
        session.savedTitle = title
        session.savedScript = candidate
        editorTitle = title
        editorText = candidate
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
        if session.shareAfterSave {
            session.shareAfterSave = false
            let id = session.scriptId
            returnToLibrary()
            home.openEnsemble(share: id)
            return
        }
        if rehearse || (editorReturn != .home && !parsed.roles.isEmpty) {
            if !rehearse {
                notifyKey("saved")
            }
            session.beginScript(parsed)
        } else {
            notifyKey("saved")
            returnToLibrary()
        }
    }
}
