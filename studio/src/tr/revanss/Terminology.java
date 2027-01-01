package tr.revanss;

import java.text.Normalizer;
import java.util.Locale;

/** Match Unicode terms on word boundaries. Do not alter the text sent to the UI. */
final class Terminology {
    static String fold(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    static boolean contains(String foldedText, String term) {
        String word = fold(term);
        if (word.isEmpty()) return false;
        for (int i = foldedText.indexOf(word); i >= 0; i = foldedText.indexOf(word, i+1)) {
            int end = i + word.length();
            if (i > 0 && part(foldedText.codePointBefore(i))) continue;
            if (end < foldedText.length() && part(foldedText.codePointAt(end))) continue;
            return true;
        }
        return false;
    }

    private static boolean part(int c) {
        int type = Character.getType(c);
        return Character.isLetterOrDigit(c) || c=='_' ||
            type==Character.NON_SPACING_MARK || type==Character.COMBINING_SPACING_MARK ||
            type==Character.ENCLOSING_MARK;
    }
}
