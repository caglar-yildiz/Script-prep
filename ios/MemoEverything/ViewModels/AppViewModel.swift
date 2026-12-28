import Combine
import GoogleSignIn
import MemoCore
import SwiftUI
import UIKit

/// The root view model: which screen is shown, the dialogs and messages over it, and the app's
/// lifecycle. Each feature has its own view model below it (see `AppFeature`); a change in any of
/// them is passed on here, so the views that observe the root redraw as before.
///
///     AppViewModel
///     ├── session       the open text: category, language, scene, section and role
///     ├── home          the library, opening and deleting texts
///     ├── ready         the ready plays, scenes and monologues
///     ├── editor        the text editor and the check of unsure scanned lines
///     ├── importer      PDF, file and photo import
///     ├── lines         the line by line editor and the characters
///     ├── rehearsal     playing lines, hands-free cues and the practice report
///     ├── cast          character voices and the voice engine
///     ├── studio        studio voices, director's notes and fixing a line
///     ├── settings      speed, device voice, app language, backup and feedback
///     └── subscription  Premium and the App Store
final class AppViewModel: ObservableObject {
    static let shared = AppViewModel()

    let defaults = UserDefaults.standard
    let library: ScriptLibrary
    let billing = BillingController()
    let neural = NeuralVoiceController.shared
    let studioVoices = StudioVoicesController.shared

    let session = ScriptSession()
    let home = HomeViewModel()
    let ready = ReadyViewModel()
    let editor = EditorViewModel()
    let importer = ImportViewModel()
    let lines = LinesViewModel()
    let rehearsal = RehearsalViewModel()
    let cast = VoiceCastViewModel()
    let studio = StudioViewModel()
    let settings = SettingsViewModel()
    let subscription = PremiumViewModel()

    private var cancellables = Set<AnyCancellable>()

    // MARK: Navigation

    @Published var screen: Screen = .home
    /// The screens on the way back from this one, the last one first to go to.
    private var history: [Screen] = []
    /// The group a shared text was opened from; back from its first screen returns there.
    private var ensembleReturn: String?
    /// Where the Premium screen goes back to: Settings, or the screen that asked for Premium.
    var premiumReturn: Screen = .settings
    /// The app is in the foreground.
    var visible = true

    // MARK: Dialogs and messages

    @Published var dialog: DialogItem?
    @Published var toast: String?
    @Published var snackbar: (message: String, action: String?, run: (() -> Void)?)?
    private var snackbarToken = 0
    private var toastToken = 0
    private static let snackbarSeconds = 6.0

    // MARK: Sheets and pickers

    /// What the team's screen does as it opens: share a text, join with a code or open a group.
    @Published var ensembleShare: String?
    @Published var ensembleInvite: String?
    @Published var ensembleGroup: String?
    @Published var videoOpen = false
    @Published var exportingBackup = false
    @Published var importingBackup = false
    @Published var pickingFile = false
    @Published var pickingPdf = false
    @Published var pickingPhotos = false
    @Published var takingPhoto = false

    init() {
        library = ScriptLibrary(defaults)
        session.app = self
        home.app = self
        ready.app = self
        editor.app = self
        importer.app = self
        lines.app = self
        rehearsal.app = self
        cast.app = self
        studio.app = self
        settings.app = self
        subscription.app = self
        forwardChanges(session.objectWillChange)
        forwardChanges(home.objectWillChange)
        forwardChanges(ready.objectWillChange)
        forwardChanges(editor.objectWillChange)
        forwardChanges(importer.objectWillChange)
        forwardChanges(lines.objectWillChange)
        forwardChanges(rehearsal.objectWillChange)
        forwardChanges(cast.objectWillChange)
        forwardChanges(studio.objectWillChange)
        forwardChanges(settings.objectWillChange)
        forwardChanges(subscription.objectWillChange)
        studioVoices.objectWillChange.receive(on: DispatchQueue.main).sink { [weak self] _ in
            self?.objectWillChange.send()
        }.store(in: &cancellables)
        billing.objectWillChange.receive(on: DispatchQueue.main).sink { [weak self] _ in
            self?.objectWillChange.send()
        }.store(in: &cancellables)
        neural.objectWillChange.receive(on: DispatchQueue.main).sink { [weak self] _ in
            DispatchQueue.main.async {
                self?.cast.onNeuralVoiceChanged()
            }
        }.store(in: &cancellables)
        billing.onChange = { [weak self] _ in
            self?.subscription.onBillingChanged()
        }
        billing.onExtraPaid = { [weak self] ids in
            self?.studio.onExtraPaid(ids)
        }
        NotificationCenter.default.publisher(for: UIApplication.didEnterBackgroundNotification)
            .sink { [weak self] _ in self?.studio.onEnterBackground() }
            .store(in: &cancellables)
        NotificationCenter.default.publisher(for: UIApplication.willEnterForegroundNotification)
            .sink { [weak self] _ in self?.studio.resumeIfInterrupted() }
            .store(in: &cancellables)
        rehearsal.rememberFirstUse()
    }

