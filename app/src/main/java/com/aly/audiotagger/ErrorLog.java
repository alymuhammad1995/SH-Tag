package com.aly.audiotagger;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * The last errors the app actually hit, newest first. Small on purpose: a save that failed,
 * a cover run that came back empty, a permission that was refused. Nothing is invented here;
 * a screen only writes to it from a place that can really fail.
 */
final class ErrorLog {

    private static final int MAX = 20;
    private static final String PREF = "error_log";

    static final class Entry {
        long time;
        String message = "";
        String screen = "";
    }

    private ErrorLog() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    static void add(Context c, String screen, String message) {
        if (message == null) return;
        String m = message.trim();
        if (m.length() == 0) return;
        if (m.length() > 160) m = m.substring(0, 160);
        try {
            JSONArray old = new JSONArray(sp(c).getString("entries", "[]"));
            JSONArray out = new JSONArray();
            JSONObject o = new JSONObject();
            o.put("t", System.currentTimeMillis());
            o.put("m", m);
            o.put("s", screen == null ? "" : screen);
            out.put(o);
            for (int i = 0; i < old.length() && out.length() < MAX; i++) out.put(old.get(i));
            sp(c).edit().putString("entries", out.toString()).apply();
        } catch (Throwable ignored) {
        }
    }

    static List<Entry> list(Context c) {
        List<Entry> out = new ArrayList<Entry>();
        try {
            JSONArray arr = new JSONArray(sp(c).getString("entries", "[]"));
            for (int i = 0; i < arr.length() && out.size() < MAX; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Entry e = new Entry();
                e.time = o.optLong("t", 0L);
                e.message = o.optString("m", "");
                e.screen = o.optString("s", "");
                out.add(e);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    static int count(Context c) {
        return list(c).size();
    }

    static void clear(Context c) {
        sp(c).edit().remove("entries").apply();
    }

    /** Day and minute with Western digits whatever the language is set to. */
    static String when(long time) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(time);
        return String.format(Locale.US, "%02d/%02d  %02d:%02d",
                k.get(Calendar.DAY_OF_MONTH), k.get(Calendar.MONTH) + 1,
                k.get(Calendar.HOUR_OF_DAY), k.get(Calendar.MINUTE));
    }
}
