package com.aly.audiotagger;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Playback lives here, not in a screen: the widgets and the notification have to be able to
 * start, pause and skip while no activity is open. Everything the app shows about playback is
 * read from PlayerState, which only this service writes.
 */
public class PlaybackService extends Service {

    static final String CMD = "cmd";
    static final int CMD_PLAY = 1, CMD_TOGGLE = 2, CMD_NEXT = 3, CMD_PREV = 4,
            CMD_SEEK = 5, CMD_VOLUME = 6, CMD_SHUFFLE = 7, CMD_REPEAT = 8, CMD_STOP = 9,
            CMD_PAUSE = 10, CMD_PLAY_INDEX = 11, CMD_SPEED = 12, CMD_EQ = 13, CMD_BASS = 14,
            CMD_RESTORE = 15;
    static final String EXTRA_QUEUE = "queue";
    static final String EXTRA_TITLES = "titles";
    static final String EXTRA_ARTISTS = "artists";
    static final String EXTRA_INDEX = "index";
    static final String EXTRA_VALUE = "value";

    /** Sent on every change: what is playing, whether it plays, and where it is. */
    static final String ACTION_STATE = "com.aly.audiotagger.PLAYBACK_STATE";

    private static final String CHANNEL = "playback";
    private static final int NOTIFICATION_ID = 4301;

    private MediaPlayer mp;
    private final List<String> queue = new ArrayList<String>();
    private final List<String> titles = new ArrayList<String>();
    private final List<String> artists = new ArrayList<String>();
    private int index = -1;
    private final Random random = new Random();
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private AudioManager audio;
    private int sleepMinutes;
    private boolean foreground;
    private android.media.session.MediaSession session;
    // Read once per track on the io thread: the notification and the lock screen both use it.
    private android.graphics.Bitmap art;
    // The file's own ReplayGain, as a player gain. 1 means untouched.
    private float gain = 1f;
    private android.media.audiofx.Equalizer eq;
    private android.media.audiofx.BassBoost bass;

    private final AudioManager.OnAudioFocusChangeListener focus =
            new AudioManager.OnAudioFocusChangeListener() {
                public void onAudioFocusChange(int change) {
                    if (change == AudioManager.AUDIOFOCUS_LOSS
                            || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                        pause();
                    }
                }
            };

    @Override
    public void onCreate() {
        super.onCreate();
        current = this;
        audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        PlayerState.load(this);
        ensureChannel();
        // The lock screen and the headset buttons talk to this, not to the notification.
        try {
            session = new android.media.session.MediaSession(this, "SH-Tag");
            session.setCallback(new android.media.session.MediaSession.Callback() {
                @Override public void onPlay() { if (mp != null && !PlayerState.playing) start(); }
                @Override public void onPause() { pause(); }
                @Override public void onSkipToNext() { next(false); }
                @Override public void onSkipToPrevious() { prev(); }
                @Override public void onSeekTo(long pos) { seek((int) pos); }
                @Override public void onStop() { stopPlayback(); }
            });
            applySessionFlags();
            session.setActive(true);
        } catch (Throwable ignored) {
        }
    }

    /**
     * What the platform is allowed to route to this app: hardware media buttons (the headset)
     * and transport controls on the lock screen. Each is its own flag, so one can be off while
     * the other still works.
     */
    private void applySessionFlags() {
        if (session == null) return;
        try {
            int flags = 0;
            if (Prefs.headsetButtons(this)) {
                flags |= android.media.session.MediaSession.FLAG_HANDLES_MEDIA_BUTTONS;
            }
            if (Prefs.lockScreen(this)) {
                flags |= android.media.session.MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS;
            }
            session.setFlags(flags);
        } catch (Throwable ignored) {
        }
    }

    /** Called by the settings screen the moment either switch moves. */
    static void applyHeadsetSetting(Context c) {
        PlaybackService s = current;
        if (s == null) return;
        s.applySessionFlags();
        s.publish();
    }

    /** The levelling switch or its mode moved: the track that is loaded takes it now. */
    static void applyGainSetting(Context c) {
        PlaybackService s = current;
        if (s == null) return;
        s.applyGain(PlayerState.path);
        s.publish();
    }

