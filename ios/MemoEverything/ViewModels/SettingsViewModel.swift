import Combine
import AVFoundation
import MemoCore

/// The settings: reading speed, turn cue, the device voice per language, the app language, the
/// backup file, feedback and rating.
final class SettingsViewModel: ObservableObject, AppFeature {
    weak var app: AppViewModel!

    static let speeds: [Float] = [0.75, 1, 1.25, 1.5]
    private static let speedKey = "reading_speed"
    private static let voiceKey = "tts_voice"
    private static let turnCueKey = "turn_cue"

    /// Language whose default voice the settings screen is showing.
    @Published var settingsLanguage: ScriptLanguage?
    @Published var backupToExport: BackupDocument?

    // MARK: - Rehearsal

    var readingSpeed: Float {
        let value = defaults.object(forKey: Self.speedKey) == nil ? 1 : defaults.float(forKey: Self.speedKey)
        return value > 0.5 && value < 2 ? value : 1
    }

    func speedLabel(_ value: Float) -> String {
        let name = value < 0.9 ? "speed_slow" : value < 1.1 ? "speed_normal" : value < 1.4 ? "speed_fast" : "speed_faster"
        return L(name) + " · " + formatNumber(Double(value), maxFractionDigits: 2) + "×"
    }

    func showSpeedOptions() {
        var selected = 1
        for (i, speed) in Self.speeds.enumerated() where abs(speed - readingSpeed) < 0.01 {
            selected = i
        }
        choose(L("speed_title"), Self.speeds.map(speedLabel), selected: selected) { index in
            self.defaults.set(Self.speeds[index], forKey: Self.speedKey)
            self.objectWillChange.send()
        }
    }

    var turnCueOn: Bool {
        defaults.object(forKey: Self.turnCueKey) == nil ? true : defaults.bool(forKey: Self.turnCueKey)
    }

    func toggleTurnCue() {
        defaults.set(!turnCueOn, forKey: Self.turnCueKey)
        objectWillChange.send()
    }

    // MARK: - Device voice

    /// Turkish keeps the original key so earlier choices survive.
    private static func voiceKey(_ target: ScriptLanguage) -> String {
        target == .turkish ? voiceKey : voiceKey + "_" + target.code
    }

    func offlineVoices(_ target: ScriptLanguage) -> [AVSpeechSynthesisVoice] {
        DeviceVoiceController.voices(target)
    }

    func selectedVoiceIndex(_ target: ScriptLanguage) -> Int {
        let name = defaults.string(forKey: Self.voiceKey(target)) ?? ""
        if let index = offlineVoices(target).firstIndex(where: { $0.identifier == name }) {
            return index + 1
        }
        return 0
    }

    func defaultVoice(_ target: ScriptLanguage) -> String? {
        let index = selectedVoiceIndex(target)
        return index > 0 ? offlineVoices(target)[index - 1].identifier : nil
    }

    func deviceVoiceAvailable(_ target: ScriptLanguage) -> Bool {
        DeviceVoiceController.isAvailable(target)
    }

    func voiceOptionLabel(_ index: Int, _ voice: AVSpeechSynthesisVoice) -> String {
        L("voice_option", index) + " · " + voice.name
    }

    func showVoiceOptions() {
        let target = settingsLanguage ?? Strings.interfaceLanguage
        let voices = offlineVoices(target)
        let labels = [L("voice_default")] + voices.enumerated().map { voiceOptionLabel($0.offset + 1, $0.element) }
        choose(L("voice_choose"), labels, selected: selectedVoiceIndex(target)) { choice in
            self.rehearsal.cancelSpeech()
            if choice == 0 {
                self.defaults.removeObject(forKey: Self.voiceKey(target))
            } else {
                self.defaults.set(voices[choice - 1].identifier, forKey: Self.voiceKey(target))
            }
            self.objectWillChange.send()
        }
    }

    func previewVoice() {
        let target = settingsLanguage ?? Strings.interfaceLanguage
        rehearsal.previewWithDevice(target.sample, language: target, voice: defaultVoice(target), pitch: 1, rate: 1)
    }

    // MARK: - Languages

    func chooseLanguage(_ current: ScriptLanguage, _ pick: @escaping (ScriptLanguage) -> Void) {
        let options = ScriptLanguage.allCases
        choose(L("text_language"), options.map { L($0.labelKey) }, selected: options.firstIndex(of: current)) { index in
            if options[index] != current {
                pick(options[index])
            }
        }
    }

    func showLanguageOptions() {
        let options = AppLanguage.allCases
        choose(L("language_title"), options.map { L($0.labelKey) },
               selected: options.firstIndex(of: AppLanguage.current)) { index in
            options[index].apply()
            self.home.clearParsedCache()
            self.objectWillChange.send()
        }
    }

    // MARK: - About

    var appVersion: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
    }

    func showLicenses() {
        alert(L("licenses_title"), L("licenses_text"), [DialogButton(label: L("ok"), role: .cancel)])
    }

    func sendFeedback() {
        FeedbackController.send(version: appVersion)
    }

    func rateApp() {
        rehearsal.markReviewAsked()
        FeedbackController.rate()
    }

    // MARK: - Backup

    func backupFileName() -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.dateFormat = "yyyy-MM-dd"
        return "memo-everything-" + formatter.string(from: Date()) + ".json"
    }

    func backupDocument() -> BackupDocument? {
        guard let json = try? library.exportJson() else {
            notifyKey("backup_write_failed")
            return nil
        }
        return BackupDocument(text: json)
    }

    /// Backup export: the file is made when the save dialog opens.
    func startBackupExport() {
        backupToExport = backupDocument()
        if backupToExport != nil {
            app.exportingBackup = true
        }
    }

    func startBackupImport() {
        app.importingBackup = true
    }

    func backupExported(_ result: Result<URL, Error>) {
        switch result {
        case .success:
            notify(P("backup_exported", library.list().count))
        case .failure:
            notifyKey("backup_write_failed")
        }
    }

    func readBackup(_ url: URL) {
        let library = library
        DispatchQueue.global(qos: .userInitiated).async {
            let accessing = url.startAccessingSecurityScopedResource()
            defer {
                if accessing {
                    url.stopAccessingSecurityScopedResource()
                }
            }
            do {
                let data = try Data(contentsOf: url)
                if data.count > 64 * 1024 * 1024 {
                    throw ImportError.lengthLimit
                }
                let count = try library.importJson(String(decoding: data, as: UTF8.self))
                DispatchQueue.main.async {
                    self.home.clearParsedCache()
                    self.notify(P("backup_imported", count))
                    self.objectWillChange.send()
                }
            } catch {
                DispatchQueue.main.async {
                    self.notifyKey("backup_read_failed")
                }
            }
        }
    }
}
