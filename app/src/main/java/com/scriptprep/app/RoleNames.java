package com.scriptprep.app;

import java.util.Locale;

/** Role names are written in capitals in a text, and like names everywhere else. */
final class RoleNames {
    private RoleNames() {}

    /** HİKMET EFENDİ → Hikmet Efendi, by the rules of the text's language; other spellings stay. */
    static String proper(String role, Locale locale) {
        if (!role.equals(role.toUpperCase(locale))) {
            return role;
        }
        StringBuilder name = new StringBuilder();
        boolean start = true;
        for (int i = 0; i < role.length(); i++) {
            String letter = role.substring(i, i + 1);
            name.append(start ? letter : letter.toLowerCase(locale));
            char c = role.charAt(i);
            start = !Character.isLetterOrDigit(c) && c != '’' && c != '\'' && c != '.';
        }
        return name.toString();
    }
}
