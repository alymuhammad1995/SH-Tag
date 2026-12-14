package com.aly.audiotagger.core;

import java.text.Collator;
import java.util.Locale;

/**
 * Arabic the way a person searches and sorts it, not the way the code points happen to fall.
 * Two jobs: a search key that ignores the shapes of the same letter, and a collator that puts
 * the alphabet in its real order. Pure Java, so both are tested off the device.
 */
public final class ArabicText {

    private ArabicText() {}

    /**
     * The comparison key: alef in any of its forms becomes bare alef, alef maqsura becomes ya,
     * ta marbuta becomes ha, the vowel marks and the tatweel are dropped, Arabic-Indic digits
     * become 0-9, and Latin is lower-cased. Two spellings of the same name share this key.
     */
    public static String fold(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x064B && c <= 0x065F) continue;      // tashkeel
            if (c == 0x0670) continue;                      // superscript alef
            if (c >= 0x06D6 && c <= 0x06ED) continue;       // Quranic marks
            if (c == 0x0640) continue;                      // tatweel
            if (c == 0x0623 || c == 0x0625 || c == 0x0622 || c == 0x0671) c = 0x0627;  // أ إ آ ٱ
            else if (c == 0x0649) c = 0x064A;               // ى
            else if (c == 0x0629) c = 0x0647;               // ة
            else if (c >= 0x0660 && c <= 0x0669) c = (char) ('0' + (c - 0x0660));
            else if (c >= 0x06F0 && c <= 0x06F9) c = (char) ('0' + (c - 0x06F0));
            b.append(c);
        }
        return b.toString().toLowerCase(Locale.ROOT);
    }

    /**
     * The search key: folded, with a leading "ال" taken off every word. The definite article is
     * written and left out by turns in Arabic, so typing it must not decide whether a name is
     * found. A word of two letters or fewer keeps its letters as they are.
     */
    public static String searchKey(String s) {
        String folded = fold(s);
        String[] words = folded.split("\\s+");
        StringBuilder b = new StringBuilder();
        for (String w : words) {
            if (w.length() == 0) continue;
            if (w.length() > 3 && w.startsWith("ال")) w = w.substring(2);
            if (b.length() > 0) b.append(' ');
            b.append(w);
        }
        return b.toString();
    }

    /** Does this text hold the query, with the letter shapes and the article both forgiven? */
    public static boolean contains(String text, String query) {
        String q = searchKey(query);
        if (q.length() == 0) return true;
        return searchKey(text).contains(q);
    }

    /** The alphabet's own order. Built per call site so it can be cached where it matters. */
    public static Collator collator() {
        Collator c = Collator.getInstance(new Locale("ar"));
        c.setStrength(Collator.PRIMARY);
        c.setDecomposition(Collator.CANONICAL_DECOMPOSITION);
        return c;
    }

    /** Sorts two strings by Arabic collation, never by code point. */
    public static int compare(Collator c, String a, String b) {
        int r = c.compare(a == null ? "" : a, b == null ? "" : b);
        // A stable tie-break so equal names keep a fixed order instead of shuffling.
        return r != 0 ? r : (a == null ? "" : a).compareTo(b == null ? "" : b);
    }
}
