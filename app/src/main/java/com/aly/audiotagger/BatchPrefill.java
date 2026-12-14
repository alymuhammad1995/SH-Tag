package com.aly.audiotagger;

import com.aly.audiotagger.core.TagData;

/**
 * Works out what a batch form can honestly show: the value every selected file agrees on,
 * or "mixed" when they differ. No Android types, so it can be tested off a device.
 */
final class BatchPrefill {

    static final int FIELDS = 9;

    static final class Result {
        final String[] shared = new String[FIELDS];
        final boolean[] mixed = new boolean[FIELDS];
        int files;
    }

    private BatchPrefill() {}

    /** The nine editable values, in the order the batch form lays them out. */
    static String[] values(TagData d) {
        return new String[]{nz(d.title), nz(d.artist), nz(d.album), nz(d.albumArtist),
                nz(d.genre), nz(d.year), nz(d.track), nz(d.comment), nz(d.disc)};
    }

    static void add(Result r, TagData d) {
        String[] v = values(d);
        if (r.files == 0) {
            System.arraycopy(v, 0, r.shared, 0, FIELDS);
        } else {
            for (int k = 0; k < FIELDS; k++) {
                if (r.mixed[k] || r.shared[k] == null) continue;
                if (!r.shared[k].equals(v[k])) {
                    r.mixed[k] = true;
                    r.shared[k] = null;
                }
            }
        }
        r.files++;
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
