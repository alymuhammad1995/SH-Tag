package com.aly.audiotagger;

import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import com.aly.audiotagger.core.TagData;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Moves bytes between a MediaStore audio row and a scratch file, and writes the new
 * values into the system's own row. No all-files permission is used anywhere.
 */
final class FileIo {

    private FileIo() {}

    /** The MediaStore row for this file path, or null when the system has no row. */
    static Uri rowUri(Context ctx, String path) {
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    new String[]{MediaStore.Audio.Media._ID},
                    MediaStore.Audio.Media.DATA + "=?", new String[]{path}, null);
            if (c != null && c.moveToFirst()) {
                return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(0));
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) c.close();
        }
        return null;
    }

    /** Copies the audio file out to a scratch file we can hand to the tag writer. */
    static File copyOut(Context ctx, String path, Uri row) throws Exception {
        // Keep the real extension: the tag writer picks its parser from it.
        String ext = "bin";
        int dot = path == null ? -1 : path.lastIndexOf('.');
        if (dot > 0 && dot < path.length() - 1) ext = path.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
        File out = new File(ctx.getCacheDir(), "edit-" + System.currentTimeMillis() + "." + ext);
        InputStream in;
        if (row != null) {
            in = ctx.getContentResolver().openInputStream(row);
        } else {
            in = new FileInputStream(new File(path));
        }
        try {
            OutputStream os = new FileOutputStream(out);
            try {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
                os.flush();
            } finally {
                os.close();
            }
        } finally {
            in.close();
        }
        return out;
    }

    /** Copies the edited scratch file back over the original. */
    static void copyBack(Context ctx, File edited, String path, Uri row) throws Exception {
        if (row != null) {
            OutputStream os = ctx.getContentResolver().openOutputStream(row, "wt");
            if (os == null) throw new Exception("مش قادر أفتح الملف للكتابة");
            try {
                write(edited, os);
            } finally {
                os.close();
            }
        } else {
            OutputStream os = new FileOutputStream(new File(path));
            try {
                write(edited, os);
            } finally {
                os.close();
            }
        }
    }

    private static void write(File src, OutputStream os) throws Exception {
        InputStream in = new FileInputStream(src);
        try {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) os.write(buf, 0, n);
            os.flush();
        } finally {
            in.close();
        }
    }

    /** Puts the new values into the system row so every player reads them. */
    static boolean updateRow(Context ctx, Uri row, TagData d) {
        if (row == null) return false;
        try {
            ContentValues cv = new ContentValues();
            cv.put(MediaStore.Audio.Media.TITLE, d.title);
            cv.put(MediaStore.Audio.Media.ARTIST, d.artist);
            cv.put(MediaStore.Audio.Media.ALBUM, d.album);
            cv.put(MediaStore.Audio.Media.ALBUM_ARTIST, d.albumArtist);
            cv.put(MediaStore.Audio.Media.YEAR, d.year);
            cv.put(MediaStore.Audio.Media.GENRE, d.genre);
            try {
                cv.put(MediaStore.Audio.Media.TRACK, Integer.parseInt(d.track.trim()));
            } catch (Throwable ignored) {
            }
            return ctx.getContentResolver().update(row, cv, null, null) > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    static void deleteQuiet(File f) {
        try {
            if (f != null && f.exists()) f.delete();
        } catch (Throwable ignored) {
        }
    }

    static boolean canWriteByPath(String path) {
        try {
            File f = new File(path);
            return f.canWrite();
        } catch (Throwable t) {
            return false;
        }
    }
}
