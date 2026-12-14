package com.aly.audiotagger;

import android.content.Context;
import android.net.Uri;

import com.aly.audiotagger.core.Change;
import com.aly.audiotagger.core.TagData;
import com.aly.audiotagger.core.TagEngine;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** Applies one set of values to many files, one file at a time, and says what happened. */
final class BatchRunner {

    static final class ItemResult {
        String path;
        String name;
        boolean ok;
        String error;
        List<Change> changes = new ArrayList<Change>();
        /** Fields that were written and did not read back from the file. */
        List<String> unverified = new ArrayList<String>();
    }

    static final class Summary {
        final List<ItemResult> results = new ArrayList<ItemResult>();
        int ok;
        int failed;
        int unchanged;
        int skipped;
        /** Files whose save could not be proved by reading the tag back. */
        int unverified;
        boolean stopped;
    }

    interface Progress {
        void onFile(int done, int total, String name);
    }

    private BatchRunner() {}

    static Summary run(Context ctx, List<String> paths, TagData template, Progress p) {
        return run(ctx, paths, template, p, null);
    }

    /** Stops before starting the next file when cancel is set; the current file always finishes whole. */
    static Summary run(Context ctx, List<String> paths, TagData template, Progress p, java.util.concurrent.atomic.AtomicBoolean cancel) {
        Summary sum = new Summary();
        int i = 0;
        for (String path : paths) {
            if (cancel != null && cancel.get()) {
                sum.stopped = true;
                sum.skipped = paths.size() - (i);
                break;
            }
            i++;
            ItemResult r = new ItemResult();
            r.path = path;
            r.name = new File(path).getName();
            if (p != null) p.onFile(i, paths.size(), r.name);
            try {
                File f = new File(path);
                if (!f.exists()) throw new Exception(ctx.getString(R.string.file_missing));
                Uri row = FileIo.rowUri(ctx, path);
                boolean direct = FileIo.canWriteByPath(path) && row == null;
                File work = direct ? f : FileIo.copyOut(ctx, path, row);
                BackupStore.save(ctx, f);
                TagEngine.Result res = TagEngine.write(work, template);
                if (!direct) FileIo.copyBack(ctx, work, path, row);
                if (!direct) FileIo.deleteQuiet(work);
                if (row != null && !res.changes.isEmpty()) FileIo.updateRow(ctx, row, res.after);
                if (!res.changes.isEmpty()) MediaRefresh.scan(ctx, path);
                r.changes = res.changes;
                r.unverified = res.unverified;
                r.ok = true;
                if (!res.unverified.isEmpty()) sum.unverified++;
                if (res.changes.isEmpty()) sum.unchanged++; else sum.ok++;
            } catch (Throwable t) {
                r.ok = false;
                r.error = shortError(t);
                sum.failed++;
            }
            sum.results.add(r);
        }
        return sum;
    }

    static String shortError(Throwable t) {
        String m = t.getMessage();
        if (m == null) m = t.getClass().getSimpleName();
        if (m.contains("Permission denied") || m.contains("EACCES")) return "مفيش إذن كتابة في الملف";
        if (m.contains("No Reader") || m.contains("CannotRead")) return "الملف مش مقروء أو صيغته مش مدعومة";
        if (m.contains("space")) return "مفيش مساحة كفاية";
        return m.length() > 120 ? m.substring(0, 120) : m;
    }
}
