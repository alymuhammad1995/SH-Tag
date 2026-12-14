package com.aly.audiotagger;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;

import java.util.LinkedHashSet;
import java.util.Set;

/** Everything the user can set: appearance and what the library shows. */
final class Prefs {

    private static final String NAME = "audiotagger";
    private static final String K_THEME = "theme";          // 0 system, 1 light, 2 dark
    private static final String K_SEARCH = "show_search";
    private static final String K_EX_DIRS = "excluded_dirs";
    private static final String K_EX_FILES = "excluded_files";
    private static final String K_LANG = "language";        // ar, en, system
    private static final String K_SORT = "sort_order";
    private static final String K_MIN_ON = "min_size_on";
    private static final String K_ACCENT = "accent";        // 0 blue, 1 green, 2 orange, 3 purple
    private static final String K_REMEMBER_SORT = "remember_sort";
    private static final String K_SIMPLE_EDITOR = "simple_editor";
    private static final String K_ROUND_COVERS = "round_covers";
    private static final String K_SKIP_SOUNDS = "skip_sounds";
    private static final String K_SKIP_SHORT = "skip_short";
    private static final String K_MIN_KB = "min_size_kb";
    private static final String K_BROWSE = "browse_mode";
    private static final String K_SKIP_REC = "skip_recordings";
    private static final String K_REC_KEPT = "recordings_kept";

    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    static int themeMode(Context c) {
        return sp(c).getInt(K_THEME, 0);
    }

    static void setThemeMode(Context c, int mode) {
        sp(c).edit().putInt(K_THEME, mode).apply();
    }

