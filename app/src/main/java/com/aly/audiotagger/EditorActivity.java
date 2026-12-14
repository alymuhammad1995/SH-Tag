package com.aly.audiotagger;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import com.aly.audiotagger.core.Change;
import com.aly.audiotagger.core.TagData;
import com.aly.audiotagger.core.TagEngine;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class EditorActivity extends Activity {

    private String path;
    private EditText fTitle, fArtist, fAlbum, fAlbumArtist, fYear, fGenre, fTrack;
    private EditText fComment, fBpm, fDisc;
    private ImageView cover;
    private TextView coverHint, status, meta;
    private Button saveBtn, undoBtn, renameBtn;
    private TextView coverBtn, removeCoverBtn;
    private android.widget.ImageButton playBtn;
    private android.media.MediaPlayer player;
    private android.widget.SeekBar seek;
    private TextView posText, durText, repeatBtn;
    private boolean dragging;
    private int repeatMode;   // 0 off, 1 one, 2 all
    private final android.os.Handler ticker = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        public void run() {
            refreshPosition();
            if (player != null) ticker.postDelayed(this, 400);
        }
    };
    private LinearLayout resultBar;
    private TextView resultText;
    private byte[] newCover;
    private String newCoverMime;
    private boolean removeCover;
    private byte[] shownCover;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private boolean busy;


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
        Fmt.SCALE = Prefs.textScale(this);
        path = getIntent().getStringExtra("path");
        if (path == null && getIntent().getData() != null) path = pathFromUri(getIntent().getData());
        TagEngine.useAndroidImages(true);
        Fmt.statusBar(this);
        View shellRoot = buildUi();
        setContentView(shellRoot);
        Fmt.edgeToEdge(this, shellRoot);
        load();
    }

    private String pathFromUri(Uri uri) {
        try {
            android.database.Cursor c = getContentResolver().query(uri, new String[]{MediaStore.Audio.Media.DATA}, null, null, null);
            if (c != null) {
                try {
                    if (c.moveToFirst()) {
                        String p = c.getString(0);
                        if (p != null && new File(p).exists()) return p;
                    }
                } finally {
                    c.close();
                }
            }
            InputStream in = getContentResolver().openInputStream(uri);
            File tmp = new File(getCacheDir(), "incoming" + (uri.getLastPathSegment() == null ? ".tmp" : "_" + uri.getLastPathSegment().replaceAll("[^A-Za-z0-9.]", "_")));
            java.io.FileOutputStream out = new java.io.FileOutputStream(tmp);
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            out.close();
            in.close();
            return tmp.getAbsolutePath();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    protected void onDestroy() {
        ticker.removeCallbacks(tick);
        if (player != null) { try { player.release(); } catch (Throwable ignored) {} player = null; }
        io.shutdownNow();
        super.onDestroy();
    }

    private View buildUi() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Fmt.BG);
        root.setLayoutDirection(LocaleHelper.direction(this));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(Fmt.BG);
        int p = Fmt.dp(this, 18);
        bar.setPadding(p, Fmt.dp(this, 16), p, Fmt.dp(this, 16));
        TextView back = Fmt.text(this, s(R.string.back), 17, Fmt.PRIMARY, false);
        android.graphics.drawable.Drawable bc = getResources().getDrawable(
                LocaleHelper.isRtl(this) ? R.drawable.ic_chevron_right : R.drawable.ic_chevron_left).mutate();
        bc.setColorFilter(Fmt.PRIMARY, android.graphics.PorterDuff.Mode.SRC_IN);
        int bcs = Fmt.dp(this, 17);
        bc.setBounds(0, 0, bcs, bcs);
        back.setCompoundDrawablesRelative(bc, null, null, null);
        back.setCompoundDrawablePadding(Fmt.dp(this, 2));
        back.setPaddingRelative(0, Fmt.dp(this, 4), Fmt.dp(this, 12), Fmt.dp(this, 4));
        back.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        bar.addView(back);
        TextView t = Fmt.text(this, s(R.string.editor_title), 17, Fmt.TEXT, true);
        bar.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(bar);

        ScrollView sc = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(p, Fmt.dp(this, 14), p, Fmt.dp(this, 24));
        sc.addView(body);

        body.addView(sectionLabel(R.string.block_image));
        LinearLayout coverCard = new LinearLayout(this);
        coverCard.setOrientation(LinearLayout.VERTICAL);
        coverCard.setGravity(Gravity.CENTER_HORIZONTAL);
        coverCard.setBackground(Fmt.round(Fmt.CARD, 12, this));
        coverCard.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16), Fmt.dp(this, 16));

        cover = new ImageView(this);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(Fmt.round(Fmt.SOFT, 12, this));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Fmt.dp(this, 150), Fmt.dp(this, 150));
        coverCard.addView(cover, cp);

        coverHint = Fmt.text(this, s(R.string.no_image_yet), 13, Fmt.MUTED, false);
        coverHint.setGravity(Gravity.CENTER);
        coverHint.setPadding(0, Fmt.dp(this, 8), 0, 0);
        coverCard.addView(coverHint);

        LinearLayout coverRow = new LinearLayout(this);
        coverRow.setOrientation(LinearLayout.HORIZONTAL);
        coverRow.setGravity(Gravity.CENTER);
        coverBtn = smallButton(s(R.string.change_image), true);
        coverBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { pickImage(); }
        });
        removeCoverBtn = smallButton(s(R.string.remove_image), false);
        removeCoverBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                newCover = null;
                removeCover = true;
                shownCover = null;
                cover.setImageDrawable(null);
                cover.setBackground(Fmt.round(Fmt.SOFT, 12, EditorActivity.this));
                coverHint.setText(s(R.string.cover_will_remove));
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, Fmt.dp(this, 44));
        bp.setMarginStart(Fmt.dp(this, 6));
        bp.setMarginEnd(Fmt.dp(this, 6));
        coverRow.setPadding(0, Fmt.dp(this, 12), 0, 0);
        coverRow.addView(coverBtn, bp);
        coverRow.addView(removeCoverBtn, bp);
        coverCard.addView(coverRow);

        Button fetchBtn = new Button(this);
        fetchBtn.setAllCaps(false);
        fetchBtn.setTextSize(13);
        fetchBtn.setText(s(R.string.fetch_cover));
        fetchBtn.setTextColor(Fmt.PRIMARY);
        fetchBtn.setBackground(Fmt.roundStroke(Fmt.FIELD, 12, Fmt.LINE, 1, this));
        fetchBtn.setPadding(0, Fmt.dp(this, 8), 0, Fmt.dp(this, 8));
        fetchBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { fetchCover(); }
        });
        Fmt.pressable(fetchBtn);
        LinearLayout.LayoutParams fbp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fbp.topMargin = Fmt.dp(this, 10);
        coverCard.addView(fetchBtn, fbp);
        body.addView(coverCard);

        body.addView(sectionLabel(R.string.block_data));
        LinearLayout fields = new LinearLayout(this);
        fields.setOrientation(LinearLayout.VERTICAL);
        fields.setBackground(Fmt.round(Fmt.CARD, 12, this));
        fields.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 8), Fmt.dp(this, 16), Fmt.dp(this, 12));
        fTitle = addField(fields, s(R.string.field_title), "title");
        fArtist = addField(fields, s(R.string.field_artist), "artist");
        fAlbum = addField(fields, s(R.string.field_album), "album");
        fAlbumArtist = addField(fields, s(R.string.field_album_artist), "albumArtist");
        boolean simple = Prefs.simpleEditor(this);
        if (simple) fAlbumArtist.setVisibility(View.GONE);
        LinearLayout duo = new LinearLayout(this);
        duo.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout c1 = new LinearLayout(this);
        c1.setOrientation(LinearLayout.VERTICAL);
        LinearLayout c2 = new LinearLayout(this);
        c2.setOrientation(LinearLayout.VERTICAL);
        fYear = addField(c1, s(R.string.field_year), "year");
        fGenre = addField(c2, s(R.string.field_genre), "genre");
        LinearLayout.LayoutParams half = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        duo.addView(c1, half);
        LinearLayout.LayoutParams half2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        half2.rightMargin = Fmt.dp(this, 10);
        duo.addView(c2, half2);
        fields.addView(duo);
        LinearLayout c3 = new LinearLayout(this);
        c3.setOrientation(LinearLayout.VERTICAL);
        fTrack = addField(c3, s(R.string.field_track), "track");
        if (!simple) fields.addView(c3);
        if (simple) { duo.setVisibility(View.GONE); }
        body.addView(fields);

        if (!simple) {
            body.addView(sectionLabel(R.string.block_extra));
            LinearLayout extra = new LinearLayout(this);
            extra.setOrientation(LinearLayout.VERTICAL);
            extra.setBackground(Fmt.round(Fmt.CARD, 12, this));
            extra.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 8), Fmt.dp(this, 16), Fmt.dp(this, 12));
            fComment = addField(extra, s(R.string.field_comment), "comment");
            LinearLayout pair = new LinearLayout(this);
            pair.setOrientation(LinearLayout.HORIZONTAL);
            LinearLayout pc = new LinearLayout(this);
            pc.setOrientation(LinearLayout.VERTICAL);
            LinearLayout pd = new LinearLayout(this);
            pd.setOrientation(LinearLayout.VERTICAL);
            fBpm = addField(pc, s(R.string.field_bpm), "bpm");
            fDisc = addField(pd, s(R.string.field_disc), "disc");
            LinearLayout.LayoutParams h1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            pair.addView(pc, h1);
            LinearLayout.LayoutParams h2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            h2.rightMargin = Fmt.dp(this, 10);
            pair.addView(pd, h2);
            extra.addView(pair);
            body.addView(extra);
        }

        // file block
        body.addView(sectionLabel(R.string.block_file));
        LinearLayout fileCard = new LinearLayout(this);
        fileCard.setOrientation(LinearLayout.VERTICAL);
        fileCard.setBackground(Fmt.round(Fmt.CARD, 12, this));
        fileCard.setPadding(Fmt.dp(this, 16), Fmt.dp(this, 14), Fmt.dp(this, 16), Fmt.dp(this, 14));
        meta = Fmt.text(this, "", 13, Fmt.TEXT, false);
        fileCard.addView(meta);
        TextView pathText = Fmt.text(this, path == null ? "" : path, 11, Fmt.MUTED, false);
        pathText.setPadding(0, Fmt.dp(this, 6), 0, 0);
        pathText.setMaxLines(2);
        pathText.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        fileCard.addView(pathText);
        undoBtn = new Button(this);
        undoBtn.setAllCaps(false);
        undoBtn.setTextSize(13);
        undoBtn.setText(s(R.string.undo_last));
        undoBtn.setTextColor(Fmt.PRIMARY);
        undoBtn.setBackground(Fmt.roundStroke(Fmt.FIELD, 12, Fmt.LINE, 1, this));
        undoBtn.setPadding(0, Fmt.dp(this, 8), 0, Fmt.dp(this, 8));
        undoBtn.setVisibility(View.GONE);
        undoBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { showUndoList(); }
        });
        Fmt.pressable(undoBtn);
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        up.topMargin = Fmt.dp(this, 10);
        fileCard.addView(undoBtn, up);
        renameBtn = new Button(this);
        renameBtn.setAllCaps(false);
        renameBtn.setTextSize(13);
        renameBtn.setText(s(R.string.rename_from_tags));
        renameBtn.setTextColor(Fmt.PRIMARY);
        renameBtn.setBackground(Fmt.roundStroke(Fmt.FIELD, 12, Fmt.LINE, 1, this));
        renameBtn.setPadding(0, Fmt.dp(this, 8), 0, Fmt.dp(this, 8));
        renameBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { renameFromTags(); }
        });
        Fmt.pressable(renameBtn);
        LinearLayout.LayoutParams rnp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rnp.topMargin = Fmt.dp(this, 8);
        fileCard.addView(renameBtn, rnp);
        body.addView(fileCard);

        root.addView(sc, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // pinned mini player, above the save footer
        LinearLayout playerBar = new LinearLayout(this);
        playerBar.setOrientation(LinearLayout.HORIZONTAL);
        playerBar.setGravity(Gravity.CENTER_VERTICAL);
        playerBar.setBackgroundColor(Fmt.CARD);
        playerBar.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 8), Fmt.dp(this, 12), Fmt.dp(this, 8));

        playBtn = new android.widget.ImageButton(this);
        playBtn.setImageResource(R.drawable.ic_play);
        playBtn.setColorFilter(Fmt.PRIMARY);
        playBtn.setBackgroundColor(0x00000000);
        playBtn.setPadding(Fmt.dp(this, 6), Fmt.dp(this, 6), Fmt.dp(this, 6), Fmt.dp(this, 6));
        playBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { togglePlay(); }
        });
        playerBar.addView(playBtn, new LinearLayout.LayoutParams(Fmt.dp(this, 44), Fmt.dp(this, 44)));

        posText = Fmt.text(this, "0:00", 11, Fmt.MUTED, false);
        posText.setPadding(Fmt.dp(this, 6), 0, Fmt.dp(this, 4), 0);
        playerBar.addView(posText);

        seek = new android.widget.SeekBar(this);
        seek.setMax(1000);
        seek.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(android.widget.SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && player != null) {
                    try { player.seekTo((int) (player.getDuration() * (progress / 1000f))); } catch (Throwable ignored) {}
                    posText.setText(fmtTime((long) (player.getDuration() * (progress / 1000f))));
                }
            }
            public void onStartTrackingTouch(android.widget.SeekBar sb) { dragging = true; }
            public void onStopTrackingTouch(android.widget.SeekBar sb) { dragging = false; }
        });
        playerBar.addView(seek, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        durText = Fmt.text(this, "0:00", 11, Fmt.MUTED, false);
        durText.setPadding(Fmt.dp(this, 4), 0, Fmt.dp(this, 6), 0);
        playerBar.addView(durText);

        repeatBtn = Fmt.text(this, "", 11, Fmt.MUTED, true);
        repeatBtn.setPadding(Fmt.dp(this, 6), Fmt.dp(this, 6), Fmt.dp(this, 6), Fmt.dp(this, 6));
        repeatBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { cycleRepeat(); }
        });
        playerBar.addView(repeatBtn);
        updateRepeatUi();
        root.addView(playerBar);

        // pinned footer: result bar + save
        LinearLayout footer = new LinearLayout(this);
        footer.setOrientation(LinearLayout.VERTICAL);
        footer.setBackgroundColor(Fmt.CARD);
        footer.setPadding(Fmt.dp(this, 18), Fmt.dp(this, 10), Fmt.dp(this, 18), Fmt.dp(this, 14));

        resultBar = new LinearLayout(this);
        resultBar.setOrientation(LinearLayout.VERTICAL);
        resultBar.setBackground(Fmt.round(Fmt.CHIP, 14, this));
        resultBar.setPadding(Fmt.dp(this, 14), Fmt.dp(this, 10), Fmt.dp(this, 14), Fmt.dp(this, 10));
        resultText = Fmt.text(this, "", 13, Fmt.TEXT, false);
        resultBar.addView(resultText);
        LinearLayout resultRow = new LinearLayout(this);
        resultRow.setOrientation(LinearLayout.HORIZONTAL);
        resultRow.setGravity(Gravity.END);
        TextView ok = smallButton(s(R.string.done), true);
        ok.setOnClickListener(new View.OnClickListener() {
            // Done with this song: close the editor and go back to the list he came from.
            public void onClick(View v) { finish(); }
        });
        TextView undoNow = smallButton(s(R.string.undo_last), false);
        undoNow.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                resultBar.setVisibility(View.GONE);
                undo();
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rp.leftMargin = Fmt.dp(this, 8);
        rp.topMargin = Fmt.dp(this, 8);
        resultRow.addView(undoNow, rp);
        resultRow.addView(ok, rp);
        resultBar.addView(resultRow);
        resultBar.setVisibility(View.GONE);
        footer.addView(resultBar);

        status = Fmt.text(this, "", 13, Fmt.MUTED, false);
        status.setPadding(Fmt.dp(this, 2), Fmt.dp(this, 8), Fmt.dp(this, 2), Fmt.dp(this, 8));
        footer.addView(status);

        saveBtn = new Button(this);
        saveBtn.setAllCaps(false);
        saveBtn.setTextSize(16);
        saveBtn.setText(s(R.string.save_to_file));
        saveBtn.setTextColor(0xFFFFFFFF);
        saveBtn.setBackground(Fmt.round(Fmt.PRIMARY, 14, this));
        saveBtn.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
        saveBtn.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { save(); }
        });
        Fmt.pressable(saveBtn);
        footer.addView(saveBtn);
        root.addView(footer);

        root.setFocusableInTouchMode(true);
        root.requestFocus();
        return root;
    }

    private TextView sectionLabel(int res) {
        TextView t = Fmt.text(this, s(res), 13, Fmt.MUTED, true);
        t.setPadding(Fmt.dp(this, 6), Fmt.dp(this, 6), Fmt.dp(this, 6), Fmt.dp(this, 6));
        return t;
    }

    private TextView smallButton(String label, boolean primary) {
        TextView b = Fmt.text(this, label, Fmt.T_FOOT, primary ? 0xFFFFFFFF : Fmt.MUTED, true);
        b.setGravity(Gravity.CENTER);
        b.setPadding(Fmt.dp(this, 16), 0, Fmt.dp(this, 16), 0);
        b.setMinimumHeight(Fmt.dp(this, 44));
        b.setClickable(true);
        b.setBackground(primary ? Fmt.round(Fmt.PRIMARY, 10, this) : Fmt.roundStroke(Fmt.FIELD, 10, Fmt.LINE, 1, this));
        Fmt.pressable(b);
        return b;
    }

    private EditText addField(LinearLayout parent, String label) {
        return addField(parent, label, "");
    }

    /**
     * One label and its box, in a wrapper of its own so a field he turned off in the settings
     * can leave the form without taking its neighbour with it. A hidden field keeps its value.
     */
    private EditText addField(LinearLayout parent, String label, String key) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        TextView l = Fmt.text(this, label, 13, Fmt.MUTED, false);
        l.setPadding(Fmt.dp(this, 2), Fmt.dp(this, 10), Fmt.dp(this, 2), 0);
        row.addView(l);
        EditText e = new EditText(this);
        Fonts.apply(e, "", 0);
        e.setTextSize(16);
        e.setTextColor(Fmt.TEXT);
        e.setSingleLine(true);
        e.setBackground(Fmt.roundStroke(Fmt.FIELD, 10, Fmt.LINE, 1, this));
        e.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 8), Fmt.dp(this, 12), Fmt.dp(this, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Fmt.dp(this, 4);
        row.addView(e, lp);
        parent.addView(row);
        if (key.length() > 0 && !showsField(key)) row.setVisibility(View.GONE);
        return e;
    }

    /** An empty set means every field, which is what a fresh install has. */
    private boolean showsField(String key) {
        java.util.Set<String> on = Prefs.editorFields(this);
        return on.isEmpty() || on.contains(key);
    }

    // ------------------------------------------------------------- data

    private void load() {
        setBusy(true, s(R.string.reading_file));
        io.execute(new Runnable() {
            public void run() {
                String err = null;
                TagData d = null;
                byte[] cov = null;
                try {
                    File f = new File(path);
                    d = TagEngine.read(f);
                    cov = TagEngine.readCover(f);
                } catch (Throwable t) {
                    err = t.toString();
                }
                final TagData fd = d;
                final byte[] fcov = cov;
                final String ferr = err;
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false, "");
                        if (fd == null) {
                            status.setText((path == null ? "path: null" : "path: " + path) + "\n" + (ferr == null ? s(R.string.file_has_no_tags) : ferr));
                            Fonts.apply(status);
                            saveBtn.setEnabled(false);
                            return;
                        }
                        String[] v = EditorBind.values(fd);
                        fTitle.setText(v[EditorBind.TITLE]);
                        fArtist.setText(v[EditorBind.ARTIST]);
                        fAlbum.setText(v[EditorBind.ALBUM]);
                        fAlbumArtist.setText(v[EditorBind.ALBUM_ARTIST]);
                        fYear.setText(v[EditorBind.YEAR]);
                        fGenre.setText(v[EditorBind.GENRE]);
                        fTrack.setText(v[EditorBind.TRACK]);
                        if (fComment != null) fComment.setText(v[EditorBind.COMMENT]);
                        if (fBpm != null) fBpm.setText(v[EditorBind.BPM]);
                        if (fDisc != null) fDisc.setText(v[EditorBind.DISC]);
                        EditText[] bound = {fTitle, fArtist, fAlbum, fAlbumArtist, fYear, fGenre, fTrack, fComment, fBpm, fDisc};
                        for (EditText f : bound) if (f != null) Fonts.apply(f, f.getText(), 0);
                        shownCover = fcov;
                        showCover(fcov);
                        if (!TagEngine.canWriteTags(new File(path))) {
                            status.setText(getString(R.string.format_read_only, fd.format));
                            status.setTextColor(Fmt.ACCENT_RED);
                            saveBtn.setEnabled(false);
                        }
                        long kb = new File(path).length() / 1024;
                        meta.setText(getString(R.string.meta_line, fd.format, fd.durationMs / 1000, kb));
                        Fonts.apply(meta);
                        // An empty field has to mean the file holds nothing there, so say which
                        // of the two it is instead of leaving the reason on the floor.
                        if (fd.readError.length() > 0) {
                            // The raw text, so a screenshot names the failure exactly.
                            status.setText(fd.readError);
                            Fonts.apply(status);
                            ErrorLog.add(EditorActivity.this, s(R.string.screen_editor), fd.readError);
                        } else if (!fd.hasAnyValue()) {
                            status.setText(s(R.string.file_has_no_tags));
                        } else if (fd.legacyText) {
                            // The file stores Arabic in an old single-byte encoding; it is shown
                            // as Arabic and a save writes it as Unicode.
                            status.setText(s(R.string.legacy_text_note));
                            status.setTextColor(Fmt.PRIMARY);
                        } else {
                            status.setText(s(R.string.save_hint));
                        }
                        refreshUndo();
                    }
                });
            }
        });
    }

    private void showCover(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            cover.setImageDrawable(null);
            cover.setBackground(Fmt.round(Fmt.SOFT, 12, this));
            coverHint.setText(s(R.string.no_image_yet));
            return;
        }
        Bitmap bm = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        if (bm == null) {
            coverHint.setText(s(R.string.cover_unreadable));
            return;
        }
        cover.setBackground(null);
        cover.setImageBitmap(bm);
        coverHint.setText(getString(R.string.cover_embedded, bm.getWidth(), bm.getHeight()));
    }

    private void pickImage() {
        try {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            i.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(i, 21);
        } catch (Throwable t) {
            Toast.makeText(this, s(R.string.no_image_picker), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_WRITE) {
            if (res == RESULT_OK) {
                runAction(pendingAction, pendingAction == 1 ? s(R.string.saving_in_file) : s(R.string.restoring));
            } else {
                status.setText(s(R.string.write_denied_status));
                ErrorLog.add(this, s(R.string.screen_permissions), s(R.string.write_denied_status));
                Sheet.message(this, s(R.string.write_denied_title), s(R.string.write_denied_body));
            }
            return;
        }
        if (req == 21 && res == RESULT_OK && data != null && data.getData() != null) {
            // Reading, scaling and re-encoding a picked photo is megabytes of work: it runs on
            // the io thread so the screen keeps drawing while it happens.
            final Uri picked = data.getData();
            coverHint.setText(s(R.string.reading_file));
            io.execute(new Runnable() {
                public void run() {
                    byte[] b = null;
                    String err = null;
                    try {
                        b = shrink(readAll(picked));
                    } catch (Throwable t) {
                        err = String.valueOf(t.getMessage());
                    }
                    final byte[] fb = b;
                    final String fe = err;
                    runOnUiThread(new Runnable() {
                        public void run() {
                            if (fb == null || fb.length == 0) {
                                coverHint.setText(shownCover == null ? s(R.string.no_image_yet) : s(R.string.cover_unreadable));
                                Toast.makeText(EditorActivity.this,
                                        fe == null ? s(R.string.image_read_failed) : getString(R.string.image_error, fe),
                                        Toast.LENGTH_SHORT).show();
                                return;
                            }
                            newCover = fb;
                            newCoverMime = TagEngine.mimeOf(fb);
                            removeCover = false;
                            shownCover = fb;
                            showCover(fb);
                            coverHint.setText(getString(R.string.cover_will_save, fb.length / 1024));
                        }
                    });
                }
            });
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

    /** Keeps embedded art reasonable: longest side 1000 px, JPEG. */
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

    // ------------------------------------------------------------- actions

    private static final int REQ_WRITE = 31;
    private TagData pendingWant;
    private int pendingAction;

    /** Collects the form and asks the system for write access to this one file. */
    private void save() {
        if (busy) return;
        TagData want = new TagData();
        want.title = fTitle.getText().toString();
        want.artist = fArtist.getText().toString();
        want.album = fAlbum.getText().toString();
        want.albumArtist = fAlbumArtist.getText().toString();
        want.year = fYear.getText().toString();
        want.genre = fGenre.getText().toString();
        want.track = fTrack.getText().toString();
        if (fComment != null) want.comment = fComment.getText().toString();
        if (fBpm != null) want.bpm = fBpm.getText().toString();
        if (fDisc != null) want.disc = fDisc.getText().toString();
        String bad = checkNumbers(want.track, want.bpm, want.disc);
        if (bad != null) {
            status.setText(bad);
            return;
        }
        want.cover = newCover;
        want.coverMime = newCoverMime;
        want.removeCover = removeCover;
        pendingWant = want;
        beginAction(1, s(R.string.saving_in_file));
    }

    /**
     * Android 11+ gives write access to someone else's music file one file at a time,
     * through the system's own dialog. Nothing broader is requested.
     */
    /** Track and disc are digits only, BPM a positive whole number; null when all are fine. */
    private String checkNumbers(String track, String bpm, String disc) {
        if (track != null && track.trim().length() > 0 && !track.trim().matches("[0-9]+")) return s(R.string.invalid_track);
        if (disc != null && disc.trim().length() > 0 && !disc.trim().matches("[0-9]+")) return s(R.string.invalid_disc);
        if (bpm != null && bpm.trim().length() > 0) {
            if (!bpm.trim().matches("[0-9]+")) return s(R.string.invalid_bpm);
            try {
                if (Long.parseLong(bpm.trim()) <= 0) return s(R.string.invalid_bpm);
            } catch (Throwable t) {
                return s(R.string.invalid_bpm);
            }
        }
        return null;
    }

    private void beginAction(int action, String msg) {
        pendingAction = action;
        if (!new File(path).exists() && FileIo.rowUri(this, path) == null) {
            setBusy(false, "");
            String missing = s(R.string.file_missing);
            status.setText(getString(R.string.save_stopped, missing));
            Sheet.message(this, s(R.string.save_failed_title), getString(R.string.save_failed_body, missing));
            return;
        }
        if (Build.VERSION.SDK_INT >= 30) {
            Uri row = FileIo.rowUri(this, path);
            if (row != null) {
                try {
                    PendingIntent pi = MediaStore.createWriteRequest(getContentResolver(), Collections.singletonList(row));
                    startIntentSenderForResult(pi.getIntentSender(), REQ_WRITE, null, 0, 0, 0);
                    return;
                } catch (Throwable ignored) {
                }
            }
        }
        runAction(action, msg);
    }

    private void runAction(final int action, String msg) {
        final TagData want = pendingWant;
        if (want == null) {
            Toast.makeText(this, s(R.string.retry_open), Toast.LENGTH_SHORT).show();
            return;
        }
        setBusy(true, msg);
        io.execute(new Runnable() {
            public void run() {
                final File target = new File(path);
                final Uri row = FileIo.rowUri(EditorActivity.this, path);
                String err = null;
                List<Change> changes = null;
                MediaRefresh.Verdict verdict = null;
                File backup = null;
                boolean wrote = false;
                final List<String> unverified = new ArrayList<String>();
                TagData restored = null;
                try {
                    if (!target.exists() && row == null) throw new Exception(s(R.string.file_missing));
                    boolean direct = FileIo.canWriteByPath(path) && row == null;
                    File work = direct ? target : FileIo.copyOut(EditorActivity.this, path, row);

                    if (action == 1) {
                        backup = BackupStore.save(EditorActivity.this, target);
                        TagEngine.Result r = TagEngine.write(work, want);
                        changes = r.changes;
                        unverified.clear();
                        unverified.addAll(r.unverified);
                        if (!direct) FileIo.copyBack(EditorActivity.this, work, path, row);
                        if (!changes.isEmpty() && row != null) FileIo.updateRow(EditorActivity.this, row, want);
                        wrote = !changes.isEmpty();
                    } else {
                        BackupStore.Backup b = BackupStore.latest(EditorActivity.this, path);
                        if (b == null) throw new Exception(s(R.string.no_backup));
                        if (direct) {
                            if (!BackupStore.restore(b.file, target)) throw new Exception(s(R.string.restore_failed));
                        } else {
                            FileIo.copyBack(EditorActivity.this, b.file, path, row);
                        }
                        TagData now = TagEngine.read(target);
                        if (row != null) FileIo.updateRow(EditorActivity.this, row, now);
                        restored = now;
                        b.file.delete();
                        wrote = true;
                    }
                    if (!direct) FileIo.deleteQuiet(work);
                    if (wrote) verdict = scanAndWait(restored != null ? restored : want);
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                    ErrorLog.add(EditorActivity.this, s(R.string.screen_editor), err);
                }
                final String ferr = err;
                final List<String> funverified = unverified;
                final List<Change> fch = changes;
                final MediaRefresh.Verdict fv = verdict;
                final boolean fbackup = backup != null;
                final int fact = action;
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false, "");
                        if (ferr != null) {
                            status.setText(getString(R.string.save_stopped, ferr));
                            Sheet.message(EditorActivity.this, s(R.string.save_failed_title), getString(R.string.save_failed_body, ferr));
                            return;
                        }
                        if (fact == 2) {
                            Toast.makeText(EditorActivity.this, s(R.string.restored), Toast.LENGTH_SHORT).show();
                            load();
                            return;
                        }
                        if (fch == null || fch.isEmpty()) {
                            status.setText(s(R.string.no_change));
                            return;
                        }
                        load();
                        showResult(fch, fv, fbackup, funverified);
                    }
                });
            }
        });
    }

    private MediaRefresh.Verdict scanAndWait(TagData want) {
        final CountDownLatch latch = new CountDownLatch(1);
        final MediaRefresh.Verdict[] box = new MediaRefresh.Verdict[1];
        MediaRefresh.scanAndVerify(this, path, want.title, want.artist, want.album,
                new MediaRefresh.Callback() {
                    public void onScanned(String p, MediaRefresh.Verdict v) {
                        box[0] = v;
                        latch.countDown();
                    }
                });
        try {
            latch.await(12, TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
        }
        return box[0];
    }

    private void showResult(List<Change> changes, MediaRefresh.Verdict v, boolean backup,
                            List<String> unverified) {
        StringBuilder sb = new StringBuilder();
        sb.append(getString(R.string.saved_body)).append("\n");
        for (Change c : changes) {
            sb.append("\n").append(getString(R.string.change_line, fieldLabel(c.key), value(c), value2(c)));
        }
        sb.append("\n\n");
        if (v == null) {
            sb.append(getString(R.string.db_unknown));
        } else if (v.matches) {
            sb.append(s(R.string.db_ok));
        } else if (v.found) {
            sb.append(getString(R.string.db_stale, v.title));
        } else {
            sb.append(s(R.string.db_missing));
        }
        // What was written and then did not read back: said plainly, never hidden.
        if (unverified != null && !unverified.isEmpty()) {
            StringBuilder names = new StringBuilder();
            for (String n : unverified) {
                if (names.length() > 0) names.append("\u060c ");
                names.append(n);
            }
            sb.append("\n\n").append(getString(R.string.save_unverified, names.toString()));
        }
        if (backup) sb.append("\n\n").append(getString(R.string.backup_note));
        resultText.setText(sb.toString());
        resultBar.setVisibility(View.VISIBLE);
        resultBar.requestFocus();
    }

    private void undo() {
        if (busy) return;
        if (BackupStore.latest(this, path) == null) {
            Toast.makeText(this, s(R.string.no_backup), Toast.LENGTH_SHORT).show();
            return;
        }
        beginAction(2, s(R.string.restoring));
    }

    /** Every kept save for this file, with the time and what restoring it would change. */
    private void showUndoList() {
        if (busy) return;
        final java.util.List<File> backups = BackupStore.list(this, path);
        if (backups.isEmpty()) {
            Toast.makeText(this, s(R.string.no_backup), Toast.LENGTH_SHORT).show();
            return;
        }
        final Sheet.Handle h = Sheet.open(this, s(R.string.undo_list_title));
        TextView loading = Fmt.text(this, s(R.string.undo_loading), Fmt.T_FOOT, Fmt.MUTED, false);
        loading.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
        h.body.addView(loading);
        h.dialog.show();
        io.execute(new Runnable() {
            public void run() {
                final java.util.List<String> lines = new java.util.ArrayList<String>();
                TagData cur = null;
                try { cur = TagEngine.read(new File(path)); } catch (Throwable ignored) {}
                for (File b : backups) {
                    String detail;
                    try {
                        TagData old = TagEngine.read(b);
                        detail = cur == null ? "" : diffFields(old, cur);
                    } catch (Throwable t) {
                        detail = "";
                    }
                    lines.add(detail);
                }
                runOnUiThread(new Runnable() {
                    public void run() {
                        h.body.removeAllViews();
                        for (int i = 0; i < backups.size(); i++) {
                            final File b = backups.get(i);
                            String sub = lines.get(i).length() == 0 ? s(R.string.undo_no_detail)
                                    : getString(R.string.undo_changes, lines.get(i));
                            TextView when = Fmt.text(EditorActivity.this, BackupStore.stampOf(b), Fmt.T_SUB, Fmt.TEXT, true);
                            TextView what = Fmt.text(EditorActivity.this, sub, Fmt.T_FOOT, Fmt.MUTED, false);
                            what.setPadding(0, Fmt.dp(EditorActivity.this, 3), 0, 0);
                            LinearLayout col = new LinearLayout(EditorActivity.this);
                            col.setOrientation(LinearLayout.VERTICAL);
                            col.addView(when);
                            col.addView(what);
                            col.setPadding(0, Fmt.dp(EditorActivity.this, 10), 0, Fmt.dp(EditorActivity.this, 10));
                            col.setOnClickListener(new View.OnClickListener() {
                                public void onClick(View v) {
                                    h.dismiss();
                                    restoreBackup(b);
                                }
                            });
                            h.add(col);
                        }
                        h.dialog.show();
                    }
                });
            }
        });
    }

    /** Names the fields that differ between two tag snapshots, for the undo list. */
    private String diffFields(TagData a, TagData b) {
        StringBuilder sb = new StringBuilder();
        if (!eq(a.title, b.title)) add(sb, R.string.field_title);
        if (!eq(a.artist, b.artist)) add(sb, R.string.field_artist);
        if (!eq(a.album, b.album)) add(sb, R.string.field_album);
        if (!eq(a.albumArtist, b.albumArtist)) add(sb, R.string.field_album_artist);
        if (!eq(a.track, b.track)) add(sb, R.string.field_track);
        if (!eq(a.year, b.year)) add(sb, R.string.field_year);
        if (!eq(a.genre, b.genre)) add(sb, R.string.field_genre);
        if (!eq(a.comment, b.comment)) add(sb, R.string.field_comment);
        if (!eq(a.bpm, b.bpm)) add(sb, R.string.field_bpm);
        if (!eq(a.disc, b.disc)) add(sb, R.string.field_disc);
        if (a.hasCover != b.hasCover) add(sb, R.string.field_cover);
        return sb.toString();
    }

    private static boolean eq(String x, String y) {
        return (x == null ? "" : x).equals(y == null ? "" : y);
    }

    private void add(StringBuilder sb, int labelRes) {
        if (sb.length() > 0) sb.append("، ");
        sb.append(s(labelRes));
    }

    /** Restores one specific backup, the same way the single-step undo did. */
    private void restoreBackup(final File bak) {
        if (busy) return;
        setBusy(true, s(R.string.restoring));
        io.execute(new Runnable() {
            public void run() {
                String err = null;
                final File target = new File(path);
                final Uri row = FileIo.rowUri(EditorActivity.this, path);
                try {
                    boolean direct = FileIo.canWriteByPath(path) && row == null;
                    if (direct) {
                        if (!BackupStore.restore(bak, target)) throw new Exception(s(R.string.restore_failed));
                    } else {
                        FileIo.copyBack(EditorActivity.this, bak, path, row);
                    }
                    TagData now = TagEngine.read(target);
                    if (row != null) FileIo.updateRow(EditorActivity.this, row, now);
                } catch (Throwable t) {
                    err = String.valueOf(t.getMessage());
                }
                final String ferr = err;
                runOnUiThread(new Runnable() {
                    public void run() {
                        setBusy(false, "");
                        if (ferr != null) {
                            status.setText(getString(R.string.save_stopped, ferr));
                            Sheet.message(EditorActivity.this, s(R.string.save_failed_title), getString(R.string.save_failed_body, ferr));
                            return;
                        }
                        Toast.makeText(EditorActivity.this, s(R.string.restored), Toast.LENGTH_SHORT).show();
                        load();
                    }
                });
            }
        });
    }

    private void togglePlay() {
        try {
            if (player != null && player.isPlaying()) {
                player.pause();
                playBtn.setImageResource(R.drawable.ic_play);
                return;
            }
            if (player == null) {
                player = new android.media.MediaPlayer();
                player.setDataSource(path);
                player.prepare();
                player.setOnCompletionListener(new android.media.MediaPlayer.OnCompletionListener() {
                    public void onCompletion(android.media.MediaPlayer mp) {
                        playBtn.setImageResource(R.drawable.ic_play);
                    }
                });
            }
            applyRepeat();
            player.start();
            playBtn.setImageResource(R.drawable.ic_pause);
            durText.setText(fmtTime(player.getDuration()));
            ticker.removeCallbacks(tick);
            ticker.post(tick);
        } catch (Throwable t) {
            Toast.makeText(this, s(R.string.play_failed), Toast.LENGTH_SHORT).show();
        }
    }

    private void applyRepeat() {
        if (player == null) return;
        try { player.setLooping(repeatMode != 0); } catch (Throwable ignored) {}
    }

    private void cycleRepeat() {
        repeatMode = (repeatMode + 1) % 3;
        applyRepeat();
        updateRepeatUi();
    }

    private void updateRepeatUi() {
        if (repeatBtn == null) return;
        repeatBtn.setText(s(repeatMode == 0 ? R.string.repeat_off : repeatMode == 1 ? R.string.repeat_one : R.string.repeat_all));
        repeatBtn.setTextColor(repeatMode == 0 ? Fmt.MUTED : Fmt.PRIMARY);
    }

    private void refreshPosition() {
        if (player == null || seek == null) return;
        try {
            int dur = player.getDuration();
            int pos = player.getCurrentPosition();
            if (dur > 0) {
                if (!dragging) seek.setProgress((int) (1000L * pos / dur));
                durText.setText(fmtTime(dur));
                posText.setText(fmtTime(pos));
            }
        } catch (Throwable ignored) {}
    }

    private static String fmtTime(long ms) {
        if (ms < 0) ms = 0;
        long total = ms / 1000L;
        long m = total / 60L;
        long sec = total % 60L;
        return m + ":" + (sec < 10 ? "0" + sec : String.valueOf(sec));
    }

    private void fetchCover() {
        if (busy) return;
        final String artist = fArtist.getText().toString().trim();
        final String album = fAlbum.getText().toString().trim();
        final String title = fTitle.getText().toString().trim();
        if (artist.length() == 0 && album.length() == 0) {
            Toast.makeText(this, s(R.string.cover_not_found), Toast.LENGTH_SHORT).show();
            return;
        }
        status.setText(s(R.string.fetching_cover));
        io.execute(new Runnable() {
            public void run() {
                final CoverFetch.Hit hit = CoverFetch.resolve(EditorActivity.this, artist, album, title);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (hit.image != null) {
                            applyCoverBytes(hit.image, hit.source);
                            return;
                        }
                        final java.util.List<CoverFetch.Candidate> found = hit.candidates;
                        if (found.isEmpty()) {
                            status.setText(s(R.string.cover_not_found));
                            Sheet.message(EditorActivity.this, s(R.string.pick_cover), s(R.string.cover_not_found_body));
                            return;
                        }
                        status.setText("");
                        pickCandidate(found);
                    }
                });
            }
        });
    }

    private void pickCandidate(final java.util.List<CoverFetch.Candidate> found) {
        final Sheet.Handle h = Sheet.open(this, s(R.string.pick_cover));
        for (int i = 0; i < found.size(); i++) {
            final CoverFetch.Candidate c = found.get(i);
            final ImageView th = new ImageView(this);
            th.setScaleType(ImageView.ScaleType.CENTER_CROP);
            th.setBackground(Fmt.round(Fmt.SOFT, 8, this));
            th.setLayoutParams(new LinearLayout.LayoutParams(Fmt.dp(this, 56), Fmt.dp(this, 56)));
            String sub = (c.artist.length() > 0 ? c.artist + " \u2022 " : "") + c.source + " \u2022 " + c.size;
            LinearLayout row = Sheet.row(this, th, c.title, sub, null);
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    chooseCover(c);
                }
            });
            h.add(row);
            io.execute(new Runnable() {
                public void run() {
                    final byte[] img = CoverFetch.download(EditorActivity.this, c.url);
                    if (img == null) return;
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inSampleSize = 4;
                    final Bitmap bmp = BitmapFactory.decodeByteArray(img, 0, img.length, o);
                    runOnUiThread(new Runnable() { public void run() { if (bmp != null) th.setImageBitmap(bmp); } });
                }
            });
        }
        h.body.addView(Sheet.action(this, s(R.string.cancel), false, new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); }
        }));
        h.dialog.show();
    }

    private void applyCoverBytes(byte[] img, String source) {
        newCover = img;
        newCoverMime = CoverFetch.mimeOf(img);
        removeCover = false;
        shownCover = img;
        cover.setImageBitmap(BitmapFactory.decodeByteArray(img, 0, img.length));
        coverHint.setText(getString(R.string.cover_will_save, Math.max(1, img.length / 1024)));
        status.setText(source == null || source.length() == 0
                ? s(R.string.cover_found)
                : getString(R.string.cover_found_from, source));
    }

    private void chooseCover(final CoverFetch.Candidate c) {
        status.setText(s(R.string.fetching_cover));
        io.execute(new Runnable() {
            public void run() {
                final byte[] img = CoverFetch.download(EditorActivity.this, c.url);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (img == null) { status.setText(s(R.string.cover_not_found)); return; }
                        newCover = img;
                        newCoverMime = CoverFetch.mimeOf(img);
                        removeCover = false;
                        shownCover = img;
                        cover.setImageBitmap(BitmapFactory.decodeByteArray(img, 0, img.length));
                        coverHint.setText(getString(R.string.cover_will_save, Math.max(1, img.length / 1024)));
                        status.setText(getString(R.string.cover_found) + " \u2022 " + c.source);
                    }
                });
            }
        });
    }

    private void renameFromTags() {
        if (busy || path == null) return;
        String title = fTitle.getText().toString().trim();
        String artist = fArtist.getText().toString().trim();
        if (title.length() == 0) { Toast.makeText(this, s(R.string.no_change), Toast.LENGTH_SHORT).show(); return; }
        File src = new File(path);
        String ext = path.substring(path.lastIndexOf('.'));
        String album = fAlbum.getText().toString().trim();
        String track = fTrack.getText().toString().trim();
        String base;
        switch (Prefs.renamePattern(this)) {
            case 1: base = title; break;
            case 2: base = track.length() > 0 ? track + " - " + title : title; break;
            case 3: base = join(new String[]{artist, album, title}); break;
            default: base = join(new String[]{artist, title}); break;
        }
        base = base.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        if (base.length() > 90) base = base.substring(0, 90).trim();
        File dst = new File(src.getParentFile(), base + ext);
        if (dst.getAbsolutePath().equals(path)) return;
        int n = 2;
        while (dst.exists()) { dst = new File(src.getParentFile(), base + " (" + n + ")" + ext); n++; }
        // Nothing is renamed until he has seen the name it would become.
        final File target = dst;
        final Sheet.Handle h = Sheet.open(this, s(R.string.rename_preview_title));
        TextView from = Fmt.text(this, src.getName(), Fmt.T_FOOT, Fmt.MUTED, false);
        from.setPadding(0, Fmt.dp(this, 6), 0, Fmt.dp(this, 6));
        h.body.addView(from);
        TextView to = Fmt.text(this, target.getName(), Fmt.T_SUB, Fmt.TEXT, true);
        to.setPadding(0, 0, 0, Fmt.dp(this, 12));
        h.body.addView(to);
        h.body.addView(Sheet.action(this, s(R.string.rename_apply), true, new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                doRename(target);
            }
        }));
        h.body.addView(Sheet.action(this, s(R.string.cancel), false, new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); }
        }));
        h.dialog.show();
    }

    /** The parts he has, joined the way a file name reads. */
    private static String join(String[] parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.length() == 0) continue;
            if (sb.length() > 0) sb.append(" - ");
            sb.append(p);
        }
        return sb.toString();
    }

    private void doRename(File dst) {
        File src = new File(path);
        String ext = path.substring(path.lastIndexOf('.'));
        final String oldPath = path;
        try {
            if (!src.renameTo(dst)) throw new Exception();
            path = dst.getAbsolutePath();
            Uri stale = FileIo.rowUri(this, oldPath);
            if (stale != null) {
                try { getContentResolver().delete(stale, null, null); } catch (Throwable ignored) {}
            }
            MediaRefresh.scanAndVerify(this, path, "", "", "", null);
            Toast.makeText(this, getString(R.string.renamed_to, dst.getName()), Toast.LENGTH_LONG).show();
            load();
        } catch (Throwable t) {
            Toast.makeText(this, s(R.string.rename_failed), Toast.LENGTH_SHORT).show();
        }
    }

    private void refreshUndo() {
        int n = BackupStore.count(this, path);
        undoBtn.setVisibility(n > 0 ? View.VISIBLE : View.GONE);
        undoBtn.setText(getString(R.string.undo_with_count, n));
    }

    private void setBusy(boolean b, String msg) {
        busy = b;
        Fmt.setEnabled(saveBtn, !b);
        Fmt.setEnabled(undoBtn, !b);
        Fmt.setEnabled(coverBtn, !b);
        Fmt.setEnabled(removeCoverBtn, !b);
        if (msg.length() > 0) status.setText(msg);
        saveBtn.setText(b ? s(R.string.saving) : s(R.string.save_to_file));
    }

    private String value(Change c) {
        if (!"cover".equals(c.key)) return c.before;
        return "none".equals(c.before) ? getString(R.string.value_cover_none) : getString(R.string.value_cover_old);
    }

    private String value2(Change c) {
        if (!"cover".equals(c.key)) return c.after;
        if ("removed".equals(c.after)) return getString(R.string.value_cover_removed);
        return getString(R.string.value_cover_new);
    }

    private String fieldLabel(String key) {
        if ("title".equals(key)) return s(R.string.field_title);
        if ("artist".equals(key)) return s(R.string.field_artist);
        if ("album".equals(key)) return s(R.string.field_album);
        if ("albumArtist".equals(key)) return s(R.string.field_album_artist);
        if ("year".equals(key)) return s(R.string.field_year);
        if ("genre".equals(key)) return s(R.string.field_genre);
        if ("track".equals(key)) return s(R.string.field_track);
        if ("cover".equals(key)) return s(R.string.cover_label);
        return key;
    }
}
