package com.aly.audiotagger;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Keeps a copy of the original file before every save, so an edit can be undone. */
final class BackupStore {

    static final class Backup {
        File file;
        long time;
        String label;
    }

    private static final int KEEP = 5;

    private BackupStore() {}

    static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "backups");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    static String key(String path) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-1");
            byte[] h = md.digest(path.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte b : h) sb.append(String.format("%02x", b));
            return sb.toString().substring(0, 16);
        } catch (Exception e) {
            return Integer.toHexString(path.hashCode());
        }
    }

    /** Copies the current file aside. Returns the backup file or null. */
    static File save(Context ctx, File src) {
        // The setting is the user's: with it off nothing is copied, and the undo row in the
        // editor simply has nothing to show, which is the truth.
        if (!Prefs.backupBeforeSave(ctx)) return null;
        try {
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
            File out = new File(dir(ctx), key(src.getAbsolutePath()) + "-" + stamp + ".bak");
            copy(src, out);
            prune(ctx, src.getAbsolutePath());
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    static int count(Context ctx, String path) {
        File[] all = dir(ctx).listFiles();
        if (all == null) return 0;
        String prefix = key(path) + "-";
        int n = 0;
        for (File f : all) if (f.getName().startsWith(prefix) && f.getName().endsWith(".bak")) n++;
        return n;
    }

    /** Every kept backup for this file, newest first. */
    static java.util.List<File> list(Context ctx, String path) {
        java.util.List<File> out = new java.util.ArrayList<File>();
        File[] all = dir(ctx).listFiles();
        if (all == null) return out;
        String prefix = key(path) + "-";
        for (File f : all) {
            if (f.getName().startsWith(prefix) && f.getName().endsWith(".bak")) out.add(f);
        }
        java.util.Collections.sort(out, new java.util.Comparator<File>() {
            public int compare(File a, File b) { return b.getName().compareTo(a.getName()); }
        });
        return out;
    }

    /** The timestamp encoded in a backup file name, as text for the list. */
    static String stampOf(File backup) {
        String n = backup.getName();
        int dash = n.lastIndexOf('-');
        int dot = n.lastIndexOf(".bak");
        if (dash < 0 || dot < 0) return "";
        String s = n.substring(dash + 1, dot);
        if (s.length() < 13) return s;
        return s.substring(9, 11) + ":" + s.substring(11, 13) + "  " + s.substring(6, 8) + "/" + s.substring(4, 6);
    }

    static Backup latest(Context ctx, String path) {
        File[] all = dir(ctx).listFiles();
        if (all == null) return null;
        String prefix = key(path) + "-";
        Backup best = null;
        for (File f : all) {
            if (!f.getName().startsWith(prefix) || !f.getName().endsWith(".bak")) continue;
            Backup b = new Backup();
            b.file = f;
            String s = f.getName().substring(prefix.length()).replace(".bak", "");
            try {
                b.time = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).parse(s).getTime();
            } catch (Exception e) {
                b.time = f.lastModified();
            }
            if (best == null || b.time > best.time) best = b;
        }
        return best;
    }

    static boolean restore(File backup, File target) {
        try {
            copy(backup, target);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static void prune(Context ctx, String path) {
        File[] all = dir(ctx).listFiles();
        if (all == null) return;
        String prefix = key(path) + "-";
        List<File> mine = new ArrayList<File>();
        for (File f : all) if (f.getName().startsWith(prefix)) mine.add(f);
        if (mine.size() <= KEEP) return;
        File[] arr = mine.toArray(new File[0]);
        Arrays.sort(arr, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return Long.compare(a.lastModified(), b.lastModified());
            }
        });
        for (int i = 0; i < arr.length - KEEP; i++) arr[i].delete();
    }

    private static void copy(File src, File dst) throws Exception {
        InputStream in = new FileInputStream(src);
        try {
            OutputStream out = new FileOutputStream(dst);
            try {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                out.flush();
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }
}
