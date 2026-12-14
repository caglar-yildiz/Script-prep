import Foundation
import MemoCore

/// The screens of the app; `AppViewModel.screen` says which one is shown.
enum Screen: String {
    case home, categories, source, editor, sections, setup, reader, rehearsal, voices, settings, premium, lines, notes
}

/// A button of an alert dialog.
struct DialogButton {
    enum Role {
        case normal, cancel, destructive
    }

    let label: String
    var role: Role = .normal
    var action: () -> Void = {}
}

/// What a sheet or alert shows; the views draw each kind.
struct DialogItem: Identifiable {
    enum Kind {
        case message(title: String?, message: String, buttons: [DialogButton])
        case choice(title: String, options: [String], details: [String]?, selected: Int?, pick: (Int) -> Void)
        case pages(source: PdfSource, category: TextCategory, narrator: String)
        case lineEdit(index: Int, near: ScriptScene.Line?, insert: Bool)
        case note(index: Int, line: ScriptScene.Line)
        case roles(scene: ScriptScene, edit: RoleEdit)
        case renameRole(scene: ScriptScene, from: String, edit: RoleEdit)
        case review(index: Int)
        case overview
        case photoMore
        /// A one-field form: `submit` returns the problem to show, or nil when it is done.
        case textInput(title: String, message: String?, value: String, hint: String, limit: Int,
                       words: Bool, confirm: String, submit: (String) -> String?)
    }

    let id = UUID()
    let kind: Kind
}

/// Applies renamed lines and returns the text as parsed again, or nil when it was not saved.
typealias RoleEdit = (_ lines: [ScriptScene.Line], _ from: String, _ to: String) -> ScriptScene?

/// The pages of an imported PDF that did not fit, to import next as a separate text.
struct RemainingPages {
    let url: URL
    let firstPage: Int
    let lastPage: Int
}

/// Where a rehearsal of a text stopped, to continue from there later.
struct SavedPosition {
    let section: Int
    let position: Int
    let role: String
    let mode: RehearsalMode
}

/// Which voice reads the lines: one choice for device, on-device AI and studio voices.
enum VoiceEngine: String, CaseIterable {
    case device = "DEVICE", ai = "AI", studio = "STUDIO"
}
