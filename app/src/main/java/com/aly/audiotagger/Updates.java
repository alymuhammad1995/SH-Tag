package com.aly.audiotagger;

import android.content.Context;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/**
 * The update check. It never downloads anything: it reads the latest release tag from GitHub
 * and leaves the download to the release page in the browser.
 */
final class Updates {

    static final String RELEASES_PAGE = "https://github.com/alymuhammad1995/SH-Tag/releases";
    private static final String LATEST_API =
            "https://api.github.com/repos/alymuhammad1995/SH-Tag/releases/latest";

    private Updates() {}

    /** Runs the check off the main thread and reports the tag it found, or null. */
    static void check(final Context c, final Callback cb) {
        new Thread(new Runnable() {
            public void run() {
                String tag = null;
                try {
                    tag = latestTag();
                } catch (Throwable ignored) {
                }
                if (tag != null) {
                    Prefs.setLastChecked(c, System.currentTimeMillis());
                    Prefs.setLatestTag(c, tag);
                }
                final String found = tag;
                if (cb != null) cb.done(found);
            }
        }).start();
    }

    private static String latestTag() throws Exception {
        HttpURLConnection conn = null;
        try {
            URL u = new URL(LATEST_API);
            conn = (HttpURLConnection) u.openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Accept", "application/vnd.github+json");
            conn.setRequestProperty("User-Agent", "SH-Tag");
            if (conn.getResponseCode() >= 400) return null;
            InputStream in = conn.getInputStream();
            StringBuilder sb = new StringBuilder();
            byte[] buf = new byte[4096];
            int r;
            while ((r = in.read(buf)) > 0) sb.append(new String(buf, 0, r, "UTF-8"));
            in.close();
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("\"tag_name\"\\s*:\\s*\"([^\"]+)\"").matcher(sb.toString());
            return m.find() ? m.group(1) : null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    /** True when the tag names something newer than what is installed. */
    static boolean isNewer(String tag, String installed) {
        if (tag == null || installed == null) return false;
        return compare(numbers(tag), numbers(installed)) > 0;
    }

    private static int[] numbers(String v) {
        String[] parts = v.replaceAll("[^0-9.]", "").split("\\.");
        int[] out = new int[Math.max(3, parts.length)];
        for (int i = 0; i < parts.length && i < out.length; i++) {
            try {
                out[i] = Integer.parseInt(parts[i]);
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    private static int compare(int[] a, int[] b) {
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0;
            int y = i < b.length ? b[i] : 0;
            if (x != y) return x > y ? 1 : -1;
        }
        return 0;
    }

    /** "15 h ago" style, with western digits and an honest answer when it never ran. */
    static String relative(Context c, long when) {
        if (when <= 0L) return c.getString(R.string.never_checked);
        long mins = (System.currentTimeMillis() - when) / 60000L;
        if (mins < 1) return c.getString(R.string.checked_just_now);
        if (mins < 60) return c.getString(R.string.checked_minutes, (int) mins);
        long hours = mins / 60;
        if (hours < 24) return c.getString(R.string.checked_hours, (int) hours);
        return c.getString(R.string.checked_days, (int) (hours / 24));
    }

    interface Callback {
        void done(String tag);
    }
}
