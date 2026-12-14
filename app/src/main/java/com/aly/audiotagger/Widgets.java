package com.aly.audiotagger;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.widget.RemoteViews;

import com.aly.audiotagger.core.TagEngine;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Both home-screen widgets, drawn from PlayerState. The card background is the artwork
 * itself, shrunk and grown back so it reads as a blur without a blur library.
 */
final class Widgets {

    private static final Map<String, Bitmap> CACHE = new java.util.concurrent.ConcurrentHashMap<String, Bitmap>();

    private Widgets() {}

    static void updateAll(Context c) {
        try {
            // A widget is drawn after a reboot too, when nothing has run in this process yet.
            if (!PlayerState.hasTrack()) PlayerState.load(c);
            AppWidgetManager m = AppWidgetManager.getInstance(c);
            update(c, m, PlayerWidgetMedium.class, R.layout.widget_medium, true);
            update(c, m, PlayerWidgetSmall.class, R.layout.widget_small, false);
        } catch (Throwable ignored) {
        }
    }

    private static void update(Context c, AppWidgetManager m, Class<?> provider, int layout, boolean medium) {
        int[] ids = m.getAppWidgetIds(new ComponentName(c, provider));
        if (ids == null || ids.length == 0) return;
        RemoteViews v = build(c, layout, medium);
        for (int id : ids) m.updateAppWidget(id, v);
    }

    private static RemoteViews build(Context c, int layout, boolean medium) {
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        boolean has = PlayerState.hasTrack();
        v.setTextViewText(R.id.w_title, has ? PlayerState.title : c.getString(R.string.app_name));
        v.setTextViewText(R.id.w_artist, has ? PlayerState.artist : c.getString(R.string.widget_idle));
        v.setImageViewResource(R.id.w_toggle, PlayerState.playing ? R.drawable.ic_pause_solid : R.drawable.ic_play_solid);
        v.setOnClickPendingIntent(R.id.w_toggle, pending(c, PlayerReceiver.ACTION_TOGGLE, 1));
        if (medium) {
            v.setOnClickPendingIntent(R.id.w_prev, pending(c, PlayerReceiver.ACTION_PREV, 2));
            v.setOnClickPendingIntent(R.id.w_next, pending(c, PlayerReceiver.ACTION_NEXT, 3));
            int dur = Math.max(1, PlayerState.durationMs);
            int pos = Math.max(0, Math.min(PlayerState.positionMs, dur));
            v.setProgressBar(R.id.w_progress, dur, pos, false);
            int bg = PlayerState.hasCover ? R.id.w_bg : R.id.w_bg_plain;
            v.setViewVisibility(bg, android.view.View.VISIBLE);
            v.setViewVisibility(PlayerState.hasCover ? R.id.w_bg_plain : R.id.w_bg, android.view.View.GONE);
        }
        Bitmap art = PlayerState.hasCover ? cover(c, PlayerState.path, medium ? 208 : 240,
                medium ? 8 : 22) : null;
        if (art != null) {
            v.setImageViewBitmap(R.id.w_art, art);
            if (medium) {
                Bitmap bg = cardBg(c, PlayerState.path);
                if (bg != null) v.setImageViewBitmap(R.id.w_bg, bg);
            }
        } else {
            v.setImageViewResource(R.id.w_art, R.drawable.ic_note);
        }
        v.setOnClickPendingIntent(R.id.w_root, pending(c, PlayerReceiver.ACTION_OPEN, 0));
        return v;
    }

