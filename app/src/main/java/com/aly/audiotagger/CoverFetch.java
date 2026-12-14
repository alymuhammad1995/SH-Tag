package com.aly.audiotagger;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.json.JSONArray;
import org.json.JSONObject;

/** Finds cover candidates: iTunes first, Deezer second, MusicBrainz + Cover Art Archive last. */
final class CoverFetch {

    private static final String UA = "SH-Tag/1.0 ( https://github.com/alymuhammad1995/SH-Tag )";
    private static long lastMb = 0;

    private CoverFetch() {}

    static final class Candidate {
        String source;     // Deezer / iTunes / MusicBrainz
        String title;      // album title as the service names it
        String artist;
        String url;        // full-size image
        String size;       // e.g. 1000x1000
    }

    static List<Candidate> find(Context ctx, String artist, String album, String title) {
        List<Candidate> out = new ArrayList<Candidate>();
        String a = artist == null ? "" : artist.trim();
        String al = album == null ? "" : album.trim();
        if (al.startsWith("Unknown")) al = "";
        String t = title == null ? "" : title.trim();
        // Only the sources he left on are asked, in the same order.
        Set<String> on = Prefs.coverSources(ctx);
        if (on.contains("iTunes")) itunes(out, a, al, t);
        if (out.isEmpty() && on.contains("Deezer")) deezer(out, a, al, t);
        if (out.isEmpty() && on.contains("MusicBrainz")) musicBrainz(out, a, al, t);
        return out;
    }

    /** A resolved album: either an image already in hand, or a recorded miss. */
    static final class Hit {
        byte[] image;
        String source = "";
        boolean miss;
        List<Candidate> candidates = new ArrayList<Candidate>();
    }

    /** What a cover lookup needs: one per album, not one per song. */
    static String albumKey(String artist, String album) {
        return norm(artist) + "|" + norm(album);
    }

