import AVFoundation
import MemoCore
import Speech

/// Hands-free self-tapes: follows the actor's line while the video is being recorded and tells when
/// its end was heard. The sound comes from the camera's own session, next to the movie file, so the
/// video's sound is never touched. Used on the main thread; the sound arrives on its own queue.
final class TakeListener: NSObject, AVCaptureAudioDataOutputSampleBufferDelegate {
    /// Added to the camera session with the movie output (iOS 16 allows both at once).
    let output = AVCaptureAudioDataOutput()
    /// The end of the line was heard and nothing followed it.
    var onLineSaid: (() -> Void)?
    /// Speech recognition does not work in this take.
    var onUnavailable: (() -> Void)?

    private static let failuresAllowed = 5
    private static let retryDelay = 0.25

    private let queue = DispatchQueue(label: "take.listener")
    private let lock = NSLock()
    private var request: SFSpeechAudioBufferRecognitionRequest?
    private var recognizer: SFSpeechRecognizer?
    private var task: SFSpeechRecognitionTask?
    private var heard = HeardText()
    private var line: String?
    private var locale = Locale.current
    private var lineEnd: DispatchWorkItem?
    private var token = 0
    private var failures = 0

    override init() {
        super.init()
        output.setSampleBufferDelegate(self, queue: queue)
    }

    /// Follows a line from here on.
    func listen(_ text: String, locale: Locale) {
        pause()
        if recognizer == nil || self.locale != locale {
            recognizer = SFSpeechRecognizer(locale: locale)
        }
        self.locale = locale
        line = text
        heard.clear()
        failures = 0
        startSession()
    }

    /// Stops following: somebody else's line, or the take is over.
    func pause() {
        line = nil
        lineEnd?.cancel()
        lineEnd = nil
        endSession()
    }

    private func endSession() {
        token += 1
        let old = swapRequest(nil)
        old?.endAudio()
        task?.cancel()
        task = nil
    }

    private func startSession() {
        endSession()
        guard let recognizer, recognizer.isAvailable else {
            onUnavailable?()
            return
        }
        let request = SFSpeechAudioBufferRecognitionRequest()
        request.shouldReportPartialResults = true
        if recognizer.supportsOnDeviceRecognition {
            // On the device there is no time limit, so a long line with long pauses fits.
            request.requiresOnDeviceRecognition = true
        }
        _ = swapRequest(request)
        let current = token
        task = recognizer.recognitionTask(with: request) { [weak self] result, error in
            DispatchQueue.main.async {
                self?.handle(result, error, token: current)
            }
        }
    }

    private func swapRequest(_ next: SFSpeechAudioBufferRecognitionRequest?) -> SFSpeechAudioBufferRecognitionRequest? {
        lock.lock()
        defer { lock.unlock() }
        let old = request
        request = next
        return old
    }

    private func handle(_ result: SFSpeechRecognitionResult?, _ error: Error?, token current: Int) {
        guard current == token, line != nil else {
            return
        }
        if let result, heard.partial(result.bestTranscription.formattedString) {
            failures = 0
            awaitLineEnd()
        }
        if error == nil && result?.isFinal != true {
            return
        }
        // The recogniser stopped by itself; what it heard is kept and it starts again.
        heard.keepRunning()
        endSession()
        if let error, !Self.isSilence(error) {
            failures += 1
            if failures >= Self.failuresAllowed {
                onUnavailable?()
                return
            }
        }
        let waiting = token
        DispatchQueue.main.asyncAfter(deadline: .now() + (error == nil ? 0 : Self.retryDelay)) { [weak self] in
            if let self, self.token == waiting, self.line != nil {
                self.startSession()
            }
        }
    }

    /// "No speech detected": the actor is only taking their time.
    private static func isSilence(_ error: Error) -> Bool {
        let error = error as NSError
        return error.domain == "kAFAssistantErrorDomain" && (error.code == 1110 || error.code == 203)
    }

    private func awaitLineEnd() {
        lineEnd?.cancel()
        lineEnd = nil
        guard let line, let pause = LineEnd.pauseAfter(line: line, heard: heard.all, locale: locale) else {
            return
        }
        let task = DispatchWorkItem { [weak self] in
            guard let self, self.line != nil else {
                return
            }
            self.pause()
            self.onLineSaid?()
        }
        lineEnd = task
        DispatchQueue.main.asyncAfter(deadline: .now() + .milliseconds(pause), execute: task)
    }

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer,
                       from connection: AVCaptureConnection) {
        lock.lock()
        defer { lock.unlock() }
        request?.appendAudioSampleBuffer(sampleBuffer)
    }
}