    private func forwardChanges(_ publisher: ObservableObjectPublisher) {
        publisher.sink { [weak self] _ in
            self?.objectWillChange.send()
        }.store(in: &cancellables)
    }

    var narrator: String {
        L("solo_role")
    }

    // MARK: - Lifecycle

    func onForeground() {
        visible = true
        // Subscriptions can change outside the app, for example a cancellation in Settings.
        billing.connect()
        subscription.refreshPremium()
        ready.checkForNewTexts()
        if screen == .rehearsal {
            DispatchQueue.main.async {
                self.rehearsal.listenIfNeeded()
            }
        }
    }

    func onBackground() {
        visible = false
        // A rehearsal keeps playing and listening in the background (audio background mode).
        if screen != .rehearsal {
            rehearsal.cancelSpeech()
            rehearsal.stopListening()
        }
        updateIdleTimer()
    }

    // MARK: - Messages

    func notify(_ message: String) {
        toastToken += 1
        let token = toastToken
        toast = message
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.5) {
            if self.toastToken == token {
                self.toast = nil
            }
        }
    }

    func notifyKey(_ key: String) {
        notify(L(key))
    }

    func showSnackbar(_ message: String, action: String?, run: (() -> Void)?) {
        snackbarToken += 1
        let token = snackbarToken
        snackbar = (message, action, run)
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.snackbarSeconds) {
            if self.snackbarToken == token {
                self.snackbar = nil
            }
        }
    }

    func dismissSnackbar() {
        snackbarToken += 1
        snackbar = nil
    }

    func alert(_ title: String?, _ message: String, _ buttons: [DialogButton]) {
        dialog = DialogItem(kind: .message(title: title, message: message, buttons: buttons))
    }

    func choose(_ title: String, _ options: [String], details: [String]? = nil, selected: Int?,
                _ pick: @escaping (Int) -> Void) {
        dialog = DialogItem(kind: .choice(title: title, options: options, details: details, selected: selected, pick: pick))
    }

    /// Shows the next dialog once the current sheet has gone away.
    func then(_ open: @escaping () -> Void) {
        dialog = nil
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.45, execute: open)
    }

    /// A sheet was swiped away: a page choice stops the import, photos taken so far are dropped.
    func dialogDismissed(_ item: DialogItem) {
        guard dialog?.id == item.id else {
            return
        }
        switch item.kind {
        case .pages(let source, _, _):
            importer.pagesCancelled(source)
        case .photoMore:
            importer.takenPhotos.removeAll()
            dialog = nil
        default:
            dialog = nil
        }
    }

    // MARK: - Navigation

    /// Goes to a screen. With `remember`, the current screen is kept for back, unless the target is
    /// already on the way back, which makes this a step back to it.
    func show(_ target: Screen, remember: Bool = true) {
        if target.tab != nil {
            history.removeAll()
            ensembleReturn = nil
            ready.adoptNewTexts()
        } else if let earlier = history.firstIndex(of: target) {
            history.removeSubrange(earlier...)
        } else if remember && target != screen && screen != .home && screen != .rehearsal && screen != .premium {
            // Back never goes into a rehearsal, which would start reading lines again, and leaves
            // Premium the way it came.
            history.append(screen)
        }
        if target != .voices {
            cast.castCheck = false
        }
        if target == .home {
            // Leaving the text creation screens: a text made later is not for the cast.
            session.shareAfterSave = false
        }
        rehearsal.cancelSpeech()
        rehearsal.stopListening()
        if target != .rehearsal {
            rehearsal.leaveReview()
        }
        screen = target
        updateIdleTimer()
    }

    /// Opens a text fresh: back from its first screen leaves it, not the page it was made on.
    func openFresh(_ target: Screen) {
        history.removeAll()
        show(target, remember: false)
    }

    /// The rehearsal starts from a text's page; what led there is forgotten when `fresh`.
    func startOver() {
        history.removeAll()
    }

    func open(_ tab: MainTab) {
        hideKeyboard()
        switch tab {
        case .practise: show(.home)
        case .ready: show(.ready)
        case .team: home.openEnsemble()
        case .profile: show(.settings)
        }
    }

    func returnToLibrary() {
        show(.home)
    }

    /// Back: the screen this one was opened from. From a shared text's first screen it goes back to
    /// its group when it was opened there, otherwise to the library.
    func back() {
        var previous = history.popLast() ?? .home
        if previous.needsText && session.fullScene == nil {
            previous = .home
        }
        if previous != .home {
            show(previous, remember: false)
            return
        }
        let group = ensembleReturn
        returnToLibrary()
        if let group, EnsembleController.available {
            home.openEnsemble(group: group)
        }
    }

    /// A shared text was opened from its group.
    func cameFromGroup(_ id: String) {
        ensembleReturn = id
    }

    func hideKeyboard() {
        UIApplication.shared.sendAction(#selector(UIResponder.resignFirstResponder), to: nil, from: nil, for: nil)
    }

    /// Opens the Premium screen; back returns to the screen it was opened from.
    func openPremium() {
        premiumReturn = screen == .premium ? premiumReturn : screen
        show(.premium)
    }

    /// Like a video player, keeps the screen on while a rehearsal runs.
    func updateIdleTimer() {
        UIApplication.shared.isIdleTimerDisabled = screen == .rehearsal
            && rehearsal.position < session.scene.lines.count && visible
    }

    // MARK: - Links

    /// Invite links (memoeverything://join/CODE and the join page) and Google sign-in replies.
    func openURL(_ url: URL) {
        if GIDSignIn.sharedInstance.handle(url) {
            return
        }
        guard let code = EnsembleRules.inviteCode(url), EnsembleController.available else {
            return
        }
        show(.team)
        ensembleInvite = code
    }
}

