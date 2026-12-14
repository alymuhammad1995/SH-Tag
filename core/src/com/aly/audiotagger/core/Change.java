package com.aly.audiotagger.core;

/** One field that changed on disk. key is one of the TagEngine.KEY_* constants. */
public final class Change {
    public final String key;
    public final String before;
    public final String after;

    public Change(String key, String before, String after) {
        this.key = key;
        this.before = before == null ? "" : before;
        this.after = after == null ? "" : after;
    }
}
