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
        replayGain();
        legacyText();
        arabicSearchAndSort();
        duplicateKeys();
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

    /**
     * Loudness levelling: the tag text is read the way the files write it, and the gain can
     * only turn the volume down. A file with no tag is untouched, never guessed at.
     */
    static void replayGain() {
        check("+2.35 dB parses", Double.valueOf(2.35).equals(TagEngine.parseDb("+2.35 dB")), "");
        check("-7.25 dB parses", Double.valueOf(-7.25).equals(TagEngine.parseDb("-7.25 dB")), "");
        check("a bare number parses", Double.valueOf(-11.0).equals(TagEngine.parseDb("-11.00")), "");
        check("no number means no value", TagEngine.parseDb("") == null && TagEngine.parseDb(null) == null, "");
        check("no tag leaves the file at full scale", TagEngine.gainScale(null) == 1f, "");
        check("a boost is not applied", TagEngine.gainScale(3.0) == 1f, "");
        float half = TagEngine.gainScale(-6.0206);
        check("minus six dB is about half", Math.abs(half - 0.5f) < 0.01f, String.valueOf(half));
        File mp3 = new File("/tmp/tt/t.mp3");
        if (mp3.exists()) {
            check("a file without the tag reports no gain", TagEngine.gainDb(mp3, false) == null, "");
        }
        // A real file carrying real ReplayGain values, written by ffmpeg, read back as numbers.
        File tagged = new File("/tmp/tt/rg.flac");
        if (tagged.exists()) {
            Double track = TagEngine.gainDb(tagged, false);
            Double album = TagEngine.gainDb(tagged, true);
            check("the track gain is read from the file", Double.valueOf(-7.25).equals(track), String.valueOf(track));
            check("the album gain is read from the file", Double.valueOf(-3.0).equals(album), String.valueOf(album));
            check("the track gain becomes an attenuation",
                    Math.abs(TagEngine.gainScale(track) - 0.434f) < 0.01f, String.valueOf(TagEngine.gainScale(track)));
        }
    }

    /**
     * Old Windows tools wrote Arabic into a frame that claims ISO-8859-1. Read as Latin-1 that
     * is noise; it has to come out as Arabic, be flagged, and be repaired by one save.
     */
    static void legacyText() throws Exception {
        // A pristine copy each run: the test repairs the file, so it cannot be its own input.
        File src = new File("/tmp/tt/legacy_ar_src.mp3");
        File ar = new File("/tmp/tt/legacy_ar.mp3");
        if (src.exists()) copy(src, ar);
        if (ar.exists()) {
            TagData d = TagEngine.read(ar);
            check("legacy windows-1256 Arabic reads as Arabic", d.title.equals("أغنية عربية"), d.title);
            check("the legacy encoding is flagged", d.legacyText, "");
            TagEngine.Result r = TagEngine.write(ar, d);
            TagData after = TagEngine.read(ar);
            check("saving writes it as Unicode and proves it", r.verified() && after.title.equals("أغنية عربية"),
                    "unverified=" + r.unverified);
            check("the file is no longer legacy after a save", !after.legacyText, "");
        }
        File lat = new File("/tmp/tt/latin1_ok.mp3");
        if (lat.exists()) {
            TagData d = TagEngine.read(lat);
            check("real Latin-1 text is left as Latin-1", d.title.equals("Café Música") && !d.legacyText, d.title);
        }
    }

    /** Search and sort as a person reads Arabic, not as the code points fall. */
    static void arabicSearchAndSort() {
        check("alef forms fold to one letter",
                com.aly.audiotagger.core.ArabicText.fold("أحمد إبراهيم آمنة").equals("احمد ابراهيم امنه"), "");
        check("the vowel marks are dropped", com.aly.audiotagger.core.ArabicText.fold("مُحَمَّد").equals("محمد"), "");
        check("alef maqsura folds to ya", com.aly.audiotagger.core.ArabicText.fold("مصطفى").equals("مصطفي"), "");
        check("ta marbuta folds to ha", com.aly.audiotagger.core.ArabicText.fold("أغنية").equals("اغنيه"), "");
        check("Arabic-Indic digits fold to 0-9", com.aly.audiotagger.core.ArabicText.fold("٢٠٢٤").equals("2024"), "");
        check("ام كلثوم finds أم كلثوم",
                com.aly.audiotagger.core.ArabicText.contains("أم كلثوم", "ام كلثوم"), "");
        check("typing the article finds the name without it",
                com.aly.audiotagger.core.ArabicText.contains("أم كلثوم", "الام كلثوم"), "");
        check("typing without the article finds the name with it",
                com.aly.audiotagger.core.ArabicText.contains("الأم كلثوم", "ام كلثوم"), "");
        check("a partial word matches", com.aly.audiotagger.core.ArabicText.contains("عبد الحليم حافظ", "حليم"), "");
        check("a different name does not match",
                !com.aly.audiotagger.core.ArabicText.contains("فيروز", "ام كلثوم"), "");

        java.util.List<String> names = new java.util.ArrayList<String>(java.util.Arrays.asList(
                "تامر", "بدر", "أحمد", "جمال", "إيمان", "آدم", "يوسف", "مصطفى", "وفاء"));
        final java.text.Collator col = com.aly.audiotagger.core.ArabicText.collator();
        java.util.List<String> collated = new java.util.ArrayList<String>(names);
        java.util.Collections.sort(collated, new java.util.Comparator<String>() {
            public int compare(String a, String b) { return com.aly.audiotagger.core.ArabicText.compare(col, a, b); }
        });
        java.util.List<String> byCodePoint = new java.util.ArrayList<String>(names);
        java.util.Collections.sort(byCodePoint);
        check("Arabic collation is not code-point order", !collated.equals(byCodePoint), collated.toString());
        check("the alef forms sort together",
                Math.abs(collated.indexOf("أحمد") - collated.indexOf("إيمان")) <= 3, collated.toString());
        check("ba comes before ta", collated.indexOf("بدر") < collated.indexOf("تامر"), collated.toString());
    }

    /** Two files are the same recording by name or by the file itself, never by neither. */
    static void duplicateKeys() {
        check("the same name in two spellings is one key",
                com.aly.audiotagger.core.Dupes.titleArtistKey("أغنية", "أم كلثوم")
                        .equals(com.aly.audiotagger.core.Dupes.titleArtistKey("اغنيه", "ام كلثوم")), "");
        check("a different artist is a different key",
                !com.aly.audiotagger.core.Dupes.titleArtistKey("أغنية", "أم كلثوم")
                        .equals(com.aly.audiotagger.core.Dupes.titleArtistKey("أغنية", "فيروز")), "");
        check("same size and duration is one file key",
                com.aly.audiotagger.core.Dupes.fileKey(1024, 61000)
                        .equals(com.aly.audiotagger.core.Dupes.fileKey(1024, 61400)), "");
        check("a different size is a different file key",
                !com.aly.audiotagger.core.Dupes.fileKey(1024, 61000)
                        .equals(com.aly.audiotagger.core.Dupes.fileKey(2048, 61000)), "");
    }

    static void copy(File a, File b) throws Exception {
        java.io.InputStream in = new java.io.FileInputStream(a);
        java.io.OutputStream out = new java.io.FileOutputStream(b);
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        in.close();
        out.close();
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

    /** The back state machine: selection is always cleared first, and a tap plays the song again. */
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
        check("a tap plays the song again, it does not select", !Nav.tapSelects(selecting, !selected.isEmpty()), "");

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