/// A feature's view model: it reaches the app and the other features through the root.
protocol AppFeature: AnyObject {
    var app: AppViewModel! { get set }
}

extension AppFeature {
    var defaults: UserDefaults { app.defaults }
    var library: ScriptLibrary { app.library }
    var narrator: String { app.narrator }
    var screen: Screen { app.screen }
    var visible: Bool { app.visible }
    var dialog: DialogItem? {
        get { app.dialog }
        set { app.dialog = newValue }
    }

    var session: ScriptSession { app.session }
    var home: HomeViewModel { app.home }
    var ready: ReadyViewModel { app.ready }
    var editor: EditorViewModel { app.editor }
    var importer: ImportViewModel { app.importer }
    var lines: LinesViewModel { app.lines }
    var rehearsal: RehearsalViewModel { app.rehearsal }
    var cast: VoiceCastViewModel { app.cast }
    var studio: StudioViewModel { app.studio }
    var settings: SettingsViewModel { app.settings }
    var subscription: PremiumViewModel { app.subscription }

    var studioVoices: StudioVoicesController { app.studioVoices }
    var neural: NeuralVoiceController { app.neural }
    var billing: BillingController { app.billing }
    var premium: Bool { app.subscription.premium }

    func show(_ target: Screen, remember: Bool = true) { app.show(target, remember: remember) }
    func returnToLibrary() { app.returnToLibrary() }
    func notify(_ message: String) { app.notify(message) }
    func notifyKey(_ key: String) { app.notifyKey(key) }
    func alert(_ title: String?, _ message: String, _ buttons: [DialogButton]) { app.alert(title, message, buttons) }

    func choose(_ title: String, _ options: [String], details: [String]? = nil, selected: Int?,
                _ pick: @escaping (Int) -> Void) {
        app.choose(title, options, details: details, selected: selected, pick)
    }

    func then(_ open: @escaping () -> Void) { app.then(open) }

    func showSnackbar(_ message: String, action: String?, run: (() -> Void)?) {
        app.showSnackbar(message, action: action, run: run)
    }
}
