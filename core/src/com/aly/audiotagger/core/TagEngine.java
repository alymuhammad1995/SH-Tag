package com.aly.audiotagger.core;

import org.jaudiotagger.audio.AudioFile;
import org.jaudiotagger.audio.mp3.MP3File;
import org.jaudiotagger.audio.AudioFileIO;
import org.jaudiotagger.audio.AudioHeader;
import org.jaudiotagger.tag.FieldKey;
import org.jaudiotagger.tag.Tag;
import org.jaudiotagger.tag.TagOptionSingleton;
import org.jaudiotagger.tag.images.Artwork;
import org.jaudiotagger.tag.images.ArtworkFactory;

import java.io.File;
import java.lang.reflect.Field;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;

/**
 * Reads and writes audio tags straight into the file. Pure Java: the same code runs
 * on the JVM (tests) and on Android.
 */
public final class TagEngine {

    public static final String KEY_TITLE = "title";
    public static final String KEY_ARTIST = "artist";
    public static final String KEY_ALBUM = "album";
    public static final String KEY_ALBUM_ARTIST = "albumArtist";
    public static final String KEY_YEAR = "year";
    public static final String KEY_GENRE = "genre";
    public static final String KEY_TRACK = "track";
    public static final String KEY_COMMENT = "comment";
    public static final String KEY_BPM = "bpm";
    public static final String KEY_DISC = "disc";
    public static final String KEY_COVER = "cover";

    private static final FieldKey[] KEYS = {
            FieldKey.TITLE, FieldKey.ARTIST, FieldKey.ALBUM, FieldKey.ALBUM_ARTIST,
            FieldKey.YEAR, FieldKey.GENRE, FieldKey.TRACK,
            FieldKey.COMMENT, FieldKey.BPM, FieldKey.DISC_NO
    };
    private static final String[] NAMES = {
            KEY_TITLE, KEY_ARTIST, KEY_ALBUM, KEY_ALBUM_ARTIST, KEY_YEAR, KEY_GENRE, KEY_TRACK,
            KEY_COMMENT, KEY_BPM, KEY_DISC
    };

    static {
        try {
            // Never load AWT/ImageIO code paths; we handle images as raw bytes.
            TagOptionSingleton.getInstance().setAndroid(false);
        } catch (Throwable ignored) {
        }
    }

    private TagEngine() {
    }

    /**
     * On Android the picture helpers must use BitmapFactory, not javax.imageio,
     * which does not exist there.
     */
    public static void useAndroidImages(boolean on) {
        try {
            TagOptionSingleton.getInstance().setAndroid(on);
        } catch (Throwable ignored) {
        }
    }

    public static final class Result {
        public final List<Change> changes = new ArrayList<Change>();
        /** Values re-read from the file after it was written. */
        public TagData after;
        public String tagType = "";
        /**
         * Fields that were written and then did not read back from the file. Empty means the
         * save was proved by reading it again; anything here is said to the user plainly.
         */
        public final List<String> unverified = new ArrayList<String>();

        public boolean verified() {
            return unverified.isEmpty();
        }
    }

    /** Reads the tags currently stored inside the file. */
    public static TagData read(File file) throws Exception {
        AudioFile af = AudioFileIO.read(file);
        TagData d = new TagData();
        AudioHeader h = af.getAudioHeader();
        if (h != null) {
            d.format = h.getFormat() == null ? "" : h.getFormat();
            try {
                d.durationMs = h.getTrackLength() * 1000L;
            } catch (Throwable ignored) {
            }
        }
        // A file can hold its tags in a type that is not the file's default tag, for example an
        // MP3 with only an ID3v1 tag. Reading just the default tag then returns an empty form with
        // no error at all, so every tag the file actually carries is tried in turn.
        for (Tag tag : tagsOf(af)) {
            if (tag == null) continue;
            TagData candidate = new TagData();
            fillFrom(candidate, tag);
            if (candidate.hasAnyValue()) {
                fillFrom(d, tag);
                break;
            }
        }
        return d;
    }

