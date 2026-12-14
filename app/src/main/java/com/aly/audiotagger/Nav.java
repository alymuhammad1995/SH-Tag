package com.aly.audiotagger;

/**
 * The one place that decides what a back press does and what a tap on a song means.
 * It holds no Android types, so the order of those decisions can be tested off a device.
 */
final class Nav {

    static final int CLOSE_ERRORS = 0;
    static final int CLOSE_ABOUT = 1;
    static final int CLOSE_BATCH = 2;
    static final int CLEAR_SELECTION = 3;
    static final int LEAVE_PLAYLIST = 4;
    static final int CLOSE_GROUP = 5;
    static final int TO_SONGS = 6;
    static final int EXIT = 7;

    private Nav() {}

    /** Selection mode is on when it was entered, or when anything is still selected. */
    static boolean selectionActive(boolean selecting, boolean hasSelection) {
        return selecting || hasSelection;
    }

    /** A tap on a song selects while selection is active; otherwise the same tap plays it. */
    static boolean tapSelects(boolean selecting, boolean hasSelection) {
        return selectionActive(selecting, hasSelection);
    }

    /**
     * One step back. Selection is the innermost state on the list, so it is always unwound
     * before the screen around it: a back press that leaves a group while the selection bar
     * is up strands the user in selection mode inside the list above it.
     */
    static int back(boolean errorsOpen, boolean aboutOpen, boolean batchOpen, boolean selectionActive,
                    boolean inPlaylist, boolean inGroup, boolean onSongs) {
        if (errorsOpen) return CLOSE_ERRORS;
        if (aboutOpen) return CLOSE_ABOUT;
        if (batchOpen) return CLOSE_BATCH;
        if (selectionActive) return CLEAR_SELECTION;
        if (inPlaylist) return LEAVE_PLAYLIST;
        if (inGroup) return CLOSE_GROUP;
        if (!onSongs) return TO_SONGS;
        return EXIT;
    }
}
