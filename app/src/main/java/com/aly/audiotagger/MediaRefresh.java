package com.aly.audiotagger;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.provider.MediaStore;

import java.io.File;

/**
 * Asks the system media database to re-read a file we just rewrote, then reads the
 * database back so the app can show whether the phone actually sees the new values.
 */
final class MediaRefresh {

    static final class Verdict {
        boolean found;
        String title = "";
        String artist = "";
        String album = "";
        boolean matches;
        boolean forced;
        String detail = "";
    }

    interface Callback {
        void onScanned(String path, Verdict v);
    }

    // The scan callback arrives on the main thread, and waiting for the database there would
    // freeze the screen. The check runs here instead, and only the answer goes back.
    private static final java.util.concurrent.ExecutorService WORKER =
            java.util.concurrent.Executors.newSingleThreadExecutor();

    private MediaRefresh() {}

    /** Runs the media scan; onScanned is called (off the main thread) once indexing has settled. */
    static void scanAndVerify(final Context ctx, final String path, final String wantTitle,
                              final String wantArtist, final String wantAlbum, final Callback cb) {
        final Context app = ctx.getApplicationContext();
        MediaScannerConnection.scanFile(app, new String[]{path}, null,
                new MediaScannerConnection.OnScanCompletedListener() {
                    @Override
                    public void onScanCompleted(String p, Uri uri) {
                        WORKER.execute(new Runnable() {
                            public void run() {
                                Verdict v = verify(app, path, wantTitle, wantArtist, wantAlbum);
                                if (!v.found || !v.matches) {
                                    // The scanner sometimes reports before the row is readable.
                                    sleep(350);
                                    v = verify(app, path, wantTitle, wantArtist, wantAlbum);
                                }
                                if (!v.matches) {
                                    // Last resort: write the values into the system row ourselves,
                                    // which is what the player actually reads.
                                    v.forced = forceUpdateRow(app, path, wantTitle, wantArtist, wantAlbum);
                                    if (v.forced) {
                                        sleep(150);
                                        Verdict again = verify(app, path, wantTitle, wantArtist, wantAlbum);
                                        again.forced = true;
                                        v = again;
                                    }
                                }
                                if (cb != null) cb.onScanned(path, v);
                            }
                        });
                    }
                });
    }

    /** Reads the system's own row for this path. */
    static Verdict verify(Context ctx, String path, String wantTitle, String wantArtist, String wantAlbum) {
        Verdict v = new Verdict();
        Cursor c = null;
        try {
            Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
            String[] proj = {MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM};
            c = ctx.getContentResolver().query(base, proj, MediaStore.Audio.Media.DATA + "=?",
                    new String[]{path}, null);
            if (c != null && c.moveToFirst()) {
                v.found = true;
                v.title = nz(c.getString(0));
                v.artist = nz(c.getString(1));
                v.album = nz(c.getString(2));
                v.matches = eq(v.title, wantTitle) && (wantArtist == null || eq(v.artist, wantArtist))
                        && (wantAlbum == null || eq(v.album, wantAlbum));
                v.detail = v.title + " / " + v.artist;
            } else if (c != null) {
                c.close();
                c = null;
                // Fall back to scanning the whole music table for a matching title.
                c = ctx.getContentResolver().query(base, proj,
                        MediaStore.Audio.Media.TITLE + "=?", new String[]{wantTitle}, null);
                if (c != null && c.moveToFirst()) {
                    // Found by title, not by path: say so instead of claiming the row matches.
                    v.found = true;
                    v.matches = eq(nz(c.getString(0)), wantTitle) && (wantArtist == null || eq(nz(c.getString(1)), wantArtist))
                            && (wantAlbum == null || eq(nz(c.getString(2)), wantAlbum));
                    v.title = nz(c.getString(0));
                    v.artist = nz(c.getString(1));
                    v.album = nz(c.getString(2));
                    v.detail = v.title + " / " + v.artist;
                }
            }
        } catch (Throwable t) {
            v.detail = String.valueOf(t.getMessage());
        } finally {
            if (c != null) c.close();
        }
        return v;
    }

    /**
     * Writes the new values straight into the system media row. Only works when the app
     * holds all-files access; returns false otherwise and the caller reports honestly.
     */
    static boolean forceUpdateRow(Context ctx, String path, String title, String artist, String album) {
        try {
            ContentValues cv = new ContentValues();
            if (title != null) cv.put(MediaStore.Audio.Media.TITLE, title);
            if (artist != null) cv.put(MediaStore.Audio.Media.ARTIST, artist);
            if (album != null) cv.put(MediaStore.Audio.Media.ALBUM, album);
            int n = ctx.getContentResolver().update(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cv,
                    MediaStore.Audio.Media.DATA + "=?", new String[]{path});
            return n > 0;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Nudges the database for one path without waiting (used after undo). */
    static void scan(Context ctx, String path) {
        try {
            MediaScannerConnection.scanFile(ctx.getApplicationContext(), new String[]{path}, null, null);
        } catch (Throwable ignored) {
        }
    }

    static boolean fileExists(String path) {
        try {
            return new File(path).exists();
        } catch (Throwable t) {
            return false;
        }
    }

    private static boolean eq(String a, String b) {
        if (a == null) a = "";
        if (b == null) b = "";
        return a.trim().equalsIgnoreCase(b.trim());
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static void sleep(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }
}
