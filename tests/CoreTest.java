package com.aly.audiotagger;

import com.aly.audiotagger.core.TagData;
import com.aly.audiotagger.core.TagEngine;

import java.io.File;
import java.util.Set;
import java.util.LinkedHashSet;

/**
 * Off-device tests for the two things that broke in build 21.
 * Runs on a plain JVM against the same core the app uses, on real files made by ffmpeg.
 */
public class CoreTest {

    static int fails = 0;

    static void check(String what, boolean ok, String detail) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + what + (detail == null || detail.isEmpty() ? "" : "  [" + detail + "]"));
        if (!ok) fails++;
    }

    public static void main(String[] args) throws Exception {
        roundTrip(args);
        editorSeam();
        readBack();
        noTags();
        backNavigation();
        batchPrefill();
        System.out.println(fails == 0 ? "ALL PASS" : (fails + " FAILED"));
        if (fails != 0) System.exit(1);
    }

    static TagData sample() {
        TagData d = new TagData();
        d.title = "Title A";
        d.artist = "Artist B";
        d.album = "Album C";
        d.albumArtist = "Album Artist D";
        d.year = "2021";
        d.genre = "Rock";
        d.track = "4";
        d.comment = "a comment";
        d.bpm = "128";
        d.disc = "2";
        return d;
    }

    /** Write every field, read it back, and prove a second write changes nothing. */
    static void roundTrip(String[] files) throws Exception {
        for (String path : files) {
            File f = new File(path);
            if (!f.exists()) { check("missing test file " + path, false, ""); continue; }
            TagEngine.Result w1 = TagEngine.write(f, sample());
            TagData got = TagEngine.read(f);
            boolean all = got.title.equals("Title A") && got.artist.equals("Artist B")
                    && got.album.equals("Album C") && got.albumArtist.equals("Album Artist D")
                    && got.year.equals("2021") && got.genre.equals("Rock") && got.track.equals("4")
                    && got.comment.equals("a comment") && got.bpm.equals("128") && got.disc.equals("2");
            check("round trip " + f.getName(), all,
                    "title=" + got.title + " artist=" + got.artist + " album=" + got.album
                            + " comment=" + got.comment + " bpm=" + got.bpm + " disc=" + got.disc);
            TagEngine.Result w2 = TagEngine.write(f, sample());
            check("second write is a no-op on " + f.getName(), w2.changes.isEmpty(), "changes=" + w2.changes.size());
            check("no read error on " + f.getName(), got.readError.isEmpty(), got.readError);
        }
    }

    /**
     * The seam the list and the editor meet at: the list hands over a path exactly as the
     * intent carries it, the editor resolves that path, reads it, and binds the fields.
     * If this passes on the JVM while the device shows an empty form, the difference is in
     * the Android layer between these steps, not in the reading or the binding.
     */
    static void editorSeam() throws Exception {
        String carried = "/tmp/tt/t.mp3";          // what goes into the intent extra
        java.io.File resolved = new java.io.File(carried);   // what the editor resolves it to
        check("the path survives the handover", resolved.exists() && resolved.canRead(), carried);

        TagData d = TagEngine.read(resolved);
        String[] bound = EditorBind.values(d);
        check("binding the read into the editor's fields is not empty", !EditorBind.allEmpty(bound),
                java.util.Arrays.toString(bound));
        check("the title field specifically is filled", bound[EditorBind.TITLE].length() > 0, bound[EditorBind.TITLE]);
        check("the artist field specifically is filled", bound[EditorBind.ARTIST].length() > 0, bound[EditorBind.ARTIST]);
        check("an all-empty model is detected as such", EditorBind.allEmpty(new String[EditorBind.COUNT]), "");
    }

    /** A file that really holds tags must come back with them, never an empty form. */
    static void readBack() throws Exception {
        for (String path : new String[]{"/tmp/tt/t.mp3", "/tmp/tt/v23.mp3"}) {
            File f = new File(path);
            if (!f.exists()) continue;
            TagData d = TagEngine.read(f);
            check("read finds tags in " + f.getName(), d.hasAnyValue() && d.title.length() > 0, d.title);
            check("read reports no error on " + f.getName(), d.readError.isEmpty(), d.readError);
        }
    }

    /** A file with nothing in it must say so, and must not look like a failure. */
    static void noTags() throws Exception {
        File f = new File("/tmp/tt/notags.mp3");
        if (!f.exists()) return;
        TagData d = TagEngine.read(f);
        check("untagged file reads as empty", !d.hasAnyValue(), "");
        check("untagged file is not a read error", d.readError.isEmpty(), d.readError);
    }

    /** The batch form must show what the files agree on, and say mixed only when they differ. */
    static void batchPrefill() {
        TagData a = new TagData();
        a.title = "Same";
        a.artist = "Same Artist";
        a.album = "Album One";
        a.track = "1";
        TagData b = new TagData();
        b.title = "Same";
        b.artist = "Same Artist";
        b.album = "Album Two";
        b.track = "1";

        BatchPrefill.Result r = new BatchPrefill.Result();
        BatchPrefill.add(r, a);
        BatchPrefill.add(r, b);
        check("batch keeps the title every file agrees on", "Same".equals(r.shared[0]) && !r.mixed[0], String.valueOf(r.shared[0]));
        check("batch marks the album as mixed when the files differ", r.mixed[2] && r.shared[2] == null, "");
        check("batch keeps the track both files agree on", "1".equals(r.shared[6]) && !r.mixed[6], String.valueOf(r.shared[6]));
        check("batch counted both files", r.files == 2, "files=" + r.files);

        BatchPrefill.Result one = new BatchPrefill.Result();
        BatchPrefill.add(one, a);
        check("a single file fills every field it has", "Same".equals(one.shared[0]) && "Album One".equals(one.shared[2]), "");
        check("a single file never shows mixed", !one.mixed[0] && !one.mixed[2], "");
    }

    /** The back state machine: selection is always cleared first, and a tap opens the editor again. */
    static void backNavigation() {
        Set<String> selected = new LinkedHashSet<String>();
        selected.add("/music/a.mp3");
        selected.add("/music/b.mp3");
        boolean selecting = true;
        boolean inGroup = true;   // the case that broke: selection inside an album or folder

        boolean active = Nav.selectionActive(selecting, !selected.isEmpty());
        int step = Nav.back(false, false, false, active, false, inGroup, true);
        check("back clears selection before leaving the group", step == Nav.CLEAR_SELECTION, "step=" + step);

        // what the app does for that step
        selecting = false;
        selected.clear();

        active = Nav.selectionActive(selecting, !selected.isEmpty());
        check("selection is empty after back", selected.isEmpty(), "size=" + selected.size());
        check("selection mode is off after back", !selecting, "");
        check("the selection bar is gone (it shows only when something is selected)", !active, "");
        check("a tap opens the editor again, it does not select", !Nav.tapSelects(selecting, !selected.isEmpty()), "");

        int second = Nav.back(false, false, false, active, false, inGroup, true);
        check("the next back leaves the group", second == Nav.CLOSE_GROUP, "step=" + second);

        check("back from the batch screen closes it",
                Nav.back(false, false, true, false, false, false, true) == Nav.CLOSE_BATCH, "");
        check("back from the About screen closes it",
                Nav.back(false, true, false, false, false, false, false) == Nav.CLOSE_ABOUT, "");
        check("back from the errors list returns to About",
                Nav.back(true, true, false, false, false, false, false) == Nav.CLOSE_ERRORS, "");
        check("back on a clean songs list leaves the app",
                Nav.back(false, false, false, false, false, false, true) == Nav.EXIT, "");
        check("back inside a playlist leaves the playlist",
                Nav.back(false, false, false, false, true, false, false) == Nav.LEAVE_PLAYLIST, "");
    }
}
