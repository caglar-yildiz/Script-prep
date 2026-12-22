import AVFoundation
import MemoCore
import SwiftUI

/// Records the actor's own lines of a shared text, each after its cue line.
final class LineRecorder: NSObject, ObservableObject, AVAudioRecorderDelegate {
    enum State {
        case idle, recording, playing
    }

    struct Take {
        let line: ScriptScene.Line
        let cue: ScriptScene.Line?
        let key: String
        /// Where the line first comes in the text.
        let position: Int
    }

    private static let minimumSeconds = 0.4

    @Published var state: State = .idle
    @Published var index = 0
    @Published var elapsed: TimeInterval = 0
    @Published var uploading = Set<String>()
    @Published var message: String?
    /// The actor's lines in the scene being recorded: all of them, or one section's.
    @Published private(set) var takes: [Take] = []
    /// The section being recorded, or -1 for the whole text.
    @Published private(set) var section = -1
    let allTakes: [Take]
    let scene: ScriptScene
    let roles: [String]
    let productionId: String
    let title: String
    let name: String
    private let recordings = EnsembleRecordings()
    private var recorder: AVAudioRecorder?
    private var player: AVAudioPlayer?
    private var playerDone: PlayerDone?
    private var timer: Timer?
    private var started = Date()
    /// Whether any sound reached the microphone during the take; a muted microphone gives only silence.
    private var heardSound = false
    private let file = FileManager.default.temporaryDirectory.appendingPathComponent("take.m4a")

    init(production: EnsembleController.Production, roles: [String], name: String, section: Int = -1) {
        productionId = production.id
        title = production.title
        self.name = name
        self.roles = roles
        let scene = production.category.parse(production.text, narrator: L("solo_role"))
        self.scene = scene
        var firstPosition: [String: Int] = [:]
        for (i, line) in scene.lines.enumerated() {
            let key = EnsembleRules.lineKey(role: line.role, text: line.text)
            if firstPosition[key] == nil {
                firstPosition[key] = i
            }
        }
        allTakes = EnsembleRules.ownLines(scene, roles: roles).map {
            let key = EnsembleRules.lineKey(role: $0.line.role, text: $0.line.text)
            return Take(line: $0.line, cue: $0.cue, key: key, position: firstPosition[key] ?? 0)
        }
        super.init()
        selectSection(hasNamedSections ? section : -1)
    }

    var hasNamedSections: Bool {
        scene.sections.contains { !$0.title.isEmpty }
    }

    /// Records one section's lines, or all of them with -1, starting at the first one not recorded.
    func selectSection(_ target: Int) {
        stopPlaying()
        section = target >= 0 && target < scene.sections.count ? target : -1
        takes = allTakes.filter { inSection($0.position) }
        index = takes.firstIndex { recordings.mine(productionId, $0.key) == nil } ?? 0
    }

    func inSection(_ position: Int) -> Bool {
        guard section >= 0 else {
            return true
        }
        let part = scene.sections[section]
        return position >= part.start && position < part.end
    }

    func sectionLabel(_ target: Int) -> String {
        guard target >= 0 else {
            return L("record_whole_text")
        }
        let name = scene.sections[target].title
        return name.isEmpty ? L("scene_title") + " \(target + 1)" : name
    }

    /// The recorded share of a section's lines, as "3/5" for the scene list.
    func sectionProgress(_ target: Int) -> String {
        let part = scene.sections[target]
        let own = allTakes.filter { $0.position >= part.start && $0.position < part.end }
        let done = own.filter { recordings.mine(productionId, $0.key) != nil }.count
        return L("record_progress", done, own.count)
    }

    /// The lines the scene view shows: the section's, or the whole text's.
    var sceneRange: Range<Int> {
        guard section >= 0 else {
            return 0..<scene.lines.count
        }
        return scene.sections[section].start..<scene.sections[section].end
    }

    /// The index in the recorded list of the take at a text position, or nil.
    func takeAt(_ position: Int) -> Int? {
        let line = scene.lines[position]
        let key = EnsembleRules.lineKey(role: line.role, text: line.text)
        return takes.firstIndex { $0.key == key }
    }

    func mine(_ take: Take) -> URL? {
        recordings.mine(productionId, take.key)
    }

