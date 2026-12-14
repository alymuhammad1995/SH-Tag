package com.aly.audiotagger;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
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
 * The full player, built to the approved image: the artwork's own colour glows behind
 * everything and fades to black, the artwork carries the file's real quality badge, and the
 * utility row above the progress bar holds repeat, shuffle, the queue and share.
 * It owns no playback: it draws PlayerState and sends commands to PlaybackService.
 */
public class PlayerActivity extends Activity {

    private View glow;
    private FrameLayout artWrap;
    private ImageView art, heart, playBtn, shuffleBtn, repeatBtn, collapse;
    private TextView title, artist, posText, durText, repeatOne, badgeFormat, badgeDetail;
    private LinearLayout badge;
    private SeekBar progress, volume;
    private LinearLayout lyricsPanel, lyricsList;
    private TextView lyricsText;
    private ScrollView lyricsScroll;
    private final java.util.List<Long> lyricTimes = new java.util.ArrayList<Long>();
    private int lyricAt = -1;
    private boolean dragging, lyricsOpen;
    private String shownCoverPath = "";
    private int artSide, glowColor;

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
        Fmt.SCALE = Prefs.textScale(this);
        Fmt.statusBar(this);
        PlayerState.load(this);
        View shellRoot = buildUi();
        setContentView(shellRoot);
        Fmt.edgeToEdge(this, shellRoot);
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
        // Nothing loaded yet in this process: bring the last track back, paused where he left it.
        if (PlayerState.hasTrack()) PlaybackService.restore(this);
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
        shell.setBackgroundColor(0xFF040405);
        shell.setLayoutDirection(LocaleHelper.direction(this));

