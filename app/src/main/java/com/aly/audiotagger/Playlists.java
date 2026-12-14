package com.aly.audiotagger;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Playlists live only in the app's own database: nothing is written into the audio
 * files or their tags. Order is stored explicitly as a position per item.
 */
final class Playlists {

    static final class P {
        long id;
        String name;
    }

    private static final String DB = "playlists.db";
    private static final int VERSION = 1;

    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context c) {
            super(c.getApplicationContext(), DB, null, VERSION);
        }

        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE playlist (id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, created INTEGER)");
            db.execSQL("CREATE TABLE item (playlist_id INTEGER NOT NULL, path TEXT NOT NULL, pos INTEGER NOT NULL, PRIMARY KEY (playlist_id, path))");
        }

        public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        }
    }

    // One open handle for the process: a fresh helper per call reopened the database file for
    // every single query, and opening a playlist runs a dozen of them.
    private static Helper helper;
    private static SQLiteDatabase open;

    private static synchronized SQLiteDatabase db(Context c) {
        if (open != null && open.isOpen()) return open;
        if (helper == null) helper = new Helper(c.getApplicationContext());
        open = helper.getWritableDatabase();
        return open;
    }

    static List<P> all(Context c) {
        List<P> out = new ArrayList<P>();
        Cursor cur = db(c).rawQuery("SELECT id, name FROM playlist ORDER BY created ASC, id ASC", null);
        try {
            while (cur.moveToNext()) {
                P p = new P();
                p.id = cur.getLong(0);
                p.name = cur.getString(1);
                out.add(p);
            }
        } finally {
            cur.close();
        }
        return out;
    }

    static P byId(Context c, long id) {
        Cursor cur = db(c).rawQuery("SELECT id, name FROM playlist WHERE id=?", new String[]{String.valueOf(id)});
        try {
            if (cur.moveToNext()) {
                P p = new P();
                p.id = cur.getLong(0);
                p.name = cur.getString(1);
                return p;
            }
        } finally {
            cur.close();
        }
        return null;
    }

    /** Creates a playlist; returns -1 when the name is already taken. */
    static long create(Context c, String name) {
        String n = name == null ? "" : name.trim();
        if (n.length() == 0 || exists(c, n, 0)) return -1;
        ContentValues v = new ContentValues();
        v.put("name", n);
        v.put("created", System.currentTimeMillis());
        return db(c).insert("playlist", null, v);
    }

    /** Renames a playlist; false when the name is taken by another one. */
    static boolean rename(Context c, long id, String name) {
        String n = name == null ? "" : name.trim();
        if (n.length() == 0 || exists(c, n, id)) return false;
        ContentValues v = new ContentValues();
        v.put("name", n);
        db(c).update("playlist", v, "id=?", new String[]{String.valueOf(id)});
        return true;
    }

    static boolean exists(Context c, String name, long exceptId) {
        Cursor cur = db(c).rawQuery("SELECT id FROM playlist WHERE name=? COLLATE NOCASE", new String[]{name.trim()});
        try {
            while (cur.moveToNext()) {
                if (cur.getLong(0) != exceptId) return true;
            }
        } finally {
            cur.close();
        }
        return false;
    }

    static void delete(Context c, long id) {
        SQLiteDatabase d = db(c);
        d.delete("item", "playlist_id=?", new String[]{String.valueOf(id)});
        d.delete("playlist", "id=?", new String[]{String.valueOf(id)});
    }

    static List<String> items(Context c, long id) {
        List<String> out = new ArrayList<String>();
        Cursor cur = db(c).rawQuery("SELECT path FROM item WHERE playlist_id=? ORDER BY pos ASC", new String[]{String.valueOf(id)});
        try {
            while (cur.moveToNext()) out.add(cur.getString(0));
        } finally {
            cur.close();
        }
        return out;
    }

    static int count(Context c, long id) {
        Cursor cur = db(c).rawQuery("SELECT COUNT(*) FROM item WHERE playlist_id=?", new String[]{String.valueOf(id)});
        try {
            return cur.moveToNext() ? cur.getInt(0) : 0;
        } finally {
            cur.close();
        }
    }

    /** Appends songs that are not already in the playlist, keeping the existing order. */
    static int add(Context c, long id, List<String> paths) {
        SQLiteDatabase d = db(c);
        int pos = 0;
        Cursor cur = d.rawQuery("SELECT COALESCE(MAX(pos), -1) FROM item WHERE playlist_id=?", new String[]{String.valueOf(id)});
        try {
            if (cur.moveToNext()) pos = cur.getInt(0) + 1;
        } finally {
            cur.close();
        }
        int added = 0;
        for (String p : paths) {
            ContentValues v = new ContentValues();
            v.put("playlist_id", id);
            v.put("path", p);
            v.put("pos", pos);
            if (d.insertWithOnConflict("item", null, v, SQLiteDatabase.CONFLICT_IGNORE) > 0) {
                pos++;
                added++;
            }
        }
        return added;
    }

    static void remove(Context c, long id, String path) {
        db(c).delete("item", "playlist_id=? AND path=?", new String[]{String.valueOf(id), path});
        compact(c, id);
    }

    /** Drops items whose file no longer exists, without touching anything else. */
    static int prune(Context c, long id) {
        List<String> paths = items(c, id);
        int gone = 0;
        SQLiteDatabase d = db(c);
        for (String p : paths) {
            if (!new java.io.File(p).exists()) {
                d.delete("item", "playlist_id=? AND path=?", new String[]{String.valueOf(id), p});
                gone++;
            }
        }
        // One rewrite of the positions, not one per removed song.
        if (gone > 0) compact(c, id);
        return gone;
    }

    /** Moves the item at {@code from} to {@code to} and rewrites the positions. */
    static void move(Context c, long id, int from, int to) {
        List<String> paths = items(c, id);
        if (from < 0 || from >= paths.size() || to < 0 || to >= paths.size() || from == to) return;
        String moved = paths.remove(from);
        paths.add(to, moved);
        SQLiteDatabase d = db(c);
        d.beginTransaction();
        try {
            for (int i = 0; i < paths.size(); i++) {
                ContentValues v = new ContentValues();
                v.put("pos", i);
                d.update("item", v, "playlist_id=? AND path=?", new String[]{String.valueOf(id), paths.get(i)});
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    private static void compact(Context c, long id) {
        List<String> paths = items(c, id);
        SQLiteDatabase d = db(c);
        d.beginTransaction();
        try {
            for (int i = 0; i < paths.size(); i++) {
                ContentValues v = new ContentValues();
                v.put("pos", i);
                d.update("item", v, "playlist_id=? AND path=?", new String[]{String.valueOf(id), paths.get(i)});
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }
}
