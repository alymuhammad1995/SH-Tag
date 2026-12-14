package com.aly.audiotagger;

import android.app.Activity;
import android.content.Intent;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Browses the phone's folders in a bottom sheet so unindexed files can still be opened. */
final class FolderDialog {

    private final Activity act;
    private final boolean play;
    private final java.util.List<File> audio = new ArrayList<File>();
    private File dir;
    private Sheet.Handle sheet;
    private TextView where;
    private LinearLayout list;

    private FolderDialog(Activity a, File start, boolean play) {
        act = a;
        dir = start;
        this.play = play;
    }

    static void show(Activity a) {
        File start = android.os.Environment.getExternalStorageDirectory();
        if (start == null || !start.exists()) start = new File("/storage/emulated/0");
        new FolderDialog(a, start, false).open();
    }

    /** The same browser, but a tap plays the file: folders the phone never indexed, played. */
    static void showForPlay(Activity a) {
        File start = android.os.Environment.getExternalStorageDirectory();
        if (start == null || !start.exists()) start = new File("/storage/emulated/0");
        new FolderDialog(a, start, true).open();
    }

    private void open() {
        sheet = Sheet.open(act, act.getString(R.string.open_folder));
        where = Fmt.text(act, "", Fmt.T_FOOT, Fmt.MUTED, false);
        where.setMaxLines(1);
        where.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        where.setPadding(0, 0, 0, Fmt.dp(act, 6));
        sheet.body.addView(where);
        list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);
        sheet.body.addView(list);
        sheet.dialog.getWindow().setLayout(WindowManagerMatch(), (int) (act.getResources().getDisplayMetrics().heightPixels * 0.7f));
        scan();
        sheet.dialog.show();
    }

    private static int WindowManagerMatch() { return ViewGroup.LayoutParams.MATCH_PARENT; }

    private void scan() {
        list.removeAllViews();
        where.setText(dir.getAbsolutePath());
        List<File> items = new ArrayList<File>();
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
                if (f.isDirectory() || AudioRepo.isSupported(ext(f))) items.add(f);
            }
        }
        audio.clear();
        for (File f : items) if (!f.isDirectory()) audio.add(f);
        boolean first = true;
        if (dir.getParentFile() != null) {
            addRow(dir.getParentFile(), "..", true, true);
            first = false;
        }
        for (File f : items) addRow(f, f.getName(), f.isDirectory(), false);
        if (items.isEmpty() && dir.getParentFile() == null) {
            list.addView(Fmt.text(act, act.getString(R.string.empty_none), Fmt.T_SUB, Fmt.MUTED, false));
        }
    }

    private void addRow(final File f, String name, final boolean isDir, boolean up) {
        // A vector chevron, not a typed glyph: the text ones mirrored at the wrong moment and
        // sat on a different optical weight than every other chevron in the app.
        View trail;
        if (isDir) {
            android.widget.ImageView chev = new android.widget.ImageView(act);
            chev.setImageResource(up ? R.drawable.ic_arrow_up
                    : LocaleHelper.isRtl(act) ? R.drawable.ic_chevron_left : R.drawable.ic_chevron_right);
            chev.setColorFilter(Fmt.MUTED);
            chev.setLayoutParams(new LinearLayout.LayoutParams(Fmt.dp(act, 20), Fmt.dp(act, 20)));
            trail = chev;
        } else {
            trail = Fmt.text(act, Fmt.size(f.length()), Fmt.T_FOOT, Fmt.MUTED, false);
        }
        LinearLayout row = Sheet.row(act, null, up ? ".." : name, null, trail);
        if (list.getChildCount() > 0) {
            View line = new View(act);
            line.setBackgroundColor(Fmt.LINE);
            list.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        }
        row.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (isDir) {
                    dir = f;
                    scan();
                } else if (play) {
                    sheet.dismiss();
                    java.util.List<String> paths = new java.util.ArrayList<String>();
                    java.util.List<String> titles = new java.util.ArrayList<String>();
                    java.util.List<String> artists = new java.util.ArrayList<String>();
                    int at = 0;
                    for (File a : audio) {
                        paths.add(a.getAbsolutePath());
                        titles.add(a.getName());
                        artists.add("");
                        if (a.getAbsolutePath().equals(f.getAbsolutePath())) at = paths.size() - 1;
                    }
                    PlaybackService.play(act, paths, titles, artists, at);
                    act.startActivity(new Intent(act, PlayerActivity.class));
                } else {
                    sheet.dismiss();
                    Intent i = new Intent(act, EditorActivity.class);
                    i.putExtra("path", f.getAbsolutePath());
                    act.startActivity(i);
                }
            }
        });
        list.addView(row);
    }

    private static String ext(File f) {
        String n = f.getName();
        int i = n.lastIndexOf('.');
        return i < 0 ? "" : n.substring(i + 1).toLowerCase(java.util.Locale.ROOT);
    }
}