    static boolean dark(Context c) {
        int m = themeMode(c);
        if (m == 1) return false;
        if (m == 2) return true;
        int night = c.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        return night == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    /** Applies the window theme before the activity builds its views. */
    static int darkStyle(Context c) {
        return sp(c).getInt("dark_style", 0);   // 0 soft charcoal, 1 pure black
    }

    static void setDarkStyle(Context c, int v) {
        sp(c).edit().putInt("dark_style", v).apply();
    }

    static void applyTheme(Activity a) {
        boolean dark = dark(a);
        a.setTheme(dark ? R.style.AppThemeDark : R.style.AppTheme);
        Fonts.setPair(fontPair(a));
        Fmt.apply(dark, darkStyle(a) == 1);
        Fmt.PRIMARY = accentColor(a, dark);
        Fmt.CHIP = chipTint(Fmt.PRIMARY, dark);
    }

    /** The pale tint of the accent used behind cover placeholders and result bars. */
    static int chipTint(int accent, boolean dark) {
        int r = (accent >> 16) & 255, g = (accent >> 8) & 255, b = accent & 255;
        float mix = dark ? 0.30f : 0.10f;
        // Dark tints mix toward the card colour, so a chip sits on a card instead of in a hole.
        int br = dark ? 28 : 255, bg2 = dark ? 28 : 255, bb2 = dark ? 32 : 255;
        int rr = (int) (r * mix + br * (1 - mix));
        int gg = (int) (g * mix + bg2 * (1 - mix));
        int bb = (int) (b * mix + bb2 * (1 - mix));
        return 0xFF000000 | (rr << 16) | (gg << 8) | bb;
    }

    static int accent(Context c) {
        return sp(c).getInt(K_ACCENT, 0);
    }

    static void setAccent(Context c, int i) {
        sp(c).edit().putInt(K_ACCENT, i).apply();
    }

    /** The accent the user picked, in its light or dark form. */
    static int accentColor(Context c, boolean dark) {
        int i = accent(c);
        if (dark) {
            switch (i) {
                case 1: return 0xFF30D158;
                case 2: return 0xFFFF9F0A;
                case 3: return 0xFFBF5AF2;
                default: return 0xFF0A84FF;
            }
        }
        switch (i) {
            case 1: return 0xFF34C759;
            case 2: return 0xFFFF9500;
            case 3: return 0xFFAF52DE;
            default: return 0xFF007AFF;
        }
    }

    static boolean rememberSort(Context c) {
        return sp(c).getBoolean(K_REMEMBER_SORT, true);
    }

    static void setRememberSort(Context c, boolean on) {
        sp(c).edit().putBoolean(K_REMEMBER_SORT, on).apply();
    }

    private static final String K_FONT_PAIR = "font_pair";

    static boolean updatesOn(Context c) {
        return sp(c).getBoolean("updates_on", true);
    }

    static void setUpdatesOn(Context c, boolean on) {
        sp(c).edit().putBoolean("updates_on", on).apply();
    }

    static String latestTag(Context c) {
        return sp(c).getString("latest_tag", "");
    }

    static long latestTagAt(Context c) {
        return sp(c).getLong("latest_tag_at", 0L);
    }

    static void setLatestTag(Context c, String tag) {
        sp(c).edit().putString("latest_tag", tag == null ? "" : tag)
                .putLong("latest_tag_at", System.currentTimeMillis()).apply();
    }

    static String notifiedTag(Context c) {
        return sp(c).getString("notified_tag", "");
    }

    static void setNotifiedTag(Context c, String tag) {
        sp(c).edit().putString("notified_tag", tag == null ? "" : tag).apply();
    }

    static long lastChecked(Context c) {
        return sp(c).getLong("last_checked", 0L);
    }

    static void setLastChecked(Context c, long t) {
        sp(c).edit().putLong("last_checked", t).apply();
    }

    static int fontPair(Context c) {
        return sp(c).getInt(K_FONT_PAIR, Fonts.DEFAULT_PAIR);
    }

    static void setFontPair(Context c, int v) {
        sp(c).edit().putInt(K_FONT_PAIR, v).apply();
        Fonts.setPair(v);
    }

    static boolean simpleEditor(Context c) {
        return sp(c).getBoolean(K_SIMPLE_EDITOR, false);
    }

    static void setSimpleEditor(Context c, boolean on) {
        sp(c).edit().putBoolean(K_SIMPLE_EDITOR, on).apply();
    }

    static boolean skipSounds(Context c) {
        return sp(c).getBoolean(K_SKIP_SOUNDS, false);
    }

    static void setSkipSounds(Context c, boolean on) {
        sp(c).edit().putBoolean(K_SKIP_SOUNDS, on).apply();
    }

    static boolean skipShort(Context c) {
        return sp(c).getBoolean(K_SKIP_SHORT, false);
    }

    static void setSkipShort(Context c, boolean on) {
        sp(c).edit().putBoolean(K_SKIP_SHORT, on).apply();
    }

    static boolean roundCovers(Context c) {
        return sp(c).getBoolean(K_ROUND_COVERS, false);
    }

    static void setRoundCovers(Context c, boolean on) {
        sp(c).edit().putBoolean(K_ROUND_COVERS, on).apply();
    }

    static String language(Context c) {
        return sp(c).getString(K_LANG, "ar");
    }

    static void setLanguage(Context c, String lang) {
        sp(c).edit().putString(K_LANG, lang).apply();
    }

    static String sortOrder(Context c) {
        if (!rememberSort(c)) return "title";
        return sp(c).getString(K_SORT, "title");
    }

    static void setSortOrder(Context c, String v) {
        sp(c).edit().putString(K_SORT, v).apply();
    }

    static boolean minSizeOn(Context c) {
        return sp(c).getBoolean(K_MIN_ON, false);
    }

    static void setMinSizeOn(Context c, boolean on) {
        sp(c).edit().putBoolean(K_MIN_ON, on).apply();
    }

    static int minSizeKb(Context c) {
        return sp(c).getInt(K_MIN_KB, 300);
    }

    static void setMinSizeKb(Context c, int kb) {
        sp(c).edit().putInt(K_MIN_KB, Math.max(0, kb)).apply();
    }

    static boolean showSearch(Context c) {
        return sp(c).getBoolean(K_SEARCH, true);
    }

    static void setShowSearch(Context c, boolean on) {
        sp(c).edit().putBoolean(K_SEARCH, on).apply();
    }

    static Set<String> excludedDirs(Context c) {
        return new LinkedHashSet<String>(sp(c).getStringSet(K_EX_DIRS, new LinkedHashSet<String>()));
    }

    static Set<String> excludedFiles(Context c) {
        return new LinkedHashSet<String>(sp(c).getStringSet(K_EX_FILES, new LinkedHashSet<String>()));
    }

    static void setExcludedDirs(Context c, Set<String> s) {
        sp(c).edit().putStringSet(K_EX_DIRS, new LinkedHashSet<String>(s)).apply();
    }

    static void setExcludedFiles(Context c, Set<String> s) {
        sp(c).edit().putStringSet(K_EX_FILES, new LinkedHashSet<String>(s)).apply();
    }

    /** How the songs tab groups the library: songs, album, artist or folder. */
    static String browseMode(Context c) {
        return sp(c).getString(K_BROWSE, "songs");
    }

    static void setBrowseMode(Context c, String v) {
        sp(c).edit().putString(K_BROWSE, v).apply();
    }

    /** Voice and call recordings stay out of the list unless the user restores them. */
    static boolean skipRecordings(Context c) {
        return sp(c).getBoolean(K_SKIP_REC, true);
    }

    static void setSkipRecordings(Context c, boolean on) {
        sp(c).edit().putBoolean(K_SKIP_REC, on).apply();
    }

    static Set<String> recordingKept(Context c) {
        return new LinkedHashSet<String>(sp(c).getStringSet(K_REC_KEPT, new LinkedHashSet<String>()));
    }

    static void setRecordingKept(Context c, Set<String> s) {
        sp(c).edit().putStringSet(K_REC_KEPT, new LinkedHashSet<String>(s)).apply();
    }

    // ---------------------------------------------------------------- playback and tags

    static boolean resumeLast(Context c) {
        return sp(c).getBoolean("resume_last", true);
    }

    static void setResumeLast(Context c, boolean on) {
        sp(c).edit().putBoolean("resume_last", on).apply();
    }

    static boolean headsetButtons(Context c) {
        return sp(c).getBoolean("headset_buttons", true);
    }

    static void setHeadsetButtons(Context c, boolean on) {
        sp(c).edit().putBoolean("headset_buttons", on).apply();
    }

    static boolean lockScreen(Context c) {
        return sp(c).getBoolean("lock_screen", true);
    }

    static void setLockScreen(Context c, boolean on) {
        sp(c).edit().putBoolean("lock_screen", on).apply();
    }

    static boolean backupBeforeSave(Context c) {
        return sp(c).getBoolean("backup_before_save", true);
    }

    static void setBackupBeforeSave(Context c, boolean on) {
        sp(c).edit().putBoolean("backup_before_save", on).apply();
    }

    /** Files shorter than this are left out of the library when the rule is on. */
    static int shortSeconds(Context c) {
        return sp(c).getInt("short_seconds", 60);
    }

    static void setShortSeconds(Context c, int v) {
        sp(c).edit().putInt("short_seconds", Math.max(5, v)).apply();
    }

    /** 0 artist - title, 1 title only, 2 track - title, 3 artist - album - title. */
    static int renamePattern(Context c) {
        return sp(c).getInt("rename_pattern", 0);
    }

    static void setRenamePattern(Context c, int v) {
        sp(c).edit().putInt("rename_pattern", v).apply();
    }

    static boolean replayGain(Context c) {
        return sp(c).getBoolean("replay_gain", false);
    }

    static void setReplayGain(Context c, boolean on) {
        sp(c).edit().putBoolean("replay_gain", on).apply();
    }

    /** 0 track gain, 1 album gain. */
    static int replayGainMode(Context c) {
        return sp(c).getInt("replay_gain_mode", 0);
    }

    static void setReplayGainMode(Context c, int v) {
        sp(c).edit().putInt("replay_gain_mode", v).apply();
    }

    /** Which fields the editor shows; null means every field. */
    static Set<String> editorFields(Context c) {
        return new LinkedHashSet<String>(sp(c).getStringSet("editor_fields", new LinkedHashSet<String>()));
    }

    static void setEditorFields(Context c, Set<String> s) {
        sp(c).edit().putStringSet("editor_fields", new LinkedHashSet<String>(s)).apply();
    }

    /** Which cover sources may be asked: Deezer, iTunes, MusicBrainz. */
    static Set<String> coverSources(Context c) {
        Set<String> d = new LinkedHashSet<String>();
        d.add("Deezer");
        d.add("iTunes");
        d.add("MusicBrainz");
        if (c == null) return d;
        return new LinkedHashSet<String>(sp(c).getStringSet("cover_sources", d));
    }

    static void setCoverSources(Context c, Set<String> s) {
        sp(c).edit().putStringSet("cover_sources", new LinkedHashSet<String>(s)).apply();
    }

    /** A multiplier on every text size, so the whole app follows one setting. */
    static float textScale(Context c) {
        return sp(c).getInt("text_scale", 100) / 100f;
    }

    static void setTextScale(Context c, int percent) {
        sp(c).edit().putInt("text_scale", Math.max(85, Math.min(130, percent))).apply();
    }

    static boolean isExcluded(Context c, String path) {
        if (path == null) return false;
        if (excludedFiles(c).contains(path)) return true;
        for (String d : excludedDirs(c)) {
            if (d.length() > 0 && path.startsWith(d)) return true;
        }
        return false;
    }
}