    private static String norm(String s) {
        if (s == null) return "";
        String x = s.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9\u0600-\u06FF]+", " ").trim();
        return x;
    }

    private static File cacheDir(Context c) {
        File d = new File(c.getFilesDir(), "covercache");
        d.mkdirs();
        return d;
    }

    /**
     * Resolves one album's cover. A stored hit is returned with no network at all; a stored
     * miss is honoured instead of asking again; only a cold key goes to the providers, and
     * only a confident match is applied automatically.
     */
    static Hit resolve(Context ctx, String artist, String album, String title) {
        Hit h = new Hit();
        String key = Integer.toHexString(albumKey(artist, album).hashCode());
        File hit = new File(cacheDir(ctx), key + ".img");
        File miss = new File(cacheDir(ctx), key + ".miss");
        if (hit.exists() && hit.length() > 1000) {
            try { h.image = readFile(hit); } catch (Throwable ignored) {}
            if (h.image != null) return h;
        }
        if (miss.exists()) { h.miss = true; return h; }
        List<Candidate> found = find(ctx, artist, album, title);
        h.candidates = found;
        Candidate best = null;
        int bestScore = 0;
        for (Candidate c : found) {
            int sc = score(c, artist, album);
            if (sc > bestScore) { bestScore = sc; best = c; }
        }
        if (best != null && bestScore >= 70) {
            byte[] img = download(ctx, best.url);
            if (img != null && img.length > 1000) {
                h.image = img;
                h.source = best.source;
                try {
                    FileOutputStream o = new FileOutputStream(hit);
                    try { o.write(img); } finally { o.close(); }
                } catch (Throwable ignored) {}
                if (miss.exists()) miss.delete();
                return h;
            }
        }
        h.miss = true;
        try { miss.createNewFile(); } catch (Throwable ignored) {}
        return h;
    }

    /** 0-100: how well a candidate matches the album we are looking for. */
    static int score(Candidate c, String artist, String album) {
        int score = 0;
        String ca = norm(c.artist);
        String ct = norm(c.title);
        String a = norm(artist);
        String al = norm(album);
        if (al.length() > 0 && ct.length() > 0) {
            if (ct.equals(al)) score += 55;
            else if (ct.contains(al) || al.contains(ct)) score += 40;
            else score += overlap(al, ct) * 30 / 100;
        }
        if (a.length() > 0 && ca.length() > 0) {
            if (ca.equals(a)) score += 40;
            else if (ca.contains(a) || a.contains(ca)) score += 28;
            else score += overlap(a, ca) * 20 / 100;
        }
        if (a.length() == 0) score += 10;   // nothing to compare against, do not punish twice
        return Math.min(100, score);
    }

    private static int overlap(String a, String b) {
        String[] pa = a.split(" ");
        String[] pb = b.split(" ");
        int hit = 0;
        for (String x : pa) {
            if (x.length() < 2) continue;
            for (String y : pb) if (x.equals(y)) { hit++; break; }
        }
        return pa.length == 0 ? 0 : hit * 100 / pa.length;
    }

    private static void deezer(List<Candidate> out, String artist, String album, String title) {
        try {
            String q = album.length() > 0
                    ? (artist.length() > 0 ? "artist:\"" + artist + "\" " : "") + "album:\"" + album + "\""
                    : artist + " " + title;
            byte[] b = get("https://api.deezer.com/search/album?q=" + enc(q) + "&limit=4");
            if (b == null) return;
            JSONArray d = new JSONObject(new String(b, "UTF-8")).optJSONArray("data");
            if (d == null) return;
            for (int i = 0; i < d.length(); i++) {
                JSONObject o = d.getJSONObject(i);
                String url = o.optString("cover_big", o.optString("cover_medium", ""));
                if (url.length() == 0) continue;
                Candidate c = new Candidate();
                c.source = "Deezer";
                c.title = o.optString("title");
                JSONObject ar = o.optJSONObject("artist");
                c.artist = ar == null ? "" : ar.optString("name");
                c.url = url;
                c.size = "500x500";
                out.add(c);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void itunes(List<Candidate> out, String artist, String album, String title) {
        try {
            String term = (artist + " " + (album.length() > 0 ? album : title)).trim();
            if (term.length() == 0) return;
            byte[] b = get("https://itunes.apple.com/search?entity=album&limit=4&term=" + enc(term));
            if (b == null) return;
            JSONArray d = new JSONObject(new String(b, "UTF-8")).optJSONArray("results");
            if (d == null) return;
            for (int i = 0; i < d.length(); i++) {
                JSONObject o = d.getJSONObject(i);
                String u = o.optString("artworkUrl100", "");
                if (u.length() == 0) continue;
                Candidate c = new Candidate();
                c.source = "iTunes";
                c.title = o.optString("collectionName");
                c.artist = o.optString("artistName");
                c.url = u.replaceAll("/\\d+x\\d+bb\\.jpg$", "/600x600bb.jpg");
                c.size = "600x600";
                out.add(c);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void musicBrainz(List<Candidate> out, String artist, String album, String title) {
        try {
            String q = album.length() > 0
                    ? "release:\"" + album + "\"" + (artist.length() > 0 ? " AND artist:\"" + artist + "\"" : "")
                    : "recording:\"" + title + "\" AND artist:\"" + artist + "\"";
            throttleMb();
            byte[] b = get("https://musicbrainz.org/ws/2/release/?fmt=json&limit=2&query=" + enc(q));
            if (b == null) return;
            JSONArray d = new JSONObject(new String(b, "UTF-8")).optJSONArray("releases");
            if (d == null) return;
            for (int i = 0; i < d.length(); i++) {
                JSONObject o = d.getJSONObject(i);
                String id = o.optString("id");
                if (id.length() != 36) continue;
                String url = "https://coverartarchive.org/release/" + id + "/front-500";
                throttleMb();
                byte[] probe = get(url);
                if (probe == null || probe.length < 1000) continue;
                Candidate c = new Candidate();
                c.source = "MusicBrainz";
                c.title = o.optString("title");
                c.artist = "";
                c.url = url;
                c.size = "500x500";
                out.add(c);
            }
        } catch (Throwable ignored) {
        }
    }

    private static synchronized void throttleMb() {
        long wait = 1100 - (System.currentTimeMillis() - lastMb);
        if (wait > 0) try { Thread.sleep(wait); } catch (InterruptedException ignored) {}
        lastMb = System.currentTimeMillis();
    }

    /** Downloads a chosen cover; cached on disk so it is not fetched twice. */
    static byte[] download(Context ctx, String url) {
        try {
            File dir = new File(ctx.getCacheDir(), "covers");
            dir.mkdirs();
            File f = new File(dir, Integer.toHexString(url.hashCode()) + ".img");
            if (f.exists() && f.length() > 1000) return readFile(f);
            byte[] b = get(url);
            if (b == null || b.length < 1000) return null;
            FileOutputStream o = new FileOutputStream(f);
            try { o.write(b); } finally { o.close(); }
            return b;
        } catch (Throwable t) {
            return null;
        }
    }

    static String mimeOf(byte[] b) {
        return b.length > 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 ? "image/jpeg" : "image/png";
    }

    private static byte[] readFile(File f) throws Exception {
        InputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8");
    }

    private static byte[] get(String url) {
        return get(url, 8000, 12000);
    }

    private static byte[] get(String url, int connectMs, int readMs) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestProperty("User-Agent", UA);
            c.setConnectTimeout(connectMs);
            c.setReadTimeout(readMs);
            c.setInstanceFollowRedirects(true);
            if (c.getResponseCode() >= 400) return null;
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            in.close();
            return out.toByteArray();
        } catch (Throwable t) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }
}
