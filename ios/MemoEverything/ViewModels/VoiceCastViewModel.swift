import Combine
import AVFoundation
import MemoCore

/// Who reads the partners' lines: the voice engine (device, on-device AI or studio voices) and
/// each character's voice, tone and pace.
final class VoiceCastViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    private static let engineKey = "voice_engine"
    private static let aiVoiceKey = "ai_voice"

    /// The character voices screen was opened to check the cast before studio voices are prepared.
    @Published var castCheck = false
    /// Plays a studio voice sample on the character voices screen.
    private var previewPlayer: AVAudioPlayer?

    // MARK: - Character voices

    var castVoiceNames: [String] {
        DeviceVoiceController.voices(session.language).map(\.identifier)
    }

    func currentCast() -> [String: VoiceCast.Part] {
        let roles = session.fullScene?.roles ?? []
        return VoiceCast.load(defaults, key: session.castKey, roles: roles, voices: castVoiceNames,
                              genders: studioVoices.genders(roles))
    }

    func saveCast(_ parts: [String: VoiceCast.Part]) {
        VoiceCast.save(defaults, key: session.castKey, cast: parts, order: session.fullScene?.roles ?? [])
        objectWillChange.send()
    }

    func updateCast(_ character: String, _ part: VoiceCast.Part) {
        var parts = currentCast()
        parts[character] = part
        saveCast(parts)
    }

    func resetCast() {
        VoiceCast.reset(defaults, key: session.castKey)
        objectWillChange.send()
    }

    func voiceLabel(_ name: String) -> String {
        if name.isEmpty {
            return L("voice_default")
        }
        let voices = DeviceVoiceController.voices(session.language)
        if let index = voices.firstIndex(where: { $0.identifier == name }) {
            return settings.voiceOptionLabel(index + 1, voices[index])
        }
        return L("voice_default")
    }

    /// Premium AI voices are named and marked with a star; the names follow the app language.
    func aiVoiceName(_ speaker: Int) -> String {
        "★ " + L("ai_voice_names_\(max(0, min(NeuralVoiceController.speakers - 1, speaker)))")
    }

    /// Speakers 0–4 are Supertonic's female voices F1–F5, 5–9 the male voices M1–M5.
    func aiVoiceGender(_ speaker: Int) -> String {
        L(speaker < NeuralVoiceController.speakers / 2 ? "voice_female" : "voice_male")
    }

    func aiVoiceTrait(_ speaker: Int) -> String {
        L("ai_voice_traits_\(max(0, min(NeuralVoiceController.speakers - 1, speaker)))")
    }

    /// "Kore · Female · Firm": a studio voice with its gender and character.
    func studioVoiceLabel(_ speaker: Int) -> String {
        let index = max(0, min(StudioVoicesController.castVoices.count - 1, speaker))
        return StudioVoicesController.castVoices[index] + " · " + aiVoiceGender(index) + " · "
            + L("studio_voice_traits_\(index)")
    }

    /// The studio voice follows the character's speaker, so choosing it also sets the gender.
    func chooseStudioVoice(_ character: String) {
        let speakers = Array(0..<StudioVoicesController.castVoices.count)
        choose(L("cast_studio_voice_for", character), speakers.map(studioVoiceLabel),
               selected: currentCast()[character]?.speaker) { index in
            guard var part = self.currentCast()[character] else {
                return
            }
            part.speaker = index
            self.updateCast(character, part)
            self.previewStudioVoice(character, StudioVoicesController.castVoices[index])
        }
    }

    /// Plays how a character sounds with a studio voice: their own prepared line when there is one,
    /// otherwise the voice's sample that comes with the app.
    func previewStudioVoice(_ character: String, _ voice: String) {
        rehearsal.cancelSpeech()
        let language = session.language
        let prepared = session.fullScene?.lines.lazy.filter { $0.role == character }
            .compactMap { self.studioVoices.audio($0, language, voice: voice) }.first
        guard let url = prepared ?? StudioVoicesController.previewURL(language, voice),
              let player = try? AVAudioPlayer(contentsOf: url) else {
            notifyKey("speech_failed")
            return
        }
        play(player)
    }

    /// Plays a sample or a new take; it stops when another one starts.
    func play(_ player: AVAudioPlayer) {
        previewPlayer = player
        player.play()
    }

    func stopPreview() {
        previewPlayer?.stop()
    }

    func chooseCharacterVoice(_ character: String) {
        if useAiVoice {
            let speakers = Array(0..<NeuralVoiceController.speakers)
            choose(L("cast_voice_for", character), speakers.map(aiVoiceName),
                   details: speakers.map { aiVoiceGender($0) + " · " + aiVoiceTrait($0) },
                   selected: currentCast()[character]?.speaker) { index in
                guard var part = self.currentCast()[character] else {
                    return
                }
                part.speaker = index
                self.updateCast(character, part)
                self.previewCharacter(character)
            }
            return
        }
        let voices = DeviceVoiceController.voices(session.language)
        let current = currentCast()[character]?.voice ?? ""
        let labels = [L("voice_default")] + voices.map { voiceLabel($0.identifier) }
        let selected = (voices.firstIndex { $0.identifier == current }).map { $0 + 1 } ?? 0
        choose(L("cast_voice_for", character), labels, selected: selected) { index in
            guard var part = self.currentCast()[character] else {
                return
            }
            part.voice = index == 0 ? "" : voices[index - 1].identifier
            self.updateCast(character, part)
            self.previewCharacter(character)
        }
    }

    func previewCharacter(_ character: String) {
        if studioCastShown {
            previewStudioVoice(character, StudioVoicesController.voice(of: currentCast()[character]))
            return
        }
        let language = session.language
        if !settings.deviceVoiceAvailable(language) && !useAiVoice {
            return
        }
        let sample = session.fullScene?.lines.first { $0.role == character }?.text ?? language.sample
        guard let part = currentCast()[character] else {
            return
        }
        if useAiVoice {
            previewAiVoice(language, speaker: part.speaker, speed: part.pace.rate, text: sample)
            return
        }
        rehearsal.previewWithDevice(sample, language: language,
                                    voice: part.voice.isEmpty ? settings.defaultVoice(language) : part.voice,
                                    pitch: part.tone.pitch, rate: part.pace.rate)
    }

    // MARK: - Voice engine

    /// The chosen voice; studio voices are the default, and until a scene is prepared the AI or device
    /// voice reads.
    var voiceEngine: VoiceEngine {
        VoiceEngine(rawValue: defaults.string(forKey: Self.engineKey) ?? "") ?? .studio
    }

    /// Whether the studio voice choices apply here: on Premium, or in the sample scene for everyone.
    var studioCastShown: Bool {
        voiceEngine == .studio && (premium || session.scriptId == nil)
    }

    func chooseVoiceEngine() {
        let titles = ["voice_engine_device", "ai_voice_title", "studio_title"]
        let details = ["voice_engine_device_detail", "voice_engine_ai_detail", "voice_engine_studio_detail"]
        let marked = details.enumerated().map { index, key -> String in
            index > 0 && !premium && !(index == 2 && session.scriptId == nil) ? L(key) + " · " + L("premium_tab") : L(key)
        }
        choose(L("voice_engine_title"), titles.map { L($0) }, details: marked,
               selected: VoiceEngine.allCases.firstIndex(of: voiceEngine)) { index in
            self.pickVoiceEngine(VoiceEngine.allCases[index])
        }
    }

    func pickVoiceEngine(_ engine: VoiceEngine) {
        if engine == .ai {
            guard premium else {
                subscription.showPaywall("ai_voice_title")
                return
            }
            guard NeuralVoiceController.isSupported else {
                notifyKey("ai_voice_unsupported")
                return
            }
            defaults.set(true, forKey: Self.aiVoiceKey)
            if neural.state == .notInstalled {
                confirmAiDownload()
            } else {
                neural.load()
            }
        }
        if engine == .studio && !premium && session.scriptId != nil {
            subscription.showPaywall("studio_title")
            return
        }
        defaults.set(engine.rawValue, forKey: Self.engineKey)
        objectWillChange.send()
    }

    /// The engine row's value: the chosen voice and how far its preparation is.
    var voiceEngineValue: String {
        switch voiceEngine {
        case .device: return L("voice_engine_device") + "\n" + L("voice_engine_device_detail")
        case .ai: return L("ai_voice_title") + "\n" + L("voice_engine_ai_detail")
        case .studio:
            let ready = studio.studioReady
            let detail = premium && session.category.hasRoles ? L("studio_ready", ready, studio.studioTotal)
                : session.scriptId == nil && ready > 0 ? L("studio_sample") : L("voice_engine_studio_detail")
            return L("studio_title") + "\n" + detail
        }
    }

    // MARK: - AI voice

    /// Whether lines are read by the on-device AI voice instead of the device voice.
    /// With studio voices chosen, the AI voice (when the user has it) reads lines not yet prepared.
    var useAiVoice: Bool {
        guard premium, NeuralVoiceController.isSupported, defaults.bool(forKey: Self.aiVoiceKey),
              voiceEngine != .device else {
            return false
        }
        switch neural.state {
        case .installed, .loading, .ready, .failed: return true
        default: return false
        }
    }

    var downloadMegabytes: Int {
        Int((Double(NeuralVoiceController.downloadBytes) / 1_000_000).rounded())
    }

    func confirmAiDownload() {
        alert(L("ai_voice_download"), L("ai_voice_download_message", downloadMegabytes), [
            DialogButton(label: L("ai_voice_download_confirm")) {
                self.defaults.set(true, forKey: Self.aiVoiceKey)
                self.defaults.set(VoiceEngine.ai.rawValue, forKey: Self.engineKey)
                self.neural.download()
                self.objectWillChange.send()
            },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    func confirmAiDelete() {
        alert(L("ai_voice_delete"), L("ai_voice_delete_message"), [
            DialogButton(label: L("action_delete"), role: .destructive) {
                self.defaults.set(false, forKey: Self.aiVoiceKey)
                if self.voiceEngine == .ai {
                    self.defaults.set(VoiceEngine.device.rawValue, forKey: Self.engineKey)
                }
                self.neural.delete()
            },
            DialogButton(label: L("cancel"), role: .cancel),
        ])
    }

    func onNeuralVoiceChanged() {
        if rehearsal.onNeuralVoiceChanged(neural.state) {
            return
        }
        objectWillChange.send()
    }

    /// The AI voice sample on the settings screen, in the language it shows.
    func previewAiVoice(_ speaker: Int) {
        let target = settings.settingsLanguage ?? Strings.interfaceLanguage
        previewAiVoice(target, speaker: speaker, speed: 1, text: target.sample)
    }

    func previewAiVoice(_ target: ScriptLanguage, speaker: Int, speed: Float, text: String) {
        if !neural.isReady {
            neural.load()
            notifyKey("ai_voice_loading")
            return
        }
        rehearsal.previewWithAi(text, language: target, speaker: speaker, speed: speed)
    }
}
