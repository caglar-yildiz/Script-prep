import Foundation

/// What the app works out by itself about a text that was just added: its name and its kind.
public enum NewText {
    /// Names cameras and scanners give, which say nothing about the text.
    private static let emptyName = JRegex(
        "(?:img|dsc|scan|scn|doc|document|dokument|documento|belge|tarama|file|dosya|untitled|adsız)?",
        caseInsensitive: true)
    private static let copyNumber = JRegex("\\s*\\(\\d{1,3}\\)$")
    private static let listNumber = JRegex("^\\d+\\s*[-_.)]+\\s*(?=\\D)")
    private static let stamp = JRegex("[-_ ]*\\d{6,}")
    private static let joins = JRegex("[-_]+")
    private static let dots = JRegex("(?<=\\p{L})\\.(?=\\p{L})")
    private static let verseLength = 60

    /// "03_hamlet-perde-1_final" → "Hamlet perde 1 final"; empty when nothing of a name is left.
    public static func tidyName(_ fileName: String, locale: Locale) -> String {
        var name = JText.trim(fileName)
        name = copyNumber.replaceAll(name, "")
        name = listNumber.replaceFirst(name, "")
        name = stamp.replaceAll(name, " ")
        name = joins.replaceAll(name, " ")
        name = dots.replaceAll(name, " ")
        name = JText.trim(JText.collapse(name))
        if emptyName.isMatch(name) {
            return ""
        }
        let shouted = name.contains(" ") && name == name.uppercased(with: locale) && name != name.lowercased(with: locale)
        if shouted {
            name = name.lowercased(with: locale)
        }
        return String(name.prefix(1)).uppercased(with: locale) + name.dropFirst()
    }

    /// A scene when characters speak in it; otherwise verse in short lines or a speech in paragraphs.
    public static func kind(_ text: String) -> TextCategory {
        let scene = ScriptScene.parse(text)
        if scene.roles.count > 1 || (scene.roles.count == 1 && scene.lines.count > 1) {
            return .roleRehearsal
        }
        let lines = JText.rows(text, keepTrailing: false).map(JText.trim).filter { !$0.isEmpty }
        let characters = lines.reduce(0) { $0 + JText.length($1) }
        return lines.count >= 4 && characters / lines.count < verseLength ? .poemOrMonologue : .speech
    }
}
