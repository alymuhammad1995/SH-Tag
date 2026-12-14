package com.aly.audiotagger;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/**
 * The full player. It owns no playback: it draws PlayerState and sends commands to
 * PlaybackService, so the widgets, the notification and this screen always agree.
 */
public class PlayerActivity extends Activity {

    private LinearLayout root;
    private FrameLayout artWrap;
    private ImageView art, heart, playBtn, shuffleBtn, repeatBtn, collapse, more;
    private TextView title, artist, posText, durText, repeatOne, grabber;
    private SeekBar progress, volume;
    private LinearLayout lyricsPanel;
    private TextView lyricsText;
    private ScrollView lyricsScroll;
    private View spacer;
    private boolean dragging;
    private boolean lyricsOpen;
    private String shownCoverPath = "";
    private int artSide;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        public void run() {
            refreshPosition();
            ui.postDelayed(this, 500);
        }
    };

    private final BroadcastReceiver stateReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refresh();
        }
    };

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
        PlayerState.load(this);
        setContentView(buildUi());
        refresh();
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            registerReceiver(stateReceiver, new IntentFilter(PlaybackService.ACTION_STATE));
        } catch (Throwable ignored) {
        }
        refresh();
        ui.removeCallbacks(tick);
        ui.post(tick);
    }

    @Override
    protected void onPause() {
        super.onPause();
        ui.removeCallbacks(tick);
        try {
            unregisterReceiver(stateReceiver);
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ layout

    private View buildUi() {
        FrameLayout shell = new FrameLayout(this);
        shell.setBackgroundColor(Fmt.BG);
        shell.setLayoutDirection(LocaleHelper.direction(this));

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(Fmt.dp(this, 24), 0, Fmt.dp(this, 24), Fmt.dp(this, 24));

        // grabber
        grabber = new TextView(this);
        GradientDrawable grab = Fmt.round(Fmt.LINE, 2, this);
        grabber.setBackground(grab);
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(Fmt.dp(this, 36), Fmt.dp(this, 4));
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        gp.topMargin = Fmt.dp(this, 10);
        root.addView(grabber, gp);

        // top row: more on one edge, the title in the middle, collapse on the other
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 48));
        tp.topMargin = Fmt.dp(this, 14);
        root.addView(top, tp);

        more = iconButton(R.drawable.ic_more, Fmt.TEXT, s(R.string.player_title), new View.OnClickListener() {
            public void onClick(View v) { showMore(); }
        });
        top.addView(more, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));

        TextView head = Fmt.text(this, s(R.string.player_title), 15, Fmt.TEXT, true);
        head.setGravity(Gravity.CENTER);
        top.addView(head, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        collapse = iconButton(R.drawable.ic_chevron_down, Fmt.TEXT, s(R.string.close_player), new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        top.addView(collapse, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));

        // artwork, sized from the screen so nothing below it is pushed off
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        artSide = Math.max(Fmt.dp(this, 180), Math.min(dm.widthPixels - Fmt.dp(this, 82),
                dm.heightPixels - Fmt.dp(this, 430)));
        artWrap = new FrameLayout(this);
        artWrap.setBackground(Fmt.round(Fmt.SOFT, 12, this));
        artWrap.setElevation(Fmt.dp(this, 10));
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artWrap.addView(art, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(artSide, artSide);
        ap.gravity = Gravity.CENTER_HORIZONTAL;
        ap.topMargin = Fmt.dp(this, 16);
        root.addView(artWrap, ap);

        // title, artist, favourite
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ip.topMargin = Fmt.dp(this, 33);
        root.addView(info, ip);

        heart = iconButton(R.drawable.ic_heart, Fmt.MUTED, s(R.string.favourite_add), new View.OnClickListener() {
            public void onClick(View v) { toggleFavourite(); }
        });
        info.addView(heart, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int end = LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT;
        title = Fmt.text(this, "", 22, Fmt.TEXT, true);
        title.setGravity(end);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(title);
        artist = Fmt.text(this, "", 16, Fmt.MUTED, false);
        artist.setGravity(end);
        artist.setSingleLine(true);
        artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artist.setPadding(0, Fmt.dp(this, 4), 0, 0);
        col.addView(artist);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        cp.setMarginStart(Fmt.dp(this, 8));
        info.addView(col, cp);

        // progress: times, then the track
        LinearLayout times = new LinearLayout(this);
        times.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tsp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tsp.topMargin = Fmt.dp(this, 14);
        root.addView(times, tsp);
        durText = Fmt.text(this, "0:00", 13, Fmt.MUTED, false);
        times.addView(durText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        posText = Fmt.text(this, "0:00", 13, Fmt.MUTED, false);
        posText.setGravity(LocaleHelper.isRtl(this) ? Gravity.LEFT : Gravity.RIGHT);
        times.addView(posText);

        progress = new SeekBar(this);
        progress.setMax(1000);
        progress.setProgressDrawable(seekTrack());
        progress.setThumb(getResources().getDrawable(R.drawable.seek_thumb));
        progress.setSplitTrack(false);
        progress.setMinimumHeight(Fmt.dp(this, 4));
        progress.setMaxHeight(Fmt.dp(this, 4));
        progress.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
        progress.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int value, boolean fromUser) {
                if (fromUser) {
                    int dur = Math.max(1, PlayerState.durationMs);
                    posText.setText(fmt((long) (dur * value / 1000f)));
                }
            }
            public void onStartTrackingTouch(SeekBar sb) { dragging = true; }
            public void onStopTrackingTouch(SeekBar sb) {
                dragging = false;
                PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_SEEK,
                        (int) (PlayerState.durationMs * sb.getProgress() / 1000f));
            }
        });
        root.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // transport, always left to right like a transport
        LinearLayout transport = new LinearLayout(this);
        transport.setOrientation(LinearLayout.HORIZONTAL);
        transport.setGravity(Gravity.CENTER_VERTICAL);
        transport.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 60));
        trp.topMargin = Fmt.dp(this, 18);
        root.addView(transport, trp);

        shuffleBtn = iconButton(R.drawable.ic_shuffle, Fmt.MUTED, s(R.string.shuffle), new View.OnClickListener() {
            public void onClick(View v) { PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_SHUFFLE, 0); }
        });
        transport.addView(shuffleBtn, weightCell(1f));

        ImageView prev = iconButton(R.drawable.ic_prev_solid, Fmt.TEXT, s(R.string.previous), new View.OnClickListener() {
            public void onClick(View v) { PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_PREV, 0); }
        });
        transport.addView(prev, weightCell(1f));

        FrameLayout playWrap = new FrameLayout(this);
        playBtn = new ImageView(this);
        playBtn.setImageResource(R.drawable.ic_play_solid);
        playBtn.setColorFilter(Fmt.TEXT);
        playBtn.setContentDescription(s(R.string.play_pause));
        playWrap.addView(playBtn, new FrameLayout.LayoutParams(Fmt.dp(this, 40), Fmt.dp(this, 40), Gravity.CENTER));
        playWrap.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_TOGGLE, 0); }
        });
        Fmt.pressable(playWrap);
        LinearLayout.LayoutParams pwp = weightCell(1.4f);
        transport.addView(playWrap, pwp);

        ImageView next = iconButton(R.drawable.ic_next_solid, Fmt.TEXT, s(R.string.next), new View.OnClickListener() {
            public void onClick(View v) { PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_NEXT, 0); }
        });
        transport.addView(next, weightCell(1f));

        FrameLayout repeatWrap = new FrameLayout(this);
        repeatBtn = new ImageView(this);
        repeatBtn.setImageResource(R.drawable.ic_repeat);
        repeatBtn.setColorFilter(Fmt.MUTED);
        repeatBtn.setContentDescription(s(R.string.repeat));
        repeatWrap.addView(repeatBtn, new FrameLayout.LayoutParams(Fmt.dp(this, 24), Fmt.dp(this, 24), Gravity.CENTER));
        repeatOne = Fmt.text(this, "1", 9, Fmt.MUTED, true);
        repeatOne.setGravity(Gravity.CENTER);
        repeatOne.setVisibility(View.GONE);
        repeatWrap.addView(repeatOne, new FrameLayout.LayoutParams(Fmt.dp(this, 12), Fmt.dp(this, 12), Gravity.CENTER));
        repeatWrap.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_REPEAT, 0); }
        });
        Fmt.pressable(repeatWrap);
        transport.addView(repeatWrap, weightCell(1f));

        // volume
        LinearLayout vol = new LinearLayout(this);
        vol.setOrientation(LinearLayout.HORIZONTAL);
        vol.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 40));
        vp.topMargin = Fmt.dp(this, 10);
        root.addView(vol, vp);
        ImageView loud = new ImageView(this);
        loud.setImageResource(R.drawable.ic_speaker);
        loud.setColorFilter(Fmt.MUTED);
        vol.addView(loud, new LinearLayout.LayoutParams(Fmt.dp(this, 20), Fmt.dp(this, 20)));
        volume = new SeekBar(this);
        volume.setMax(100);
        volume.setProgressDrawable(seekTrack());
        volume.setThumb(getResources().getDrawable(R.drawable.seek_thumb));
        volume.setSplitTrack(false);
        volume.setMinimumHeight(Fmt.dp(this, 4));
        volume.setMaxHeight(Fmt.dp(this, 4));
        volume.setPadding(Fmt.dp(this, 8), Fmt.dp(this, 10), Fmt.dp(this, 8), Fmt.dp(this, 10));
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar sb, int value, boolean fromUser) {
                if (fromUser) PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_VOLUME, value);
            }
            public void onStartTrackingTouch(SeekBar sb) {}
            public void onStopTrackingTouch(SeekBar sb) {}
        });
        vol.addView(volume, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        ImageView quiet = new ImageView(this);
        quiet.setImageResource(R.drawable.ic_speaker_low);
        quiet.setColorFilter(Fmt.MUTED);
        vol.addView(quiet, new LinearLayout.LayoutParams(Fmt.dp(this, 20), Fmt.dp(this, 20)));

        spacer = new View(this);
        root.addView(spacer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // the four labelled buttons
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER);
        root.addView(bottom, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 64)));

        bottom.addView(labelled(R.drawable.ic_edit, R.string.editor_title, new View.OnClickListener() {
            public void onClick(View v) { openEditor(); }
        }), weightCell(1f));
        bottom.addView(labelled(R.drawable.ic_lyrics, R.string.lyrics, new View.OnClickListener() {
            public void onClick(View v) { toggleLyrics(); }
        }), weightCell(1f));
        bottom.addView(labelled(R.drawable.ic_queue, R.string.queue, new View.OnClickListener() {
            public void onClick(View v) { showQueue(); }
        }), weightCell(1f));
        bottom.addView(labelled(R.drawable.ic_share, R.string.share, new View.OnClickListener() {
            public void onClick(View v) { share(); }
        }), weightCell(1f));

        shell.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // lyrics slide up over the artwork
        lyricsPanel = new LinearLayout(this);
        lyricsPanel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable lb = Fmt.round(Fmt.CARD, 16, this);
        lyricsPanel.setBackground(lb);
        lyricsPanel.setElevation(Fmt.dp(this, 12));
        lyricsPanel.setPadding(Fmt.dp(this, 18), Fmt.dp(this, 14), Fmt.dp(this, 18), Fmt.dp(this, 14));
        TextView lh = Fmt.text(this, s(R.string.lyrics), 15, Fmt.TEXT, true);
        lh.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
        lyricsPanel.addView(lh);
        lyricsScroll = new ScrollView(this);
        lyricsText = Fmt.text(this, "", 16, Fmt.TEXT, false);
        lyricsText.setLineSpacing(Fmt.dp(this, 4), 1f);
        lyricsText.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
        lyricsScroll.addView(lyricsText);
        lyricsPanel.addView(lyricsScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView closeLyrics = Fmt.text(this, s(R.string.done), 15, Fmt.PRIMARY, true);
        closeLyrics.setGravity(Gravity.CENTER);
        closeLyrics.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 4));
        closeLyrics.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleLyrics(); }
        });
        Fmt.pressable(closeLyrics);
        lyricsPanel.addView(closeLyrics);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(artSide, artSide);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        // Grabber margin + grabber + top row margin + top row + artwork margin.
        lp.topMargin = Fmt.dp(this, 10 + 4 + 14 + 48 + 16);
        shell.addView(lyricsPanel, lp);
        lyricsPanel.setVisibility(View.GONE);

        return shell;
    }

    /**
     * A 4dp track with the filled part in the text colour: white in the dark player, which is
     * what the design shows, and black in the light one, where white would vanish.
     */
    private android.graphics.drawable.Drawable seekTrack() {
        android.graphics.drawable.GradientDrawable back = Fmt.round(Fmt.LINE, 2, this);
        android.graphics.drawable.GradientDrawable fill = Fmt.round(Fmt.TEXT, 2, this);
        android.graphics.drawable.ClipDrawable clip = new android.graphics.drawable.ClipDrawable(
                fill, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layer = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{back, clip});
        layer.setId(0, android.R.id.background);
        layer.setId(1, android.R.id.progress);
        return layer;
    }

    private LinearLayout.LayoutParams weightCell(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w);
    }

    private ImageView iconButton(int res, int color, String desc, View.OnClickListener l) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setColorFilter(color);
        v.setContentDescription(desc);
        v.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12));
        v.setOnClickListener(l);
        Fmt.pressable(v);
        return v;
    }

    /** One of the four bottom buttons: a glyph over its label. */
    private LinearLayout labelled(int iconRes, int labelRes, View.OnClickListener l) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(Fmt.MUTED);
        b.addView(ic, new LinearLayout.LayoutParams(Fmt.dp(this, 24), Fmt.dp(this, 24)));
        TextView t = Fmt.text(this, s(labelRes), 11, Fmt.MUTED, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Fmt.dp(this, 6), 0, 0);
        b.addView(t);
        b.setOnClickListener(l);
        Fmt.pressable(b);
        return b;
    }

    // ------------------------------------------------------------------ state

    private void refresh() {
        boolean has = PlayerState.hasTrack();
        title.setText(has ? PlayerState.title : s(R.string.nothing_playing));
        artist.setText(has ? PlayerState.artist : "");
        playBtn.setImageResource(PlayerState.playing ? R.drawable.ic_pause_solid : R.drawable.ic_play_solid);
        playBtn.setColorFilter(Fmt.TEXT);

        boolean fav = has && PlayerState.isFavourite(this, PlayerState.path);
        heart.setImageResource(fav ? R.drawable.ic_heart_filled : R.drawable.ic_heart);
        heart.setColorFilter(fav ? Fmt.ACCENT_RED : Fmt.MUTED);
        heart.setContentDescription(s(fav ? R.string.favourite_remove : R.string.favourite_add));

        shuffleBtn.setColorFilter(PlayerState.shuffle ? Fmt.ACCENT_RED : Fmt.MUTED);
        boolean rep = PlayerState.repeat != PlayerState.REPEAT_OFF;
        repeatBtn.setColorFilter(rep ? Fmt.ACCENT_RED : Fmt.MUTED);
        repeatOne.setVisibility(PlayerState.repeat == PlayerState.REPEAT_ONE ? View.VISIBLE : View.GONE);
        repeatOne.setTextColor(Fmt.ACCENT_RED);

        durText.setText(fmt(PlayerState.durationMs));
        if (!dragging) {
            int dur = Math.max(1, PlayerState.durationMs);
            progress.setProgress((int) (1000L * Math.max(0, Math.min(PlayerState.positionMs, dur)) / dur));
            posText.setText(fmt(PlayerState.positionMs));
        }
        volume.setProgress(PlaybackService.volumePercent(this));

        if (!PlayerState.path.equals(shownCoverPath)) {
            shownCoverPath = PlayerState.path;
            loadArtwork();
        }
        if (!has) art.setImageDrawable(null);
    }

    private void refreshPosition() {
        if (dragging) return;
        int dur = Math.max(1, PlayerState.durationMs);
        int pos = Math.max(0, Math.min(PlayerState.positionMs, dur));
        progress.setProgress((int) (1000L * pos / dur));
        posText.setText(fmt(pos));
        durText.setText(fmt(PlayerState.durationMs));
    }

    /** The cover, read and rounded off the main thread; the cache makes a return instant. */
    private void loadArtwork() {
        final String path = PlayerState.path;
        if (path == null || path.length() == 0) return;
        final int side = artSide;
        art.setTag(path);
        new Thread(new Runnable() {
            public void run() {
                final Bitmap bmp = Widgets.cover(PlayerActivity.this, path, side, 12);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (!path.equals(art.getTag())) return;
                        if (bmp != null) {
                            art.setImageBitmap(bmp);
                            artWrap.setBackground(null);
                        } else {
                            art.setImageResource(R.drawable.ic_note);
                            art.setColorFilter(Fmt.MUTED);
                            artWrap.setBackground(Fmt.round(Fmt.SOFT, 12, PlayerActivity.this));
                        }
                    }
                });
            }
        }).start();
    }

    private static String fmt(long ms) {
        if (ms < 0) ms = 0;
        long total = ms / 1000L;
        return (total / 60L) + ":" + (total % 60L < 10 ? "0" : "") + (total % 60L);
    }

    // ------------------------------------------------------------------ actions

    private void toggleFavourite() {
        if (!PlayerState.hasTrack()) return;
        boolean now = PlayerState.toggleFavourite(this, PlayerState.path);
        refresh();
        android.widget.Toast.makeText(this, s(now ? R.string.favourite_add : R.string.favourite_remove),
                android.widget.Toast.LENGTH_SHORT).show();
    }

    private void openEditor() {
        if (!PlayerState.hasTrack()) return;
        Intent i = new Intent(this, EditorActivity.class);
        i.putExtra("path", PlayerState.path);
        startActivity(i);
    }

    private void share() {
        if (!PlayerState.hasTrack()) return;
        String line = getString(R.string.share_line,
                PlayerState.title == null ? "" : PlayerState.title,
                PlayerState.artist == null ? "" : PlayerState.artist);
        Intent i = new Intent(Intent.ACTION_SEND);
        i.setType("text/plain");
        i.putExtra(Intent.EXTRA_TEXT, line + "\n" + PlayerState.path);
        try {
            startActivity(Intent.createChooser(i, s(R.string.share)));
        } catch (Throwable ignored) {
        }
    }

    private void showMore() {
        final Sheet.Handle h = Sheet.open(this, PlayerState.hasTrack() ? PlayerState.title : s(R.string.player_title));
        TextView sleep = sheetRow(s(R.string.sleep_timer));
        sleep.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                showSleepTimer();
            }
        });
        h.add(sleep);
        TextView share = sheetRow(s(R.string.share));
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                share();
            }
        });
        h.add(share);
        h.dialog.show();
    }

    private TextView sheetRow(String label) {
        TextView t = Fmt.text(this, label, Fmt.T_SUB, Fmt.PRIMARY, true);
        t.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        t.setMinimumHeight(Fmt.dp(this, 48));
        Fmt.pressable(t);
        return t;
    }

    private void showSleepTimer() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.sleep_timer));
        int[] minutes = {5, 10, 15, 30, 60};
        for (final int m : minutes) {
            TextView t = sheetRow(getResources().getQuantityString(R.plurals.minutes, m, m));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    setSleep(m);
                }
            });
            h.add(t);
        }
        TextView off = Fmt.text(this, s(R.string.sleep_off), Fmt.T_SUB, Fmt.MUTED, true);
        off.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        off.setMinimumHeight(Fmt.dp(this, 48));
        off.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                setSleep(0);
            }
        });
        Fmt.pressable(off);
        h.add(off);
        h.dialog.show();
    }

    private void setSleep(int minutes) {
        if (PlaybackService.current != null) {
            PlaybackService.current.setSleepTimer(minutes);
            if (minutes > 0) {
                android.widget.Toast.makeText(this, getString(R.string.sleep_set, minutes),
                        android.widget.Toast.LENGTH_SHORT).show();
            }
        }
    }

    private void showQueue() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.queue));
        final java.util.List<String> paths = PlaybackService.queueSnapshot();
        final java.util.List<String> titles = PlaybackService.titlesSnapshot();
        if (paths.isEmpty()) {
            TextView none = Fmt.text(this, s(R.string.nothing_playing), Fmt.T_SUB, Fmt.MUTED, false);
            none.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
            h.add(none);
            h.dialog.show();
            return;
        }
        for (int i = 0; i < paths.size(); i++) {
            final int at = i;
            String name = i < titles.size() && titles.get(i).length() > 0 ? titles.get(i) : fileName(paths.get(i));
            boolean current = i == PlayerState.queueIndex;
            LinearLayout row = Sheet.row(this, null, name,
                    current ? s(R.string.playing_now_marker) : "", null);
            if (current) {
                TextView t = (TextView) ((LinearLayout) row.getChildAt(0)).getChildAt(0);
                t.setTextColor(Fmt.PRIMARY);
            }
            row.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    Intent i2 = new Intent(PlayerActivity.this, PlaybackService.class);
                    i2.putExtra(PlaybackService.CMD, PlaybackService.CMD_PLAY_INDEX);
                    i2.putExtra(PlaybackService.EXTRA_INDEX, at);
                    try {
                        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(i2);
                        else startService(i2);
                    } catch (Throwable ignored) {
                    }
                }
            });
            h.add(row);
        }
        h.dialog.show();
    }

    private static String fileName(String path) {
        int slash = path == null ? -1 : path.lastIndexOf('/');
        return slash < 0 ? String.valueOf(path) : path.substring(slash + 1);
    }

    private void toggleLyrics() {
        if (lyricsOpen) {
            lyricsOpen = false;
            lyricsPanel.animate().translationY(lyricsPanel.getHeight()).alpha(0f).setDuration(180)
                    .withEndAction(new Runnable() {
                        public void run() { lyricsPanel.setVisibility(View.GONE); }
                    }).start();
            return;
        }
        if (!PlayerState.hasTrack()) return;
        lyricsOpen = true;
        lyricsText.setText("");
        lyricsPanel.setVisibility(View.VISIBLE);
        lyricsPanel.setAlpha(1f);
        lyricsPanel.setTranslationY(lyricsPanel.getHeight() > 0 ? lyricsPanel.getHeight() : artSide);
        lyricsPanel.animate().translationY(0f).setDuration(220).start();
        final String path = PlayerState.path;
        new Thread(new Runnable() {
            public void run() {
                final String words = com.aly.audiotagger.core.TagEngine.readLyrics(new java.io.File(path));
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (!path.equals(PlayerState.path)) return;
                        lyricsText.setText(words == null || words.trim().length() == 0
                                ? s(R.string.no_lyrics) : words);
                        Fonts.apply(lyricsText);
                    }
                });
            }
        }).start();
    }
}
