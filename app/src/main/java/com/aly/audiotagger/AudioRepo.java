package com.aly.audiotagger;

import android.content.Context;
import android.database.Cursor;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Lists the audio files the system knows about, with their real file paths. */
final class AudioRepo {

    static final class Item {
        long id;
        String path;
        String title;
        String artist;
        String album;
        String mime;
        long size;
        long duration;
        boolean hasCover;
        boolean mediaRecording;

        String ext() {
            int i = path == null ? -1 : path.lastIndexOf('.');
            return i < 0 ? "" : path.substring(i + 1).toLowerCase(Locale.ROOT);
        }
    }

    // Everything the tag library can open, including formats this phone cannot play: a WMA or
    // an AIFF can still have its tags read and edited even though pressing play will say so.
    private static final String[] SUPPORTED = {"mp3", "flac", "m4a", "mp4", "m4b", "m4p", "ogg", "opus",
            "wav", "aac", "aif", "aiff", "aifc", "wma", "dsf"};

    private AudioRepo() {}

    static boolean isSupported(String ext) {
        for (String s : SUPPORTED) if (s.equals(ext)) return true;
        return false;
    }

    private static final java.util.Map<String, Boolean> COVER_CACHE = new java.util.concurrent.ConcurrentHashMap<String, Boolean>();

    /** A rescan starts from nothing: every cover flag is read again. */
    static void COVER_CACHE_CLEAR() {
        COVER_CACHE.clear();
    }

    static boolean coverKnown(String path, long size) {
        return COVER_CACHE.containsKey(path + ":" + size);
    }

    /** Real tag read: does the file actually carry an embedded picture? Cached per path+size. */
    static boolean realHasCover(String path, long size) {
        String key = path + ":" + size;
        Boolean cached = COVER_CACHE.get(key);
        if (cached != null) return cached.booleanValue();
        boolean has = false;
        try {
            byte[] art = com.aly.audiotagger.core.TagEngine.readCover(new java.io.File(path));
            has = art != null && art.length > 0;
        } catch (Throwable t) {
            has = false;
        }
        COVER_CACHE.put(key, Boolean.valueOf(has));
        return has;
    }

    /** Cheap look for an embedded picture frame in the first 96 KB of the file. */
    static boolean looksLikeCover(String path) {
        java.io.FileInputStream in = null;
        try {
            in = new java.io.FileInputStream(path);
            byte[] buf = new byte[96 * 1024];
            int n = in.read(buf);
            if (n <= 0) return false;
            String head = new String(buf, 0, n, "ISO-8859-1");
            return head.contains("APIC") || head.contains("covr") || head.contains("PICT")
                    || head.contains("METADATA_BLOCK_PICTURE") || head.contains("\u00ff\u00d8\u00ff");
        } catch (Exception e) {
            return false;
        } finally {
            try { if (in != null) in.close(); } catch (Exception e) {}
        }
    }

    static List<Item> load(Context ctx) {
        List<Item> out = new ArrayList<Item>();
        String[] proj = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DURATION
        };
        // IS_RECORDING is not in every media database; ask for it, fall back if the query refuses.
        String[] projRec = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.MIME_TYPE,
                MediaStore.Audio.Media.SIZE,
                MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.IS_RECORDING
        };
        Cursor c = null;
        try {
            try {
                c = ctx.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, projRec, null, null,
                        MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC");
            } catch (Throwable ignored) {
                c = null;
            }
            if (c == null) {
                c = ctx.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, proj, null, null,
                        MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC");
            }
            if (c == null) return out;
            int iId = c.getColumnIndex(MediaStore.Audio.Media._ID);
            int iData = c.getColumnIndex(MediaStore.Audio.Media.DATA);
            int iTitle = c.getColumnIndex(MediaStore.Audio.Media.TITLE);
            int iArtist = c.getColumnIndex(MediaStore.Audio.Media.ARTIST);
            int iAlbum = c.getColumnIndex(MediaStore.Audio.Media.ALBUM);
            int iMime = c.getColumnIndex(MediaStore.Audio.Media.MIME_TYPE);
            int iSize = c.getColumnIndex(MediaStore.Audio.Media.SIZE);
            int iDur = c.getColumnIndex(MediaStore.Audio.Media.DURATION);
            int iRec = c.getColumnIndex(MediaStore.Audio.Media.IS_RECORDING);
            while (c.moveToNext()) {
                Item it = new Item();
                it.id = c.getLong(iId);
                it.path = c.getString(iData);
                it.title = c.getString(iTitle);
                it.artist = c.getString(iArtist);
                it.album = c.getString(iAlbum);
                it.mime = c.getString(iMime);
                it.size = c.getLong(iSize);
                it.duration = c.getLong(iDur);
                it.mediaRecording = iRec >= 0 && c.getInt(iRec) == 1;
                if (it.path == null || !isSupported(it.ext())) continue;
                if (it.title == null || it.title.length() == 0) it.title = it.path.substring(it.path.lastIndexOf('/') + 1);
                if (it.artist == null || it.artist.equals("<unknown>")) it.artist = "";
                if (it.album == null || it.album.equals("<unknown>")) it.album = "";
                java.io.File file = new java.io.File(it.path);
                if (!file.exists()) {
                    // The file is gone, so the row is stale. Only drop it when its folder is
                    // really there: an unmounted card or an unreadable volume makes every file
                    // look missing, and deleting the rows then would empty his media database.
                    java.io.File parent = file.getParentFile();
                    if (parent != null && parent.exists() && parent.canRead()) {
                        try { ctx.getContentResolver().delete(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                                MediaStore.Audio.Media._ID + "=?", new String[]{String.valueOf(it.id)}); } catch (Throwable ignored) {}
                    }
                    continue;
                }
                Boolean known = COVER_CACHE.get(it.path + ":" + it.size);
                it.hasCover = known != null && known.booleanValue();
                out.add(it);
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
        return out;
    }
}
