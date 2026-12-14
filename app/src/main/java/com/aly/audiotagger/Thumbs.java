package com.aly.audiotagger;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import com.aly.audiotagger.core.TagEngine;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Small embedded-cover thumbnails for the list rows, cached in memory. */
final class Thumbs {

    private static final Map<String, Bitmap> CACHE = new HashMap<String, Bitmap>();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2);
    private static final Handler UI = new Handler(Looper.getMainLooper());

    private Thumbs() {}

    static void load(final AudioRepo.Item it, final ImageView view, final int px) {
        final String key = it.path + ":" + it.size + ":" + px;
        Bitmap cached = CACHE.get(key);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        view.setTag(key);
        POOL.execute(new Runnable() {
            public void run() {
                Bitmap bmp = null;
                try {
                    byte[] art = TagEngine.readCover(new File(it.path));
                    if (art != null && art.length > 0) {
                        BitmapFactory.Options o = new BitmapFactory.Options();
                        o.inJustDecodeBounds = true;
                        BitmapFactory.decodeByteArray(art, 0, art.length, o);
                        int sample = 1;
                        while (o.outWidth / (sample * 2) >= px && o.outHeight / (sample * 2) >= px) sample *= 2;
                        BitmapFactory.Options o2 = new BitmapFactory.Options();
                        o2.inSampleSize = sample;
                        bmp = BitmapFactory.decodeByteArray(art, 0, art.length, o2);
                    }
                } catch (Throwable t) {
                    bmp = null;
                }
                final Bitmap result = bmp;
                if (result != null) CACHE.put(key, result);
                UI.post(new Runnable() {
                    public void run() {
                        if (key.equals(view.getTag()) && result != null) view.setImageBitmap(result);
                    }
                });
            }
        });
    }
}
