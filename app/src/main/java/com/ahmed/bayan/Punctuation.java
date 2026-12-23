package com.ahmed.bayan;

/** Keeps or drops punctuation in what is spoken, the way a reader's setting does. */
public final class Punctuation {

    public static final String OFF = "off";
    public static final String SOME = "some";
    public static final String ALL = "all";

    private Punctuation() {}

    public static String apply(String text, String level) {
        if (text == null || text.length() == 0) return text;
        if (ALL.equals(level) || level == null) return text;
        if (OFF.equals(level)) {
            StringBuilder sb = new StringBuilder(text.length());
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (Character.isLetterOrDigit(c) || Character.isWhitespace(c)) sb.append(c);
            }
            return tidy(sb.toString());
        }
        // "some": keep the marks that change meaning, drop the rest.
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '.' || c == ',' || c == '?' || c == '!' || c == ':' || c == ';'
                    || c == '-' || c == '&' || c == '@' || c == '%' || c == '+'
                    || c == '/' || Character.isLetterOrDigit(c) || Character.isWhitespace(c)) {
                sb.append(c);
            }
        }
        return tidy(sb.toString());
    }

    private static String tidy(String text) {
        String out = text.replaceAll("\\s{2,}", " ").trim();
        return out;
    }
}
