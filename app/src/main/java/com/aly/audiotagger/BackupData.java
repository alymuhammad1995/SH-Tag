package com.aly.audiotagger;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Map;
import java.util.Set;

/**
 * The app's own data as one file: settings, the saved player state, play counts, favourites and
 * the queue. Not the audio files - those are his music, and a tag editor never copies them out.
 */
final class BackupData {

    /** Every preference file the app keeps, by the name it is stored under. */
    static final String[] FILES = {"audiotagger", "player_state", "play_counts", "favourites", "playback_queue"};

    private BackupData() {}

    static JSONObject export(Context c) throws Exception {
        JSONObject root = new JSONObject();
        root.put("app", "SH-Tag");
        root.put("format", 1);
        JSONObject files = new JSONObject();
        for (String name : FILES) {
            JSONObject one = new JSONObject();
            SharedPreferences p = c.getSharedPreferences(name, Context.MODE_PRIVATE);
            for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
                Object v = e.getValue();
                JSONObject box = new JSONObject();
                if (v instanceof String) {
                    box.put("t", "s");
                    box.put("v", v);
                } else if (v instanceof Integer) {
                    box.put("t", "i");
                    box.put("v", v);
                } else if (v instanceof Long) {
                    box.put("t", "l");
                    box.put("v", v);
                } else if (v instanceof Boolean) {
                    box.put("t", "b");
                    box.put("v", v);
                } else if (v instanceof Set) {
                    box.put("t", "set");
                    org.json.JSONArray arr = new org.json.JSONArray();
                    for (Object o : (Set<?>) v) arr.put(String.valueOf(o));
                    box.put("v", arr);
                } else {
                    continue;      // a type this app never writes: left out, not guessed at
                }
                one.put(e.getKey(), box);
            }
            files.put(name, one);
        }
        root.put("files", files);
        return root;
    }

    /** Returns how many values were restored, so the screen can say what actually happened. */
    static int importInto(Context c, String json) throws Exception {
        JSONObject root = new JSONObject(json);
        JSONObject files = root.optJSONObject("files");
        if (files == null) throw new Exception("not a backup of this app");
        int restored = 0;
        for (String name : FILES) {
            JSONObject one = files.optJSONObject(name);
            if (one == null) continue;
            SharedPreferences.Editor ed = c.getSharedPreferences(name, Context.MODE_PRIVATE).edit();
            ed.clear();
            java.util.Iterator<String> keys = one.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                JSONObject box = one.optJSONObject(key);
                if (box == null) continue;
                String t = box.optString("t");
                if ("s".equals(t)) ed.putString(key, box.optString("v"));
                else if ("i".equals(t)) ed.putInt(key, box.optInt("v"));
                else if ("l".equals(t)) ed.putLong(key, box.optLong("v"));
                else if ("b".equals(t)) ed.putBoolean(key, box.optBoolean("v"));
                else if ("set".equals(t)) {
                    org.json.JSONArray arr = box.optJSONArray("v");
                    Set<String> set = new java.util.LinkedHashSet<String>();
                    for (int i = 0; arr != null && i < arr.length(); i++) set.add(arr.optString(i));
                    ed.putStringSet(key, set);
                } else {
                    continue;
                }
                restored++;
            }
            ed.apply();
        }
        return restored;
    }
}