    /** The default tag first, then the other tag types this file may carry. */
    private static java.util.List<Tag> tagsOf(AudioFile af) {
        java.util.List<Tag> out = new java.util.ArrayList<Tag>();
        try {
            out.add(af.getTag());
        } catch (Throwable ignored) {
        }
        if (af instanceof MP3File) {
            MP3File mp3 = (MP3File) af;
            try {
                out.add(mp3.getID3v2Tag());
            } catch (Throwable ignored) {
            }
            try {
                out.add(mp3.getID3v1Tag());
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    /** Copies every field this tag holds into the holder, plus the artwork facts. */
    private static void fillFrom(TagData d, Tag tag) {
        StringBuilder errs = new StringBuilder();
        fillFields(d, tag, errs);
        if (errs.length() > 0) d.readError = errs.toString();
    }

    private static void fillFields(TagData d, Tag tag, StringBuilder errs) {
        d.title = text(tag, FieldKey.TITLE, d, errs);
        d.artist = text(tag, FieldKey.ARTIST, d, errs);
        d.album = text(tag, FieldKey.ALBUM, d, errs);
        d.albumArtist = text(tag, FieldKey.ALBUM_ARTIST, d, errs);
        d.year = first(tag, FieldKey.YEAR, errs);
        d.genre = text(tag, FieldKey.GENRE, d, errs);
        d.track = first(tag, FieldKey.TRACK, errs);
        d.comment = text(tag, FieldKey.COMMENT, d, errs);
        d.bpm = first(tag, FieldKey.BPM, errs);
        d.disc = first(tag, FieldKey.DISC_NO, errs);
        Artwork art = firstArtwork(tag);
        if (art != null && art.getBinaryData() != null && art.getBinaryData().length > 0) {
            d.hasCover = true;
            d.coverMime = art.getMimeType();
            d.coverWidth = art.getWidth();
            d.coverHeight = art.getHeight();
        }
    }

    /**
     * What the file itself is, for the badge on the artwork: format, sample rate, bit depth.
     * Read from the audio header, never guessed from the extension.
     */
    public static String quality(File file) {
        try {
            AudioFile af = AudioFileIO.read(file);
            AudioHeader h = af.getAudioHeader();
            if (h == null) return "";
            String format = h.getFormat() == null ? "" : h.getFormat().trim();
            if (format.length() == 0) format = extOf(file);
            String rate = h.getSampleRate();
            int bitsPerSample = h.getBitsPerSample();
            StringBuilder sb = new StringBuilder();
            if (rate != null && rate.length() > 0 && !"0".equals(rate)) {
                try {
                    int khz = Math.round(Integer.parseInt(rate) / 1000f);
                    sb.append(khz).append(" kHz");
                } catch (Throwable ignored) {
                }
            }
            if (bitsPerSample > 0) {
                if (sb.length() > 0) sb.append(" \u00b7 ");
                sb.append(bitsPerSample).append(" bit");
            }
            String head = format.toUpperCase(java.util.Locale.ROOT);
            if (head.length() == 0) return sb.toString();
            return sb.length() == 0 ? head : head + "|" + sb;
        } catch (Throwable t) {
            return "";
        }
    }

    private static String extOf(File f) {
        String n = f.getName();
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1);
    }

    /**
     * What a write would change, without writing anything: the same comparison the write uses,
     * so a preview cannot promise something the save then does not do. Partial edits skip the
     * fields that were left empty.
     */
    public static List<String> changedKeys(TagData now, TagData want) {
        List<String> out = new ArrayList<String>();
        String[] cur = {nz(now.title), nz(now.artist), nz(now.album), nz(now.albumArtist),
                nz(now.year), nz(now.genre), nz(now.track), nz(now.comment), nz(now.bpm), nz(now.disc)};
        String[] wanted = {nz(want.title), nz(want.artist), nz(want.album), nz(want.albumArtist),
                nz(want.year), nz(want.genre), nz(want.track), nz(want.comment), nz(want.bpm), nz(want.disc)};
        for (int i = 0; i < KEYS.length; i++) {
            if (want.partial && wanted[i].length() == 0) continue;
            if (!same(cur[i], wanted[i])) out.add(NAMES[i]);
        }
        if (want.removeCover && now.hasCover) out.add(KEY_COVER);
        else if (want.cover != null && want.cover.length > 0) out.add(KEY_COVER);
        return out;
    }

    /**
     * Whether a tag written into this file actually stays there. WAV is the case that matters:
     * the library reads WAV tags but its writer cannot add one, so a save would report success
     * and change nothing. That is said to the user instead of attempted.
     */
    public static boolean canWriteTags(File file) {
        String n = file.getName().toLowerCase(java.util.Locale.ROOT);
        return !(n.endsWith(".wav") || n.endsWith(".ra") || n.endsWith(".rm"));
    }

    /** The embedded lyrics, or null when the file carries none. */
    public static String readLyrics(File file) {
        try {
            AudioFile af = AudioFileIO.read(file);
            for (Tag tag : tagsOf(af)) {
                if (tag == null) continue;
                try {
                    String text = tag.getFirst(FieldKey.LYRICS);
                    if (text != null && text.trim().length() > 0) return text.trim();
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /**
     * ReplayGain in dB, taken from the file's own tags: an ID3 TXXX frame, a Vorbis
     * comment or an MP4 freeform atom. Null when the file carries no such tag, which is
     * the normal case for a file that was never analysed. Nothing here invents a value.
     */
    public static Double gainDb(File file, boolean album) {
        try {
            AudioFile af = AudioFileIO.read(file);
            for (Tag tag : tagsOf(af)) {
                if (tag == null) continue;
                Double d = gainFrom(tag, album);
                if (d != null) return d;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Double gainFrom(Tag tag, boolean album) {
        try {
            java.util.Iterator<org.jaudiotagger.tag.TagField> fields = tag.getFields();
            while (fields != null && fields.hasNext()) {
                org.jaudiotagger.tag.TagField f = fields.next();
                String id = f.getId() == null ? "" : f.getId().toUpperCase(java.util.Locale.ROOT);
                if (!id.contains("REPLAYGAIN")) continue;
                boolean isAlbum = id.contains("ALBUM_GAIN") || id.contains("ALBUMGAIN");
                boolean isTrack = id.contains("TRACK_GAIN") || id.contains("TRACKGAIN");
                if (!(album ? isAlbum : isTrack)) continue;
                String v = new String(f.getRawContent(), "UTF-8");
                // The raw frame carries its own name: a Vorbis comment as NAME=value, an ID3
                // TXXX frame as the description, a null byte, then the value. Keep the value.
                int eq = v.lastIndexOf('=');
                int nul = v.indexOf((char) 0);
                int cut = Math.max(eq, nul);
                if (cut >= 0) v = v.substring(cut + 1);
                Double d = parseDb(v);
                if (d != null) return d;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** "+2.35 dB", "-7.25 dB" or a bare number, in dB. Null when there is no number. */
    public static Double parseDb(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        int end = 0;
        while (end < s.length() && (Character.isDigit(s.charAt(end)) || s.charAt(end) == '-'
                || s.charAt(end) == '+' || s.charAt(end) == '.')) end++;
        if (end == 0) return null;
        try {
            return Double.valueOf(s.substring(0, end));
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * The player gain for a dB value: an attenuation only, never a boost, so nothing clips.
     * A file with no tag, or one that asks for a boost, plays at full scale.
     */
    public static float gainScale(Double db) {
        if (db == null) return 1f;
        double s = Math.pow(10.0, db.doubleValue() / 20.0);
        if (s > 1.0) return 1f;
        if (s < 0.0) return 0f;
        return (float) s;
    }

    /** Returns the embedded cover bytes, or null. */
    public static byte[] readCover(File file) throws Exception {
        AudioFile af = AudioFileIO.read(file);
        Tag tag = af.getTag();
        if (tag == null) return null;
        Artwork art = firstArtwork(tag);
        if (art == null) return null;
        byte[] b = art.getBinaryData();
        return (b == null || b.length == 0) ? null : b;
    }

    /**
     * Writes the given values into the file itself. Only the fields that differ are
     * touched, so every other tag in the file is left exactly as it was.
     */
    public static Result write(File file, TagData want) throws Exception {
        boolean mp4 = file.getName().toLowerCase(java.util.Locale.ROOT).matches(".*\\.(m4a|mp4|m4b)$");
        java.util.List<byte[]> extras = mp4 ? Mp4Extra.grab(file) : null;
        AudioFile af = AudioFileIO.read(file);
        Tag tag = af.getTagOrCreateAndSetDefault();
        Result r = new Result();
        r.tagType = tag.getClass().getSimpleName();

        String[] wanted = {
                nz(want.title), nz(want.artist), nz(want.album), nz(want.albumArtist),
                nz(want.year), nz(want.genre), nz(want.track),
                nz(want.comment), nz(want.bpm), nz(want.disc)
        };
        for (int i = 0; i < KEYS.length; i++) {
            String old = first(tag, KEYS[i]);
            String neu = wanted[i];
            if (want.partial && neu.length() == 0) continue;
            if (old.equals(neu)) continue;
            try {
                if (neu.length() == 0) {
                    tag.deleteField(KEYS[i]);
                } else {
                    tag.setField(KEYS[i], neu);
                }
            } catch (Throwable t) {
                // Field not supported by this container: skip instead of failing the save.
                continue;
            }
            r.changes.add(new Change(NAMES[i], old, neu));
        }

        // Cover art
        Artwork existing = firstArtwork(tag);
        byte[] oldBytes = existing == null ? null : existing.getBinaryData();
        if (want.removeCover) {
            if (oldBytes != null && oldBytes.length > 0) {
                tag.deleteArtworkField();
                r.changes.add(new Change(KEY_COVER, "old", "removed"));
            }
        } else if (want.cover != null && want.cover.length > 0) {
            if (oldBytes == null || !sha(oldBytes).equals(sha(want.cover))) {
                Artwork art = ArtworkFactory.getNew();
                art.setBinaryData(want.cover);
                art.setMimeType(want.coverMime == null ? "image/jpeg" : want.coverMime);
                art.setDescription("");
                art.setPictureType(3); // front cover
                int[] dims = imageSize(want.cover);
                setIntField(art, "width", dims[0]);
                setIntField(art, "height", dims[1]);
                tag.deleteArtworkField();
                tag.setField(art);
                r.changes.add(new Change(KEY_COVER, oldBytes == null ? "none" : "old", "new"));
            }
        }

        AudioFileIO.write(af);
        if (mp4 && extras != null && !extras.isEmpty()) Mp4Extra.restore(file, extras);

        // Prove the save: read the file again and compare it with what was asked for. A tag
        // editor that writes nothing and says nothing is the one failure worth guarding.
        r.after = read(file);
        String[] got = {r.after.title, r.after.artist, r.after.album, r.after.albumArtist,
                r.after.year, r.after.genre, r.after.track, r.after.comment, r.after.bpm, r.after.disc};
        for (int i = 0; i < KEYS.length; i++) {
            if (want.partial && wanted[i].length() == 0) continue;
            if (!same(wanted[i], got[i])) r.unverified.add(NAMES[i]);
        }
        if (want.cover != null && want.cover.length > 0 && !r.after.hasCover) {
            r.unverified.add(KEY_COVER);
        }
        if (want.removeCover && r.after.hasCover) {
            r.unverified.add(KEY_COVER);
        }
        return r;
    }

    // ---------------------------------------------------------------- helpers

    /**
     * A text field, with the one case the tag standard cannot describe: an old Windows tool
     * stored Arabic in a frame that declares ISO-8859-1. Read as Latin-1 that is noise, so the
     * bytes are tried as windows-1256 and used when the result is actually Arabic. The file is
     * flagged, and saving it writes the same text as Unicode.
     */
    private static String text(Tag tag, FieldKey key, TagData d, StringBuilder errs) {
        String legacy = legacyArabic(tag, key);
        if (legacy != null) {
            d.legacyText = true;
            return legacy;
        }
        return first(tag, key, errs);
    }

    /** The windows-1256 reading of a single-byte frame, or null when it is not Arabic. */
    private static String legacyArabic(Tag tag, FieldKey key) {
        try {
            List<org.jaudiotagger.tag.TagField> fs = tag.getFields(key);
            if (fs == null || fs.isEmpty()) return null;
            org.jaudiotagger.tag.TagField f = fs.get(0);
            byte[] raw = f.getRawContent();
            if (raw == null || raw.length < 4) return null;
            // An ID3 frame hands back its own ten-byte header before the payload; a Vorbis
            // comment hands back NAME=value. Only the ID3 shape can be a single-byte frame.
            int off = 0;
            String id = f.getId();
            if (id != null && id.length() == 4 && raw.length > 10) {
                byte[] idb = id.getBytes("ISO-8859-1");
                if (raw[0] == idb[0] && raw[1] == idb[1] && raw[2] == idb[2] && raw[3] == idb[3]) off = 10;
            }
            if (raw.length <= off + 2) return null;
            if ((raw[off] & 0xff) != 0) return null;        // not a single-byte frame
            boolean high = false;
            for (int i = off + 1; i < raw.length; i++) {
                if ((raw[i] & 0xff) >= 0x80) { high = true; break; }
            }
            if (!high) return null;
            String cp = new String(raw, off + 1, raw.length - off - 1, "windows-1256").trim();
            int letters = 0, arabic = 0;
            for (int i = 0; i < cp.length(); i++) {
                char c = cp.charAt(i);
                if (!Character.isLetter(c)) continue;
                letters++;
                if (c >= 0x0600 && c <= 0x06FF) arabic++;
            }
            // Mostly Arabic letters, or it is not an Arabic string and the Latin-1 reading stands.
            if (letters == 0 || arabic * 100 / letters < 60) return null;
            return cp;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String first(Tag tag, FieldKey key) {
        return first(tag, key, null);
    }

    /**
     * Reads one field. A failure is recorded rather than swallowed: an empty form has to mean
     * the file has nothing there, never that the reader threw and nobody noticed.
     */
    private static String first(Tag tag, FieldKey key, StringBuilder errs) {
        try {
            String v = tag.getFirst(key);
            return v == null ? "" : v.trim();
        } catch (Throwable t) {
            if (errs != null) errs.append(key).append(": ").append(t.toString()).append("; ");
            return "";
        }
    }

    /** What counts as the value having stuck: same text, or the same number written differently. */
    private static boolean same(String want, String got) {
        String a = want == null ? "" : want.trim();
        String b = got == null ? "" : got.trim();
        if (a.equals(b)) return true;
        try {
            return Integer.parseInt(a) == Integer.parseInt(b);
        } catch (Throwable ignored) {
        }
        try {
            return Double.parseDouble(a) == Double.parseDouble(b);
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static Artwork firstArtwork(Tag tag) {
        try {
            return tag.getFirstArtwork();
        } catch (Throwable t) {
            return null;
        }
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    private static String sha(byte[] b) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        byte[] d = md.digest(b);
        StringBuilder sb = new StringBuilder();
        for (byte x : d) sb.append(String.format("%02x", x));
        return sb.toString();
    }

    private static void setIntField(Object o, String name, int value) {
        if (value <= 0) return;
        try {
            Field f = o.getClass().getDeclaredField(name);
            f.setAccessible(true);
            f.setInt(o, value);
        } catch (Throwable ignored) {
        }
    }

    /** Width/height from the image header itself (JPEG, PNG, WebP). */
    public static int[] imageSize(byte[] b) {
        try {
            if (b.length > 24 && (b[0] & 0xFF) == 0x89 && b[1] == 'P') { // PNG
                int w = ((b[16] & 0xFF) << 24) | ((b[17] & 0xFF) << 16) | ((b[18] & 0xFF) << 8) | (b[19] & 0xFF);
                int h = ((b[20] & 0xFF) << 24) | ((b[21] & 0xFF) << 16) | ((b[22] & 0xFF) << 8) | (b[23] & 0xFF);
                return new int[]{w, h};
            }
            if (b.length > 30 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F') { // WebP
                if (b[12] == 'V' && b[13] == 'P' && b[14] == '8') {
                    if (b[15] == ' ') {
                        int w = ((b[26] & 0xFF) | ((b[27] & 0xFF) << 8)) & 0x3FFF;
                        int h = ((b[28] & 0xFF) | ((b[29] & 0xFF) << 8)) & 0x3FFF;
                        return new int[]{w, h};
                    } else if (b[15] == 'L') {
                        int w = (b[21] & 0xFF) | ((b[22] & 0xFF) << 8) | ((b[23] & 0xFF) << 16);
                        int h = (b[24] & 0xFF) | ((b[25] & 0xFF) << 8) | ((b[26] & 0xFF) << 16);
                        return new int[]{w & 0x3FFF, h & 0x3FFF};
                    }
                }
            }
            if (b.length > 4 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8) { // JPEG
                int i = 2;
                while (i + 9 < b.length) {
                    if ((b[i] & 0xFF) != 0xFF) { i++; continue; }
                    int marker = b[i + 1] & 0xFF;
                    int len = ((b[i + 2] & 0xFF) << 8) | (b[i + 3] & 0xFF);
                    if (marker >= 0xC0 && marker <= 0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC) {
                        int h = ((b[i + 5] & 0xFF) << 8) | (b[i + 6] & 0xFF);
                        int w = ((b[i + 7] & 0xFF) << 8) | (b[i + 8] & 0xFF);
                        return new int[]{w, h};
                    }
                    if (len <= 0) break;
                    i += 2 + len;
                }
            }
        } catch (Throwable ignored) {
        }
        return new int[]{0, 0};
    }

    /** Guesses the mime type from the file signature. */
    public static String mimeOf(byte[] b) {
        if (b == null || b.length < 4) return "image/jpeg";
        if ((b[0] & 0xFF) == 0x89 && b[1] == 'P') return "image/png";
        if (b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F') return "image/webp";
        return "image/jpeg";
    }
}
