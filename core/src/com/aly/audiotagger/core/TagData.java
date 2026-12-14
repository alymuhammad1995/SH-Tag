package com.aly.audiotagger.core;

/** Plain data holder for the tags the app edits. No Android dependencies. */
public final class TagData {
    public String title = "";
    public String artist = "";
    public String album = "";
    public String albumArtist = "";
    public String year = "";
    public String genre = "";
    public String track = "";
    public String comment = "";
    public String bpm = "";
    public String disc = "";

    /** New cover bytes to embed, or null to leave the current cover alone. */
    public byte[] cover;
    public String coverMime;
    /** When true, empty fields are left alone instead of being cleared (batch edits). */
    public boolean partial;

    /** When true the embedded cover is removed. */
    public boolean removeCover;

    // Read-only facts filled in by TagEngine.read()
    public String format = "";
    public long durationMs;
    public int coverWidth;
    public int coverHeight;
    public boolean hasCover;
}
