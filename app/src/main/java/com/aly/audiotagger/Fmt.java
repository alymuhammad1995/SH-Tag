package com.aly.audiotagger;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

/** Small UI helpers so the screens stay short and consistent. */
final class Fmt {
    static final int BG = Color.parseColor("#F6F7F9");
    static final int CARD = Color.WHITE;
    static final int PRIMARY = Color.parseColor("#1F6F5C");
    static final int PRIMARY_DARK = Color.parseColor("#155445");
    static final int TEXT = Color.parseColor("#17211E");
    static final int MUTED = Color.parseColor("#6B7A76");
    static final int LINE = Color.parseColor("#E3E7E6");
    static final int ACCENT = Color.parseColor("#E8B84B");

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
