package com.aly.audiotagger;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Browses the phone's folders so files the media database has not indexed can still be opened. */
final class FolderDialog {

    private static final class Entry {
        File file;
        boolean dir;
    }

    private final Context ctx;
    private final List<Entry> entries = new ArrayList<Entry>();
    private File dir;
    private AlertDialog dialog;
    private ListView list;
    private final Adapter adapter = new Adapter();

    private FolderDialog(Context ctx, File start) {
        this.ctx = ctx;
        this.dir = start;
    }

    static void show(Context ctx) {
        File start = android.os.Environment.getExternalStorageDirectory();
        if (start == null || !start.exists()) start = new File("/storage/emulated/0");
        new FolderDialog(ctx, start).open();
    }

    private void open() {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView where = new TextView(ctx);
        where.setTextSize(12);
        where.setPadding(Fmt.dp(ctx, 18), Fmt.dp(ctx, 10), Fmt.dp(ctx, 18), Fmt.dp(ctx, 6));
        where.setTextColor(Fmt.MUTED);
        where.setMaxLines(1);
        where.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        box.addView(where);
        list = new ListView(ctx);
        list.setDivider(null);
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                Entry e = entries.get(pos);
                if (e.dir) {
                    dir = e.file;
                    scan();
                } else {
                    dialog.dismiss();
                    Intent i = new Intent(ctx, EditorActivity.class);
                    i.putExtra("path", e.file.getAbsolutePath());
                    ctx.startActivity(i);
                }
            }
        });
        box.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(ctx, 380)));
        dialog = new AlertDialog.Builder(ctx)
                .setTitle(ctx.getString(R.string.open_folder))
                .setView(box)
                .setNegativeButton(ctx.getString(R.string.cancel), (DialogInterface.OnClickListener) null)
                .create();
        dialog.show();
        this.where = where;
        scan();
    }

    private TextView where;

    private void scan() {
        entries.clear();
        File[] all = dir.listFiles();
        if (all != null) {
            Arrays.sort(all, new Comparator<File>() {
                public int compare(File a, File b) {
                    if (a.isDirectory() != b.isDirectory()) return a.isDirectory() ? -1 : 1;
                    return a.getName().compareToIgnoreCase(b.getName());
                }
            });
            for (File f : all) {
                if (f.getName().startsWith(".")) continue;
                if (f.isDirectory()) {
                    Entry e = new Entry();
                    e.file = f;
                    e.dir = true;
                    entries.add(e);
                } else if (AudioRepo.isSupported(ext(f))) {
                    Entry e = new Entry();
                    e.file = f;
                    e.dir = false;
                    entries.add(e);
                }
            }
        }
        if (dir.getParentFile() != null) {
            Entry up = new Entry();
            up.file = dir.getParentFile();
            up.dir = true;
            entries.add(0, up);
        }
        if (where != null) where.setText(dir.getAbsolutePath());
        adapter.notifyDataSetChanged();
    }

    private static String ext(File f) {
        String n = f.getName();
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1).toLowerCase(java.util.Locale.ROOT);
    }

    private final class Adapter extends BaseAdapter {
        public int getCount() { return entries.size(); }
        public Object getItem(int i) { return entries.get(i); }
        public long getItemId(int i) { return i; }

        public View getView(int pos, View reuse, ViewGroup parent) {
            Entry e = entries.get(pos);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(Fmt.dp(ctx, 18), Fmt.dp(ctx, 10), Fmt.dp(ctx, 18), Fmt.dp(ctx, 10));
            TextView name = Fmt.text(ctx, e.dir ? e.file.getName() + "/" : e.file.getName(), 14,
                    e.dir ? Fmt.PRIMARY : Fmt.TEXT, e.dir);
            name.setMaxLines(1);
            name.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (!e.dir) {
                TextView size = Fmt.text(ctx, Fmt.size(e.file.length()), 11, Fmt.MUTED, false);
                row.addView(size);
            }
            return row;
        }
    }
}
