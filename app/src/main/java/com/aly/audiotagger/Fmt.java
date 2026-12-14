package com.aly.audiotagger;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

/** Small UI helpers so the screens stay short and consistent. */
final class Fmt {
    static int BG = Color.parseColor("#F6F7F9");
    static int CARD = Color.WHITE;
    static int PRIMARY = Color.parseColor("#1F6F5C");
    static int PRIMARY_DARK = Color.parseColor("#155445");
    static int TEXT = Color.parseColor("#17211E");
    static int MUTED = Color.parseColor("#6B7A76");
    static int LINE = Color.parseColor("#E3E7E6");
    static int ACCENT = Color.parseColor("#E8B84B");
    static int CHIP = Color.parseColor("#EAF3F0");
    static int FIELD = Color.parseColor("#F7F8F8");
    static int SOFT = Color.parseColor("#EDF0EF");
    static boolean DARK = false;

    /** Switches the palette; called once per activity before its views are built. */
    static void apply(boolean dark) {
        DARK = dark;
        if (dark) {
            BG = Color.parseColor("#0F1513");
            CARD = Color.parseColor("#18211E");
            PRIMARY = Color.parseColor("#2E9C81");
            PRIMARY_DARK = Color.parseColor("#123F35");
            TEXT = Color.parseColor("#E8EFEC");
            MUTED = Color.parseColor("#93A5A0");
            LINE = Color.parseColor("#2A3733");
            CHIP = Color.parseColor("#1E2E29");
            FIELD = Color.parseColor("#141C1A");
            SOFT = Color.parseColor("#1B2523");
        } else {
            BG = Color.parseColor("#F6F7F9");
            CARD = Color.WHITE;
            PRIMARY = Color.parseColor("#1F6F5C");
            PRIMARY_DARK = Color.parseColor("#155445");
            TEXT = Color.parseColor("#17211E");
            MUTED = Color.parseColor("#6B7A76");
            LINE = Color.parseColor("#E3E7E6");
            CHIP = Color.parseColor("#EAF3F0");
            FIELD = Color.parseColor("#F7F8F8");
            SOFT = Color.parseColor("#EDF0EF");
        }
    }

    private Fmt() {}

    static int dp(Context c, float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.getResources().getDisplayMetrics());
    }

    static GradientDrawable round(int color, float radiusDp, Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(c, radiusDp));
        return g;
    }

    static GradientDrawable roundStroke(int color, float radiusDp, int strokeColor, float strokeDp, Context c) {
        GradientDrawable g = round(color, radiusDp, c);
        g.setStroke(dp(c, strokeDp), strokeColor);
        return g;
    }

    static String size(long bytes) {
        if (bytes >= 1024L * 1024L) return String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0));
        if (bytes >= 1024L) return (bytes / 1024L) + " KB";
        return bytes + " B";
    }

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(t.getTypeface(), android.graphics.Typeface.BOLD);
        return t;
    }

    static View spacer(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(1, dp(c, heightDp)));
        return v;
    }
}
