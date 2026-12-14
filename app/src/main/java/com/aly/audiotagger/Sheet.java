package com.aly.audiotagger;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** iOS-style bottom sheet: rounded top corners, grabber, title, content, full-width action. */
final class Sheet {

    private Sheet() {}

    static final class Handle {
        Dialog dialog;
        LinearLayout body;
        void dismiss() { if (dialog != null) dialog.dismiss(); }

        /** Adds a row, with a hairline above it when it is not the first. */
        void add(View row) {
            Context c = body.getContext();
            if (body.getChildCount() > 0) {
                View line = new View(c);
                line.setBackgroundColor(Fmt.LINE);
                body.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
            body.addView(row);
        }
    }

    static Handle open(Activity a, String title) {
        Handle h = new Handle();
        Dialog d = new Dialog(a);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout root = new LinearLayout(a);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutDirection(LocaleHelper.direction(a));
        float r = Fmt.dp(a, 14);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(Fmt.CARD);
        bg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        root.setBackground(bg);
        root.setPadding(Fmt.dp(a, 16), Fmt.dp(a, 8), Fmt.dp(a, 16), Fmt.dp(a, 16));

        View grab = new View(a);
        GradientDrawable g = new GradientDrawable();
        g.setColor(Fmt.LINE);
        g.setCornerRadius(Fmt.dp(a, 3));
        grab.setBackground(g);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(Fmt.dp(a, 36), Fmt.dp(a, 5));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        root.addView(grab, gp);

        if (title != null && title.length() > 0) {
            TextView t = Fmt.text(a, title, Fmt.T_BODY, Fmt.TEXT, true);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Fmt.dp(a, 14), 0, Fmt.dp(a, 8));
            root.addView(t);
        }
        ScrollView sc = new ScrollView(a);
        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        h.body = body;
        h.dialog = d;
        d.setContentView(root);
        Window w = d.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT);
        w.setGravity(Gravity.BOTTOM);
        w.setDimAmount(0.4f);
        return h;
    }

    static TextView action(Context c, String label, boolean primary, View.OnClickListener l) {
        TextView b = Fmt.text(c, label, Fmt.T_BODY, primary ? 0xFFFFFFFF : Fmt.PRIMARY, primary);
        b.setGravity(Gravity.CENTER);
        b.setPadding(0, Fmt.dp(c, 14), 0, Fmt.dp(c, 14));
        b.setMinimumHeight(Fmt.dp(c, 48));
        b.setGravity(Gravity.CENTER);
        b.setBackground(primary ? Fmt.round(Fmt.PRIMARY, 12, c) : Fmt.round(Fmt.SOFT, 12, c));
        b.setOnClickListener(l);
        Fmt.pressable(b);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = Fmt.dp(c, 10);
        b.setLayoutParams(p);
        return b;
    }

    /** Title, message and one "done" action. */
    static void message(Activity a, String title, String message) {
        final Handle h = open(a, title);
        TextView m = Fmt.text(a, message, Fmt.T_SUB, Fmt.MUTED, false);
        m.setGravity(Gravity.CENTER);
        m.setPadding(0, 0, 0, Fmt.dp(a, 4));
        h.body.addView(m);
        h.body.addView(action(a, a.getString(R.string.done), true, new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); }
        }));
        h.dialog.show();
    }

    static LinearLayout row(Context c, View left, String main, String sub, View right) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Fmt.dp(c, 8), 0, Fmt.dp(c, 8));
        row.setMinimumHeight(Fmt.dp(c, 48));
        Fmt.pressable(row);
        if (left != null) row.addView(left);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        int startGravity = LocaleHelper.isRtl(c) ? Gravity.RIGHT : Gravity.LEFT;
        TextView t = Fmt.text(c, main, Fmt.T_SUB, Fmt.TEXT, true);
        t.setMaxLines(1);
        t.setGravity(startGravity);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(t);
        if (sub != null && sub.length() > 0) {
            TextView s = Fmt.text(c, sub, Fmt.T_FOOT, Fmt.MUTED, false);
            s.setMaxLines(1);
            s.setGravity(startGravity);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(s);
        }
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (left != null) cp.setMarginStart(Fmt.dp(c, 12));
        row.addView(col, cp);
        if (right != null) row.addView(right);
        return row;
    }
}
