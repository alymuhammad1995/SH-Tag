package com.aly.audiotagger;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.widget.TextView;

/**
 * The bundled font pairs and the one rule that chooses between them: a string that carries
 * Arabic letters takes the Arabic face of the current pair, anything else takes its Latin face.
 * The choice is made for the whole string, so a line never mixes two families mid-sentence.
 */
final class Fonts {

    /** The pairs offered in Customization, in the order they are listed there. */
    static final int PAIR_INTER_PLEX = 0;
    static final int PAIR_INTER_NOTO = 1;
    static final int PAIR_INTER_ALMARAI = 2;
    static final int PAIR_PUBLIC_ALMARAI = 3;
    static final int PAIRS = 4;
    static final int DEFAULT_PAIR = PAIR_INTER_NOTO;

    // Keyed by the font resource id itself: an index into a fixed array can hand back the
    // wrong face as soon as the resource ids shift.
    private static final java.util.HashMap<Integer, Typeface> CACHE = new java.util.HashMap<Integer, Typeface>();
    private static int pair = DEFAULT_PAIR;

    private Fonts() {}

    static void setPair(int p) {
        pair = (p < 0 || p >= PAIRS) ? DEFAULT_PAIR : p;
    }

    static int pair() {
        return pair;
    }

    /** True when the text carries Arabic letters, which decides the family for the whole string. */
    static boolean isArabic(CharSequence text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if ((ch >= 0x0600 && ch <= 0x06FF)      // Arabic
                    || (ch >= 0x0750 && ch <= 0x077F)   // Arabic Supplement
                    || (ch >= 0x08A0 && ch <= 0x08FF)   // Arabic Extended-A
                    || (ch >= 0xFB50 && ch <= 0xFDFF)   // Arabic Presentation Forms-A
                    || (ch >= 0xFE70 && ch <= 0xFEFF)) {// Arabic Presentation Forms-B
                return true;
            }
        }
        return false;
    }

    /** The Latin face of the current pair. Weight 0 regular, 1 semibold, 2 bold. */
    private static int latinRes(int weight) {
        boolean publicSans = pair == PAIR_PUBLIC_ALMARAI;
        if (publicSans) {
            if (weight == 2) return R.font.public_sans_bold;
            if (weight == 1) return R.font.public_sans_semibold;
            return R.font.public_sans_regular;
        }
        if (weight == 2) return R.font.inter_bold;
        if (weight == 1) return R.font.inter_semibold;
        return R.font.inter_regular;
    }

    /** The Arabic face of the current pair. Almarai has no semibold, so it uses its bold there. */
    private static int arabicRes(int weight) {
        if (pair == PAIR_INTER_PLEX) {
            if (weight == 2) return R.font.plex_arabic_bold;
            if (weight == 1) return R.font.plex_arabic_semibold;
            return R.font.plex_arabic_regular;
        }
        if (pair == PAIR_INTER_ALMARAI || pair == PAIR_PUBLIC_ALMARAI) {
            if (weight >= 1) return R.font.almarai_bold;
            return R.font.almarai_regular;
        }
        if (weight == 2) return R.font.noto_arabic_bold;
        if (weight == 1) return R.font.noto_arabic_semibold;
        return R.font.noto_arabic_regular;
    }

    static Typeface latin(Context c, int weight) {
        return load(c, latinRes(weight));
    }

    static Typeface arabic(Context c, int weight) {
        return load(c, arabicRes(weight));
    }

    /** The family for this text. Null only below API 26, where font resources cannot be read. */
    static Typeface pick(Context c, CharSequence text, int weight) {
        return isArabic(text) ? arabic(c, weight) : latin(c, weight);
    }

    /** Bold text is bold, and a large bold title takes the semibold face. */
    static int weightFor(float sp, boolean bold) {
        if (!bold) return 0;
        return sp >= Fmt.T_TITLE ? 1 : 2;
    }

    static void apply(TextView v, CharSequence text, int weight) {
        if (v == null) return;
        Typeface t = pick(v.getContext(), text, weight);
        if (t != null) v.setTypeface(t);
    }

    /** Re-picks the family for whatever the view holds now, keeping its weight. */
    static void apply(TextView v) {
        if (v == null) return;
        Typeface cur = v.getTypeface();
        boolean bold = cur != null && cur.isBold();
        float sp = v.getTextSize() / v.getResources().getDisplayMetrics().scaledDensity;
        apply(v, v.getText(), weightFor(sp, bold));
    }

    private static Typeface load(Context c, int fontRes) {
        Typeface hit = CACHE.get(Integer.valueOf(fontRes));
        if (hit != null) return hit;
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Typeface t = c.getResources().getFont(fontRes);
                if (t != null) CACHE.put(Integer.valueOf(fontRes), t);
                return t;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
