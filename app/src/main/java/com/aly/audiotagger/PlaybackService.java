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
            CMD_PAUSE = 10, CMD_PLAY_INDEX = 11;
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
            PlayerState.durationMs = p.getDuration();
            readTags(path);
            PlayerState.hasCover = com.aly.audiotagger.core.TagEngine.readCover(new File(path)) != null;
            PlayerState.queueSize = queue.size();
            PlayerState.queueIndex = index;
            applyRepeat();
            return true;
        } catch (Throwable t) {
            mp = null;
            ErrorLog.add(this, getString(R.string.screen_player), String.valueOf(t.getMessage()));
            return false;
        }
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
            if (!queue.isEmpty()) playAt(index < 0 ? 0 : index);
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
        if (mp != null) {
            try { mp.release(); } catch (Throwable ignored) {}
            mp = null;
        }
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
        b.setSmallIcon(R.drawable.ic_note)
                .setContentTitle(PlayerState.title)
                .setContentText(PlayerState.artist)
                .setContentIntent(pi)
                .setOngoing(PlayerState.playing)
                .setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_pause),
                        getString(PlayerState.playing ? R.string.pause : R.string.play), pt).build());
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
