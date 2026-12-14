package com.aly.audiotagger;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.aly.audiotagger.core.TagData;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public class MainActivity extends Activity {

    private static final int TAB_SONGS = 0, TAB_BATCH = 1, TAB_SETTINGS = 2;
    private int tab = TAB_SONGS;

    private FrameLayout content;
    private final TextView[] tabButtons = new TextView[3];

    // songs tab
    private ListView list;
    private EditText search;
    private TextView count;
    private LinearLayout emptyBox;
    private LinearLayout permCard, selectionBar;
    private TextView permTitle, permBody, selCount;
    private Button permButton;
    private final List<AudioRepo.Item> all = new ArrayList<AudioRepo.Item>();
    private final List<AudioRepo.Item> shown = new ArrayList<AudioRepo.Item>();
    private final Set<String> selected = new LinkedHashSet<String>();
    private boolean selecting;
    private Adapter adapter;

    // batch tab
    private EditText bArtist, bAlbum, bAlbumArtist, bGenre, bYear;
    private ImageView bCover;
    private TextView bCoverHint, bStatus, bCount, bResultText, bResultDetail;
    private LinearLayout bResultCard;
    private byte[] bCoverBytes;
    private String bCoverMime;
    private boolean bRemoveCover;

    // settings tab
    private LinearLayout exList;
    private TextView minSizeInfo;
    private TextView minSizeHint;
    private View sizeStepRow;
    private String quickFilter = "all";
    private final java.util.Map<String, TextView> chips = new java.util.HashMap<String, TextView>();
    private int hiddenBySize;


    @Override
    protected void attachBaseContext(android.content.Context base) {
        super.attachBaseContext(LocaleHelper.wrap(base));
    }

    private String s(int id) {
        return getString(id);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        Prefs.applyTheme(this);
        Fmt.statusBar(this);
        setContentView(buildShell());
        showTab(TAB_SONGS);
        requestIfNeeded();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updatePermCard();
        if (hasRead()) load();
        if (tab == TAB_SETTINGS) refreshExclusions();
    }

    // ------------------------------------------------------------ shell

    private View buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.setLayoutDirection(LocaleHelper.direction(this));

        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setBackgroundColor(Fmt.CARD);
        bar.setPadding(Fmt.dp(this, 6), Fmt.dp(this, 6), Fmt.dp(this, 6), Fmt.dp(this, 8));
        String[] labels = {s(R.string.tab_songs), s(R.string.tab_batch), s(R.string.tab_settings)};
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            TextView t = Fmt.text(this, labels[i], 11, Fmt.MUTED, false);
            t.setGravity(Gravity.CENTER);
            t.setPadding(0, Fmt.dp(this, 6), 0, Fmt.dp(this, 4));
            int[] icons = {R.drawable.ic_tab_songs, R.drawable.ic_tab_batch, R.drawable.ic_tab_settings};
            android.graphics.drawable.Drawable ic = getResources().getDrawable(icons[i]).mutate();
            t.setCompoundDrawablesWithIntrinsicBounds(null, ic, null, null);
            t.setCompoundDrawablePadding(Fmt.dp(this, 2));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { showTab(idx); }
            });
            bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            tabButtons[i] = t;
        }
        View hair = new View(this);
        hair.setBackgroundColor(Fmt.LINE);
        root.addView(hair, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        root.addView(bar);
        root.setFocusableInTouchMode(true);
        root.requestFocus();
        return root;
    }

    private void showTab(int idx) {
        tab = idx;
        for (int i = 0; i < 3; i++) {
            boolean on = i == idx;
            int col = on ? Fmt.PRIMARY : Fmt.MUTED;
            tabButtons[i].setTextColor(col);
            tabButtons[i].setBackground(null);
            for (android.graphics.drawable.Drawable d : tabButtons[i].getCompoundDrawables()) {
                if (d != null) d.setTint(col);
            }
        }
        content.removeAllViews();
        View v;
        if (idx == TAB_SONGS) v = buildSongsTab();
        else if (idx == TAB_BATCH) v = buildBatchTab();
        else v = buildSettingsTab();
        content.addView(v, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        if (idx == TAB_SONGS) {
            updatePermCard();
            if (hasRead()) load();
        }
        if (idx == TAB_BATCH) refreshBatchCount();
        if (idx == TAB_SETTINGS) refreshExclusions();
    }

    private LinearLayout header(String title, String sub) {
        LinearLayout h = new LinearLayout(this);
        h.setOrientation(LinearLayout.VERTICAL);
        h.setBackgroundColor(Fmt.BG);
        int p = Fmt.dp(this, 20);
        h.setPadding(p, Fmt.dp(this, 18), p, Fmt.dp(this, 16));
        TextView t = Fmt.text(this, title, 34, Fmt.TEXT, true);
        t.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
        h.addView(t);
        TextView s = Fmt.text(this, sub, 15, Fmt.MUTED, false);
        s.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
        s.setPadding(0, Fmt.dp(this, 6), 0, 0);
        s.setMaxLines(2);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        h.addView(s);
        return h;
    }

    /** Quiet top bar: app name on the leading edge, search and sort on the trailing edge. */
    private LinearLayout topBar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Fmt.BG);
        int p = Fmt.dp(this, 16);
        bar.setPadding(p, Fmt.dp(this, 14), p, Fmt.dp(this, 14));
        TextView title = Fmt.text(this, s(R.string.app_name), 34, Fmt.TEXT, true);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        bar.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        android.widget.ImageButton searchBtn = new android.widget.ImageButton(this);
        searchBtn.setImageResource(R.drawable.ic_search);
        searchBtn.setColorFilter(Fmt.PRIMARY);
        searchBtn.setBackgroundColor(0x00000000);
        searchBtn.setPadding(Fmt.dp(this, 8), Fmt.dp(this, 8), Fmt.dp(this, 8), Fmt.dp(this, 8));
        searchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (search == null) return;
                boolean show = search.getVisibility() != View.VISIBLE;
                search.setVisibility(show ? View.VISIBLE : View.GONE);
                Prefs.setShowSearch(MainActivity.this, show);
                if (!show) { search.setText(""); }
                else search.requestFocus();
            }
        });
        bar.addView(searchBtn, new LinearLayout.LayoutParams(Fmt.dp(this, 40), Fmt.dp(this, 40)));
        android.widget.ImageButton sortBtn = new android.widget.ImageButton(this);
        sortBtn.setImageResource(R.drawable.ic_sort);
        sortBtn.setColorFilter(Fmt.PRIMARY);
        sortBtn.setBackgroundColor(0x00000000);
        sortBtn.setPadding(Fmt.dp(this, 8), Fmt.dp(this, 8), Fmt.dp(this, 8), Fmt.dp(this, 8));
        sortBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickSort(); }
        });
        bar.addView(sortBtn, new LinearLayout.LayoutParams(Fmt.dp(this, 40), Fmt.dp(this, 40)));
        return bar;
    }

    // ------------------------------------------------------------ songs tab

    private View buildSongsTab() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.addView(topBar());

        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = Fmt.dp(this, 18);
        body.setPadding(p, Fmt.dp(this, 12), p, 0);
        root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        permCard = new LinearLayout(this);
        permCard.setOrientation(LinearLayout.VERTICAL);
        permCard.setBackground(Fmt.round(Fmt.CARD, 12, this));
        permCard.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16));
        permTitle = Fmt.text(this, "", 17, Fmt.TEXT, true);
        permCard.addView(permTitle);
        permBody = Fmt.text(this, "", 13, Fmt.MUTED, false);
        permBody.setPadding(0, Fmt.dp(this, 6), 0, Fmt.dp(this, 12));
        permCard.addView(permBody);
        permButton = new Button(this);
        permButton.setAllCaps(false);
        permButton.setTextSize(15);
        permButton.setTextColor(0xFFFFFFFF);
        permButton.setBackground(Fmt.round(Fmt.PRIMARY, 12, this));
        permButton.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { requestIfNeeded(); }
        });
        permCard.addView(permButton);
        permCard.setVisibility(View.GONE);
        body.addView(permCard);

        {
            search = new EditText(this);
            search.setHint(s(R.string.search_hint));
            search.setTextSize(15);
            search.setSingleLine(true);
            search.setTextColor(Fmt.TEXT);
            search.setHintTextColor(Fmt.MUTED);
            search.setBackground(Fmt.roundStroke(Fmt.CARD, 12, Fmt.LINE, 1, this));
            search.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 10), Fmt.dp(this, 14), Fmt.dp(this, 10));
            search.addTextChangedListener(new TextWatcher() {
                public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
                public void onTextChanged(CharSequence s, int a, int b, int c) { filter(s.toString()); }
                public void afterTextChanged(Editable s) {}
            });
            body.addView(search);
            search.setVisibility(Prefs.showSearch(this) ? View.VISIBLE : View.GONE);
        }

        selectionBar = new LinearLayout(this);
        selectionBar.setOrientation(LinearLayout.HORIZONTAL);
        selectionBar.setGravity(Gravity.CENTER_VERTICAL);
        selectionBar.setBackgroundColor(Fmt.CARD);
        selectionBar.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 10), Fmt.dp(this, 14), Fmt.dp(this, 10));
        selCount = Fmt.text(this, "", 13, Fmt.TEXT, true);
        selectionBar.addView(selCount, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView batchBtn = Fmt.text(this, s(R.string.batch_edit), 13, 0xFFFFFFFF, true);
        batchBtn.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 8), Fmt.dp(this, 14), Fmt.dp(this, 8));
        batchBtn.setBackground(Fmt.round(Fmt.PRIMARY, 10, this));
        batchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showTab(1); }
        });
        LinearLayout.LayoutParams bbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bbp.setMarginEnd(Fmt.dp(this, 8));
        selectionBar.addView(batchBtn, bbp);
        TextView excl = Fmt.text(this, s(R.string.exclude), 13, Fmt.MUTED, false);
        excl.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 8), Fmt.dp(this, 10), Fmt.dp(this, 8));
        excl.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { excludeSelected(); }
        });
        selectionBar.addView(excl);
        TextView cancel = Fmt.text(this, s(R.string.cancel), 13, Fmt.MUTED, false);
        cancel.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 8), Fmt.dp(this, 4), Fmt.dp(this, 8));
        cancel.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { clearSelection(); }
        });
        selectionBar.addView(cancel);
        selectionBar.setVisibility(View.GONE);
        root.addView(selectionBar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout chipRow = new LinearLayout(this);
        chipRow.setOrientation(LinearLayout.HORIZONTAL);
        chipRow.setBackground(Fmt.round(Fmt.SOFT, 9, this));
        chipRow.setPadding(Fmt.dp(this, 2), Fmt.dp(this, 2), Fmt.dp(this, 2), Fmt.dp(this, 2));
        String[][] chipDefs = {{"all", "filter_all"}, {"cover", "filter_no_cover"}, {"title", "filter_no_title"}, {"artist", "filter_no_artist"}};
        for (final String[] cd : chipDefs) {
            TextView chip = Fmt.text(this, "", 13, Fmt.MUTED, false);
            chip.setPadding(Fmt.dp(this, 4), Fmt.dp(this, 7), Fmt.dp(this, 4), Fmt.dp(this, 7));
            chip.setGravity(Gravity.CENTER);
            chip.setSingleLine(true);
            chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
            chip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { quickFilter = cd[0]; filter(search == null ? "" : search.getText().toString()); }
            });
            chips.put(cd[0], chip);
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            chipRow.addView(chip, clp);
        }
        LinearLayout.LayoutParams csp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        csp.topMargin = Fmt.dp(this, 10);
        body.addView(chipRow, csp);

        LinearLayout countRow = new LinearLayout(this);
        countRow.setOrientation(LinearLayout.HORIZONTAL);
        countRow.setGravity(Gravity.CENTER_VERTICAL);
        count = Fmt.text(this, "", 13, Fmt.MUTED, false);
        countRow.addView(count, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView selBtn = Fmt.text(this, s(R.string.select), 13, Fmt.PRIMARY, true);
        selBtn.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 6), Fmt.dp(this, 4), Fmt.dp(this, 6));
        selBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                selecting = !selecting;
                if (!selecting) selected.clear();
                refreshSelection();
            }
        });
        countRow.addView(selBtn);
        LinearLayout.LayoutParams crp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        crp.topMargin = Fmt.dp(this, 8);
        body.addView(countRow, crp);

        emptyBox = new LinearLayout(this);
        emptyBox.setOrientation(LinearLayout.VERTICAL);
        emptyBox.setGravity(Gravity.CENTER);
        emptyBox.setPadding(0, Fmt.dp(this, 48), 0, 0);
        android.widget.ImageView emptyIcon = new android.widget.ImageView(this);
        emptyIcon.setImageResource(R.drawable.ic_note);
        emptyIcon.setColorFilter(Fmt.MUTED);
        LinearLayout.LayoutParams eip = new LinearLayout.LayoutParams(Fmt.dp(this, 56), Fmt.dp(this, 56));
        emptyBox.addView(emptyIcon, eip);
        TextView emptyText = Fmt.text(this, s(R.string.empty_none), 15, Fmt.TEXT, true);
        emptyText.setGravity(Gravity.CENTER);
        emptyText.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 14));
        emptyBox.addView(emptyText);
        TextView emptyBtn = Fmt.text(this, s(R.string.open_folder), 13, 0xFFFFFFFF, true);
        emptyBtn.setGravity(Gravity.CENTER);
        emptyBtn.setPadding(Fmt.dp(this, 20), Fmt.dp(this, 10), Fmt.dp(this, 20), Fmt.dp(this, 10));
        emptyBtn.setBackground(Fmt.round(Fmt.PRIMARY, 12, this));
        emptyBtn.setText(s(R.string.open_folder));
        emptyBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { FolderDialog.show(MainActivity.this); }
        });
        emptyBox.addView(emptyBtn);
        emptyBox.setVisibility(View.GONE);
        body.addView(emptyBox);

        list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        list.setBackground(Fmt.round(Fmt.CARD, 12, this));
        list.setClipToOutline(true);
        list.setOutlineProvider(android.view.ViewOutlineProvider.BACKGROUND);
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        adapter = new Adapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                AudioRepo.Item it = shown.get(pos);
                if (selecting || !selected.isEmpty()) { toggle(it.path); return; }
                Intent i = new Intent(MainActivity.this, EditorActivity.class);
                i.putExtra("path", it.path);
                startActivity(i);
            }
        });
        list.setOnItemLongClickListener(new AdapterView.OnItemLongClickListener() {
            public boolean onItemLongClick(AdapterView<?> parent, View view, int pos, long id) {
                toggle(shown.get(pos).path);
                return true;
            }
        });
        body.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        refreshSelection();
        return root;
    }

    private class Adapter extends BaseAdapter {
        public int getCount() { return shown.size(); }
        public Object getItem(int i) { return shown.get(i); }
        public long getItemId(int i) { return shown.get(i).id; }

        public View getView(int pos, View reuse, ViewGroup parent) {
            AudioRepo.Item it = shown.get(pos);
            LinearLayout outer = new LinearLayout(MainActivity.this);
            outer.setOrientation(LinearLayout.VERTICAL);
            outer.setBackgroundColor(Fmt.CARD);

            LinearLayout row = new LinearLayout(MainActivity.this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int pad = Fmt.dp(MainActivity.this, 14);
            row.setPadding(pad, Fmt.dp(MainActivity.this, 10), pad, Fmt.dp(MainActivity.this, 10));

            int side = Fmt.dp(MainActivity.this, 46);
            android.widget.ImageView thumb = new android.widget.ImageView(MainActivity.this);
            thumb.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            thumb.setBackground(Fmt.round(Fmt.CHIP, 8, MainActivity.this));
            LinearLayout.LayoutParams thp = new LinearLayout.LayoutParams(side, side);
            thp.setMarginEnd(Fmt.dp(MainActivity.this, 12));
            row.addView(thumb, thp);
            if (it.hasCover) Thumbs.load(it, thumb, side);
            else { thumb.setImageResource(R.drawable.ic_note); thumb.setColorFilter(Fmt.MUTED); thumb.setPadding(Fmt.dp(MainActivity.this, 11), Fmt.dp(MainActivity.this, 11), Fmt.dp(MainActivity.this, 11), Fmt.dp(MainActivity.this, 11)); }

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView t = Fmt.text(MainActivity.this, it.title, 15, Fmt.TEXT, true);
            t.setMaxLines(1);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            col.addView(t);
            String sub = it.artist.length() > 0 ? it.artist : s(R.string.unknown_artist);
            if (it.album.length() > 0) sub += " • " + it.album;
            TextView s = Fmt.text(MainActivity.this, sub, 13, Fmt.MUTED, false);
            s.setMaxLines(1);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            s.setPadding(0, Fmt.dp(MainActivity.this, 2), 0, 0);
            col.addView(s);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            if (selected.contains(it.path)) {
                TextView tick = Fmt.text(MainActivity.this, "✓", 13, 0xFFFFFFFF, true);
                tick.setGravity(Gravity.CENTER);
                tick.setBackground(Fmt.round(Fmt.PRIMARY, 9, MainActivity.this));
                LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(Fmt.dp(MainActivity.this, 20), Fmt.dp(MainActivity.this, 20));
                tp.setMarginEnd(Fmt.dp(MainActivity.this, 8));
                row.addView(tick, tp);
            }
            TextView chip = Fmt.text(MainActivity.this, it.ext().toUpperCase(Locale.ROOT), 11, Fmt.MUTED, true);
            chip.setBackground(Fmt.round(Fmt.SOFT, 7, MainActivity.this));
            chip.setPadding(Fmt.dp(MainActivity.this, 7), Fmt.dp(MainActivity.this, 3),
                    Fmt.dp(MainActivity.this, 7), Fmt.dp(MainActivity.this, 3));
            row.addView(chip);
            TextView chev = Fmt.text(MainActivity.this, LocaleHelper.isRtl(MainActivity.this) ? "‹" : "›", 22, Fmt.MUTED, false);
            chev.setPadding(Fmt.dp(MainActivity.this, 8), 0, 0, 0);
            row.addView(chev);

            outer.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            View line = new View(MainActivity.this);
            line.setBackgroundColor(Fmt.LINE);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
            lp.setMarginStart(pad + side + Fmt.dp(MainActivity.this, 12));
            lp.setMarginEnd(0);
            outer.addView(line, lp);
            return outer;
        }
    }

    // ------------------------------------------------------------ selection

    private void toggle(String path) {
        if (selected.contains(path)) selected.remove(path);
        else selected.add(path);
        refreshSelection();
        refreshBatchCount();
    }

    private void clearSelection() {
        if (bResultCard != null) bResultCard.setVisibility(View.GONE);
        selecting = false;
        selected.clear();
        refreshSelection();
        refreshBatchCount();
    }

    private void refreshSelection() {
        if (selectionBar == null) return;
        selectionBar.setVisibility(selected.isEmpty() ? View.GONE : View.VISIBLE);
        if (!selected.isEmpty()) selCount.setText(getString(R.string.selected_count, selected.size()));
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    private void excludeSelected() {
        if (selected.isEmpty()) return;
        Set<String> ex = Prefs.excludedFiles(this);
        ex.addAll(selected);
        Prefs.setExcludedFiles(this, ex);
        int n = selected.size();
        clearSelection();
        load();
        Toast.makeText(this, getString(R.string.excluded_toast, n), Toast.LENGTH_LONG).show();
    }

    // ------------------------------------------------------------ batch tab

    private View buildBatchTab() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.addView(header(s(R.string.tab_batch), s(R.string.batch_sub)));

        ScrollView sc = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = Fmt.dp(this, 18);
        body.setPadding(p, Fmt.dp(this, 12), p, Fmt.dp(this, 20));

        bCount = Fmt.text(this, "", 13, Fmt.PRIMARY, true);
        bCount.setPadding(0, 0, 0, Fmt.dp(this, 8));
        body.addView(bCount);

        LinearLayout coverCard = new LinearLayout(this);
        coverCard.setOrientation(LinearLayout.VERTICAL);
        coverCard.setGravity(Gravity.CENTER_HORIZONTAL);
        coverCard.setBackground(Fmt.round(Fmt.CARD, 12, this));
        coverCard.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16));
        bCover = new ImageView(this);
        bCover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bCover.setBackground(Fmt.round(Fmt.SOFT, 12, this));
        coverCard.addView(bCover, new LinearLayout.LayoutParams(Fmt.dp(this, 110), Fmt.dp(this, 110)));
        bCoverHint = Fmt.text(this, s(R.string.cover_keep), 13, Fmt.MUTED, false);
        bCoverHint.setPadding(0, Fmt.dp(this, 8), 0, 0);
        coverCard.addView(bCoverHint);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER);
        Button pick = smallButton(s(R.string.cover_all), true);
        pick.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickBatchCover(); }
        });
        Button none = smallButton(s(R.string.cover_none), false);
        none.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                bCoverBytes = null;
                bRemoveCover = true;
                bCover.setImageDrawable(null);
                bCover.setBackground(Fmt.round(Fmt.SOFT, 12, MainActivity.this));
                bCoverHint.setText(s(R.string.cover_all_remove));
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.leftMargin = Fmt.dp(this, 8);
        bp.rightMargin = Fmt.dp(this, 8);
        bp.topMargin = Fmt.dp(this, 10);
        row.addView(pick, bp);
        row.addView(none, bp);
        coverCard.addView(row);
        body.addView(coverCard);

        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setBackground(Fmt.round(Fmt.CARD, 12, this));
        fields.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 8), Fmt.dp(this, 16), Fmt.dp(this, 12));
        bArtist = addField(fields, s(R.string.field_artist));
        bAlbum = addField(fields, s(R.string.field_album));
        bAlbumArtist = addField(fields, s(R.string.field_album_artist));
        bGenre = addField(fields, s(R.string.field_genre));
        bYear = addField(fields, s(R.string.field_year));
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.topMargin = Fmt.dp(this, 12);
        body.addView(fields, fp);

        bStatus = Fmt.text(this, "", 13, Fmt.MUTED, false);
        bStatus.setPadding(Fmt.dp(this, 4), Fmt.dp(this, 10), Fmt.dp(this, 4), 0);
        body.addView(bStatus);

        Button apply = new Button(this);
        apply.setAllCaps(false);
        apply.setTextSize(16);
        apply.setText(s(R.string.apply_selected));
        apply.setTextColor(0xFFFFFFFF);
        apply.setBackground(Fmt.round(Fmt.PRIMARY, 14, this));
        apply.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
        apply.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { runBatch(); }
        });
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ap.topMargin = Fmt.dp(this, 12);
        body.addView(apply, ap);

        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        bResultCard = new LinearLayout(this);
        bResultCard.setOrientation(LinearLayout.VERTICAL);
        bResultCard.setBackgroundColor(Fmt.CARD);
        bResultCard.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 12), Fmt.dp(this, 16), Fmt.dp(this, 12));
        bResultText = Fmt.text(this, "", 13, Fmt.TEXT, true);
        bResultCard.addView(bResultText);
        bResultDetail = Fmt.text(this, "", 13, Fmt.MUTED, false);
        bResultDetail.setPadding(0, Fmt.dp(this, 6), 0, 0);
        bResultDetail.setVisibility(View.GONE);
        bResultCard.addView(bResultDetail);
        final TextView detailsToggle = Fmt.text(this, s(R.string.batch_details), 13, Fmt.PRIMARY, true);
        detailsToggle.setPadding(0, Fmt.dp(this, 8), 0, 0);
        detailsToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean show = bResultDetail.getVisibility() != View.VISIBLE;
                bResultDetail.setVisibility(show ? View.VISIBLE : View.GONE);
                detailsToggle.setText(show ? s(R.string.batch_hide_details) : s(R.string.batch_details));
            }
        });
        bResultCard.addView(detailsToggle);
        bResultCard.setVisibility(View.GONE);
        root.addView(bResultCard, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        refreshBatchCount();
        return root;
    }

    private void refreshBatchCount() {
        if (bCount == null) return;
        if (selected.isEmpty()) {
            bCount.setText(s(R.string.batch_none));
        } else {
            bCount.setText(getString(R.string.batch_count, selected.size()));
        }
    }

    private void pickBatchCover() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, 51);
        } catch (Throwable t) {
            Toast.makeText(this, s(R.string.no_image_picker), Toast.LENGTH_SHORT).show();
        }
    }

    private void runBatch() {
        if (selected.isEmpty()) {
            Toast.makeText(this, s(R.string.pick_files_first), Toast.LENGTH_SHORT).show();
            return;
        }
        final TagData t = new TagData();
        t.partial = true;
        t.artist = bArtist.getText().toString();
        t.album = bAlbum.getText().toString();
        t.albumArtist = bAlbumArtist.getText().toString();
        t.genre = bGenre.getText().toString();
        t.year = bYear.getText().toString();
        t.cover = bCoverBytes;
        t.coverMime = bCoverMime;
        t.removeCover = bRemoveCover;
        if (t.artist.trim().isEmpty() && t.album.trim().isEmpty() && t.albumArtist.trim().isEmpty()
                && t.genre.trim().isEmpty() && t.year.trim().isEmpty() && t.cover == null && !t.removeCover) {
            Toast.makeText(this, s(R.string.fill_something), Toast.LENGTH_SHORT).show();
            return;
        }
        bStatus.setText(s(R.string.batch_working));
        final List<String> paths = new ArrayList<String>(selected);
        new Thread(new Runnable() {
            public void run() {
                final BatchRunner.Summary s = BatchRunner.run(MainActivity.this, paths, t, new BatchRunner.Progress() {
                    public void onFile(final int done, final int total, final String name) {
                        runOnUiThread(new Runnable() {
                            public void run() { bStatus.setText(getString(R.string.working_file, done, total, name)); }
                        });
                    }
                });
                runOnUiThread(new Runnable() {
                    public void run() {
                        bStatus.setText(getString(R.string.batch_done_status, s.ok, s.results.size()));
                        showBatchSummary(s);
                        clearSelection();
                        load();
                    }
                });
            }
        }).start();
    }

    private void showBatchSummary(BatchRunner.Summary s) {
        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.batch_result_head, s.ok));
        if (s.unchanged > 0) sb.append(getString(R.string.batch_result_unchanged, s.unchanged));
        if (s.failed > 0) sb.append(getString(R.string.batch_result_failed, s.failed));
        sb.append(getString(R.string.batch_result_of, s.results.size()));
        for (BatchRunner.ItemResult r : s.results) {
            if (r.ok && !r.changes.isEmpty()) sb.append("\n✓ ").append(r.name).append(" — ").append(getString(R.string.batch_fields_changed, r.changes.size()));
        }
        for (BatchRunner.ItemResult r : s.results) {
            if (!r.ok) sb.append("\n✕ ").append(r.name).append(" — ").append(r.error);
        }
        if (bResultCard == null) return;
        bResultText.setText(getString(R.string.batch_result_head, s.ok).replace("\n", " ").trim());
        StringBuilder detail = new StringBuilder();
        for (BatchRunner.ItemResult r : s.results) {
            if (r.ok && !r.changes.isEmpty()) detail.append("✓ ").append(r.name).append(" — ").append(getString(R.string.batch_fields_changed, r.changes.size())).append("\n");
        }
        for (BatchRunner.ItemResult r : s.results) {
            if (!r.ok) detail.append("✕ ").append(r.name).append(" — ").append(r.error).append("\n");
        }
        bResultDetail.setText(detail.toString().trim());
        bResultCard.setVisibility(View.VISIBLE);
    }

    // ------------------------------------------------------------ settings tab

    private View buildSettingsTab() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.addView(header(s(R.string.tab_settings), s(R.string.settings_sub)));

        ScrollView sc = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        int p = Fmt.dp(this, 18);
        body.setPadding(p, Fmt.dp(this, 12), p, Fmt.dp(this, 20));

        // appearance
        LinearLayout appear = card();
        appear.addView(Fmt.text(this, s(R.string.appearance), 15, Fmt.TEXT, true));
        LinearLayout themeRow = new LinearLayout(this);
        themeRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tp.topMargin = Fmt.dp(this, 10);
        final int mode = Prefs.themeMode(this);
        String[] names = {s(R.string.theme_system), s(R.string.theme_light), s(R.string.theme_dark)};
        for (int i = 0; i < 3; i++) {
            final int m = i;
            TextView b = Fmt.text(this, names[i], 13, mode == i ? 0xFFFFFFFF : Fmt.TEXT, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
            b.setBackground(mode == i ? Fmt.round(Fmt.PRIMARY, 10, this) : Fmt.roundStroke(Fmt.FIELD, 10, Fmt.LINE, 1, this));
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Prefs.setThemeMode(MainActivity.this, m);
                    recreate();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Fmt.dp(this, 4);
            lp.rightMargin = Fmt.dp(this, 4);
            themeRow.addView(b, lp);
        }
        appear.addView(themeRow, tp);
        body.addView(appear);

        // language
        LinearLayout lang = card();
        lang.addView(Fmt.text(this, s(R.string.language), 15, Fmt.TEXT, true));
        LinearLayout langRow = new LinearLayout(this);
        langRow.setOrientation(LinearLayout.HORIZONTAL);
        final String cur = Prefs.language(this);
        String[] langKeys = {"ar", "en", "system"};
        String[] langNames = {s(R.string.lang_ar), s(R.string.lang_en), s(R.string.lang_system)};
        for (int i = 0; i < 3; i++) {
            final String key = langKeys[i];
            TextView b = Fmt.text(this, langNames[i], 13, cur.equals(key) ? 0xFFFFFFFF : Fmt.TEXT, true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
            b.setBackground(cur.equals(key) ? Fmt.round(Fmt.PRIMARY, 10, this) : Fmt.roundStroke(Fmt.FIELD, 10, Fmt.LINE, 1, this));
            b.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    Prefs.setLanguage(MainActivity.this, key);
                    recreate();
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = Fmt.dp(this, 4);
            lp.rightMargin = Fmt.dp(this, 4);
            langRow.addView(b, lp);
        }
        LinearLayout.LayoutParams lrp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lrp.topMargin = Fmt.dp(this, 10);
        lang.addView(langRow, lrp);
        body.addView(lang);

        // library
        LinearLayout lib = card();
        lib.addView(Fmt.text(this, s(R.string.library), 15, Fmt.TEXT, true));
        LinearLayout searchRow = new LinearLayout(this);
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams srp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srp.topMargin = Fmt.dp(this, 8);
        TextView searchLabel = Fmt.text(this, s(R.string.show_search), 15, Fmt.TEXT, false);
        searchRow.addView(searchLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView toggle = Fmt.text(this, Prefs.showSearch(this) ? s(R.string.on) : s(R.string.off), 13, 0xFFFFFFFF, true);
        toggle.setGravity(Gravity.CENTER);
        toggle.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 8), Fmt.dp(this, 14), Fmt.dp(this, 8));
        toggle.setBackground(Prefs.showSearch(this) ? Fmt.round(Fmt.PRIMARY, 10, this) : Fmt.round(Fmt.MUTED, 10, this));
        toggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean on = !Prefs.showSearch(MainActivity.this);
                Prefs.setShowSearch(MainActivity.this, on);
                toggle.setText(on ? s(R.string.on) : s(R.string.off));
                toggle.setBackground(on ? Fmt.round(Fmt.PRIMARY, 10, MainActivity.this) : Fmt.round(Fmt.MUTED, 10, MainActivity.this));
            }
        });
        searchRow.addView(toggle);
        lib.addView(searchRow, srp);

        // minimum size
        LinearLayout sizeRow = new LinearLayout(this);
        sizeRow.setOrientation(LinearLayout.HORIZONTAL);
        sizeRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams szp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        szp.topMargin = Fmt.dp(this, 14);
        sizeRow.addView(Fmt.text(this, s(R.string.min_size), 15, Fmt.TEXT, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView sizeToggle = Fmt.text(this, Prefs.minSizeOn(this) ? s(R.string.min_size_on) : s(R.string.min_size_off), 13, 0xFFFFFFFF, true);
        sizeToggle.setGravity(Gravity.CENTER);
        sizeToggle.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 8), Fmt.dp(this, 14), Fmt.dp(this, 8));
        sizeToggle.setBackground(Prefs.minSizeOn(this) ? Fmt.round(Fmt.PRIMARY, 10, this) : Fmt.round(Fmt.MUTED, 10, this));
        sizeToggle.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                boolean on = !Prefs.minSizeOn(MainActivity.this);
                Prefs.setMinSizeOn(MainActivity.this, on);
                sizeToggle.setText(on ? s(R.string.min_size_on) : s(R.string.min_size_off));
                sizeToggle.setBackground(on ? Fmt.round(Fmt.PRIMARY, 10, MainActivity.this) : Fmt.round(Fmt.MUTED, 10, MainActivity.this));
                updateSizeUi();
                load();
            }
        });
        sizeRow.addView(sizeToggle);
        lib.addView(sizeRow, szp);

        LinearLayout stepRow = new LinearLayout(this);
        stepRow.setOrientation(LinearLayout.HORIZONTAL);
        stepRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        stp.topMargin = Fmt.dp(this, 8);
        TextView minus = Fmt.text(this, "−", 22, Fmt.PRIMARY, true);
        minus.setGravity(Gravity.CENTER);
        minus.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 2), Fmt.dp(this, 14), Fmt.dp(this, 4));
        minus.setBackground(Fmt.roundStroke(Fmt.FIELD, 10, Fmt.LINE, 1, this));
        final TextView kbValue = Fmt.text(this, "", 15, Fmt.TEXT, true);
        kbValue.setGravity(Gravity.CENTER);
        TextView plus = Fmt.text(this, "+", 22, Fmt.PRIMARY, true);
        plus.setGravity(Gravity.CENTER);
        plus.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 2), Fmt.dp(this, 14), Fmt.dp(this, 4));
        plus.setBackground(Fmt.roundStroke(Fmt.FIELD, 10, Fmt.LINE, 1, this));
        minus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setMinSizeKb(MainActivity.this, Math.max(0, Prefs.minSizeKb(MainActivity.this) - 100));
                kbValue.setText(String.valueOf(Prefs.minSizeKb(MainActivity.this)));
                minSizeHint.setText(getString(R.string.min_size_hint, Prefs.minSizeKb(MainActivity.this)));
                load();
            }
        });
        plus.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setMinSizeKb(MainActivity.this, Prefs.minSizeKb(MainActivity.this) + 100);
                kbValue.setText(String.valueOf(Prefs.minSizeKb(MainActivity.this)));
                minSizeHint.setText(getString(R.string.min_size_hint, Prefs.minSizeKb(MainActivity.this)));
                load();
            }
        });
        kbValue.setText(String.valueOf(Prefs.minSizeKb(this)));
        stepRow.addView(minus);
        stepRow.addView(kbValue, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        stepRow.addView(plus);
        sizeStepRow = stepRow;
        lib.addView(stepRow, stp);

        minSizeHint = Fmt.text(this, getString(R.string.min_size_hint, Prefs.minSizeKb(this)), 13, Fmt.MUTED, false);
        minSizeHint.setPadding(0, Fmt.dp(this, 6), 0, 0);
        lib.addView(minSizeHint);
        minSizeInfo = Fmt.text(this, getString(R.string.min_size_hidden, hiddenBySize), 13, Fmt.PRIMARY, true);
        minSizeInfo.setPadding(0, Fmt.dp(this, 4), 0, 0);
        lib.addView(minSizeInfo);
        updateSizeUi();

        TextView exclHint = Fmt.text(this, s(R.string.excluded_hint), 13, Fmt.MUTED, false);
        exclHint.setPadding(0, Fmt.dp(this, 16), 0, Fmt.dp(this, 4));
        lib.addView(exclHint);

        Button addDir = smallButton(s(R.string.exclude_folder), true);
        addDir.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickFolderToExclude(); }
        });
        LinearLayout.LayoutParams adp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        adp.topMargin = Fmt.dp(this, 8);
        lib.addView(addDir, adp);

        exList = new LinearLayout(this);
        exList.setOrientation(LinearLayout.VERTICAL);
        lib.addView(exList);
        body.addView(lib);

        TextView note = Fmt.text(this, s(R.string.exclusions_note), 13, Fmt.MUTED, false);
        note.setPadding(Fmt.dp(this, 4), Fmt.dp(this, 12), Fmt.dp(this, 4), 0);
        body.addView(note);

        sc.addView(body);
        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        refreshExclusions();
        return root;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(Fmt.round(Fmt.CARD, 12, this));
        c.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = Fmt.dp(this, 12);
        c.setLayoutParams(lp);
        return c;
    }

    private void refreshExclusions() {
        if (exList == null) return;
        exList.removeAllViews();
        Set<String> dirs = Prefs.excludedDirs(this);
        Set<String> files = Prefs.excludedFiles(this);
        if (dirs.isEmpty() && files.isEmpty()) {
            exList.addView(Fmt.text(this, s(R.string.nothing_excluded), 13, Fmt.MUTED, false));
            return;
        }
        for (final String d : dirs) addExclusionRow(d, true);
        for (final String f : files) addExclusionRow(f, false);
    }

    private void addExclusionRow(final String path, final boolean isDir) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, Fmt.dp(this, 8), 0, 0);
        String base = path.substring(path.lastIndexOf('/') + 1);
        String label = isDir ? getString(R.string.dir_label, base) : getString(R.string.file_label, base);
        TextView t = Fmt.text(this, label, 13, Fmt.TEXT, false);
        t.setMaxLines(1);
        t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView back = Fmt.text(this, s(R.string.restore), 13, Fmt.PRIMARY, true);
        back.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 4), Fmt.dp(this, 4), Fmt.dp(this, 4));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                if (isDir) {
                    Set<String> s = Prefs.excludedDirs(MainActivity.this);
                    s.remove(path);
                    Prefs.setExcludedDirs(MainActivity.this, s);
                } else {
                    Set<String> s = Prefs.excludedFiles(MainActivity.this);
                    s.remove(path);
                    Prefs.setExcludedFiles(MainActivity.this, s);
                }
                refreshExclusions();
                load();
            }
        });
        row.addView(back);
        exList.addView(row);
    }

    private void pickFolderToExclude() {
        try {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            startActivityForResult(i, 61);
        } catch (Throwable t) {
            Toast.makeText(this, s(R.string.no_file_picker), Toast.LENGTH_SHORT).show();
        }
    }

    private Button smallButton(String label, boolean primary) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setText(label);
        b.setTextSize(13);
        b.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 6), Fmt.dp(this, 16), Fmt.dp(this, 6));
        if (primary) {
            b.setTextColor(0xFFFFFFFF);
            b.setBackground(Fmt.round(Fmt.PRIMARY, 10, this));
        } else {
            b.setTextColor(Fmt.MUTED);
            b.setBackground(Fmt.roundStroke(Fmt.FIELD, 10, Fmt.LINE, 1, this));
        }
        return b;
    }

    private EditText addField(LinearLayout parent, String label) {
        TextView l = Fmt.text(this, label, 13, Fmt.MUTED, false);
        l.setPadding(Fmt.dp(this, 2), Fmt.dp(this, 10), Fmt.dp(this, 2), 0);
        parent.addView(l);
        EditText e = new EditText(this);
        e.setTextSize(16);
        e.setTextColor(Fmt.TEXT);
        e.setSingleLine(true);
        e.setBackground(Fmt.roundStroke(Fmt.FIELD, 10, Fmt.LINE, 1, this));
        e.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 8), Fmt.dp(this, 12), Fmt.dp(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Fmt.dp(this, 4);
        parent.addView(e, lp);
        return e;
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == 51 && res == RESULT_OK && data != null && data.getData() != null) {
            try {
                byte[] b = shrink(readAll(data.getData()));
                bCoverBytes = b;
                bCoverMime = com.aly.audiotagger.core.TagEngine.mimeOf(b);
                bRemoveCover = false;
                Bitmap bm = BitmapFactory.decodeByteArray(b, 0, b.length);
                if (bm != null) {
                    bCover.setBackground(null);
                    bCover.setImageBitmap(bm);
                }
                bCoverHint.setText(getString(R.string.cover_all_hint, b.length / 1024));
            } catch (Throwable t) {
                Toast.makeText(this, getString(R.string.image_error, String.valueOf(t.getMessage())), Toast.LENGTH_LONG).show();
            }
        }
        if (req == 61 && res == RESULT_OK && data != null && data.getData() != null) {
            String path = pathFromTreeUri(data.getData());
            if (path == null) {
                Toast.makeText(this, s(R.string.folder_path_failed), Toast.LENGTH_LONG).show();
                return;
            }
            Set<String> s = Prefs.excludedDirs(this);
            s.add(path);
            Prefs.setExcludedDirs(this, s);
            refreshExclusions();
            load();
            Toast.makeText(this, s(R.string.folder_excluded), Toast.LENGTH_SHORT).show();
        }
    }

    /** primary:Music/Recordings -> /storage/emulated/0/Music/Recordings */
    private String pathFromTreeUri(Uri uri) {
        try {
            String docId = android.provider.DocumentsContract.getTreeDocumentId(uri);
            if (docId == null) return null;
            int colon = docId.indexOf(':');
            if (colon < 0) return null;
            String volume = docId.substring(0, colon);
            String rel = docId.substring(colon + 1);
            if (!"primary".equals(volume)) return null;
            String base = android.os.Environment.getExternalStorageDirectory().getAbsolutePath();
            return rel.isEmpty() ? base : base + "/" + rel;
        } catch (Throwable t) {
            return null;
        }
    }

    private byte[] readAll(Uri uri) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        try {
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            byte[] buf = new byte[32 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toByteArray();
        } finally {
            in.close();
        }
    }

    private byte[] shrink(byte[] src) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(src, 0, src.length, o);
            int sample = 1;
            int longest = Math.max(o.outWidth, o.outHeight);
            while (longest / sample > 1400) sample *= 2;
            BitmapFactory.Options o2 = new BitmapFactory.Options();
            o2.inSampleSize = sample;
            Bitmap bm = BitmapFactory.decodeByteArray(src, 0, src.length, o2);
            if (bm == null) return src;
            int w = bm.getWidth(), h = bm.getHeight();
            int max = Math.max(w, h);
            if (max > 1000) {
                float s = 1000f / max;
                bm = Bitmap.createScaledBitmap(bm, Math.round(w * s), Math.round(h * s), true);
            }
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            bm.compress(Bitmap.CompressFormat.JPEG, 90, bo);
            return bo.toByteArray();
        } catch (Throwable t) {
            return src;
        }
    }

    // ------------------------------------------------------------ data

    private void load() {
        if (!hasRead()) return;
        new Thread(new Runnable() {
            public void run() {
                List<AudioRepo.Item> items = AudioRepo.load(MainActivity.this);
                final List<AudioRepo.Item> kept = new ArrayList<AudioRepo.Item>();
                int minKb = Prefs.minSizeOn(MainActivity.this) ? Prefs.minSizeKb(MainActivity.this) : 0;
                int hidden = 0;
                for (AudioRepo.Item it : items) {
                    if (Prefs.isExcluded(MainActivity.this, it.path)) continue;
                    if (minKb > 0 && it.size < (long) minKb * 1024L) { hidden++; continue; }
                    kept.add(it);
                }
                final int fhidden = hidden;
                runOnUiThread(new Runnable() {
                    public void run() {
                        hiddenBySize = fhidden;
                        all.clear();
                        all.addAll(kept);
                        if (minSizeInfo != null) minSizeInfo.setText(getString(R.string.min_size_hidden, hiddenBySize));
                        filter(search == null ? "" : search.getText().toString());
                        scanCovers(new ArrayList<AudioRepo.Item>(kept));
                    }
                });
            }
        }).start();
    }

    private int scanGeneration = 0;

    /** Reads cover flags in the background, newest rows first, and refreshes counts as it goes. */
    private void scanCovers(final List<AudioRepo.Item> items) {
        final int gen = ++scanGeneration;
        new Thread(new Runnable() {
            public void run() {
                int sinceRefresh = 0;
                for (final AudioRepo.Item it : items) {
                    if (gen != scanGeneration) return;
                    if (AudioRepo.coverKnown(it.path, it.size)) continue;
                    it.hasCover = AudioRepo.realHasCover(it.path, it.size);
                    if (++sinceRefresh >= 20) {
                        sinceRefresh = 0;
                        refreshAfterScan(gen);
                    }
                }
                refreshAfterScan(gen);
            }
        }).start();
    }

    private void refreshAfterScan(final int gen) {
        runOnUiThread(new Runnable() {
            public void run() {
                if (gen == scanGeneration) filter(search == null ? "" : search.getText().toString());
            }
        });
    }

    private void filter(String q) {
        if (adapter == null) return;
        String s = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        int noCover = 0, noTitle = 0, noArtist = 0;
        for (AudioRepo.Item it : all) {
            if (!it.hasCover) noCover++;
            if (it.title == null || it.title.trim().length() == 0) noTitle++;
            if (it.artist == null || it.artist.trim().length() == 0) noArtist++;
        }
        shown.clear();
        for (AudioRepo.Item it : all) {
            if ("cover".equals(quickFilter) && it.hasCover) continue;
            if ("title".equals(quickFilter) && it.title != null && it.title.trim().length() > 0) continue;
            if ("artist".equals(quickFilter) && it.artist != null && it.artist.trim().length() > 0) continue;
            if (s.length() == 0 || it.title.toLowerCase(Locale.ROOT).contains(s)
                    || it.artist.toLowerCase(Locale.ROOT).contains(s)
                    || it.album.toLowerCase(Locale.ROOT).contains(s)) {
                shown.add(it);
            }
        }
        java.util.Collections.sort(shown, new java.util.Comparator<AudioRepo.Item>() {
            public int compare(AudioRepo.Item a, AudioRepo.Item b) {
                String o = Prefs.sortOrder(MainActivity.this);
                String x, y;
                if ("artist".equals(o)) { x = a.artist; y = b.artist; }
                else if ("album".equals(o)) { x = a.album; y = b.album; }
                else if ("modified".equals(o)) { x = a.path; y = b.path; }
                else { x = a.title; y = b.title; }
                return (x == null ? "" : x).compareToIgnoreCase(y == null ? "" : y);
            }
        });
        chipCount("all", all.size());
        chipCount("cover", noCover);
        chipCount("title", noTitle);
        chipCount("artist", noArtist);
        adapter.notifyDataSetChanged();
        count.setText(all.isEmpty() ? "" : (shown.size() == all.size()
                ? getString(R.string.file_count, all.size())
                : getString(R.string.file_count_filtered, all.size(), shown.size())));
        emptyBox.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE);
        list.setVisibility(shown.isEmpty() ? View.GONE : View.VISIBLE);
        refreshSelection();
    }

    private void chipCount(String key, int n) {
        TextView t = chips.get(key);
        if (t == null) return;
        int base = "all".equals(key) ? R.string.filter_all : "cover".equals(key) ? R.string.filter_no_cover
                : "title".equals(key) ? R.string.filter_no_title : R.string.filter_no_artist;
        t.setText(s(base) + " " + n);
        boolean on = key.equals(quickFilter);
        t.setTextColor(on ? Fmt.TEXT : Fmt.MUTED);
        t.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        t.setBackground(on ? Fmt.round(Fmt.CARD, 7, this) : null);
        t.setElevation(on ? Fmt.dp(this, 2) : 0);
    }

    private void updateSizeUi() {
        boolean on = Prefs.minSizeOn(this);
        if (sizeStepRow != null) {
            sizeStepRow.setAlpha(on ? 1f : 0.35f);
            sizeStepRow.setEnabled(on);
            if (sizeStepRow instanceof ViewGroup) {
                ViewGroup g = (ViewGroup) sizeStepRow;
                for (int i = 0; i < g.getChildCount(); i++) g.getChildAt(i).setEnabled(on);
            }
        }
        if (minSizeHint != null) minSizeHint.setText(on ? getString(R.string.min_size_hint, Prefs.minSizeKb(this)) : s(R.string.min_size_off_hint));
        if (minSizeInfo != null) minSizeInfo.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void pickSort() {
        final String[] keys = {"title", "artist", "album", "modified"};
        String[] labels = {s(R.string.sort_title), s(R.string.sort_artist), s(R.string.sort_album), s(R.string.sort_modified)};
        int cur = 0;
        for (int i = 0; i < keys.length; i++) if (keys[i].equals(Prefs.sortOrder(this))) cur = i;
        new AlertDialog.Builder(this).setTitle(s(R.string.sort_dialog))
                .setSingleChoiceItems(labels, cur, new android.content.DialogInterface.OnClickListener() {
                    public void onClick(android.content.DialogInterface d, int which) {
                        Prefs.setSortOrder(MainActivity.this, keys[which]);
                        d.dismiss();
                        filter(search == null ? "" : search.getText().toString());
                    }
                }).show();
    }

    private boolean hasRead() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) == PackageManager.PERMISSION_GRANTED;
        }
        return checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (!hasRead()) requestPermissions(new String[]{Manifest.permission.READ_MEDIA_AUDIO}, 10);
        } else if (!hasRead()) {
            requestPermissions(new String[]{Manifest.permission.READ_EXTERNAL_STORAGE}, 10);
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        updatePermCard();
        if (hasRead()) load();
    }

    private void updatePermCard() {
        if (permCard == null) return;
        if (hasRead()) {
            permCard.setVisibility(View.GONE);
            return;
        }
        permCard.setVisibility(View.VISIBLE);
        permTitle.setText(s(R.string.perm_title));
        permBody.setText(s(R.string.perm_body));
        permButton.setText(s(R.string.perm_button));
    }
}
