import Combine
import AVFoundation
import MemoCore
import UIKit

/// A rehearsal run: which line is current, reading the partners' lines aloud, listening for the
/// actor's own lines (hands-free cues), the practice report and continuing where the actor stopped.
final class RehearsalViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    private static let resumePrefix = "resume_"
    /// The text rehearsed last, for the card on the first screen.
    private static let lastKey = "last_rehearsed"
    /// Whether a shared text is read by the cast's recordings.
    private static let teamPrefix = "team_recordings_"
    private static let handsFreeKey = "hands_free"
    private static let turnCueMillis = 180
    private static let lineSaid = 0.6
    private static let lineClean = 0.8
    private static let listenRetries = 6
    /// Most of a line was heard but not its end: a silence this long after that still moves on.
    private static let unsureEndMillis = 3000
    /// Rehearsals run to the last line since the app last asked for a store review.
    private static let reviewCompletedKey = "review_completed"
    /// When the app last asked for a store review, or the actor opened the store page to rate.
    private static let reviewAskedKey = "review_asked_at"
    /// When the app was first used, so the wait for a review request counts from the first day.
    private static let firstUseKey = "first_use"
    /// Lets the finished screen show before the App Store's review sheet comes up over it.
    private static let reviewDelay = 1.5

    private let deviceVoice = DeviceVoiceController()
    private let handsFree = HandsFreeController()
    private let turnCue = TurnCue()
    /// What the waves and the lit words follow.
    let meter = SpeechMeter()

    @Published var position = 0
    @Published var mode: RehearsalMode = .practice
    @Published var lineVisibility: LineVisibility = .full
    @Published var revealLine = false
    /// Whether this run already reached its last line, so going back and on again counts it once.
    private var runCompleted = false

    // MARK: Practice report

    @Published var revealedLines = Set<Int>()
    @Published var retriedLines = Set<Int>()
    @Published var missedLines = Set<Int>()
    /// While practising the struggled lines: their places in the scene they came from.
    @Published var reviewBase: [Int]?

    // MARK: Speech

    @Published var activeUtterance: String?
    private var activePreview: String?
    private var utteranceNumber = 0
    private var autoPlayPending = false
    @Published var playbackFailed = false
    @Published var aiSpeaking = false
    @Published var recordingSpeaking = false
    /// Whether the line being read now is a studio voice recording.
    @Published var studioSpeaking = false
    private var recordingPlayer: AVAudioPlayer?
    private var recordingDelegate: PlayerDone?
    private var castRecordings: EnsembleRules.Voices?
    private var castRecordingsFor: String?

    // MARK: Hands-free

    @Published var listening = false
    @Published var listeningPaused = false
    @Published private var heardText = HeardText()
    /// Moves on once the end of the line was heard and nothing followed.
    private var lineEnd: DispatchWorkItem?
    private var bestCoverage = 0.0
    private var listenAttempts = 0
    private lazy var listenerBridge = ListenerBridge(rehearsal: self)

    /// Whether the rehearsal runs: on screen, or in the background on the rehearsal screen.
    var rehearsalActive: Bool {
        visible || screen == .rehearsal
    }

    private var scene: ScriptScene {
        session.scene
    }

    // MARK: - Setup

    func setVisibility(_ value: LineVisibility) {
        lineVisibility = value
        revealLine = false
    }

    static func visibilityName(_ value: LineVisibility) -> String {
        switch value {
        case .full: return L("show_all")
        case .hint: return L("show_first_word")
        case .initials: return L("show_initials")
        case .hidden: return L("show_none")
        }
    }

    /// The names of the four choices, in their order.
    static var visibilityNames: [String] {
        LineVisibility.allCases.map(visibilityName)
    }

    /// One of the actor's own lines, to show what a choice leaves of it.
    var visibilityExample: String {
        let lines = scene.lines
        let start = min(position, max(0, lines.count - 1))
        guard let line = lines.indices.first(where: { $0 >= start && lines[$0].role == session.role }) else {
            return ""
        }
        let text = lines[line].text
        guard text.count > 70 else {
            return text
        }
        let cut = text.prefix(60)
        return cut + text.dropFirst(60).prefix { !$0.isWhitespace } + "…"
    }

    /// Starts the open text from its first line.
    func run(_ value: RehearsalMode) {
        mode = value
        startRehearsal()
    }

    /// The same run once more, from the first line.
    func restart() {
        resetReport()
        moveTo(0, autoPlay: true)
    }

    /// Films the scene; for everyone else it is what Premium offers.
    func film() {
        if premium {
            openVideo()
        } else {
            subscription.showPaywall("selftape_title")
        }
    }

    func startRehearsal() {
        session.ensureRole()
        resetReport()
        app.screen = .rehearsal
        moveTo(0, autoPlay: true)
    }

    // MARK: - Resume

    private var resumeKey: String {
        Self.resumePrefix + (session.scriptId ?? "sample")
    }

    /// Saves where the rehearsal is, so the text can continue from there later; a finished scene clears it.
    private func rememberPosition() {
        guard screen == .rehearsal, reviewBase == nil else {
            return
        }
        if position >= scene.lines.count {
            defaults.removeObject(forKey: resumeKey)
            return
        }
        if position <= 0 {
            // Starting over keeps the old place until the new run moves past the first line.
            return
        }
        defaults.set(session.castKey, forKey: Self.lastKey)
        let saved: [String: Any] = ["section": session.sectionIndex, "position": position,
                                    "title": session.sectionIndex >= 0 ? session.currentSectionTitle : "", "total": scene.lines.count,
                                    "role": session.role ?? "", "mode": mode.rawValue]
        if let data = try? JSONSerialization.data(withJSONObject: saved) {
            defaults.set(String(decoding: data, as: UTF8.self), forKey: resumeKey)
        }
    }

    var lastRehearsed: String? {
        defaults.string(forKey: Self.lastKey)
    }

    /// Where a text was left, as saved; nil when its last run ended or there was none.
    func savedPlace(_ id: String) -> [String: Any]? {
        defaults.string(forKey: Self.resumePrefix + id)?.data(using: .utf8)
            .flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }
    }

    /// The saved place in this text, or nil when there is none or the text no longer has it.
    var savedPosition: SavedPosition? {
        guard let value = defaults.string(forKey: resumeKey), let fullScene = session.fullScene,
              let data = value.data(using: .utf8),
              let saved = try? JSONSerialization.jsonObject(with: data) as? [String: Any] else {
            return nil
        }
        let section = (saved["section"] as? NSNumber)?.intValue ?? -1
        if section >= fullScene.sections.count {
            return nil
        }
        let count = fullScene.forSection(section).lines.count
        let position = (saved["position"] as? NSNumber)?.intValue ?? 0
        guard position > 0 && position < count else {
            return nil
        }
        return SavedPosition(section: section, position: position, role: saved["role"] as? String ?? "",
                             mode: saved["mode"] as? String == "LISTEN" ? .listen : .practice)
    }

    func resume(_ saved: SavedPosition) {
        guard let fullScene = session.fullScene else {
            return
        }
        let target = fullScene.forSection(saved.section)
        session.sectionIndex = saved.section
        session.scene = target
        reviewBase = nil
        mode = saved.mode
        if target.roles.contains(saved.role) {
            session.role = saved.role
        }
        session.ensureRole()
        resetReport()
        app.screen = .rehearsal
        moveTo(saved.position, autoPlay: true)
    }

    // MARK: - Playing lines

    private func nextUtterance() -> Int {
        utteranceNumber += 1
        return utteranceNumber
    }

    var isMyTurn: Bool {
        position < scene.lines.count
            && !RehearsalOptions.shouldSpeak(mode: mode, selectedRole: session.role, lineRole: scene.lines[position].role)
    }

    /// The next line of the actor's role after the current one, or -1 when there is none.
    func nextTurn() -> Int {
        session.category.hasRoles || mode == .practice
            ? RehearsalOptions.nextOwnLine(scene.lines, selectedRole: session.role, after: position) : -1
    }

    /// How many lines someone waits for their next one while others read; 0 on their turn or when none is left.
    var linesToTurn: Int {
        isMyTurn ? 0 : max(0, nextTurn() - position)
    }

    /// Goes to three lines before the actor's next one, to hear the cues.
    func jumpToTurn() {
        let next = nextTurn()
        if next > position {
            moveTo(next - 3, autoPlay: true)
        }
    }

    /// The current line when a studio voice reads it, which someone can ask to be said another way.
    var fixableLine: ScriptScene.Line? {
        guard premium, position < scene.lines.count, studio.studioAudio(scene.lines[position]) != nil else {
            return nil
        }
        return scene.lines[position]
    }

    func playCurrent() {
        guard rehearsalActive, screen == .rehearsal, position < scene.lines.count else {
            return
        }
        let line = scene.lines[position]
        guard RehearsalOptions.shouldSpeak(mode: mode, selectedRole: session.role, lineRole: line.role) else {
            return
        }
        if let recorded = castRecording(line), playRecording(recorded, studioLine: false) {
            return
        }
        if let directed = studio.studioAudio(line), playRecording(directed, studioLine: true) {
            return
        }
        if cast.useAiVoice && neural.state != .failed {
            playWithAiVoice(line)
            return
        }
        let language = session.language
        if settings.deviceVoiceAvailable(language) {
            cancelSpeech()
            stopListening()
            playbackFailed = false
            aiSpeaking = false
            recordingSpeaking = false
            studioSpeaking = false
            let part = premium ? cast.currentCast()[line.role] : nil
            let id = "line-\(nextUtterance())"
            activeUtterance = id
            let voice = part.flatMap { $0.voice.isEmpty ? nil : $0.voice } ?? settings.defaultVoice(language)
            let rate = (part?.pace.rate ?? 1) * settings.readingSpeed
            meter.begin(line.text, speed: rate)
            deviceVoice.speak(line.text, language: language, voice: voice, pitch: part?.tone.pitch ?? 1, rate: rate,
                              started: { [meter] in meter.started() },
                              reached: { [meter] end in meter.reached(end) }) { ok in
                self.finishSpeech(id, failed: !ok)
            }
        }
    }

    func finishSpeech(_ id: String, failed: Bool) {
        if id == activePreview {
            activePreview = nil
            if failed {
                notifyKey("speech_failed")
            }
            return
        }
        guard id == activeUtterance else {
            return
        }
        activeUtterance = nil
        if failed {
            playbackFailed = true
        } else {
            moveTo(position + 1, autoPlay: true)
        }
    }

    func cancelSpeech() {
        autoPlayPending = false
        releaseRecordingPlayer()
        if activeUtterance != nil || activePreview != nil {
            activeUtterance = nil
            activePreview = nil
            deviceVoice.stop()
            neural.stop()
        }
    }

    func moveTo(_ target: Int, autoPlay: Bool) {
        cancelSpeech()
        stopListening()
        let previous = position
        position = target
        rememberPosition()
        if !runCompleted && !scene.lines.isEmpty && target >= scene.lines.count && previous < target {
            runCompleted = true
            rehearsalCompleted()
        }
        revealLine = false
        playbackFailed = false
        app.updateIdleTimer()
        if autoPlay && position < scene.lines.count
            && RehearsalOptions.shouldSpeak(mode: mode, selectedRole: session.role, lineRole: scene.lines[position].role) {
            playCurrent()
        } else {
            prefetchAhead()
            if cueTurn() {
                // Let the beep finish before the microphone starts listening.
                DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(Self.turnCueMillis + 150)) {
                    self.listenIfNeeded()
                }
            } else {
                listenIfNeeded()
            }
        }
    }

    func togglePlay() {
        if activeUtterance == nil {
            playCurrent()
        } else {
            cancelSpeech()
        }
    }

    func previousLine() {
        guard position > 0 else {
            return
        }
        markRetry(position - 1)
        markRetry(position)
        moveTo(position - 1, autoPlay: false)
    }

    func reveal() {
        revealLine = true
        revealedLines.insert(position)
    }

    /// The AI voice finished loading, or could not: a line waiting for it is read now.
    func onNeuralVoiceChanged(_ state: NeuralVoiceController.State) -> Bool {
        if screen == .rehearsal && autoPlayPending && (state == .ready || state == .failed) {
            autoPlayPending = false
            if state == .failed {
                notifyKey("ai_voice_failed")
            }
            playCurrent()
            return true
        }
        if state == .ready && screen == .rehearsal {
            prefetchAhead()
        }
        return false
    }

    // MARK: - Previews

    /// Plays a sample of a device voice, on the settings or character voices screen.
    func previewWithDevice(_ text: String, language: ScriptLanguage, voice: String?, pitch: Float, rate: Float) {
        cancelSpeech()
        let id = "preview-\(nextUtterance())"
        activePreview = id
        deviceVoice.speak(text, language: language, voice: voice, pitch: pitch, rate: rate) { ok in
            self.finishSpeech(id, failed: !ok)
        }
    }

    /// Plays a sample of an AI voice speaker.
    func previewWithAi(_ text: String, language: ScriptLanguage, speaker: Int, speed: Float) {
        cancelSpeech()
        let id = "preview-\(nextUtterance())"
        activePreview = id
        neural.onPlay = nil
        neural.speak(text, language: language.code, speaker: speaker, speed: speed) { ok in
            self.finishSpeech(id, failed: !ok)
        }
    }

    // MARK: - Recordings

    /// The cast member's recording of a line in a shared text, if one is on this device.
    func castRecording(_ line: ScriptScene.Line) -> URL? {
        guard let scriptId = session.scriptId, scriptId.hasPrefix(EnsembleRules.localPrefix),
              usesTeamRecordings, let fullScene = session.fullScene else {
            return nil
        }
        if castRecordings == nil || castRecordingsFor != scriptId {
            let production = String(scriptId.dropFirst(EnsembleRules.localPrefix.count))
            castRecordings = EnsembleRules.Voices.load(directory: EnsembleRecordings.directory(production), scene: fullScene,
                                                       cast: EnsembleRecordings.cast(production))
            castRecordingsFor = scriptId
        }
        return castRecordings?.find(line)
    }

    /// Whether the open text is shared with a group.
    var sharedText: Bool {
        session.category.hasRoles && session.scriptId?.hasPrefix(EnsembleRules.localPrefix) == true
    }

    /// Whether a shared text is read by the cast's recordings, or by the voices picked in the app.
    var usesTeamRecordings: Bool {
        guard let id = session.scriptId else {
            return true
        }
        return defaults.object(forKey: Self.teamPrefix + id) as? Bool ?? true
    }

    func toggleTeamRecordings() {
        if let id = session.scriptId {
            defaults.set(!usesTeamRecordings, forKey: Self.teamPrefix + id)
            objectWillChange.send()
        }
    }

    /// The ensemble screen has synced: the cast's recordings are read again.
    func forgetCastRecordings() {
        castRecordings = nil
    }

    /// Plays a recorded line, a cast member's or a studio voice's; returns false when it cannot, so a
    /// voice reads it instead.
    private func playRecording(_ file: URL, studioLine: Bool) -> Bool {
        cancelSpeech()
        stopListening()
        playbackFailed = false
        aiSpeaking = false
        let id = "line-\(nextUtterance())"
        AudioSessions.usePlayback()
        guard let player = try? AVAudioPlayer(contentsOf: file) else {
            return false
        }
        player.enableRate = true
        player.rate = settings.readingSpeed
        let delegate = PlayerDone { [weak self] ok in
            self?.releaseRecordingPlayer()
            self?.finishSpeech(id, failed: !ok)
        }
        player.delegate = delegate
        recordingDelegate = delegate
        recordingPlayer = player
        activeUtterance = id
        recordingSpeaking = !studioLine
        studioSpeaking = studioLine
        meter.begin(position < scene.lines.count ? scene.lines[position].text : "", speed: settings.readingSpeed)
        meter.follow(player)
        player.play()
        return true
    }

    private func releaseRecordingPlayer() {
        recordingPlayer?.stop()
        recordingPlayer = nil
        recordingDelegate = nil
    }

    /// Beeps when the rehearsal reaches one of the actor's own lines.
    private func cueTurn() -> Bool {
        guard mode == .practice, rehearsalActive, screen == .rehearsal, isMyTurn, settings.turnCueOn else {
            return false
        }
        turnCue.play(millis: Self.turnCueMillis)
        return true
    }

    private func playWithAiVoice(_ line: ScriptScene.Line) {
        if !neural.isReady {
            autoPlayPending = true
            neural.load()
            return
        }
        cancelSpeech()
        stopListening()
        playbackFailed = false
        let id = "line-\(nextUtterance())"
        activeUtterance = id
        aiSpeaking = true
        recordingSpeaking = false
        studioSpeaking = false
        let part = cast.currentCast()[line.role]
        let speed = (part?.pace.rate ?? 1) * settings.readingSpeed
        meter.begin(line.text, speed: speed)
        neural.onPlay = { [meter] samples, rate in meter.playing(samples, rate: rate) }
        neural.speak(line.text, language: session.language.code, speaker: part?.speaker ?? 0, speed: speed) { ok in
            self.finishSpeech(id, failed: !ok)
        }
        prefetchAhead()
    }

    /// Prepares the next partner lines while the current one plays or the actor speaks.
    private func prefetchAhead() {
        guard cast.useAiVoice, neural.isReady, screen == .rehearsal else {
            return
        }
        let parts = cast.currentCast()
        var found = 0
        var i = position + 1
        while i < scene.lines.count && found < 2 {
            let line = scene.lines[i]
            if RehearsalOptions.shouldSpeak(mode: mode, selectedRole: session.role, lineRole: line.role) {
                let part = parts[line.role]
                neural.prefetch(line.text, language: session.language.code, speaker: part?.speaker ?? 0,
                                speed: (part?.pace.rate ?? 1) * settings.readingSpeed)
                found += 1
            }
            i += 1
        }
    }

    var speechMessage: String {
        if activeUtterance == nil && cast.useAiVoice && !neural.isReady && neural.state != .failed {
            return L("ai_voice_loading")
        }
        if activeUtterance != nil {
            if recordingSpeaking {
                return L("ensemble_recording_playing")
            }
            if studioSpeaking {
                return L("studio_playing")
            }
            if aiSpeaking {
                return L("ai_voice_playing")
            }
            return L(mode == .listen ? "reading_playing" : "playing")
        }
        if playbackFailed {
            return L("speech_failed")
        }
        if !settings.deviceVoiceAvailable(session.language) {
            return L("speech_unavailable")
        }
        return L(mode == .listen ? "reading_ready" : "speech_ready")
    }

    var canPlay: Bool {
        settings.deviceVoiceAvailable(session.language) || cast.useAiVoice
            || (position < scene.lines.count && (castRecording(scene.lines[position]) != nil
                || studio.studioAudio(scene.lines[position]) != nil))
    }

    // MARK: - Practice report

    func resetReport() {
        revealedLines.removeAll()
        retriedLines.removeAll()
        missedLines.removeAll()
        runCompleted = false
    }

    private func markRetry(_ index: Int) {
        if mode == .practice && index >= 0 && index < scene.lines.count
            && !RehearsalOptions.shouldSpeak(mode: mode, selectedRole: session.role, lineRole: scene.lines[index].role) {
            retriedLines.insert(index)
        }
    }

    var struggledLines: [Int] {
        revealedLines.union(retriedLines).union(missedLines).filter { $0 < scene.lines.count }.sorted()
    }

    /// Practises only the struggled lines, each preceded by its cue line.
    func startReview(_ struggled: [Int]) {
        let base = reviewBase
        var keep = Set<Int>()
        for index in struggled {
            let original = base?[index] ?? index
            keep.insert(original)
            if original > 0 {
                keep.insert(original - 1)
            }
        }
        let sorted = keep.sorted()
        reviewBase = sorted
        session.scene = (session.fullScene?.forSection(session.sectionIndex) ?? .empty).subset(sorted)
        resetReport()
        moveTo(0, autoPlay: true)
    }

    /// Leaving the rehearsal: the practice of struggled lines ends and the whole scene is back.
    func leaveReview() {
        if reviewBase != nil {
            reviewBase = nil
            session.scene = session.fullScene?.forSection(session.sectionIndex) ?? .empty
        }
    }

    // MARK: - Store review

    func rememberFirstUse() {
        if defaults.object(forKey: Self.firstUseKey) == nil {
            defaults.set(Date().timeIntervalSince1970, forKey: Self.firstUseKey)
        }
    }

    /// Counts a rehearsal run to its last line and, after a few over a few days, asks for an App
    /// Store review over the finished screen (see `ReviewPrompt`). A run that ends while the app is
    /// in the background is counted, but the request waits for one the actor sees.
    private func rehearsalCompleted() {
        let completed = defaults.integer(forKey: Self.reviewCompletedKey) + 1
        defaults.set(completed, forKey: Self.reviewCompletedKey)
        let firstUse = (defaults.object(forKey: Self.firstUseKey) as? Double).map(Date.init(timeIntervalSince1970:))
        let asked = (defaults.object(forKey: Self.reviewAskedKey) as? Double).map(Date.init(timeIntervalSince1970:))
        guard visible, ReviewPrompt.shouldAsk(completed: completed, firstUse: firstUse, lastAsked: asked, now: Date()) else {
            return
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.reviewDelay) {
            // The actor may have gone back to a line, left the rehearsal or opened a dialog meanwhile.
            guard self.visible, self.screen == .rehearsal, self.dialog == nil,
                  self.position >= self.scene.lines.count else {
                return
            }
            self.markReviewAsked()
            Task { @MainActor in
                FeedbackController.askForReview()
            }
        }
    }

    /// Starts the wait for the next request: after one, or after the actor opened the store page.
    func markReviewAsked() {
        defaults.set(Date().timeIntervalSince1970, forKey: Self.reviewAskedKey)
        defaults.set(0, forKey: Self.reviewCompletedKey)
    }

    // MARK: - Self-tape

    /// What the camera practice screen needs to know about the scene.
    func videoSetup() -> VideoSetup {
        let hasRoles = session.category.hasRoles
        let parts = hasRoles ? cast.currentCast() : [:]
        let language = session.language
        return VideoSetup(title: session.scriptTitle, lines: scene.lines, role: session.role, hasRoles: hasRoles,
                          language: language, cast: parts, defaultVoice: settings.defaultVoice(language),
                          aiVoice: cast.useAiVoice, speed: settings.readingSpeed)
    }

    func openVideo() {
        cancelSpeech()
        stopListening()
        app.videoOpen = true
    }

    // MARK: - Hands-free cues

    var handsFreeEnabled: Bool {
        premium && defaults.bool(forKey: Self.handsFreeKey) && HandsFreeController.isAuthorized
    }

    func toggleHandsFree() {
        if !premium {
            subscription.showPaywall("premium_voice_cue")
            return
        }
        if handsFreeEnabled {
            defaults.set(false, forKey: Self.handsFreeKey)
            stopListening()
            objectWillChange.send()
            return
        }
        if !HandsFreeController.isAvailable {
            notifyKey("hands_free_unavailable")
            return
        }
        HandsFreeController.requestPermission { granted in
            if granted {
                self.defaults.set(true, forKey: Self.handsFreeKey)
                self.objectWillChange.send()
                self.listenIfNeeded()
            } else {
                self.notifyKey("hands_free_permission")
            }
        }
    }

    func listenIfNeeded() {
        guard handsFreeEnabled, rehearsalActive, screen == .rehearsal, isMyTurn else {
            return
        }
        cancelLineEnd()
        heardText.clear()
        bestCoverage = 0
        listenAttempts = 0
        listeningPaused = false
        startListening()
    }

    private func startListening() {
        listenerBridge.target = position
        handsFree.onSound = { [meter] buffer in meter.microphone(buffer) }
        handsFree.start(listenerBridge, locale: session.language.locale)
    }

    fileprivate func listenerStale(_ target: Int) -> Bool {
        target != position || screen != .rehearsal || !handsFreeEnabled || !rehearsalActive
    }

    fileprivate func onListening(_ target: Int) {
        guard !listenerStale(target) else {
            return
        }
        listening = true
        listeningPaused = false
    }

    fileprivate func onPartial(_ target: Int, _ text: String) {
        if !listenerStale(target), heardText.partial(text) {
            awaitLineEnd(target, result: false)
        }
    }

    fileprivate func onHeard(_ target: Int, _ text: String) {
        listening = false
        guard !listenerStale(target) else {
            return
        }
        heardText.result(text)
        let said = heardCoverage(target)
        if said > bestCoverage {
            // The line is coming along, however many pauses it has.
            bestCoverage = said
            listenAttempts = 0
        }
        if awaitLineEnd(target, result: true) {
            startListening()
            return
        }
        listenAttempts += 1
        if listenAttempts < Self.listenRetries {
            startListening()
        } else {
            missedLines.insert(target)
            pauseListening()
        }
    }

    private func heardCoverage(_ target: Int) -> Double {
        LineCoverage.coverage(expected: scene.lines[target].text, heard: heardText.all, locale: session.language.locale)
    }

    /// Moves on shortly after the end of the line was heard, unless more words come. When a result
    /// ends with most of the line but not its last words, the actor may be holding a pause or may
    /// have ended it differently: only a long silence then moves on. False when neither is the case.
    @discardableResult
    private func awaitLineEnd(_ target: Int, result: Bool) -> Bool {
        var pause = LineEnd.pauseAfter(line: scene.lines[target].text, heard: heardText.all,
                                       locale: session.language.locale)
        if pause == nil && result && heardCoverage(target) >= Self.lineSaid {
            pause = Self.unsureEndMillis
        }
        cancelLineEnd()
        guard let pause else {
            return false
        }
        let task = DispatchWorkItem { [weak self] in
            guard let self else {
                return
            }
            self.lineEnd = nil
            guard !self.listenerStale(target) else {
                return
            }
            if self.heardCoverage(target) < Self.lineClean {
                self.missedLines.insert(target)
            }
            self.moveTo(target + 1, autoPlay: true)
        }
        lineEnd = task
        DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(pause), execute: task)
        return true
    }

    private func cancelLineEnd() {
        lineEnd?.cancel()
        lineEnd = nil
    }

    fileprivate func onSilence(_ target: Int) {
        listening = false
        guard !listenerStale(target) else {
            return
        }
        heardText.keepRunning()
        listenAttempts += 1
        if listenAttempts < Self.listenRetries {
            startListening()
        } else {
            pauseListening()
        }
    }

    fileprivate func onFailure(_ target: Int, permanent: Bool) {
        listening = false
        guard !listenerStale(target) else {
            return
        }
        if permanent {
            defaults.set(false, forKey: Self.handsFreeKey)
            notifyKey("hands_free_permission")
            objectWillChange.send()
            return
        }
        listenAttempts += 1
        if listenAttempts < Self.listenRetries {
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.7) {
                if !self.listenerStale(target) {
                    self.startListening()
                }
            }
        } else {
            pauseListening()
        }
    }

    private func pauseListening() {
        listening = false
        listeningPaused = true
    }

    func stopListening() {
        listening = false
        listeningPaused = false
        cancelLineEnd()
        handsFree.stop()
    }

    var listeningText: String {
        if listeningPaused {
            return L("listening_paused")
        }
        let heard = heardText.all
        return heard.isEmpty ? L("listening") : L("heard", heard)
    }
}

/// Receives the hands-free callbacks for the line that was current when listening started.
private final class ListenerBridge: HandsFreeListener {
    weak var rehearsal: RehearsalViewModel?
    var target = 0

    init(rehearsal: RehearsalViewModel) {
        self.rehearsal = rehearsal
    }

    func onListening() {
        rehearsal?.onListening(target)
    }

    func onPartial(_ text: String) {
        rehearsal?.onPartial(target, text)
    }

    func onHeard(_ text: String) {
        rehearsal?.onHeard(target, text)
    }

    func onSilence() {
        rehearsal?.onSilence(target)
    }

    func onFailure(permanent: Bool) {
        rehearsal?.onFailure(target, permanent: permanent)
    }
}
