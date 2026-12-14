package com.aly.audiotagger.core;

/**
 * The two things that make two files the same recording: the name the tags give it, and the
 * file itself. The name is compared the way Arabic is read, so the same artist spelled two ways
 * still groups together. Pure Java, so the rule is tested off the device.
 */
public final class Dupes {

    private Dupes() {}

    public static String titleArtistKey(String title, String artist) {
        return ArabicText.fold(title).trim() + "|" + ArabicText.fold(artist).trim();
    }

    /** Size and whole seconds: two files that agree on both are the same audio, byte for byte. */
    public static String fileKey(long size, long durationMs) {
        return size + "|" + (durationMs / 1000L);
    }
}
