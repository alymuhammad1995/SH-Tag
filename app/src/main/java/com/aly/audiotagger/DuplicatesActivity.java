package com.aly.audiotagger;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.aly.audiotagger.core.Dupes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Files that look like the same recording, side by side, with the path and the size of each copy
 * in front of him before anything is deleted. Deleting goes through the system's own request and
 * names the file; nothing here removes a file on a single tap.
 */
public class DuplicatesActivity extends Activity {

    private LinearLayout body;
    private TextView status;
    private final List<List<AudioRepo.Item>> groups = new ArrayList<List<AudioRepo.Item>>();

    private String s(int id) {
        return getString(id);
    }

    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Prefs.applyTheme(this);
        Fmt.SCALE = Prefs.textScale(this);
        Fmt.statusBar(this);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.setLayoutDirection(LocaleHelper.direction(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 6), Fmt.dp(this, 12), Fmt.dp(this, 6));
        android.widget.ImageView back = new android.widget.ImageView(this);
        back.setImageResource(LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_right : R.drawable.ic_chevron_left);
        back.setColorFilter(Fmt.PRIMARY);
        back.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        Fmt.pressable(back);
        bar.addView(back, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));
        TextView title = Fmt.text(this, s(R.string.duplicates_title), 20, Fmt.TEXT, true);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tp.setMarginStart(Fmt.dp(this, 6));
        bar.addView(title, tp);
        root.addView(bar);

        ScrollView sc = new ScrollView(this);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 6), Fmt.dp(this, 16), Fmt.dp(this, 28));
        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
        Fmt.edgeToEdge(this, root);

        status = Fmt.text(this, s(R.string.duplicates_scanning), Fmt.T_SUB, Fmt.MUTED, false);
        body.addView(status);
        scan();
    }

    private void scan() {
        new Thread(new Runnable() {
            public void run() {
                final List<AudioRepo.Item> all = AudioRepo.load(DuplicatesActivity.this);
                runOnUiThread(new Runnable() {
                    public void run() {
                        build(all);
                    }
                });
            }
        }).start();
    }

    /** Groups by the tag name first, then merges any group that shares a size and duration. */
    private void build(List<AudioRepo.Item> all) {
        groups.clear();
        body.removeAllViews();
        Map<String, List<AudioRepo.Item>> byName = new LinkedHashMap<String, List<AudioRepo.Item>>();
        Map<String, List<AudioRepo.Item>> byFile = new LinkedHashMap<String, List<AudioRepo.Item>>();
        for (AudioRepo.Item it : all) {
            String nk = Dupes.titleArtistKey(it.title, it.artist);
            String fk = Dupes.fileKey(it.size, it.duration);
            List<AudioRepo.Item> g = byName.get(nk);
            if (g == null) g = byFile.get(fk);
            if (g == null) {
                g = new ArrayList<AudioRepo.Item>();
                byName.put(nk, g);
            }
            g.add(it);
            byFile.put(fk, g);
            byName.put(nk, g);
        }
        for (List<AudioRepo.Item> g : new java.util.LinkedHashSet<List<AudioRepo.Item>>(byName.values())) {
            if (g.size() > 1) groups.add(g);
        }
        if (groups.isEmpty()) {
            TextView none = Fmt.text(this, s(R.string.duplicates_none), Fmt.T_SUB, Fmt.MUTED, false);
            none.setPadding(0, Fmt.dp(this, 10), 0, 0);
            body.addView(none);
            return;
        }
        TextView head = Fmt.text(this, getResources().getQuantityString(R.plurals.duplicates_found, groups.size(), groups.size()),
                Fmt.T_SUB, Fmt.TEXT, true);
        head.setPadding(0, 0, 0, Fmt.dp(this, 6));
        body.addView(head);
        for (final List<AudioRepo.Item> g : groups) body.addView(groupCard(g));
    }

    private View groupCard(final List<AudioRepo.Item> g) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(Fmt.round(Fmt.CARD, 14, this));
        card.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 10), Fmt.dp(this, 14), Fmt.dp(this, 10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Fmt.dp(this, 12);
        card.setLayoutParams(lp);

        AudioRepo.Item first = g.get(0);
        String name = first.title == null || first.title.length() == 0 ? first.path : first.title;
        card.addView(Fmt.text(this, name, 16, Fmt.TEXT, true));
        if (first.artist != null && first.artist.length() > 0) {
            TextView a = Fmt.text(this, first.artist, 13, Fmt.MUTED, false);
            a.setPadding(0, Fmt.dp(this, 2), 0, Fmt.dp(this, 6));
            card.addView(a);
        }
        for (final AudioRepo.Item it : g) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(0, Fmt.dp(this, 8), 0, Fmt.dp(this, 8));
            TextView path = Fmt.text(this, it.path, 12, Fmt.TEXT, false);
            path.setMaxLines(2);
            path.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
            row.addView(path);
            TextView meta = Fmt.text(this, Fmt.size(it.size) + " \u2022 " + (it.duration / 1000) + "s", 12, Fmt.MUTED, false);
            meta.setPadding(0, Fmt.dp(this, 2), 0, 0);
            row.addView(meta);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { confirmDelete(it); }
            });
            Fmt.pressable(row);
            card.addView(row);
        }
        return card;
    }

    /** Names the exact file, then hands the decision to the system's own delete request. */
    private void confirmDelete(final AudioRepo.Item it) {
        final Sheet.Handle h = Sheet.open(this, s(R.string.duplicates_delete_title));
        TextView path = Fmt.text(this, it.path, Fmt.T_FOOT, Fmt.MUTED, false);
        path.setPadding(0, 0, 0, Fmt.dp(this, 6));
        h.body.addView(path);
        h.body.addView(Fmt.text(this, Fmt.size(it.size) + " \u2022 " + (it.duration / 1000) + "s", Fmt.T_FOOT, Fmt.MUTED, false));
        h.body.addView(Sheet.action(this, s(R.string.duplicates_delete_confirm), true, new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                delete(it);
            }
        }));
        h.body.addView(Sheet.action(this, s(R.string.cancel), false, new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); }
        }));
        h.dialog.show();
    }

    private void delete(AudioRepo.Item it) {
        try {
            Uri row = FileIo.rowUri(this, it.path);
            if (row == null) throw new Exception(s(R.string.duplicates_no_row));
            if (Build.VERSION.SDK_INT >= 30) {
                // The system asks him too, and shows the file it is about to remove.
                android.app.PendingIntent pi = MediaStore.createDeleteRequest(getContentResolver(),
                        java.util.Collections.singletonList(row));
                startIntentSenderForResult(pi.getIntentSender(), 81, null, 0, 0, 0);
            } else {
                getContentResolver().delete(row, null, null);
                rescan();
            }
        } catch (Throwable t) {
            Sheet.message(this, s(R.string.duplicates_delete_title), String.valueOf(t.getMessage()));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 81) {
            if (res == RESULT_OK) rescan();
            else android.widget.Toast.makeText(this, s(R.string.duplicates_not_deleted), android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void rescan() {
        body.removeAllViews();
        status = Fmt.text(this, s(R.string.duplicates_scanning), Fmt.T_SUB, Fmt.MUTED, false);
        body.addView(status);
        scan();
    }
}
