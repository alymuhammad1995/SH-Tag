package com.aly.audiotagger;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

/** Small UI helpers so the screens stay short and consistent. */
final class Fmt {
    static int BG = Color.parseColor("#F2F2F7");
    static int CARD = Color.WHITE;
    static int PRIMARY = Color.parseColor("#007AFF");
    static int PRIMARY_DARK = Color.parseColor("#F2F2F7");
    static int TEXT = Color.parseColor("#000000");
    static int MUTED = Color.parseColor("#8E8E93");
    static int LINE = Color.parseColor("#C6C6C8");
    static int ACCENT = Color.parseColor("#E8B84B");
    /** The player's red: the favourite heart and an active shuffle or repeat. */
    static final int ACCENT_RED = Color.parseColor("#FF3B30");
    static int CHIP = Color.parseColor("#E5F1FF");
    static int FIELD = Color.parseColor("#F2F2F7");
    static int SOFT = Color.parseColor("#E5E5EA");
    static boolean DARK = false;

    /**
     * Switches the palette; called once per activity before its views are built.
     * Dark comes in two styles: a soft charcoal one with visible steps between the page and
     * the cards, and a pure black one for OLED screens. Neither uses the accent for surfaces.
     */
    static void apply(boolean dark) {
        apply(dark, false);
    }

    static void apply(boolean dark, boolean pureDark) {
        DARK = dark;
        if (dark && pureDark) {
            BG = Color.parseColor("#000000");
            CARD = Color.parseColor("#101012");
            PRIMARY = Color.parseColor("#0A84FF");
            PRIMARY_DARK = Color.parseColor("#000000");
            TEXT = Color.parseColor("#FFFFFF");
            MUTED = Color.parseColor("#9A9AA2");
            LINE = Color.parseColor("#2A2A2D");
            CHIP = Color.parseColor("#0A2A4A");
            FIELD = Color.parseColor("#17171A");
            SOFT = Color.parseColor("#1C1C1F");
        } else if (dark) {
            BG = Color.parseColor("#121214");
            CARD = Color.parseColor("#1C1C20");
            PRIMARY = Color.parseColor("#0A84FF");
            PRIMARY_DARK = Color.parseColor("#121214");
            TEXT = Color.parseColor("#F2F2F7");
            MUTED = Color.parseColor("#9A9AA2");
            LINE = Color.parseColor("#313138");
            CHIP = Color.parseColor("#12263C");
            FIELD = Color.parseColor("#242429");
            SOFT = Color.parseColor("#2A2A30");
        } else {
            BG = Color.parseColor("#F2F2F7");
            CARD = Color.WHITE;
            PRIMARY = Color.parseColor("#007AFF");
            PRIMARY_DARK = Color.parseColor("#F2F2F7");
            TEXT = Color.parseColor("#000000");
            MUTED = Color.parseColor("#8E8E93");
            LINE = Color.parseColor("#C6C6C8");
            CHIP = Color.parseColor("#E5F1FF");
            FIELD = Color.parseColor("#F2F2F7");
            SOFT = Color.parseColor("#E5E5EA");
        }
    }

    /** Status bar follows the page colour; dark icons on the light theme. */
    /**
     * Android 15 and 16 draw every app edge to edge whether it asks or not, so each screen
     * pads itself by the real insets: status bar, navigation bar, gesture bar and any cutout.
     */
    static int[] bars(View v, android.view.WindowInsets in) {
        int l, t, r, b;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets s = in.getInsets(android.view.WindowInsets.Type.systemBars()
                    | android.view.WindowInsets.Type.displayCutout());
            l = s.left;
            t = s.top;
            r = s.right;
            b = s.bottom;
        } else {
            l = in.getSystemWindowInsetLeft();
            t = in.getSystemWindowInsetTop();
            r = in.getSystemWindowInsetRight();
            b = in.getSystemWindowInsetBottom();
        }
        return new int[]{l, t, r, b};
    }

    static void goEdgeToEdge(android.app.Activity a) {
        android.view.Window w = a.getWindow();
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int mask = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(DARK ? 0 : mask, mask);
            }
        } else {
            w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                    | (DARK ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR));
        }
    }

    /** Pads the whole screen by the system insets, keeping whatever padding it already had. */
    static void edgeToEdge(final android.app.Activity a, final View root) {
        final int bl = root.getPaddingLeft(), bt = root.getPaddingTop(),
                br = root.getPaddingRight(), bb = root.getPaddingBottom();
        goEdgeToEdge(a);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            public android.view.WindowInsets onApplyWindowInsets(View v, android.view.WindowInsets in) {
                int[] s = bars(v, in);
                v.setPadding(bl + s[0], bt + s[1], br + s[2], bb + s[3]);
                return in;
            }
        });
        root.requestApplyInsets();
    }

    static void statusBar(android.app.Activity a) {
        a.getWindow().setStatusBarColor(BG);
        View d = a.getWindow().getDecorView();
        int f = d.getSystemUiVisibility();
        d.setSystemUiVisibility(DARK ? (f & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR) : (f | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR));
    }

    /** Fixed type scale (sp): large title, title, body, subhead, footnote, caption. */
    static final int T_LARGE = 34, T_TITLE = 22, T_BODY = 17, T_SUB = 15, T_FOOT = 13, T_CAP = 11;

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

    /** Row background of a grouped card: the card ends at the last row instead of filling the screen. */
    static GradientDrawable rowCard(Context c, int pos, int count) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(CARD);
        float r = dp(c, 12);
        if (count <= 1) {
            g.setCornerRadius(r);
        } else if (pos == 0) {
            g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        } else if (pos == count - 1) {
            g.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
        }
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

    /** Set once per activity from the font-size setting; every label follows it. */
    static float SCALE = 1f;

    static TextView text(Context c, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp * SCALE);
        t.setLineSpacing(0, 1.25f);
        t.setTextColor(color);
        Fonts.apply(t, s, Fonts.weightFor(sp, bold));
        return t;
    }

    /**
     * Pressed feedback for anything that answers a tap. iOS dims the content under the finger
     * instead of painting a ripple, and the row keeps whatever background it already has.
     */
    static void pressable(View... views) {
        for (final View v : views) {
            if (v == null) continue;
            v.setOnTouchListener(new View.OnTouchListener() {
                public boolean onTouch(View view, android.view.MotionEvent e) {
                    int a = e.getActionMasked();
                    if (a == android.view.MotionEvent.ACTION_DOWN) view.setAlpha(view.isEnabled() ? 0.55f : 1f);
                    else if (a == android.view.MotionEvent.ACTION_UP || a == android.view.MotionEvent.ACTION_CANCEL
                            || a == android.view.MotionEvent.ACTION_OUTSIDE) view.setAlpha(1f);
                    return false;
                }
            });
        }
    }

    /** Enabled state that is also visible: a disabled button must not look tappable. */
    static void setEnabled(View v, boolean on) {
        if (v == null) return;
        v.setEnabled(on);
        v.setAlpha(on ? 1f : 0.4f);
    }

    static View spacer(Context c, int heightDp) {
        View v = new View(c);
        v.setLayoutParams(new android.widget.LinearLayout.LayoutParams(1, dp(c, heightDp)));
        return v;
    }
}