    var recordedCount: Int {
        takes.filter { mine($0) != nil }.count
    }

    func go(_ target: Int) {
        stopPlaying()
        index = target
    }

    func startRecording() {
        let session = AVAudioSession.sharedInstance()
        guard session.recordPermission == .granted else {
            session.requestRecordPermission { granted in
                DispatchQueue.main.async {
                    if granted {
                        self.startRecording()
                    } else {
                        self.message = L("record_permission")
                    }
                }
            }
            return
        }
        stopPlaying()
        try? FileManager.default.removeItem(at: file)
        do {
            try session.setCategory(.playAndRecord, mode: .default, options: [.defaultToSpeaker, .allowBluetooth])
            try session.setActive(true)
            let settings: [String: Any] = [
                AVFormatIDKey: kAudioFormatMPEG4AAC,
                AVSampleRateKey: 44_100,
                AVNumberOfChannelsKey: 1,
                AVEncoderBitRateKey: EnsembleRules.bitRate,
            ]
            let recorder = try AVAudioRecorder(url: file, settings: settings)
            recorder.delegate = self
            recorder.isMeteringEnabled = true
            guard recorder.record(forDuration: TimeInterval(EnsembleRules.maxMillis) / 1000) else {
                throw NSError(domain: "LineRecorder", code: 1)
            }
            self.recorder = recorder
        } catch {
            message = L("record_failed")
            return
        }
        started = Date()
        elapsed = 0
        heardSound = false
        state = .recording
        timer = Timer.scheduledTimer(withTimeInterval: 0.25, repeats: true) { [weak self] _ in
            guard let self else {
                return
            }
            self.elapsed = Date().timeIntervalSince(self.started)
            self.sampleLevel()
        }
    }

    func audioRecorderDidFinishRecording(_ recorder: AVAudioRecorder, successfully flag: Bool) {
        // The ten-minute limit was reached.
        if state == .recording {
            DispatchQueue.main.async {
                self.stopRecording(keep: true)
            }
        }
    }

    func stopRecording(keep: Bool) {
        guard state == .recording else {
            return
        }
        let seconds = Date().timeIntervalSince(started)
        sampleLevel()
        recorder?.stop()
        recorder = nil
        timer?.invalidate()
        timer = nil
        state = .idle
        guard keep, seconds >= Self.minimumSeconds else {
            if keep {
                message = L("record_too_short")
            }
            return
        }
        guard heardSound else {
            // Uploading a silent take would play silence in everyone's rehearsal.
            message = L("record_silent")
            return
        }
        let take = takes[index]
        guard let audio = try? Data(contentsOf: file) else {
            message = L("record_failed")
            return
        }
        if audio.count > EnsembleRules.maxBytes {
            message = L("record_too_long")
            return
        }
        uploading.insert(take.key)
        recordings.save(productionId, key: take.key, role: take.line.role, audio: audio,
                        millis: min(Int(seconds * 1000), EnsembleRules.maxMillis), name: name) { ok in
            self.uploading.remove(take.key)
            if !ok {
                self.message = L("record_upload_failed")
            }
            self.objectWillChange.send()
        }
    }

    private func sampleLevel() {
        guard let recorder else {
            return
        }
        recorder.updateMeters()
        // -160 dB is the floor: nothing at all came in.
        if recorder.peakPower(forChannel: 0) > -159 {
            heardSound = true
        }
    }

    func togglePlay(_ url: URL) {
        if state == .playing {
            stopPlaying()
            return
        }
        AudioSessions.usePlayback()
        guard let player = try? AVAudioPlayer(contentsOf: url) else {
            message = L("speech_failed")
            return
        }
        let done = PlayerDone { [weak self] _ in
            self?.stopPlaying()
        }
        player.delegate = done
        playerDone = done
        self.player = player
        player.play()
        state = .playing
    }

    func stopPlaying() {
        player?.stop()
        player = nil
        playerDone = nil
        if state == .playing {
            state = .idle
        }
    }

    func delete(_ take: Take) {
        stopPlaying()
        recordings.delete(productionId, key: take.key) { ok in
            if !ok {
                self.message = L("record_upload_failed")
            }
        }
        objectWillChange.send()
    }

