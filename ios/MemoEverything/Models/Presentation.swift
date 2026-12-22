import Foundation
import MemoCore

/// The screens of the app; `AppViewModel.screen` says which one is shown.
enum Screen: String {
    case home, source, newText, editor, sections, setup, reader, rehearsal, voices, premium, lines, notes
    case team
    case settings, voiceSettings, account
    case ready, readyPlay, readyRole, readyMonologue, memorize

    /// The tab a main screen belongs to; nil for the screens that are opened from one.
    var tab: MainTab? {
        switch self {
        case .home: return .practise
        case .ready: return .ready
        case .team: return .team
        case .settings: return .profile
        default: return nil
        }
    }

    /// Whether the screen shows the open text, so it is empty without one.
    var needsText: Bool {
        switch self {
        case .sections, .setup, .reader, .rehearsal, .voices, .lines, .notes, .newText: return true
        default: return false
        }
    }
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
        case renameRole(scene: ScriptScene, from: String, edit: RoleEdit)
        case review(index: Int)
        case overview
        /// The rehearsal's tools: how much shows, the speed and everything else that can change on the way.
        case tools
        /// How much of the actor's lines shows, each choice with one of their lines.
        case visibility
        /// Whether a new text is a scene, a speech or a poem.
        case kind
        case backup
        case about
        case group(GroupActions)
        case photoMore
        /// A one-field form: `submit` returns the problem to show, or nil when it is done.
        case textInput(title: String, message: String?, value: String, hint: String, limit: Int,
                       words: Bool, confirm: String, submit: (String) -> String?)
    }

    let id = UUID()
    let kind: Kind
}

/// Saves the text with one character renamed or joined with another.
typealias RoleEdit = (_ lines: [ScriptScene.Line], _ from: String, _ to: String) -> Void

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
