import SwiftUI
import UIKit

/// The app's entry point. UIKit's launch events go to `AppDelegate`; the screens are SwiftUI views
/// that observe `AppViewModel`.
@main
struct MemoEverythingApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var model = AppViewModel.shared

    init() {
        Typeface.register()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(model)
                .environment(\.locale, Strings.locale)
                .onAppear(perform: openDemoScreen)
        }
    }
}

#if DEBUG
/// Screenshots on CI: `-demo <screen>` opens that screen with the sample or a ready text.
private func openDemoScreen() {
    let arguments = ProcessInfo.processInfo.arguments
    guard let index = arguments.firstIndex(of: "-demo"), index + 1 < arguments.count else {
        return
    }
    let model = AppViewModel.shared
    let screen = arguments[index + 1]
    if ["play", "role", "monologue", "memorize"].contains(screen), model.ready.texts == nil {
        // These show a ready text, which comes from the site first.
        model.show(.ready)
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.5, execute: openDemoScreen)
        return
    }
    switch screen {
    case "library":
        model.library.put(id: "demo", title: L("sample_title"), text: L("sample_script"), category: .roleRehearsal,
                          language: Strings.interfaceLanguage)
        model.show(.home)
    case "add":
        model.home.startNewText()
    case "newtext":
        model.editor.openNewText(title: L("sample_title"), text: L("sample_script"), kind: .roleRehearsal)
    case "ready":
        model.show(.ready)
    case "play":
        model.show(.ready)
        model.ready.texts?.plays.first.map(model.ready.open)
    case "role":
        model.show(.ready)
        if let play = model.ready.texts?.plays.first {
            model.ready.open(play)
            model.ready.pickRole(in: play.firstSection)
        }
    case "monologue":
        model.show(.ready)
        model.ready.texts?.monologues.first.map(model.ready.open)
    case "memorize":
        model.show(.ready)
        if let monologue = model.ready.texts?.monologues.first {
            model.ready.open(monologue)
            model.ready.memorize(monologue)
        }
    case "setup":
        model.home.openSample()
    case "rehearsal":
        model.home.openSample()
        model.rehearsal.startRehearsal()
    case "done":
        model.home.openSample()
        model.rehearsal.startRehearsal()
        model.rehearsal.moveTo(model.session.scene.lines.count, autoPlay: false)
    case "tools":
        model.home.openSample()
        model.rehearsal.startRehearsal()
        model.dialog = DialogItem(kind: .tools)
    case "voices":
        model.home.openSample()
        model.show(.voices)
    case "lines":
        model.home.openSample()
        model.lines.editLines()
    case "team":
        model.show(.team)
    case "settings":
        model.show(.settings)
    case "premium":
        model.show(.settings)
        model.openPremium()
    default:
        break
    }
}
#else
private func openDemoScreen() {}
#endif
