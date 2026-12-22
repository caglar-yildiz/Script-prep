import AVFoundation

/// How loud the voice or the actor is now, and how much of the line has been heard: the waves and
/// the lit words of a rehearsal follow it.
final class SpeechMeter {
    /// Seconds of sound that one measured level stands for.
    private static let step = 0.04
    /// How fast a voice reads when it does not tell where it is.
    private static let charactersPerSecond = 14.0
    /// A microphone level older than this says nothing about now.
    private static let microphoneSeconds = 0.4

    private let lock = NSLock()
    private var line = ""
    private var speed = 1.0
    private var startedAt: Date?
    private var player: AVAudioPlayer?
    private var end: Int?
    private var levels: [Double] = []
    private var duration = 0.0
    private var microphoneLevel = 0.0
    private var microphoneAt = Date.distantPast

    /// A line is about to be read; nothing has been heard of it yet.
    func begin(_ line: String, speed: Float) {
        lock.lock()
        self.line = line
        self.speed = Double(max(0.1, speed))
        startedAt = nil
        player = nil
        end = nil
        levels = []
        duration = 0
        lock.unlock()
    }

    func started() {
        lock.lock()
        startedAt = Date()
        lock.unlock()
    }

    /// A recording is played: it tells its own loudness and place.
    func follow(_ player: AVAudioPlayer) {
        player.isMeteringEnabled = true
        lock.lock()
        self.player = player
        startedAt = Date()
        lock.unlock()
    }

    /// The device voice has come to this character of the line.
    func reached(_ end: Int) {
        lock.lock()
        if startedAt == nil {
            startedAt = Date()
        }
        self.end = end
        lock.unlock()
    }

    /// The sound of a line made on the phone starts to play now.
    func playing(_ samples: [Float], rate: Int) {
        let size = max(1, Int(Double(rate) * Self.step))
        var measured: [Double] = []
        var index = 0
        while index < samples.count {
            let last = min(samples.count, index + size)
            var sum: Float = 0
            for i in index..<last {
                sum += samples[i] * samples[i]
            }
            measured.append(Self.loudness(Double((sum / Float(last - index)).squareRoot())))
            index = last
        }
        lock.lock()
        levels = measured
        duration = Double(samples.count) / Double(max(1, rate))
        startedAt = Date()
        lock.unlock()
    }

    /// Called from the audio thread while the app listens.
    func microphone(_ buffer: AVAudioPCMBuffer) {
        guard let channel = buffer.floatChannelData?[0], buffer.frameLength > 0 else {
            return
        }
        var sum: Float = 0
        for i in 0..<Int(buffer.frameLength) {
            sum += channel[i] * channel[i]
        }
        let level = Self.loudness(Double((sum / Float(buffer.frameLength)).squareRoot()))
        lock.lock()
        microphoneLevel = level
        microphoneAt = Date()
        lock.unlock()
    }

    static func loudness(_ rms: Double) -> Double {
        rms <= 0.001 ? 0 : loudness(decibels: 20 * log10(rms))
    }

    static func loudness(decibels: Double) -> Double {
        max(0, min(1, (decibels + 46) / 36))
    }

    var microphoneNow: Double {
        lock.lock()
        defer { lock.unlock() }
        return Date().timeIntervalSince(microphoneAt) < Self.microphoneSeconds ? microphoneLevel : 0
    }

    /// The voice's loudness now, 0 to 1; 0 before it starts and below 0 when it does not tell.
    var level: Double {
        lock.lock()
        defer { lock.unlock() }
        guard let startedAt else {
            return 0
        }
        if let player {
            player.updateMeters()
            return Self.loudness(decibels: Double(player.averagePower(forChannel: 0)))
        }
        if levels.isEmpty {
            return -1
        }
        let index = Int(Date().timeIntervalSince(startedAt) / Self.step)
        return index < levels.count ? levels[index] : 0
    }

    /// How many characters of the line have been read, to the end of a word.
    var heard: Int {
        lock.lock()
        defer { lock.unlock() }
        guard let startedAt else {
            return 0
        }
        let length = (line as NSString).length
        if let end {
            return min(length, end)
        }
        let elapsed = Date().timeIntervalSince(startedAt)
        let reached: Double
        if let player, player.duration > 0 {
            reached = Double(length) * player.currentTime / player.duration
        } else if duration > 0 {
            reached = Double(length) * elapsed / duration
        } else {
            reached = elapsed * Self.charactersPerSecond * speed
        }
        var place = min(length, max(0, Int(reached)))
        let text = line as NSString
        while place < length, let scalar = UnicodeScalar(text.character(at: place)),
              !CharacterSet.whitespacesAndNewlines.contains(scalar) {
            place += 1
        }
        return place
    }
}