        glow = new View(this);
        shell.addView(glow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        // ---- top row: headphones, page dots, collapse
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(Fmt.dp(this, 15), 0, Fmt.dp(this, 15), 0);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 48));
        tp.topMargin = Fmt.dp(this, 8);
        root.addView(top, tp);

        ImageView phones = icon(R.drawable.ic_headphones, 0xFFFFFFFF, s(R.string.player_title), new View.OnClickListener() {
            public void onClick(View v) { showMore(); }
        });
        top.addView(phones, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));

        LinearLayout dots = new LinearLayout(this);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER);
        for (int i = 0; i < 2; i++) {
            View dot = new View(this);
            GradientDrawable d = Fmt.round(i == 0 ? 0x66FFFFFF : 0xFFFFFFFF, 3, this);
            dot.setBackground(d);
            LinearLayout.LayoutParams dp = new LinearLayout.LayoutParams(Fmt.dp(this, i == 0 ? 8 : 22), Fmt.dp(this, 6));
            dp.setMarginStart(Fmt.dp(this, 6));
            dots.addView(dot, dp);
        }
        top.addView(dots, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        collapse = icon(R.drawable.ic_chevron_down, 0xFFFFFFFF, s(R.string.close_player), new View.OnClickListener() {
            public void onClick(View v) { finish(); }
        });
        top.addView(collapse, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));

        // ---- artwork with the quality badge inside its lower corner
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        artSide = Math.max(Fmt.dp(this, 180), Math.min(dm.widthPixels - Fmt.dp(this, 84),
                dm.heightPixels - Fmt.dp(this, 470)));
        artWrap = new FrameLayout(this);
        artWrap.setBackground(Fmt.round(0x22FFFFFF, 16, this));
        artWrap.setElevation(Fmt.dp(this, 12));
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        artWrap.addView(art, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        badge = new LinearLayout(this);
        badge.setOrientation(LinearLayout.HORIZONTAL);
        badge.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable badgeBg = Fmt.round(0xE6000000, 14, this);
        badge.setBackground(badgeBg);
        badge.setPadding(Fmt.dp(this, 4), Fmt.dp(this, 4), Fmt.dp(this, 14), Fmt.dp(this, 4));
        badgeFormat = Fmt.text(this, "", 11, 0xFF000000, true);
        badgeFormat.setGravity(Gravity.CENTER);
        badgeFormat.setBackground(Fmt.round(0xFFFFFFFF, 10, this));
        badgeFormat.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 4), Fmt.dp(this, 10), Fmt.dp(this, 4));
        badge.addView(badgeFormat);
        badgeDetail = Fmt.text(this, "", 11, 0xFFFFFFFF, false);
        badgeDetail.setPadding(Fmt.dp(this, 10), 0, 0, 0);
        badge.addView(badgeDetail);
        FrameLayout.LayoutParams bp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.gravity = Gravity.BOTTOM | Gravity.END;
        bp.setMargins(0, 0, Fmt.dp(this, 12), Fmt.dp(this, 12));
        artWrap.addView(badge, bp);

        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(artSide, artSide);
        ap.gravity = Gravity.CENTER_HORIZONTAL;
        ap.topMargin = Fmt.dp(this, 18);
        root.addView(artWrap, ap);

        // ---- heart, title, artist
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.HORIZONTAL);
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setPadding(Fmt.dp(this, 18), 0, Fmt.dp(this, 18), 0);
        LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        ip.topMargin = Fmt.dp(this, 10);
        root.addView(info, ip);

        heart = icon(R.drawable.ic_heart, 0xFFFFFFFF, s(R.string.favourite_add), new View.OnClickListener() {
            public void onClick(View v) { toggleFavourite(); }
        });
        info.addView(heart, new LinearLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int end = LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT;
        title = Fmt.text(this, "", 26, 0xFFFFFFFF, true);
        title.setGravity(end);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        col.addView(title);
        artist = Fmt.text(this, "", 16, 0xB3FFFFFF, false);
        artist.setGravity(end);
        artist.setSingleLine(true);
        artist.setEllipsize(android.text.TextUtils.TruncateAt.END);
        artist.setPadding(0, Fmt.dp(this, 2), 0, 0);
        col.addView(artist);
        info.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // ---- utility row: share, queue, shuffle, repeat
        LinearLayout utility = new LinearLayout(this);
        utility.setOrientation(LinearLayout.HORIZONTAL);
        utility.setGravity(Gravity.CENTER_VERTICAL);
        utility.setPadding(Fmt.dp(this, 22), 0, Fmt.dp(this, 22), 0);
        LinearLayout.LayoutParams up = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 48));
        up.topMargin = Fmt.dp(this, 26);
        root.addView(utility, up);

        utility.addView(icon(R.drawable.ic_share, 0xFFFFFFFF, s(R.string.share), new View.OnClickListener() {
            public void onClick(View v) { share(); }
        }), cell(1f));
        utility.addView(icon(R.drawable.ic_queue, 0xFFFFFFFF, s(R.string.queue), new View.OnClickListener() {
            public void onClick(View v) { showQueue(); }
        }), cell(1f));
        shuffleBtn = icon(R.drawable.ic_shuffle, 0xFFFFFFFF, s(R.string.shuffle), new View.OnClickListener() {
            public void onClick(View v) { PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_SHUFFLE, 0); }
        });
        utility.addView(shuffleBtn, cell(1f));

        FrameLayout repeatWrap = new FrameLayout(this);
        repeatBtn = new ImageView(this);
        repeatBtn.setImageResource(R.drawable.ic_repeat);
        repeatBtn.setColorFilter(0xFFFFFFFF);
        repeatBtn.setContentDescription(s(R.string.repeat));
        repeatBtn.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12));
        repeatWrap.addView(repeatBtn, new FrameLayout.LayoutParams(Fmt.dp(this, 48), Fmt.dp(this, 48), Gravity.CENTER));
        repeatOne = Fmt.text(this, "1", 9, 0xFFFFFFFF, true);
        repeatOne.setGravity(Gravity.CENTER);
        repeatOne.setVisibility(View.GONE);
        repeatWrap.addView(repeatOne, new FrameLayout.LayoutParams(Fmt.dp(this, 12), Fmt.dp(this, 12), Gravity.CENTER));
        repeatWrap.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_REPEAT, 0); }
        });
        Fmt.pressable(repeatWrap);
        utility.addView(repeatWrap, cell(1f));

        // ---- progress bar, then the times under it
        LinearLayout seekWrap = new LinearLayout(this);
        seekWrap.setOrientation(LinearLayout.VERTICAL);
        seekWrap.setPadding(Fmt.dp(this, 26), 0, Fmt.dp(this, 26), 0);
        root.addView(seekWrap, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        progress = new SeekBar(this);
        progress.setMax(1000);
        progress.setProgressDrawable(seekTrack(0x33FFFFFF, 0xFFFFFFFF));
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
        seekWrap.addView(progress, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout times = new LinearLayout(this);
        times.setOrientation(LinearLayout.HORIZONTAL);
        durText = Fmt.text(this, "0:00", 13, 0x99FFFFFF, false);
        times.addView(durText, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        posText = Fmt.text(this, "0:00", 13, 0x99FFFFFF, false);
        posText.setGravity(LocaleHelper.isRtl(this) ? Gravity.LEFT : Gravity.RIGHT);
        times.addView(posText);
        seekWrap.addView(times);

        // ---- transport: previous, the white rounded play button, next
        LinearLayout transport = new LinearLayout(this);
        transport.setOrientation(LinearLayout.HORIZONTAL);
        transport.setGravity(Gravity.CENTER_VERTICAL);
        transport.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        transport.setPadding(Fmt.dp(this, 22), 0, Fmt.dp(this, 22), 0);
        LinearLayout.LayoutParams trp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 76));
        trp.topMargin = Fmt.dp(this, 8);
        root.addView(transport, trp);

        transport.addView(icon(R.drawable.ic_prev_solid, 0xFFFFFFFF, s(R.string.previous), new View.OnClickListener() {
            public void onClick(View v) { PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_PREV, 0); }
        }), cell(1f));

        FrameLayout playWrap = new FrameLayout(this);
        GradientDrawable playBg = Fmt.round(0xFFFFFFFF, 16, this);
        playWrap.setBackground(playBg);
        playWrap.setElevation(Fmt.dp(this, 6));
        playBtn = new ImageView(this);
        playBtn.setImageResource(R.drawable.ic_play_solid);
        playBtn.setColorFilter(0xFF0A0A0B);
        playBtn.setContentDescription(s(R.string.play_pause));
        playWrap.addView(playBtn, new FrameLayout.LayoutParams(Fmt.dp(this, 30), Fmt.dp(this, 30), Gravity.CENTER));
        playWrap.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_TOGGLE, 0); }
        });
        Fmt.pressable(playWrap);
        LinearLayout.LayoutParams pwp = new LinearLayout.LayoutParams(Fmt.dp(this, 66), Fmt.dp(this, 62));
        transport.addView(playWrap, pwp);

        transport.addView(icon(R.drawable.ic_next_solid, 0xFFFFFFFF, s(R.string.next), new View.OnClickListener() {
            public void onClick(View v) { PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_NEXT, 0); }
        }), cell(1f));

        // ---- volume
        LinearLayout vol = new LinearLayout(this);
        vol.setOrientation(LinearLayout.HORIZONTAL);
        vol.setGravity(Gravity.CENTER_VERTICAL);
        vol.setPadding(Fmt.dp(this, 24), 0, Fmt.dp(this, 24), 0);
        LinearLayout.LayoutParams vp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 40));
        vp.topMargin = Fmt.dp(this, 4);
        root.addView(vol, vp);
        ImageView loud = new ImageView(this);
        loud.setImageResource(R.drawable.ic_speaker);
        loud.setColorFilter(0xFFFFFFFF);
        vol.addView(loud, new LinearLayout.LayoutParams(Fmt.dp(this, 20), Fmt.dp(this, 20)));
        volume = new SeekBar(this);
        volume.setMax(100);
        volume.setProgressDrawable(seekTrack(0x33FFFFFF, 0xFFFFFFFF));
        volume.setThumb(getResources().getDrawable(R.drawable.seek_thumb));
        volume.setSplitTrack(false);
        volume.setMinimumHeight(Fmt.dp(this, 4));
        volume.setMaxHeight(Fmt.dp(this, 4));
        volume.setPadding(Fmt.dp(this, 10), Fmt.dp(this, 10), Fmt.dp(this, 10), Fmt.dp(this, 10));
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
        quiet.setColorFilter(0xFFFFFFFF);
        vol.addView(quiet, new LinearLayout.LayoutParams(Fmt.dp(this, 20), Fmt.dp(this, 20)));

        root.addView(new View(this), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // ---- the three labelled actions
        LinearLayout bottom = new LinearLayout(this);
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams botp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Fmt.dp(this, 64));
        botp.bottomMargin = Fmt.dp(this, 26);
        root.addView(bottom, botp);
        bottom.addView(labelled(R.drawable.ic_edit, R.string.editor_title, new View.OnClickListener() {
            public void onClick(View v) { openEditor(); }
        }), cell(1f));
        bottom.addView(labelled(R.drawable.ic_lyrics, R.string.lyrics, new View.OnClickListener() {
            public void onClick(View v) { toggleLyrics(); }
        }), cell(1f));
        bottom.addView(labelled(R.drawable.ic_clock, R.string.timer_short, new View.OnClickListener() {
            public void onClick(View v) { showSleepTimer(); }
        }), cell(1f));

        shell.addView(root, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- lyrics slide up over the artwork
        lyricsPanel = new LinearLayout(this);
        lyricsPanel.setOrientation(LinearLayout.VERTICAL);
        lyricsPanel.setBackground(Fmt.round(0xF21C1C1E, 18, this));
        lyricsPanel.setElevation(Fmt.dp(this, 14));
        lyricsPanel.setPadding(Fmt.dp(this, 18), Fmt.dp(this, 14), Fmt.dp(this, 18), Fmt.dp(this, 12));
        TextView lh = Fmt.text(this, s(R.string.lyrics), 15, 0xFFFFFFFF, true);
        lh.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
        lyricsPanel.addView(lh);
        lyricsScroll = new ScrollView(this);
        lyricsList = new LinearLayout(this);
        lyricsList.setOrientation(LinearLayout.VERTICAL);
        lyricsList.setPadding(0, Fmt.dp(this, 10), 0, Fmt.dp(this, 10));
        lyricsText = Fmt.text(this, "", 16, 0xFFFFFFFF, false);
        lyricsText.setLineSpacing(Fmt.dp(this, 5), 1f);
        lyricsText.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
        lyricsList.addView(lyricsText);
        lyricsScroll.addView(lyricsList);
        lyricsPanel.addView(lyricsScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        TextView closeLyrics = Fmt.text(this, s(R.string.done), 15, 0xFFFFFFFF, true);
        closeLyrics.setGravity(Gravity.CENTER);
        closeLyrics.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 4));
        closeLyrics.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { toggleLyrics(); }
        });
        Fmt.pressable(closeLyrics);
        lyricsPanel.addView(closeLyrics);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(artSide, artSide);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = Fmt.dp(this, 8 + 48 + 18);
        shell.addView(lyricsPanel, lp);
        lyricsPanel.setVisibility(View.GONE);

        return shell;
    }

    private LinearLayout.LayoutParams cell(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, w);
    }

    private ImageView icon(int res, int color, String desc, View.OnClickListener l) {
        ImageView v = new ImageView(this);
        v.setImageResource(res);
        v.setColorFilter(color);
        v.setContentDescription(desc);
        v.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12), Fmt.dp(this, 12));
        v.setOnClickListener(l);
        Fmt.pressable(v);
        return v;
    }

    private LinearLayout labelled(int iconRes, int labelRes, View.OnClickListener l) {
        LinearLayout b = new LinearLayout(this);
        b.setOrientation(LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER);
        ImageView ic = new ImageView(this);
        ic.setImageResource(iconRes);
        ic.setColorFilter(0xFFFFFFFF);
        b.addView(ic, new LinearLayout.LayoutParams(Fmt.dp(this, 24), Fmt.dp(this, 24)));
        TextView t = Fmt.text(this, s(labelRes), 11, 0x99FFFFFF, false);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Fmt.dp(this, 6), 0, 0);
        b.addView(t);
        b.setOnClickListener(l);
        Fmt.pressable(b);
        return b;
    }

    /** A 4dp track: the filled part in the given colour, clipped the way a SeekBar expects. */
    private android.graphics.drawable.Drawable seekTrack(int backColor, int fillColor) {
        GradientDrawable back = Fmt.round(backColor, 2, this);
        GradientDrawable fill = Fmt.round(fillColor, 2, this);
        android.graphics.drawable.ClipDrawable clip = new android.graphics.drawable.ClipDrawable(
                fill, Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable layer = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{back, clip});
        layer.setId(0, android.R.id.background);
        layer.setId(1, android.R.id.progress);
        return layer;
    }

    // ------------------------------------------------------------------ state

    private void refresh() {
        boolean has = PlayerState.hasTrack();
        title.setText(has ? PlayerState.title : s(R.string.nothing_playing));
        if (PlayerState.lastError.length() > 0) {
            // A file Android cannot decode says so here, in place of the artist.
            artist.setText(PlayerState.lastError);
            artist.setTextColor(Fmt.ACCENT_RED);
        } else {
            artist.setText(has ? PlayerState.artist : "");
            artist.setTextColor(0xB3FFFFFF);
        }
        playBtn.setImageResource(PlayerState.playing ? R.drawable.ic_pause_solid : R.drawable.ic_play_solid);
        playBtn.setColorFilter(0xFF0A0A0B);

        boolean fav = has && PlayerState.isFavourite(this, PlayerState.path);
        heart.setImageResource(fav ? R.drawable.ic_heart_filled : R.drawable.ic_heart);
        heart.setColorFilter(fav ? Fmt.ACCENT_RED : 0xFFFFFFFF);
        heart.setContentDescription(s(fav ? R.string.favourite_remove : R.string.favourite_add));

        shuffleBtn.setColorFilter(PlayerState.shuffle ? Fmt.ACCENT_RED : 0xFFFFFFFF);
        boolean rep = PlayerState.repeat != PlayerState.REPEAT_OFF;
        repeatBtn.setColorFilter(rep ? Fmt.ACCENT_RED : 0xFFFFFFFF);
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
        if (!has) {
            art.setImageDrawable(null);
            badge.setVisibility(View.GONE);
        }
    }

    private void refreshPosition() {
        if (dragging) return;
        int dur = Math.max(1, PlayerState.durationMs);
        int pos = Math.max(0, Math.min(PlayerState.positionMs, dur));
        progress.setProgress((int) (1000L * pos / dur));
        posText.setText(fmt(pos));
        durText.setText(fmt(PlayerState.durationMs));
        followLyrics(pos);
    }

    /** The cover, the glow colour and the quality badge, all off the main thread. */
    private void loadArtwork() {
        final String path = PlayerState.path;
        if (path == null || path.length() == 0) return;
        final int side = artSide;
        art.setTag(path);
        new Thread(new Runnable() {
            public void run() {
                final Bitmap bmp = Widgets.cover(PlayerActivity.this, path, side, 16);
                final String quality = com.aly.audiotagger.core.TagEngine.quality(new java.io.File(path));
                final int tint = bmp == null ? 0xFF1B3A2A : Widgets.dominantColor(bmp);
                runOnUiThread(new Runnable() {
                    public void run() {
                        if (!path.equals(art.getTag())) return;
                        if (bmp != null) {
                            art.setImageBitmap(bmp);
                            artWrap.setBackground(null);
                        } else {
                            art.setImageResource(R.drawable.ic_note);
                            art.setColorFilter(0x66FFFFFF);
                            artWrap.setBackground(Fmt.round(0x22FFFFFF, 16, PlayerActivity.this));
                        }
                        applyBadge(quality);
                        paintGlow(tint);
                    }
                });
            }
        }).start();
    }

    /** "FLAC|44.1 kHz · 24 bit" from the file's own header. */
    private void applyBadge(String quality) {
        if (quality == null || quality.length() == 0) {
            badge.setVisibility(View.GONE);
            return;
        }
        String head = quality;
        String tail = "";
        int bar = quality.indexOf('|');
        if (bar >= 0) {
            head = quality.substring(0, bar);
            tail = quality.substring(bar + 1);
        }
        badgeFormat.setText(head);
        badgeDetail.setText(tail);
        badgeDetail.setVisibility(tail.length() == 0 ? View.GONE : View.VISIBLE);
        badge.setVisibility(View.VISIBLE);
    }

    /**
     * The colour of the artwork, lit from the top and faded to black: the glow the image has
     * instead of a flat black page.
     */
    private void paintGlow(int tint) {
        if (tint == glowColor) return;
        glowColor = tint;
        int top = 0xFF000000 | (mix(tint, 0xFFFFFF, 0.10f));
        int mid = 0xFF000000 | (mix(tint, 0x000000, 0.55f));
        int bottom = 0xFF040405;
        glow.setBackground(new android.graphics.drawable.ShapeDrawable(new GlowShape(top, mid, bottom)));
        glow.invalidate();
    }

    /** Draws the three-stop vertical wash the player sits on. */
    private final class GlowShape extends android.graphics.drawable.shapes.Shape {
        private final int top, mid, bottom;
        GlowShape(int top, int mid, int bottom) {
            this.top = top;
            this.mid = mid;
            this.bottom = bottom;
        }
        @Override
        public void draw(Canvas canvas, Paint paint) {
            float w = getWidth(), h = Math.max(1, getHeight());
            paint.setShader(new LinearGradient(0, 0, 0, h,
                    new int[]{top, mid, bottom}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
        }
    }

    private static int mix(int a, int b, float f) {
        int r = (int) (((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
        int g = (int) (((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
        int bl = (int) ((a & 255) * (1 - f) + (b & 255) * f);
        return (r << 16) | (g << 8) | bl;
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
            public void onClick(View v) { h.dismiss(); showSleepTimer(); }
        });
        h.add(sleep);
        TextView speed = sheetRow(s(R.string.speed));
        speed.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); showSpeed(); }
        });
        h.add(speed);
        TextView share = sheetRow(s(R.string.share));
        share.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); share(); }
        });
        h.add(share);
        h.dialog.show();
    }

    private void showSpeed() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.speed));
        int[] speeds = {75, 100, 125, 150, 200};
        for (final int pct : speeds) {
            TextView t = sheetRow((pct / 100f) + "\u00d7");
            if (pct == PlayerState.speedPercent) t.setTextColor(Fmt.ACCENT_RED);
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    h.dismiss();
                    PlaybackService.send(PlayerActivity.this, PlaybackService.CMD_SPEED, pct);
                }
            });
            h.add(t);
        }
        h.dialog.show();
    }

    private TextView sheetRow(String label) {
        TextView t = Fmt.text(this, label, Fmt.T_SUB, 0xFFFFFFFF, true);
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
        TextView off = Fmt.text(this, s(R.string.sleep_off), Fmt.T_SUB, 0x99FFFFFF, true);
        off.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        off.setMinimumHeight(Fmt.dp(this, 48));
        off.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { h.dismiss(); setSleep(0); }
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

    /**
     * The queue as he can change it: tap to play an entry, and the trailing button moves it up,
     * down, to next, or out. Every action goes to the service, which owns the queue, and the
     * sheet is redrawn from what the service says afterwards.
     */
    private void showQueue() {
        final Sheet.Handle h = Sheet.open(this, s(R.string.queue));
        fillQueue(h);
        h.dialog.show();
    }

    private void fillQueue(final Sheet.Handle h) {
        h.body.removeAllViews();
        final java.util.List<PlaybackService.Entry> entries = PlaybackService.queueEntries();
        final int current = PlaybackService.currentIndex();
        if (entries.isEmpty()) {
            TextView none = Fmt.text(this, s(R.string.queue_empty), Fmt.T_SUB, Fmt.MUTED, false);
            none.setPadding(0, Fmt.dp(this, 12), 0, Fmt.dp(this, 12));
            h.add(none);
            return;
        }
        // Said plainly: consecutive files of the same format run into each other, anything else
        // is an ordinary track change.
        TextView note = Fmt.text(this, s(R.string.queue_gapless_note), Fmt.T_FOOT, Fmt.MUTED, false);
        note.setPadding(0, 0, 0, Fmt.dp(this, 8));
        h.body.addView(note);
        for (int i = 0; i < entries.size(); i++) {
            final int at = i;
            PlaybackService.Entry e = entries.get(i);
            String name = e.title != null && e.title.length() > 0 ? e.title : fileName(e.path);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setMinimumHeight(Fmt.dp(this, 48));
            TextView label = Fmt.text(this, name, Fmt.T_SUB, at == current ? Fmt.PRIMARY : Fmt.TEXT, at == current);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            row.addView(label, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView more = Fmt.text(this, "\u22ee", Fmt.T_SUB, Fmt.MUTED, false);
            more.setPadding(Fmt.dp(this, 12), Fmt.dp(this, 8), Fmt.dp(this, 12), Fmt.dp(this, 8));
            Fmt.pressable(more);
            more.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) { queueActions(h, at); }
            });
            row.addView(more);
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
    }

    /** One entry's four actions, in a second sheet so the list stays readable. */
    private void queueActions(final Sheet.Handle list, final int at) {
        final Sheet.Handle h = Sheet.open(this, s(R.string.queue_actions));
        h.add(actionRow(s(R.string.queue_play_next), new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                PlaybackService.queueCommand(PlayerActivity.this, PlaybackService.CMD_QUEUE_NEXT, at, 0);
                refill(list);
            }
        }));
        h.add(actionRow(s(R.string.queue_move_up), new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                PlaybackService.queueCommand(PlayerActivity.this, PlaybackService.CMD_QUEUE_MOVE, at, at - 1);
                refill(list);
            }
        }));
        h.add(actionRow(s(R.string.queue_move_down), new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                PlaybackService.queueCommand(PlayerActivity.this, PlaybackService.CMD_QUEUE_MOVE, at, at + 1);
                refill(list);
            }
        }));
        h.add(actionRow(s(R.string.queue_remove), new View.OnClickListener() {
            public void onClick(View v) {
                h.dismiss();
                PlaybackService.queueCommand(PlayerActivity.this, PlaybackService.CMD_QUEUE_REMOVE, at, 0);
                refill(list);
            }
        }));
        h.dialog.show();
    }

    private TextView actionRow(String label, View.OnClickListener click) {
        TextView t = Fmt.text(this, label, Fmt.T_SUB, Fmt.TEXT, false);
        t.setPadding(0, Fmt.dp(this, 14), 0, Fmt.dp(this, 14));
        t.setMinimumHeight(Fmt.dp(this, 48));
        Fmt.pressable(t);
        t.setOnClickListener(click);
        return t;
    }

    /** The service applies the change on its own thread; the list is redrawn just after. */
    private void refill(final Sheet.Handle h) {
        h.body.postDelayed(new Runnable() {
            public void run() {
                if (isFinishing() || h.body == null) return;
                fillQueue(h);
            }
        }, 180);
    }

    private static String fileName(String path) {
        int slash = path == null ? -1 : path.lastIndexOf('/');
        return slash < 0 ? String.valueOf(path) : path.substring(slash + 1);
    }

    /**
     * Timed lyrics when the file carries them ([mm:ss.xx] at the start of a line): every line
     * gets its own row so the one being sung can light up and the panel can follow it. Plain
     * lyrics stay one block of text, because pretending they are timed would be a lie.
     */
    private void renderLyrics(String raw) {
        lyricsList.removeAllViews();
        lyricTimes.clear();
        lyricAt = -1;
        if (raw == null || raw.trim().length() == 0) {
            lyricsText.setVisibility(View.VISIBLE);
            lyricsText.setText(s(R.string.no_lyrics));
            lyricsText.setTextColor(0x99FFFFFF);
            Fonts.apply(lyricsText);
            lyricsList.addView(lyricsText);
            return;
        }
        java.util.regex.Matcher probe = java.util.regex.Pattern
                .compile("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?\\]").matcher(raw);
        if (!probe.find()) {
            lyricsText.setVisibility(View.VISIBLE);
            lyricsText.setText(raw);
            lyricsText.setTextColor(0xFFFFFFFF);
            Fonts.apply(lyricsText);
            lyricsList.addView(lyricsText);
            return;
        }
        lyricsText.setVisibility(View.GONE);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?\\]").matcher("");
        int start = 0;
        for (String line : raw.split("\n")) {
            m.reset(line);
            long at = -1;
            int last = 0;
            StringBuilder words = new StringBuilder();
            while (m.find()) {
                if (at < 0) {
                    int min = Integer.parseInt(m.group(1));
                    int sec = Integer.parseInt(m.group(2));
                    int ms = 0;
                    if (m.group(3) != null) {
                        String frac = m.group(3);
                        ms = Integer.parseInt(frac.length() == 1 ? frac + "00" : frac.length() == 2 ? frac + "0" : frac);
                    }
                    at = (min * 60L + sec) * 1000L + ms;
                }
                words.append(line, last, m.start());
                last = m.end();
            }
            words.append(line.substring(last));
            String text = words.toString().trim();
            if (at < 0 || text.length() == 0) continue;
            TextView row = Fmt.text(this, text, 16, 0x99FFFFFF, false);
            row.setLineSpacing(Fmt.dp(this, 5), 1f);
            row.setGravity(LocaleHelper.isRtl(this) ? Gravity.RIGHT : Gravity.LEFT);
            row.setPadding(0, Fmt.dp(this, 6), 0, Fmt.dp(this, 6));
            lyricsList.addView(row);
            lyricTimes.add(Long.valueOf(at));
            start++;
        }
        if (lyricTimes.isEmpty()) {
            lyricsText.setVisibility(View.VISIBLE);
            lyricsText.setText(raw);
            Fonts.apply(lyricsText);
            lyricsList.addView(lyricsText);
        }
        followLyrics(PlayerState.positionMs);
    }

    /** Lights the line being sung and keeps it in the middle of the panel. */
    private void followLyrics(int positionMs) {
        if (!lyricsOpen || lyricTimes.isEmpty()) return;
        int at = -1;
        for (int i = 0; i < lyricTimes.size(); i++) {
            if (lyricTimes.get(i).longValue() <= positionMs + 200) at = i;
            else break;
        }
        if (at == lyricAt) return;
        lyricAt = at;
        for (int i = 0; i < lyricsList.getChildCount(); i++) {
            View v = lyricsList.getChildAt(i);
            if (!(v instanceof TextView) || v == lyricsText) continue;
            TextView tv = (TextView) v;
            boolean on = i == at;
            tv.setTextColor(on ? 0xFFFFFFFF : 0x99FFFFFF);
            tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, on ? 18f : 16f);
            Fonts.apply(tv, tv.getText(), 0);
        }
        if (at >= 0 && at < lyricsList.getChildCount()) {
            final View target = lyricsList.getChildAt(at);
            lyricsScroll.post(new Runnable() {
                public void run() {
                    lyricsScroll.smoothScrollTo(0, Math.max(0, target.getTop() - lyricsScroll.getHeight() / 3));
                }
            });
        }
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
                        renderLyrics(words);
                    }
                });
            }
        }).start();
    }
}