    static func clock(_ seconds: TimeInterval) -> String {
        let whole = Int(seconds)
        return String(format: "%d:%02d", whole / 60, whole % 60)
    }
}

struct RecordLinesView: View {
    @StateObject private var recorder: LineRecorder
    @State private var confirmDelete = false
    @State private var choosingScene = false
    @State private var showingScene = false
    let close: () -> Void

    init(production: EnsembleController.Production, roles: [String], name: String, section: Int = -1,
         close: @escaping () -> Void) {
        _recorder = StateObject(wrappedValue: LineRecorder(production: production, roles: roles, name: name,
                                                           section: section))
        self.close = close
    }

    var body: some View {
        ScreenFrame(bar: {
            TopBar(icon: "ic_back", title: L("record_title"), navigate: {
                recorder.stopRecording(keep: false)
                recorder.stopPlaying()
                close()
            }) {
                BarAction(icon: "ic_list", label: "record_show_scene") {
                    if recorder.state != .recording {
                        showingScene = true
                    }
                }
            }
        }, content: {
            if recorder.hasNamedSections {
                // The scene being recorded; tap to record another one or the whole text.
                Button(action: {
                    if recorder.state != .recording {
                        choosingScene = true
                    }
                }) {
                    Chip(label: L("scene_title") + ": " + recorder.sectionLabel(recorder.section),
                         foreground: Palette.accent, background: Palette.accentContainer)
                }
                .buttonStyle(.plain)
                .padding(.top, 8)
            }
            if recorder.takes.isEmpty {
                Styled(L("record_no_lines"), .bodyLarge, Palette.textSecondary).padding(.top, 16)
            } else {
                takeContent
            }
        }, footer: {
            if !recorder.takes.isEmpty {
                footer
            }
        })
        .onAppear {
            UIApplication.shared.isIdleTimerDisabled = true
        }
        .onDisappear {
            UIApplication.shared.isIdleTimerDisabled = false
            recorder.stopRecording(keep: false)
            recorder.stopPlaying()
        }
        .alert(L("record_delete_confirm"), isPresented: $confirmDelete) {
            Button(L("action_delete"), role: .destructive) {
                recorder.delete(recorder.takes[recorder.index])
            }
            Button(L("cancel"), role: .cancel) {}
        }
        .alert(recorder.message ?? "", isPresented: Binding(get: { recorder.message != nil },
                                                             set: { if !$0 { recorder.message = nil } })) {
            Button(L("ok"), role: .cancel) {}
        }
        .confirmationDialog(L("scene_title"), isPresented: $choosingScene, titleVisibility: .visible) {
            Button(recorder.sectionLabel(-1)) { recorder.selectSection(-1) }
            ForEach(Array(recorder.scene.sections.indices), id: \.self) { i in
                Button(recorder.sectionLabel(i) + " · " + recorder.sectionProgress(i)) { recorder.selectSection(i) }
            }
            Button(L("cancel"), role: .cancel) {}
        }
        .sheet(isPresented: $showingScene) {
            SceneLinesSheet(recorder: recorder) { showingScene = false }
        }
        .preferredColorScheme(.dark)
    }

    @ViewBuilder private var takeContent: some View {
        let take = recorder.takes[recorder.index]
        let recorded = recorder.recordedCount
        Styled(recorder.title, .overline, Palette.accent).padding(.top, 8)
        Styled(L("record_progress", recorded, recorder.takes.count), .body, Palette.textSecondary).padding(.top, 6)
        ProgressLine(done: recorded, total: recorder.takes.count, height: 6).padding(.top, 10)
        if let cue = take.cue {
            Card {
                Styled(L("record_cue", cue.role), .overline, Palette.textTertiary)
                Serif(cue.text, 17, Palette.textSecondary).padding(.top, 6)
            }
            .padding(.top, 20)
        }
        Card(color: Palette.accentContainer) {
            Styled(L("record_your_line", take.line.role, recorder.index + 1, recorder.takes.count), .overline,
                   Palette.onAccentContainer)
            Serif(take.line.text, 22).padding(.top, 8)
        }
        .padding(.top, take.cue == nil ? 20 : 10)
        let has = recorder.mine(take) != nil
        let status = recorder.state == .recording ? L("record_recording")
            : recorder.uploading.contains(take.key) ? L("record_uploading") : L(has ? "record_saved" : "record_missing")
        Chip(label: status, foreground: has || recorder.state == .recording ? Palette.teal : Palette.textSecondary,
             background: has || recorder.state == .recording ? Palette.tealContainer : Palette.surfaceHighest)
            .padding(.top, 14)
    }

