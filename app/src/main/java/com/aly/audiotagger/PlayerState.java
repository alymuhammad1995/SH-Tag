package com.aly.audiotagger;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * What is playing right now, in one place every screen and both widgets can read.
 * The service is the only writer. The last state is also kept on disk, because a widget is
 * drawn after a reboot before anything has been played.
 */
final class PlayerState {

    static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;

    static String path = "";
    static String title = "";
    static String artist = "";
    static String album = "";
    static boolean playing;
    static boolean shuffle;
    static int repeat = REPEAT_OFF;
    static int positionMs;
    static int durationMs;
    static boolean hasCover;
    static int queueSize;
    static int speedPercent = 100;
    static int eqPreset = -1;
    static int bassBoost;
    static int queueIndex;
    /** Set when a file could not be opened for playback; said plainly, never persisted. */
    static String lastError = "";

    private PlayerState() {}

    static boolean hasTrack() {
        return path != null && path.length() > 0;
    }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences("player_state", Context.MODE_PRIVATE);
    }

    /** Written after every change so a widget can draw the last known track from cold. */
    static void save(Context c) {
        try {
            sp(c).edit()
                    .putString("path", path)
                    .putString("title", title)
                    .putString("artist", artist)
                    .putString("album", album)
                    .putBoolean("playing", playing)
                    .putBoolean("shuffle", shuffle)
                    .putInt("repeat", repeat)
                    .putInt("position", positionMs)
                    .putInt("duration", durationMs)
                    .putBoolean("cover", hasCover)
                    .putInt("qsize", queueSize)
                    .putInt("qindex", queueIndex)
                    .putInt("speed", speedPercent)
                    .putInt("eq", eqPreset)
                    .putInt("bass", bassBoost)
                    .apply();
        } catch (Throwable ignored) {
        }
    }

    static void load(Context c) {
        try {
            SharedPreferences p = sp(c);
            path = p.getString("path", "");
            title = p.getString("title", "");
            artist = p.getString("artist", "");
            album = p.getString("album", "");
            playing = p.getBoolean("playing", false);
            shuffle = p.getBoolean("shuffle", false);
            repeat = p.getInt("repeat", REPEAT_OFF);
            positionMs = p.getInt("position", 0);
            durationMs = p.getInt("duration", 0);
            hasCover = p.getBoolean("cover", false);
            queueSize = p.getInt("qsize", 0);
            queueIndex = p.getInt("qindex", 0);
            speedPercent = p.getInt("speed", 100);
            eqPreset = p.getInt("eq", -1);
            bassBoost = p.getInt("bass", 0);
        } catch (Throwable ignored) {
        }
    }

    // ---------------------------------------------------------------- play counts

    private static SharedPreferences countPrefs(Context c) {
        return c.getSharedPreferences("play_counts", Context.MODE_PRIVATE);
    }

    /** One more play for this file; the most-played list is built from these. */
    static void countPlay(Context c, String filePath) {
        if (filePath == null || filePath.length() == 0) return;
        try {
            SharedPreferences p = countPrefs(c);
            p.edit().putInt(filePath, p.getInt(filePath, 0) + 1).apply();
        } catch (Throwable ignored) {
        }
    }

    static int plays(Context c, String filePath) {
        if (filePath == null || filePath.length() == 0) return 0;
        try {
            return countPrefs(c).getInt(filePath, 0);
        } catch (Throwable t) {
            return 0;
        }
    }

    // ---------------------------------------------------------------- favourites

    private static SharedPreferences favPrefs(Context c) {
        return c.getSharedPreferences("favourites", Context.MODE_PRIVATE);
    }

    static boolean isFavourite(Context c, String filePath) {
        if (filePath == null || filePath.length() == 0) return false;
        try {
            return favPrefs(c).getStringSet("paths", new LinkedHashSet<String>()).contains(filePath);
        } catch (Throwable t) {
            return false;
        }
    }

    static boolean toggleFavourite(Context c, String filePath) {
        if (filePath == null || filePath.length() == 0) return false;
        Set<String> set = new LinkedHashSet<String>(favPrefs(c).getStringSet("paths", new LinkedHashSet<String>()));
        boolean now;
        if (set.contains(filePath)) {
            set.remove(filePath);
            now = false;
        } else {
            set.add(filePath);
            now = true;
        }
        favPrefs(c).edit().putStringSet("paths", set).apply();
        return now;
    }
}