    private static PendingIntent pending(Context c, String action, int code) {
        Intent i = new Intent(c, PlayerReceiver.class).setAction(action);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, code, i, flags);
    }

    // ------------------------------------------------------------------ artwork

    /** The cover at the given square size with rounded corners, cached per path and size. */
    static Bitmap cover(Context c, String path, int px, int radiusDp) {
        if (path == null || path.length() == 0) return null;
        String key = path + ":" + px + ":" + radiusDp;
        Bitmap hit = CACHE.get(key);
        if (hit != null) return hit;
        Bitmap out = null;
        try {
            byte[] art = TagEngine.readCover(new File(path));
            if (art != null && art.length > 0) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(art, 0, art.length, o);
                int sample = 1;
                while (o.outWidth / (sample * 2) >= px && o.outHeight / (sample * 2) >= px) sample *= 2;
                BitmapFactory.Options o2 = new BitmapFactory.Options();
                o2.inSampleSize = sample;
                Bitmap bmp = BitmapFactory.decodeByteArray(art, 0, art.length, o2);
                if (bmp != null) {
                    Bitmap square = centreCrop(bmp, px);
                    out = rounded(square, Fmt.dp(c, radiusDp));
                    if (CACHE.size() > 8) CACHE.clear();
                    CACHE.put(key, out);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** The artwork's average colour, which the player uses for its glow. */
    static int dominantColor(Bitmap src) {
        try {
            Bitmap small = Bitmap.createScaledBitmap(src, 8, 8, true);
            long r = 0, g = 0, b = 0;
            int n = 0;
            for (int y = 0; y < small.getHeight(); y++) {
                for (int x = 0; x < small.getWidth(); x++) {
                    int c = small.getPixel(x, y);
                    if (((c >> 24) & 255) < 40) continue;
                    r += (c >> 16) & 255;
                    g += (c >> 8) & 255;
                    b += c & 255;
                    n++;
                }
            }
            if (n == 0) return 0xFF1B3A2A;
            return 0xFF000000 | ((int) (r / n) << 16) | ((int) (g / n) << 8) | (int) (b / n);
        } catch (Throwable t) {
            return 0xFF1B3A2A;
        }
    }

    private static Bitmap centreCrop(Bitmap src, int px) {
        int side = Math.min(src.getWidth(), src.getHeight());
        int x = (src.getWidth() - side) / 2;
        int y = (src.getHeight() - side) / 2;
        Bitmap cut = Bitmap.createBitmap(src, x, y, side, side);
        if (cut.getWidth() != px) cut = Bitmap.createScaledBitmap(cut, px, px, true);
        return cut;
    }

    private static Bitmap rounded(Bitmap src, int radius) {
        Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setFilterBitmap(true);
        Path clip = new Path();
        RectF r = new RectF(0, 0, src.getWidth(), src.getHeight());
        clip.addRoundRect(r, radius, radius, Path.Direction.CW);
        c.clipPath(clip);
        c.drawBitmap(src, 0, 0, p);
        return out;
    }

    /**
     * The card background: the artwork shrunk to nothing and filtered back up, which is a blur
     * in everything but name. Kept small on purpose - a widget update is a binder parcel, and a
     * full-size bitmap would blow its budget. The rounded corners are baked in because a widget
     * cannot clip a bitmap to a shape.
     */
    static Bitmap cardBg(Context c, String path) {
        if (path == null || path.length() == 0) return null;
        String key = "bg:" + path;
        Bitmap hit = CACHE.get(key);
        if (hit != null) return hit;
        Bitmap out = null;
        try {
            byte[] art = TagEngine.readCover(new File(path));
            if (art != null && art.length > 0) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inSampleSize = 8;
                Bitmap bmp = BitmapFactory.decodeByteArray(art, 0, art.length, o);
                if (bmp != null) {
                    int w = 200, h = 120;
                    Bitmap small = Bitmap.createScaledBitmap(bmp, 10, 6, true);
                    Bitmap up = Bitmap.createScaledBitmap(small, w, h, true);
                    Bitmap wash = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    Canvas canvas = new Canvas(wash);
                    canvas.drawBitmap(up, 0, 0, null);
                    // A dark wash keeps the white text readable on a bright cover.
                    canvas.drawColor(0x70000000);
                    out = rounded(wash, Math.round(Fmt.dp(c, 24) * w / 330f));
                    if (CACHE.size() > 8) CACHE.clear();
                    CACHE.put(key, out);
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }
}
