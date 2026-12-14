package com.aly.audiotagger;

import com.aly.audiotagger.core.TagData;

/**
 * The order the editor fills its fields in, and nothing else. Kept out of the Activity so the
 * seam between "the list hands over a path" and "the fields get their values" can be tested
 * without a device.
 */
final class EditorBind {

    static final int TITLE = 0, ARTIST = 1, ALBUM = 2, ALBUM_ARTIST = 3, YEAR = 4,
            GENRE = 5, TRACK = 6, COMMENT = 7, BPM = 8, DISC = 9, COUNT = 10;

    private EditorBind() {}

    /** One value per field, in the order the editor lays them out. */
    static String[] values(TagData d) {
        String[] v = new String[COUNT];
        v[TITLE] = nz(d.title);
        v[ARTIST] = nz(d.artist);
        v[ALBUM] = nz(d.album);
        v[ALBUM_ARTIST] = nz(d.albumArtist);
        v[YEAR] = nz(d.year);
        v[GENRE] = nz(d.genre);
        v[TRACK] = nz(d.track);
        v[COMMENT] = nz(d.comment);
        v[BPM] = nz(d.bpm);
        v[DISC] = nz(d.disc);
        return v;
    }

    /** True when nothing was bound, which is what an all-empty form looks like. */
    static boolean allEmpty(String[] values) {
        for (String s : values) if (s != null && s.length() > 0) return false;
        return true;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
