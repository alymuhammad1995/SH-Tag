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

    /** True when at least one editable tag has a value in this file. */
    public boolean hasAnyValue() {
        return title.length() > 0 || artist.length() > 0 || album.length() > 0 || albumArtist.length() > 0
                || year.length() > 0 || genre.length() > 0 || track.length() > 0
                || comment.length() > 0 || bpm.length() > 0 || disc.length() > 0;
    }

    /**
     * True when the text in this file is stored in a legacy single-byte encoding that the tag
     * declares as Latin-1. It was read as windows-1256 so the Arabic is shown, and a save
     * writes the same text as Unicode.
     */
    public boolean legacyText;

    /** What the tag reader threw while filling this, if anything. Empty when the read was clean. */
    public String readError = "";

    // Read-only facts filled in by TagEngine.read()
    public String format = "";
    public long durationMs;
    public int coverWidth;
    public int coverHeight;
    public boolean hasCover;
}
