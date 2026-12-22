import Foundation

/// Role names are written in capitals in a text, and like names everywhere else.
public enum RoleNames {
    /// HİKMET EFENDİ → Hikmet Efendi, by the rules of the text's language; other spellings stay.
    public static func proper(_ role: String, locale: Locale) -> String {
        guard role == role.uppercased(with: locale) else {
            return role
        }
        var name = ""
        var start = true
        for character in role {
            let letter = String(character)
            name += start ? letter : letter.lowercased(with: locale)
            let wordGoesOn = character == "’" || character == "'" || character == "."
                || character.unicodeScalars.first.map(JText.isLetterOrDigit) == true
            start = !wordGoesOn
        }
        return name
    }
}