    static void refreshNotification(Context c) {
        PlaybackService s = current;
        if (s == null) return;
        s.applySessionFlags();
        s.updateNotification();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) return START_NOT_STICKY;
        int cmd = intent.getIntExtra(CMD, 0);
        // Android gives a started foreground service a few seconds to post its notification.
        ensureForeground();
        switch (cmd) {
            case CMD_PLAY: {
                ArrayList<String> q = intent.getStringArrayListExtra(EXTRA_QUEUE);
                ArrayList<String> t = intent.getStringArrayListExtra(EXTRA_TITLES);
                ArrayList<String> a = intent.getStringArrayListExtra(EXTRA_ARTISTS);
                int at = intent.getIntExtra(EXTRA_INDEX, 0);
                if (q != null && !q.isEmpty()) {
                    queue.clear();
                    queue.addAll(q);
                    titles.clear();
                    if (t != null) titles.addAll(t);
                    artists.clear();
                    if (a != null) artists.addAll(a);
                    playAt(at);
                }
                break;
            }
            case CMD_PLAY_INDEX: {
                int at = intent.getIntExtra(EXTRA_INDEX, -1);
                if (at >= 0 && at < queue.size()) playAt(at);
                break;
            }
            case CMD_TOGGLE:
                toggle();
                break;
            case CMD_PAUSE:
                pause();
                break;
            case CMD_NEXT:
                next(true);
                break;
            case CMD_PREV:
                prev();
                break;
            case CMD_SEEK:
                seek(intent.getIntExtra(EXTRA_VALUE, 0));
                break;
            case CMD_VOLUME:
                setVolume(intent.getIntExtra(EXTRA_VALUE, 50));
                break;
            case CMD_SHUFFLE:
                PlayerState.shuffle = !PlayerState.shuffle;
                publish();
                break;
            case CMD_REPEAT:
                PlayerState.repeat = (PlayerState.repeat + 1) % 3;
                applyRepeat();
                publish();
                break;
            case CMD_SPEED:
                PlayerState.speedPercent = Math.max(50, Math.min(300, intent.getIntExtra(EXTRA_VALUE, 100)));
                applySpeed();
                publish();
                break;
            case CMD_EQ:
                PlayerState.eqPreset = intent.getIntExtra(EXTRA_VALUE, -1);
                applyEqualizer();
                publish();
                break;
            case CMD_BASS:
                PlayerState.bassBoost = Math.max(0, Math.min(1000, intent.getIntExtra(EXTRA_VALUE, 0)));
                applyEqualizer();
                publish();
                break;
            case CMD_RESTORE:
                restore();
                break;
            case CMD_STOP:
                stopPlayback();
                break;
            default:
                break;
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDestroy() {
        if (current == this) current = null;
        release();
        io.shutdownNow();
        super.onDestroy();
    }

    // ------------------------------------------------------------------ commands

    /**
     * The track he stopped on, loaded and paused at the second he left it, so the player
     * opens where it was. Nothing plays until he presses play.
     */
    private void restore() {
        if (mp != null || !PlayerState.hasTrack()) return;
        // With resume off the track is not loaded at launch; the player still names it and
        // starts it from the top when he presses play.
        if (!Prefs.resumeLast(this)) return;
        final String path = PlayerState.path;
        final int at = Math.max(0, PlayerState.positionMs);
        queue.clear();
        queue.add(path);
        titles.clear();
        titles.add(PlayerState.title);
        artists.clear();
        artists.add(PlayerState.artist);
        index = 0;
        io.execute(new Runnable() {
            public void run() {
                final boolean ok = load(path);
                handler.post(new Runnable() {
                    public void run() {
                        if (!ok) return;
                        try { mp.seekTo(at); } catch (Throwable ignored) {}
                        PlayerState.playing = false;
                        PlayerState.positionMs = at;
                        publish();
                    }
                });
            }
        });
    }

    private void playAt(int at) {
        if (at < 0 || at >= queue.size()) return;
        index = at;
        final String path = queue.get(index);
        PlayerState.path = path;
        PlayerState.positionMs = 0;
        PlayerState.playing = false;
        publish();
        io.execute(new Runnable() {
            public void run() {
                final boolean ok = load(path);
                handler.post(new Runnable() {
                    public void run() {
                        if (!ok) {
                            PlayerState.playing = false;
                            publish();
                            return;
                        }
                        start();
                    }
                });
            }
        });
    }

    /** Loads a file into the player. Runs off the main thread: prepare() reads the file. */
    private boolean load(String path) {
        try {
            release();
            MediaPlayer p = new MediaPlayer();
            p.setAudioStreamType(AudioManager.STREAM_MUSIC);
            p.setDataSource(path);
            p.prepare();
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                public void onCompletion(MediaPlayer player) { onTrackEnded(); }
            });
            mp = p;
            PlayerState.lastError = "";
            PlayerState.durationMs = p.getDuration();
            readTags(path);
            PlayerState.hasCover = com.aly.audiotagger.core.TagEngine.readCover(new File(path)) != null;
            art = PlayerState.hasCover ? Widgets.cover(this, path, 320, 8) : null;
            PlayerState.queueSize = queue.size();
            PlayerState.queueIndex = index;
            applyRepeat();
            applySpeed();
            applyGain(path);
            applyEqualizer();
            return true;
        } catch (Throwable t) {
            mp = null;
            // Android has no decoder for this container: say which format it was, by name.
            final String why = getString(R.string.cannot_play, formatOf(path));
            PlayerState.lastError = why;
            // Whatever started it - the list, a widget, the notification - he hears the reason.
            handler.post(new Runnable() {
                public void run() {
                    try {
                        android.widget.Toast.makeText(getApplicationContext(), why, android.widget.Toast.LENGTH_LONG).show();
                    } catch (Throwable ignored) {
                    }
                }
            });
            ErrorLog.add(this, getString(R.string.screen_player), String.valueOf(t.getMessage()));
            return false;
        }
    }

    /** The file's own extension, in capitals, so the message names what it met. */
    static String formatOf(String path) {
        if (path == null) return "";
        int dot = path.lastIndexOf('.');
        if (dot < 0 || dot == path.length() - 1) return "";
        return path.substring(dot + 1).toUpperCase(java.util.Locale.ROOT);
    }

    /** One read for everything the player and the widgets show about this file. */
    private void readTags(String path) {
        // The list already knows these; only read the file when it did not say.
        int at = queue.indexOf(path);
        if (at >= 0 && at < titles.size() && titles.get(at) != null && titles.get(at).length() > 0) {
            PlayerState.title = titles.get(at);
            PlayerState.artist = at < artists.size() && artists.get(at) != null ? artists.get(at) : "";
            PlayerState.album = "";
            return;
        }
        PlayerState.title = "";
        PlayerState.artist = "";
        PlayerState.album = "";
        try {
            com.aly.audiotagger.core.TagData d = com.aly.audiotagger.core.TagEngine.read(new File(path));
            PlayerState.title = d.title == null ? "" : d.title.trim();
            PlayerState.artist = d.artist == null ? "" : d.artist.trim();
            PlayerState.album = d.album == null ? "" : d.album.trim();
        } catch (Throwable ignored) {
        }
        if (PlayerState.title.length() == 0) {
            int slash = path.lastIndexOf('/');
            PlayerState.title = slash < 0 ? path : path.substring(slash + 1);
        }
    }

    private void start() {
        try {
            if (mp == null) return;
            requestFocus();
            mp.start();
            PlayerState.playing = true;
            PlayerState.countPlay(this, PlayerState.path);
            publish();
            handler.post(tick);
        } catch (Throwable t) {
            PlayerState.playing = false;
            publish();
        }
    }

    private void pause() {
        try {
            if (mp != null && mp.isPlaying()) mp.pause();
        } catch (Throwable ignored) {
        }
        PlayerState.playing = false;
        if (mp != null) {
            try { PlayerState.positionMs = mp.getCurrentPosition(); } catch (Throwable ignored) {}
        }
        publish();
    }

    private void toggle() {
        if (mp == null) {
            if (!queue.isEmpty()) {
                playAt(index < 0 ? 0 : index);
                return;
            }
            // Nothing was restored: the last track is still named, so play it from the top.
            if (PlayerState.hasTrack()) {
                queue.clear();
                queue.add(PlayerState.path);
                titles.clear();
                titles.add(PlayerState.title);
                artists.clear();
                artists.add(PlayerState.artist);
                index = 0;
                playAt(0);
            }
            return;
        }
        try {
            if (mp.isPlaying()) pause();
            else start();
        } catch (Throwable ignored) {
        }
    }

    private void seek(int ms) {
        try {
            if (mp != null) {
                mp.seekTo(Math.max(0, Math.min(ms, mp.getDuration())));
                PlayerState.positionMs = mp.getCurrentPosition();
                publish();
            }
        } catch (Throwable ignored) {
        }
    }

    private void next(boolean fromEnd) {
        if (queue.isEmpty()) return;
        if (PlayerState.repeat == PlayerState.REPEAT_ONE && fromEnd) {
            seek(0);
            start();
            return;
        }
        int at;
        if (PlayerState.shuffle && queue.size() > 1) {
            at = random.nextInt(queue.size());
            if (at == index) at = (at + 1) % queue.size();
        } else {
            at = index + 1;
            if (at >= queue.size()) {
                if (PlayerState.repeat == PlayerState.REPEAT_ALL || fromEnd) at = 0;
                else {
                    pause();
                    seek(0);
                    return;
                }
            }
        }
        playAt(at);
    }

    private void prev() {
        if (queue.isEmpty()) return;
        try {
            // The first press restarts the song, the way a phone player does.
            if (mp != null && mp.getCurrentPosition() > 3000) {
                seek(0);
                return;
            }
        } catch (Throwable ignored) {
        }
        int at = index - 1;
        if (at < 0) at = queue.size() - 1;
        playAt(at);
    }

    private void onTrackEnded() {
        if (PlayerState.repeat == PlayerState.REPEAT_ONE) {
            seek(0);
            start();
            return;
        }
        if (index + 1 < queue.size() || PlayerState.repeat == PlayerState.REPEAT_ALL || PlayerState.shuffle) {
            next(true);
            return;
        }
        PlayerState.playing = false;
        PlayerState.positionMs = 0;
        publish();
    }

    private void setVolume(int percent) {
        try {
            if (audio == null) return;
            int max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int v = Math.round(max * Math.max(0, Math.min(100, percent)) / 100f);
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, v, 0);
        } catch (Throwable ignored) {
        }
    }

    static int volumePercent(Context c) {
        try {
            AudioManager a = (AudioManager) c.getSystemService(AUDIO_SERVICE);
            if (a == null) return 0;
            int max = a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            return max <= 0 ? 0 : Math.round(a.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max);
        } catch (Throwable t) {
            return 0;
        }
    }

    /**
     * Loudness levelling from the file's own ReplayGain tag, when it has one and the setting is
     * on. Album mode falls back to the track value, the way every ReplayGain player does, and a
     * file with no tag plays at full scale. The gain can only turn the volume down.
     */
    private void applyGain(String path) {
        gain = 1f;
        try {
            if (Prefs.replayGain(this)) {
                boolean album = Prefs.replayGainMode(this) == 1;
                Double db = com.aly.audiotagger.core.TagEngine.gainDb(new File(path), album);
                if (db == null && album) db = com.aly.audiotagger.core.TagEngine.gainDb(new File(path), false);
                gain = com.aly.audiotagger.core.TagEngine.gainScale(db);
            }
            if (mp != null) mp.setVolume(gain, gain);
        } catch (Throwable ignored) {
        }
    }

    /** Playback speed, kept across tracks. */
    private void applySpeed() {
        if (mp == null) return;
        try {
            android.media.PlaybackParams p = mp.getPlaybackParams();
            p.setSpeed(Math.max(0.5f, Math.min(3f, PlayerState.speedPercent / 100f)));
            mp.setPlaybackParams(p);
        } catch (Throwable ignored) {
        }
    }

    /**
     * The equalizer and bass boost ride on this player's own audio session, so they are made
     * when a track is loaded and thrown away with it. The preset list is the device's own.
     */
    private void applyEqualizer() {
        if (mp == null) return;
        try {
            if (eq != null) { eq.release(); eq = null; }
            if (bass != null) { bass.release(); bass = null; }
            int sessionId = mp.getAudioSessionId();
            eq = new android.media.audiofx.Equalizer(0, sessionId);
            eq.setEnabled(PlayerState.eqPreset >= 0);
            if (PlayerState.eqPreset >= 0) {
                short[] range = eq.getBandLevelRange();
                short n = eq.getNumberOfPresets();
                short p = (short) Math.min(PlayerState.eqPreset, n - 1);
                if (p >= 0 && p < n) eq.usePreset(p);
                eq.setBandLevel((short) 0, range[0]);
            }
            bass = new android.media.audiofx.BassBoost(0, sessionId);
            bass.setEnabled(PlayerState.bassBoost > 0);
            if (PlayerState.bassBoost > 0) bass.setStrength((short) PlayerState.bassBoost);
        } catch (Throwable ignored) {
        }
    }

    /** The presets this device offers, so the list is never invented. */
    static java.util.List<String> equalizerPresets(Context c) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        try {
            android.media.audiofx.Equalizer probe = new android.media.audiofx.Equalizer(0, 0);
            short n = probe.getNumberOfPresets();
            for (short i = 0; i < n; i++) out.add(probe.getPresetName(i));
            probe.release();
        } catch (Throwable ignored) {
        }
        return out;
    }

    private void applyRepeat() {
        if (mp == null) return;
        try {
            // Repeat one is handled by hand so the end of the queue can still stop.
            mp.setLooping(false);
        } catch (Throwable ignored) {
        }
    }

    private void stopPlayback() {
        release();
        PlayerState.playing = false;
        PlayerState.path = "";
        PlayerState.positionMs = 0;
        queue.clear();
        index = -1;
        publish();
        stopForegroundCompat();
        stopSelf();
    }

    private void release() {
        handler.removeCallbacks(tick);
        if (session != null) {
            try { session.setActive(false); } catch (Throwable ignored) {}
            try { session.release(); } catch (Throwable ignored) {}
            session = null;
        }
        if (mp != null) {
            try { mp.release(); } catch (Throwable ignored) {}
            mp = null;
        }
        art = null;
        if (eq != null) { try { eq.release(); } catch (Throwable ignored) {} eq = null; }
        if (bass != null) { try { bass.release(); } catch (Throwable ignored) {} bass = null; }
        if (audio != null) {
            try { audio.abandonAudioFocus(focus); } catch (Throwable ignored) {}
        }
    }

    private void requestFocus() {
        try {
            if (audio != null) {
                audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
            }
        } catch (Throwable ignored) {}
    }

    // ------------------------------------------------------------------ sleep timer

    void setSleepTimer(int minutes) {
        sleepMinutes = minutes;
        handler.removeCallbacks(sleep);
        if (minutes > 0) handler.postDelayed(sleep, minutes * 60L * 1000L);
        publish();
    }

    int sleepTimerMinutes() {
        return sleepMinutes;
    }

    private final Runnable sleep = new Runnable() {
        public void run() {
            sleepMinutes = 0;
            pause();
        }
    };

    // ------------------------------------------------------------------ state out

    private final Runnable tick = new Runnable() {
        public void run() {
            if (mp == null) return;
            try {
                PlayerState.positionMs = mp.getCurrentPosition();
            } catch (Throwable ignored) {}
            if (PlayerState.playing) handler.postDelayed(this, 500);
        }
    };

    /** Every change goes out three ways: the in-app readers, the widgets, the notification. */
    private void publish() {
        PlayerState.save(this);
        publishSession();
        // Reading the artwork for the widgets is disk work; it must not sit on the main thread.
        final Context app = getApplicationContext();
        io.execute(new Runnable() {
            public void run() {
                Widgets.updateAll(app);
            }
        });
        updateNotification();
        Intent i = new Intent(ACTION_STATE);
        i.setPackage(getPackageName());
        sendBroadcast(i);
    }

    /** What the lock screen and any paired headset see. */
    private void publishSession() {
        if (session == null) return;
        try {
            int state = PlayerState.playing
                    ? android.media.session.PlaybackState.STATE_PLAYING
                    : android.media.session.PlaybackState.STATE_PAUSED;
            session.setPlaybackState(new android.media.session.PlaybackState.Builder()
                    .setActions(android.media.session.PlaybackState.ACTION_PLAY
                            | android.media.session.PlaybackState.ACTION_PAUSE
                            | android.media.session.PlaybackState.ACTION_PLAY_PAUSE
                            | android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT
                            | android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS
                            | android.media.session.PlaybackState.ACTION_SEEK_TO)
                    .setState(state, PlayerState.positionMs, 1f)
                    .build());
            android.media.MediaMetadata.Builder md = new android.media.MediaMetadata.Builder()
                    .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, PlayerState.title)
                    .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, PlayerState.artist)
                    .putLong(android.media.MediaMetadata.METADATA_KEY_DURATION, PlayerState.durationMs);
            if (art != null) md.putBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART, art);
            session.setMetadata(md.build());
        } catch (Throwable ignored) {
        }
    }

    private void ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null || nm.getNotificationChannel(CHANNEL) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL, getString(R.string.playback_channel),
                NotificationManager.IMPORTANCE_LOW);
        ch.setShowBadge(false);
        nm.createNotificationChannel(ch);
    }

    private void updateNotification() {
        if (!PlayerState.hasTrack()) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        Intent open = new Intent(this, PlayerActivity.class);
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, flags);
        Intent toggle = new Intent(this, PlayerReceiver.class).setAction(PlayerReceiver.ACTION_TOGGLE);
        PendingIntent pt = PendingIntent.getBroadcast(this, 1, toggle, flags);
        Intent prevI = new Intent(this, PlayerReceiver.class).setAction(PlayerReceiver.ACTION_PREV);
        PendingIntent pp = PendingIntent.getBroadcast(this, 2, prevI, flags);
        Intent nextI = new Intent(this, PlayerReceiver.class).setAction(PlayerReceiver.ACTION_NEXT);
        PendingIntent pn = PendingIntent.getBroadcast(this, 3, nextI, flags);
        b.setSmallIcon(R.drawable.ic_note)
                .setContentTitle(PlayerState.title)
                .setContentText(PlayerState.artist)
                .setContentIntent(pi)
                .setOngoing(PlayerState.playing)
                .setOnlyAlertOnce(true)
                .setVisibility(Prefs.lockScreen(this)
                        ? Notification.VISIBILITY_PUBLIC : Notification.VISIBILITY_SECRET)
                .addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_prev_solid),
                        getString(R.string.previous), pp).build())
                .addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this,
                                PlayerState.playing ? R.drawable.ic_pause_solid : R.drawable.ic_play_solid),
                        getString(PlayerState.playing ? R.string.pause : R.string.play), pt).build())
                .addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_next_solid),
                        getString(R.string.next), pn).build());
        if (art != null) b.setLargeIcon(art);
        if (Build.VERSION.SDK_INT >= 24 && session != null) {
            b.setStyle(new Notification.MediaStyle().setMediaSession(session.getSessionToken()).setShowActionsInCompactView(0, 1, 2));
        }
        try {
            if (!foreground) {
                startForeground(NOTIFICATION_ID, b.build());
                foreground = true;
            } else {
                nm.notify(NOTIFICATION_ID, b.build());
            }
        } catch (Throwable ignored) {
        }
    }

    /** Posted before any work so a started service is never left without a notification. */
    private void ensureForeground() {
        if (foreground) return;
        if (PlayerState.hasTrack()) {
            updateNotification();
            return;
        }
        // Nothing loaded yet: a plain notification, without touching the state the widgets read.
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        b.setSmallIcon(R.drawable.ic_note)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.widget_idle))
                .setOnlyAlertOnce(true);
        try {
            startForeground(NOTIFICATION_ID, b.build());
            foreground = true;
        } catch (Throwable ignored) {
        }
    }

    private void stopForegroundCompat() {
        try {
            if (foreground) {
                stopForeground(true);
                foreground = false;
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------------ entry points

    /** Loads the last track again without playing it. */
    static void restore(Context c) {
        Intent i = new Intent(c, PlaybackService.class);
        i.putExtra(CMD, CMD_RESTORE);
        start(c, i);
    }

    static void send(Context c, int cmd, int value) {
        Intent i = new Intent(c, PlaybackService.class);
        i.putExtra(CMD, cmd);
        i.putExtra(EXTRA_VALUE, value);
        start(c, i);
    }

    static void play(Context c, List<String> queue, List<String> titles, List<String> artists, int at) {
        Intent i = new Intent(c, PlaybackService.class);
        i.putExtra(CMD, CMD_PLAY);
        i.putStringArrayListExtra(EXTRA_QUEUE, new ArrayList<String>(queue));
        i.putStringArrayListExtra(EXTRA_TITLES, new ArrayList<String>(titles));
        i.putStringArrayListExtra(EXTRA_ARTISTS, new ArrayList<String>(artists));
        i.putExtra(EXTRA_INDEX, at);
        start(c, i);
    }

    /** The queue as the player screen shows it. */
    static List<String> queueSnapshot() {
        PlaybackService s = current;
        return s == null ? new ArrayList<String>() : new ArrayList<String>(s.queue);
    }

    static List<String> titlesSnapshot() {
        PlaybackService s = current;
        return s == null ? new ArrayList<String>() : new ArrayList<String>(s.titles);
    }

    private static void start(Context c, Intent i) {
        try {
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable t) {
            try { c.startService(i); } catch (Throwable ignored) {}
        }
    }

    /** The service's own handle, so the player screen can set a sleep timer on it. */
    static PlaybackService current;
}
