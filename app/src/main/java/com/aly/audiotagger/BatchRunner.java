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

    /** What a batch would do, worked out by reading the files before anything is written. */
    static final class Preview {
        int files;
        int changing;
        int already;
        int unreadable;
        final java.util.Map<String, Integer> fields = new java.util.LinkedHashMap<String, Integer>();
        final List<String> lines = new ArrayList<String>();

        String summary(Context ctx) {
            return ctx.getString(R.string.batch_preview_summary, files, changing, already);
        }
    }

    /** Read-only: nothing here writes, so a preview can be shown before he commits. */
    static Preview preview(Context ctx, List<String> paths, TagData template) {
        Preview p = new Preview();
        p.files = paths.size();
        for (String path : paths) {
            try {
                List<String> changed = TagEngine.changedKeys(TagEngine.read(new File(path)), template);
                String name = new File(path).getName();
                if (changed.isEmpty()) {
                    p.already++;
                    continue;
                }
                p.changing++;
                for (String k : changed) {
                    Integer n = p.fields.get(k);
                    p.fields.put(k, n == null ? 1 : n + 1);
                }
                if (p.lines.size() < 40) p.lines.add(name + " — " + join(changed));
            } catch (Throwable t) {
                p.unreadable++;
            }
        }
        return p;
    }

    private static String join(List<String> keys) {
        StringBuilder b = new StringBuilder();
        for (String k : keys) {
            if (b.length() > 0) b.append("، ");
            b.append(k);
        }
        return b.toString();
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
