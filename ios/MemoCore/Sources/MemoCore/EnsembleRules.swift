import Foundation
#if canImport(CryptoKit)
import CryptoKit
#endif

/// The parts of ensemble rehearsal that do not need Firebase: invite codes, line identity and
/// which recorded take plays for a line.
public enum EnsembleRules {
    /// Letters and digits that cannot be confused when read aloud or typed.
    public static let codeAlphabet = Array("ABCDEFGHJKLMNPQRSTUVWXYZ23456789")
    public static let codeLength = 6
    /// Prefix of the local library copy of a production, so rehearsal works offline.
    public static let localPrefix = "ensemble:"
    public static let maxNameLength = 40
    /// Audio per Firestore document; the rules allow up to 900 KB.
    public static let partBytes = 800_000
    /// Ten minutes at 32 kbit/s is about 2.4 MB, three parts.
    public static let maxMillis = 10 * 60_000
    public static let maxBytes = 6 * partBytes
    public static let bitRate = 32_000
    public static let invitePage = "https://caglar-yildiz.github.io/Script-prep/join/?c="

    public static func newCode() -> String {
        var generator = SystemRandomNumberGenerator()
        return String((0..<codeLength).map { _ in codeAlphabet[Int.random(in: 0..<codeAlphabet.count, using: &generator)] })
    }

    /// Upper-cases a typed code and drops spaces, dashes and other separators.
    public static func normalizeCode(_ raw: String) -> String {
        String(String.UnicodeScalarView(JText.upperRoot(raw).unicodeScalars.filter(JText.isLetterOrDigit)))
    }

    public static func cleanName(_ name: String?) -> String {
        let clean = JText.collapse(JText.trim(name ?? ""))
        return JText.length(clean) > maxNameLength ? JText.trim(JText.sub(clean, 0, maxNameLength)) : clean
    }

    /// Ensemble rehearsal is free in one group; being in more groups at once is part of Premium.
    /// A group has no member limit. Same rule as Android's `GroupLimit`.
    public static let freeGroups = 1

    /// Whether the user may create or join one more group; `target` is the group being joined,
    /// or nil for a new one. Opening a group the user is already in is always allowed.
    public static func mayAddGroup(premium: Bool, current: [String], target: String?) -> Bool {
        if premium || (target.map { current.contains($0) } ?? false) {
            return true
        }
        return current.count < freeGroups
    }

    /// The invite code in a link: memoeverything://join/CODE or the web page's ?c=CODE.
    public static func inviteCode(_ url: URL?) -> String? {
        guard let url else {
            return nil
        }
        var code: String?
        if url.host == "join" {
            code = url.pathComponents.last(where: { $0 != "/" })
        } else {
            code = URLComponents(url: url, resolvingAgainstBaseURL: false)?.queryItems?.first(where: { $0.name == "c" })?.value
        }
        let normalized = normalizeCode(code ?? "")
        return normalized.count == codeLength ? normalized : nil
    }

    /// Identifies a line by its character and words; spacing and letter case do not count.
    public static func lineKey(role: String, text: String) -> String {
        let normalized = JText.lowerRoot(JText.trim(role)) + "\n" + JText.lowerRoot(JText.collapse(JText.trim(text)))
        #if canImport(CryptoKit)
        let digest = SHA256.hash(data: Data(normalized.utf8))
        return digest.prefix(10).map { String(format: "%02x", $0) }.joined()
        #else
        return String(normalized.hashValue, radix: 16)
        #endif
    }

    /// The actor's own lines to record, each with the cue line before it, without repeats.
    public static func ownLines(_ scene: ScriptScene, roles: [String]) -> [(line: ScriptScene.Line, cue: ScriptScene.Line?)] {
        var result: [(line: ScriptScene.Line, cue: ScriptScene.Line?)] = []
        var seen = Set<String>()
        for (i, line) in scene.lines.enumerated() {
            guard roles.contains(line.role), seen.insert(lineKey(role: line.role, text: line.text)).inserted else {
                continue
            }
            var cue: ScriptScene.Line?
            var j = i - 1
            while j >= 0 {
                if !roles.contains(scene.lines[j].role) {
                    cue = scene.lines[j]
                    break
                }
                j -= 1
            }
            result.append((line, cue))
        }
        return result
    }

