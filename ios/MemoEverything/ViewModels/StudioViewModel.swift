import Combine
import AVFoundation
import MemoCore
import UIKit

/// Studio voices: preparing a scene's lines, the director's notes, fixing one line and buying an
/// extra script when the month's are used.
final class StudioViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    static let fixWishes = ["angrier", "calmer", "whisper", "shout", "tired", "scared", "sadder", "slower", "faster"]

    @Published var guessingCast = false
    /// "Fix this line": the line being fixed, the fix being made, and the new take to choose.
    @Published var fixingLine: ScriptScene.Line?
    @Published var fixWorking = false
    @Published var fixTake: StudioVoicesController.Take?

    /// iOS stops an app's work soon after it leaves the screen: preparing studio voices that was cut
    /// off there starts again by itself when the user comes back to the same script.
    private var studioLeftWhileRunning = false
    private var studioResumeScript: String?
    private var studioBackgroundTask: UIBackgroundTaskIdentifier = .invalid
    /// The scene waiting for an extra script to be bought, to prepare it once it is counted.
    private var extraFor: String?

    // MARK: - Audio

    /// The studio voice audio of a line, when it is prepared and switched on. The sample scene's
    /// come with the app and play for everyone, so the studio voices can be heard before buying.
    func studioAudio(_ line: ScriptScene.Line) -> URL? {
        guard premium || session.scriptId == nil, cast.voiceEngine == .studio, session.fullScene != nil else {
            return nil
        }
        return studioVoices.audio(line, session.language, voice: studioCasting()(line.role))
    }

    /// Each character's studio voice follows their voice in the cast (female or male). Reads the saved
    /// cast only, so it can be asked from the preparing queue.
    func studioCasting() -> StudioVoicesController.Casting {
        let roles = session.fullScene?.roles ?? []
        let key = session.castKey
        let defaults = defaults
        let studioVoices = studioVoices
        return { character in
            StudioVoicesController.voice(of: VoiceCast.load(defaults, key: key, roles: roles, voices: [],
                                                            genders: studioVoices.genders(roles))[character])
        }
    }

    /// The lines studio voices are made for: in an ensemble, lines a cast member has recorded play that
    /// recording, so they are not voiced (nor paid for).
    var studioScene: ScriptScene {
        session.scene.only { rehearsal.castRecording($0) == nil }
    }

    var studioTotal: Int {
        studioScene.lines.count
    }

    /// Lines preparing no longer tries: their answer could not be used twice; the actor decides.
    var studioBlocked: Int {
        studioVoices.running ? 0 : studioVoices.blockedCount(studioScene, session.language, casting: studioCasting())
    }

    /// Lets preparing try one line again, and prepares.
    func retryStudioLine(_ line: ScriptScene.Line) {
        studioVoices.retry(line, session.language)
        show(.setup)
        prepareStudio()
    }

    var studioReady: Int {
        guard session.fullScene != nil else {
            return 0
        }
        return studioVoices.currentKey == studioJobKey ? studioVoices.done
            : studioVoices.readyCount(studioScene, session.language, casting: studioCasting())
    }

    // MARK: - Director's notes

    /// A line's note and voicing as plain text, for the notes screen and for sharing.
    func noteText(_ line: ScriptScene.Line) -> String {
        let language = session.language
        var text = line.notes.map { L("notes_script_direction", $0) + "\n" }.joined()
        guard let note = studioVoices.noteOf(line, language) else {
            return text + L("notes_not_directed")
        }
        text += L("notes_delivery", note["emotion"] as? String ?? "", note["pace"] as? String ?? "") + "\n"
        let undertone = note["undertone"] as? String ?? ""
        if !undertone.isEmpty {
            text += L("notes_undertone", undertone) + "\n"
        }
        if let subtext = note["note"] as? String, !subtext.isEmpty {
            text += L("notes_subtext", subtext) + "\n"
        }
        for segment in note["segments"] as? [[String: Any]] ?? [] {
            let volume = segment["volume"] as? String ?? ""
            let style = segment["style"] as? String ?? ""
            let words = segment["text"] as? String ?? ""
            let pause = (segment["pauseAfterMs"] as? NSNumber)?.intValue ?? 0
            let delivery = style.isEmpty ? volume : "\(volume), \(style)"
            let rest = pause > 0 ? " (\(pause) ms)" : ""
            text += "• [\(delivery)] \(words)\(rest)\n"
        }
        for saying in note["pronunciations"] as? [[String: Any]] ?? [] {
            text += L("notes_pronounce", saying["word"] as? String ?? "", saying["say"] as? String ?? "") + "\n"
        }
        let voice = studioCasting()(line.role)
        guard let voiced = studioVoices.voicedOf(line, language, voice: voice) else {
            return text + L(studioVoices.audio(line, language, voice: voice) == nil
                            ? "notes_not_voiced" : "notes_voiced_unknown", voice)
        }
        text += L("notes_voiced", voiced["voice"] as? String ?? voice, voiced["model"] as? String ?? "?",
                  voiced["source"] as? String ?? "?")
        if let style = voiced["style"] as? String, !style.isEmpty {
            text += "\n" + L("notes_style", style)
        }
        if let sent = voiced["text"] as? String, !sent.isEmpty {
            text += "\n" + L("notes_sent", sent)
        }
        return text
    }

    /// What the director made of the play and of this scene, or why there is nothing yet.
    var readingText: String {
        guard let fullScene = session.fullScene,
              let reading = studioVoices.analysis(fullScene, session.language,
                                                  script: StudioVoicesController.scriptId(session.castKey)) else {
            return L("notes_no_reading")
        }
        let context = StudioVoicesController.contextFor(reading, section: session.scene.lines.first?.section ?? "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return context.isEmpty ? L("notes_no_reading") : context
    }

    /// Every line's note, to share.
    var notesText: String {
        let head = "\(L("notes_title")) · \(session.scriptTitle) · \(session.language.code)\n\n"
            + "\(L("notes_reading")):\n\(readingText)\n\n"
        let notes: [String] = session.scene.lines.map { line in "\(line.role): \(line.text)\n\(noteText(line))" }
        return head + notes.joined(separator: "\n\n")
    }

    /// Directs and voices the scene again, after the play is read again.
    func confirmRedirect() {
        alert(L("notes_redirect"), L("notes_redirect_message"), [
            DialogButton(label: L("notes_redirect")) {
                let session = self.session
                guard let fullScene = session.fullScene else {
                    return
                }
                self.studioVoices.forget(fullScene, session.scene, session.language, castKey: session.castKey)
                self.show(.setup)
                self.prepareStudio()
            },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    // MARK: - Fixing one line

    /// How a line is played now, in a few words: mood, undertone and each part's style.
    func currentReading(_ note: [String: Any]?) -> String {
        guard let note else {
            return ""
        }
        var parts = [note["emotion"] as? String ?? ""]
        if let undertone = note["undertone"] as? String, !undertone.isEmpty {
            parts.append(undertone)
        }
        for segment in note["segments"] as? [[String: Any]] ?? [] {
            if let style = segment["style"] as? String, !style.isEmpty {
                parts.append(style)
            }
        }
        return parts.filter { !$0.isEmpty }.joined(separator: " · ")
    }

    func openFix(_ line: ScriptScene.Line) {
        rehearsal.cancelSpeech()
        guard studioVoices.fixesLeft(line, session.language) > 0 else {
            notifyKey("fix_no_tries")
            return
        }
        fixTake = nil
        fixWorking = false
        fixingLine = line
    }

    func makeTake(wishes: [String], request: String, word: String, say: String) {
        guard let line = fixingLine, let fullScene = session.fullScene else {
            return
        }
        guard !wishes.isEmpty || !request.isEmpty || (!word.isEmpty && !say.isEmpty) else {
            notifyKey("fix_empty")
            return
        }
        fixWorking = true
        studioVoices.fix(fullScene, line, session.language, title: session.scriptTitle, castKey: session.castKey,
                         voice: studioCasting()(line.role), wishes: wishes, request: request, word: word,
                         say: say) { result in
            self.fixWorking = false
            switch result {
            case .success(let take):
                guard self.fixingLine == line else {
                    self.studioVoices.discard(take)
                    return
                }
                self.fixTake = take
                self.playTake()
            case .failure(let error):
                self.fixingLine = nil
                self.notifyKey(StudioVoicesController.fixFailureKey(error))
            }
        }
    }

    func playTake() {
        guard let take = fixTake, let player = try? AVAudioPlayer(contentsOf: take.audio) else {
            return
        }
        cast.play(player)
    }

    func keepTake() {
        cast.stopPreview()
        if let take = fixTake, let line = fixingLine {
            studioVoices.keep(take, line, session.language)
        }
        fixTake = nil
        fixingLine = nil
    }

    /// Closes the fix; a take not kept is thrown away.
    func closeFix() {
        cast.stopPreview()
        if let take = fixTake {
            studioVoices.discard(take)
        }
        fixTake = nil
        fixingLine = nil
    }

    // MARK: - Preparing

    private var castConfirmedKey: String {
        "studio_cast_confirmed_" + session.castKey
    }

    /// Preparing studio voices starts on the character voices screen: each voice is fixed once
    /// prepared, so the user first checks that women and men have voices of their gender. The
    /// director's gender guesses fill in the cast while the screen opens.
    func startStudio() {
        guard let fullScene = session.fullScene else {
            return
        }
        if defaults.bool(forKey: castConfirmedKey) {
            confirmStudio()
            return
        }
        let castKey = session.castKey
        if studioVoices.analysis(fullScene, session.language, script: StudioVoicesController.scriptId(castKey)) == nil
            && !guessingCast {
            guessingCast = true
            studioVoices.analyzeFirst(fullScene, session.language, title: session.scriptTitle, castKey: castKey) {
                self.guessingCast = false
                self.objectWillChange.send()
            }
        }
        show(.voices)
        cast.castCheck = true
    }

    /// Keeps the checked cast, so later guesses cannot change a voice, and goes on to prepare.
    func confirmCastAndPrepare() {
        cast.saveCast(cast.currentCast())
        defaults.set(true, forKey: castConfirmedKey)
        show(.setup)
        confirmStudio()
    }

    func confirmStudio() {
        alert(L("studio_prepare"), L("studio_value") + "\n\n" + L("studio_privacy"), [
            DialogButton(label: L("studio_start")) { self.prepareStudio() },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    /// The scene on screen as studio voices see it: script, section and language.
    var studioJobKey: String {
        "\(session.castKey)#\(session.sectionIndex)#\(session.language.code)"
    }

    var studioPreparingHere: Bool {
        studioVoices.currentKey == studioJobKey
    }

    var studioWaitingHere: Bool {
        studioVoices.waitingKeys.contains(studioJobKey)
    }

    func prepareStudio() {
        guard let fullScene = session.fullScene, !studioPreparingHere, !studioWaitingHere else {
            return
        }
        studioResumeScript = nil
        // A little time to finish the line in hand when the user switches apps.
        studioBackgroundTask = UIApplication.shared.beginBackgroundTask(withName: "studio-voices") { [weak self] in
            self?.endStudioBackgroundTask()
        }
        let jobKey = studioJobKey
        let castKey = session.castKey
        studioVoices.prepare(key: jobKey, fullScene, studioScene, language: session.language,
                             title: session.scriptTitle, script: castKey, casting: studioCasting()) { reason in
            self.endStudioBackgroundTask()
            if reason == .failed && (self.studioLeftWhileRunning || UIApplication.shared.applicationState != .active) {
                // Cut off while the app was away: it goes on when the user is back.
                self.studioResumeScript = castKey
                self.objectWillChange.send()
                return
            }
            switch reason {
            case .dailyLimit: self.notifyKey("studio_daily_limit")
            case .monthlyLimit: self.notifyKey("studio_monthly_limit")
            case .scriptLimit: self.notifyKey("studio_script_limit")
            case .extraScript: self.offerExtraScript(jobKey)
            case .premiumRequired: self.subscription.showPaywall("studio_title")
            case .partial: self.notify(L("studio_partial", self.studioVoices.skippedLines))
            case .failed: self.notifyKey("studio_failed")
            default: break
            }
            self.objectWillChange.send()
        }
    }

    private func endStudioBackgroundTask() {
        if studioBackgroundTask != .invalid {
            UIApplication.shared.endBackgroundTask(studioBackgroundTask)
            studioBackgroundTask = .invalid
        }
    }

    func onEnterBackground() {
        studioLeftWhileRunning = studioVoices.running
    }

    func resumeIfInterrupted() {
        studioLeftWhileRunning = false
        guard let script = studioResumeScript, script == session.castKey,
              studioVoices.currentKey != studioJobKey,
              !studioVoices.waitingKeys.contains(studioJobKey), session.fullScene != nil else {
            return
        }
        prepareStudio()
    }

    // MARK: - Extra scripts

    /// This month's scripts are used: this script can be added for good with a one-time purchase.
    func offerExtraScript(_ key: String) {
        alert(L("extra_title"), L("extra_message", billing.extra?.displayPrice ?? L("extra_price")), [
            DialogButton(label: L("extra_buy")) {
                self.extraFor = key
                Task { @MainActor in
                    if !(await self.billing.buyExtra()) {
                        self.extraFor = nil
                        self.notifyKey("extra_unavailable")
                    }
                }
            },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    /// A paid extra script: the Worker checks and counts it, then the transaction is finished.
    func onExtraPaid(_ ids: [String]) {
        studioVoices.redeemExtras(ids) { accepted in
            Task { @MainActor in self.billing.finishExtras(accepted) }
            guard !accepted.isEmpty else {
                self.notifyKey("extra_not_counted")
                return
            }
            let waiting = self.extraFor
            self.extraFor = nil
            self.notifyKey("extra_added")
            if waiting == self.studioJobKey {
                self.prepareStudio()
            }
        }
    }
}
