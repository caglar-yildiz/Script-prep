import SwiftUI
import UIKit

/// The app's entry point. UIKit's launch events go to `AppDelegate`; the screens are SwiftUI views
/// that observe `AppViewModel`.
@main
struct MemoEverythingApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var model = AppViewModel.shared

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
/// Screenshots on CI: `-demo setup|rehearsal|settings|premium|editor` opens that screen with the sample.
private func openDemoScreen() {
    let arguments = ProcessInfo.processInfo.arguments
    guard let index = arguments.firstIndex(of: "-demo"), index + 1 < arguments.count else {
        return
    }
    let model = AppViewModel.shared
    switch arguments[index + 1] {
    case "setup":
        model.home.openSample()
    case "rehearsal":
        model.home.openSample()
        model.rehearsal.startRehearsal()
    case "settings":
        model.show(.settings)
    case "premium":
        model.show(.settings)
        model.openPremium()
    case "editor":
        model.session.category = .roleRehearsal
        model.editor.openEditor(id: nil, title: L("sample_title"), text: L("sample_script"))
    case "categories":
        model.show(.categories)
    default:
        break
    }
}
#else
private func openDemoScreen() {}
#endif