    /// The uid in a local recording's file name ({lineKey}_{uid}.m4a), or nil.
    public static func uidOf(_ fileName: String) -> String? {
        guard fileName.hasSuffix(".m4a"), let split = fileName.firstIndex(of: "_"), split != fileName.startIndex else {
            return nil
        }
        let start = fileName.index(after: split)
        let end = fileName.index(fileName.endIndex, offsetBy: -4)
        guard start < end else {
            return nil
        }
        return String(fileName[start..<end])
    }

    /// Whose takes of a character play: among the members who play it now, the one who recorded
    /// it last; if none of them recorded it, whoever recorded it last. Ties go to the smaller uid,
    /// so every device picks the same voice. Same rule as Android's `RecordingChoice`.
    ///
    /// - Parameters:
    ///   - newestByUid: uid → time of that member's newest take of the character
    ///   - holders: uids of the members who play the character now, or nil when unknown
    public static func preferredVoice(_ newestByUid: [String: Double], holders: [String]?) -> String? {
        var best: String?
        var bestHolds = false
        var bestTime = -Double.infinity
        for (uid, time) in newestByUid {
            let holds = holders?.contains(uid) ?? false
            let better: Bool
            if best == nil || holds != bestHolds {
                better = best == nil || holds
            } else if time != bestTime {
                better = time > bestTime
            } else {
                better = uid < best!
            }
            if better {
                best = uid
                bestHolds = holds
                bestTime = time
            }
        }
        return best
    }

    /// The recordings a rehearsal plays. A newer take replaces an older one: each character keeps
    /// one voice, the member who plays it now if they recorded it, otherwise whoever recorded it
    /// last. A line that voice has not recorded falls back to its newest take by anyone.
    public struct Voices {
        /// line key → uid → file
        private var recordings: [String: [String: URL]] = [:]
        /// file path → when its take was recorded
        private var times: [String: Double] = [:]
        /// character → uid whose recordings play first
        private var preferred: [String: String] = [:]

        public init() {}

        /// - Parameter cast: character → uids of the members who play it now; empty when unknown.
        public static func load(directory: URL, scene: ScriptScene, cast: [String: [String]] = [:]) -> Voices {
            var voices = Voices()
            let files = (try? FileManager.default.contentsOfDirectory(
                at: directory, includingPropertiesForKeys: [.contentModificationDateKey])) ?? []
            for file in files {
                let name = file.lastPathComponent
                guard let uid = uidOf(name), let split = name.firstIndex(of: "_") else {
                    continue
                }
                let key = String(name[..<split])
                voices.recordings[key, default: [:]][uid] = file
                let modified = (try? file.resourceValues(forKeys: [.contentModificationDateKey]))?.contentModificationDate
                voices.times[file.path] = modified?.timeIntervalSince1970 ?? 0
            }
            var newest: [String: [String: Double]] = [:]
            for line in scene.lines {
                if let takes = voices.recordings[lineKey(role: line.role, text: line.text)] {
                    for (uid, file) in takes {
                        let time = voices.times[file.path] ?? 0
                        newest[line.role, default: [:]][uid] = max(newest[line.role]?[uid] ?? -Double.infinity, time)
                    }
                }
            }
            for (role, byUid) in newest {
                voices.preferred[role] = preferredVoice(byUid, holders: cast[role])
            }
            return voices
        }

        public var isEmpty: Bool {
            recordings.isEmpty
        }

        public func find(_ line: ScriptScene.Line) -> URL? {
            guard let takes = recordings[lineKey(role: line.role, text: line.text)], !takes.isEmpty else {
                return nil
            }
            if let uid = preferred[line.role], let take = takes[uid], FileManager.default.fileExists(atPath: take.path) {
                return take
            }
            let existing = takes.values.filter { FileManager.default.fileExists(atPath: $0.path) }
            // The newest take; ties go to the same file on every device.
            return existing.max { first, second in
                let a = times[first.path] ?? 0
                let b = times[second.path] ?? 0
                return a != b ? a < b : first.path > second.path
            }
        }
    }
}