    private var footer: some View {
        let take = recorder.takes[recorder.index]
        let mine = recorder.mine(take)
        return FooterBar {
            if recorder.state == .recording {
                Text(L("record_timer", LineRecorder.clock(recorder.elapsed),
                       LineRecorder.clock(TimeInterval(EnsembleRules.maxMillis) / 1000)))
                    .font(.system(size: 18, weight: .medium))
                    .foregroundColor(Palette.danger)
                    .frame(maxWidth: .infinity)
                MemoButton(L("record_stop"), icon: "ic_stop", kind: .primary, fill: true) {
                    recorder.stopRecording(keep: true)
                }
                .padding(.top, 10)
            } else {
                if let mine {
                    let playing = recorder.state == .playing
                    HStack(spacing: 8) {
                        MemoButton(L(playing ? "stop_line" : "record_listen"), icon: playing ? "ic_stop" : "ic_play",
                                   kind: .tonal, fill: true) { recorder.togglePlay(mine) }
                        MemoButton(L("record_again"), icon: "ic_mic", kind: .primary, fill: true,
                                   action: recorder.startRecording)
                    }
                    MemoButton(L("action_delete"), icon: "ic_delete", kind: .text) { confirmDelete = true }
                        .padding(.top, 4)
                } else {
                    MemoButton(L("record_start"), icon: "ic_mic", kind: .primary, fill: true, action: recorder.startRecording)
                }
                HStack {
                    MemoButton(L("previous_line"), icon: "ic_previous", kind: .text,
                               action: recorder.index > 0 ? { recorder.go(recorder.index - 1) } : nil)
                        .opacity(recorder.index > 0 ? 1 : 0.4)
                        .frame(maxWidth: .infinity)
                    MemoButton(L("record_next"), icon: "ic_next", kind: .text,
                               action: recorder.index < recorder.takes.count - 1 ? { recorder.go(recorder.index + 1) } : nil)
                        .opacity(recorder.index < recorder.takes.count - 1 ? 1 : 0.4)
                        .frame(maxWidth: .infinity)
                }
                .padding(.top, 6)
            }
        }
    }
}

/// The scene around the line being recorded: every line, the actor's own marked, the current one
/// highlighted. Tapping one of the actor's lines goes to it.
private struct SceneLinesSheet: View {
    @ObservedObject var recorder: LineRecorder
    let close: () -> Void

    var body: some View {
        let current = recorder.takes.indices.contains(recorder.index) ? recorder.takes[recorder.index].position : -1
        ScrollViewReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 6) {
                    Styled(recorder.section >= 0 ? recorder.sectionLabel(recorder.section) : recorder.title, .title)
                        .padding(.vertical, 16)
                    ForEach(Array(recorder.sceneRange), id: \.self) { i in
                        let line = recorder.scene.lines[i]
                        let own = recorder.roles.contains(line.role)
                        Card(color: i == current ? Palette.accentContainer : (own ? Palette.surfaceHighest : Palette.surface)) {
                            Styled(line.role, .overline, own ? Palette.accent : Palette.textTertiary)
                            Serif(line.text, 16, own ? Palette.text : Palette.textSecondary).padding(.top, 4)
                        }
                        .id(i)
                        .onTapGesture {
                            if own, let target = recorder.takeAt(i) {
                                recorder.go(target)
                                close()
                            }
                        }
                    }
                }
                .padding(.horizontal, 20)
                .padding(.bottom, 20)
            }
            .onAppear {
                if current >= 0 {
                    proxy.scrollTo(current, anchor: .center)
                }
            }
        }
        .background(Palette.background.ignoresSafeArea())
        .presentationDetents([.large])
        .preferredColorScheme(.dark)
    }
}
