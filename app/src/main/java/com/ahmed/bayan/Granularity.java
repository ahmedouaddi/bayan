package com.ahmed.bayan;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reading granularity for the swipe up / swipe down gesture, and the text
 * splitting that goes with it. Deliberately plain Java: the unit tests run
 * this on a desktop JVM.
 */
public enum Granularity {
    CHARACTER, WORD, LINE, PARAGRAPH;

    // One CJK ideograph counts as a word by itself; everything else is split on spaces.
    private static final Pattern WORD_PATTERN = Pattern.compile(
            "[\\u3400-\\u9FFF\\uF900-\\uFAFF]|[^\\s\\u3400-\\u9FFF\\uF900-\\uFAFF]+");

    public Granularity next() {
        Granularity[] all = values();
        return all[(ordinal() + 1) % all.length];
    }

    public Granularity previous() {
        Granularity[] all = values();
        return all[(ordinal() + all.length - 1) % all.length];
    }

    public static Granularity byName(String name) {
        if (name != null) {
            for (Granularity g : values()) {
                if (g.name().equalsIgnoreCase(name)) return g;
            }
        }
        return LINE;
    }

    /** Splits text into the pieces one swipe moves between. Empty pieces are dropped. */
    public static List<String> split(String text, Granularity granularity) {
        List<String> out = new ArrayList<String>();
        if (text == null || text.length() == 0) return out;
        if (granularity == null) granularity = LINE;

        switch (granularity) {
            case CHARACTER: {
                for (int i = 0; i < text.length(); ) {
                    int cp = text.codePointAt(i);
                    int n = Character.charCount(cp);
                    if (!Character.isWhitespace(cp)) out.add(text.substring(i, i + n));
                    i += n;
                }
                break;
            }
            case WORD: {
                Matcher m = WORD_PATTERN.matcher(text);
                while (m.find()) {
                    String w = m.group().trim();
                    if (w.length() > 0) out.add(w);
                }
                break;
            }
            case LINE: {
                int start = 0;
                for (int i = 0; i <= text.length(); i++) {
                    if (i == text.length() || text.charAt(i) == '\n') {
                        String line = text.substring(start, i).trim();
                        if (line.length() > 0) out.add(line);
                        start = i + 1;
                    }
                }
                break;
            }
            case PARAGRAPH:
            default: {
                // Paragraphs are separated by a blank line.
                int start = 0;
                int i = 0;
                while (i < text.length()) {
                    if (text.charAt(i) == '\n') {
                        int j = i + 1;
                        while (j < text.length()
                                && (text.charAt(j) == ' ' || text.charAt(j) == '\t' || text.charAt(j) == '\r')) {
                            j++;
                        }
                        if (j < text.length() && text.charAt(j) == '\n') {
                            String p = clean(text.substring(start, i));
                            if (p.length() > 0) out.add(p);
                            while (j < text.length()
                                    && (text.charAt(j) == '\n' || text.charAt(j) == '\r'
                                    || text.charAt(j) == ' ' || text.charAt(j) == '\t')) {
                                j++;
                            }
                            start = j;
                            i = j;
                            continue;
                        }
                    }
                    i++;
                }
                String p = clean(text.substring(start));
                if (p.length() > 0) out.add(p);
                break;
            }
        }
        return out;
    }

    private static String clean(String s) {
        return s.replace('\r', ' ').replace('\n', ' ').trim();
    }
}
