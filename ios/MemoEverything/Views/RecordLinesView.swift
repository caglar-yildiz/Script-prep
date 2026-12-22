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
    }

    private static let minimumSeconds = 0.4

    @Published var state: State = .idle
    @Published var index = 0
    @Published var elapsed: TimeInterval = 0
    @Published var uploading = Set<String>()
    @Published var message: String?
    /// How loud the microphone hears the take now, for the moving bars.
    private(set) var level = 0.0
    let takes: [Take]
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

    init(production: EnsembleController.Production, roles: [String], name: String) {
        productionId = production.id
        title = production.title
        self.name = name
        let scene = production.category.parse(production.text, narrator: L("solo_role"))
        takes = EnsembleRules.ownLines(scene, roles: roles).map {
            Take(line: $0.line, cue: $0.cue, key: EnsembleRules.lineKey(role: $0.line.role, text: $0.line.text))
        }
        super.init()
        index = takes.firstIndex { recordings.mine(productionId, $0.key) == nil } ?? 0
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
        level = 0
        heardSound = false
        state = .recording
        timer = Timer.scheduledTimer(withTimeInterval: 0.08, repeats: true) { [weak self] _ in
            guard let self else {
                return
            }
            // Only a new second redraws the screen; the bars read the level on their own.
            let seconds = Date().timeIntervalSince(self.started).rounded(.down)
            if seconds != self.elapsed {
                self.elapsed = seconds
            }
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
        level = min(1, max(0, Double(recorder.averagePower(forChannel: 0) + 50) / 40))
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
    let close: () -> Void

    init(production: EnsembleController.Production, roles: [String], name: String, close: @escaping () -> Void) {
        _recorder = StateObject(wrappedValue: LineRecorder(production: production, roles: roles, name: name))
        self.close = close
    }

    var body: some View {
        ScreenFrame(bar: {
            TopBar(icon: "ic_close", title: L("record_title"), navigate: {
                recorder.stopRecording(keep: false)
                recorder.stopPlaying()
                close()
            }) {
                if !recorder.takes.isEmpty {
                    Styled(L("line_progress", recorder.index + 1, recorder.takes.count), .label, Palette.textSecondary)
                        .padding(.leading, 8)
                        .padding(.trailing, 12)
                }
            }
        }, middle: true, scrollKey: recorder.index, content: {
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
        .preferredColorScheme(.dark)
    }

    @ViewBuilder private var takeContent: some View {
        let take = recorder.takes[recorder.index]
        let recorded = recorder.recordedCount
        ProgressLine(done: recorded, total: recorder.takes.count, height: 6)
            .accessibilityElement()
            .accessibilityLabel(L("record_progress", recorded, recorder.takes.count))
        if let cue = take.cue {
            (Text(RoleNames.proper(cue.role, locale: Strings.locale) + ": ").foregroundColor(Palette.violet)
                + Text(cue.text).foregroundColor(Palette.textSecondary))
                .font(.app(16))
                .lineLimit(4)
                .truncationMode(.head)
                .padding(.top, 18)
        }
        Spacer(minLength: 20)
        Styled(L("record_you", RoleNames.proper(take.line.role, locale: Strings.locale)), .subtitle, Palette.accent)
        Serif(take.line.text, take.line.text.count > 200 ? 24 : 32, Palette.text, .medium, spacing: 3).padding(.top, 10)
        Spacer(minLength: 20)
        controls(take).frame(maxWidth: .infinity)
    }

    private func controls(_ take: LineRecorder.Take) -> some View {
        let active = recorder.state == .recording
        let has = recorder.mine(take) != nil
        return VStack(spacing: 0) {
            if active {
                Styled(L("record_timer", LineRecorder.clock(recorder.elapsed),
                         LineRecorder.clock(TimeInterval(EnsembleRules.maxMillis) / 1000)), .title, Palette.danger)
                WaveView(activity: .listening, color: Palette.accent, level: { recorder.level })
                    .frame(height: 56)
                    .padding(.top, 8)
            }
            Button(action: { active ? recorder.stopRecording(keep: true) : recorder.startRecording() }) {
                Icon(name: active ? "ic_stop" : "ic_mic", color: Palette.onAccent, size: 44)
                    .frame(width: 104, height: 104)
                    .background(Circle().fill(active ? Palette.danger : Palette.accent))
                    .contentShape(Circle())
            }
            .buttonStyle(PressStyle(shape: ErasedShape(Circle()), tint: Color.black.opacity(0.2)))
            .accessibilityLabel(L(active ? "record_stop" : has ? "record_again" : "record_start"))
            .padding(.top, 20)
            Styled(L(active ? "record_tap_stop" : recorder.uploading.contains(take.key) ? "record_uploading"
                : has ? "record_done_again" : "record_tap"), .bodyLarge, Palette.textSecondary)
                .multilineTextAlignment(.center)
                .padding(.top, 12)
            if has && !active {
                MemoButton(L("action_delete"), icon: "ic_delete", kind: .text) { confirmDelete = true }.padding(.top, 2)
            }
        }
    }

    private var footer: some View {
        let mine = recorder.mine(recorder.takes[recorder.index])
        let active = recorder.state == .recording
        let playing = recorder.state == .playing
        return FooterBar {
            HStack(spacing: 8) {
                step("record_previous_short", "ic_previous", !active && recorder.index > 0) { recorder.go(recorder.index - 1) }
                step(playing ? "record_stop" : "record_listen", playing ? "ic_stop" : "ic_play", !active && mine != nil) {
                    if let mine {
                        recorder.togglePlay(mine)
                    }
                }
                step("record_next_short", "ic_next", !active && recorder.index < recorder.takes.count - 1) {
                    recorder.go(recorder.index + 1)
                }
            }
        }
    }

    private func step(_ label: String, _ icon: String, _ enabled: Bool, action: @escaping () -> Void) -> some View {
        let shape = RoundedRectangle(cornerRadius: 20, style: .continuous)
        return Button(action: action) {
            VStack(spacing: 4) {
                Icon(name: icon, size: 22)
                Styled(L(label), .label).lineLimit(1).minimumScaleFactor(0.75)
            }
            .padding(.horizontal, 6)
            .frame(maxWidth: .infinity, minHeight: 64)
            .background(shape.fill(Palette.surfaceHighest))
            .contentShape(shape)
        }
        .buttonStyle(PressStyle(shape: ErasedShape(shape)))
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.4)
    }
}
