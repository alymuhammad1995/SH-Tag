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

import org.json.JSONArray;
import org.json.JSONObject;

/** Finds cover candidates: Deezer first, iTunes second, MusicBrainz + Cover Art Archive third. */
final class CoverFetch {

    private static final String UA = "AudioTagger/1.0 ( https://github.com/alymuhammad1995/audio-tagger-aly )";
    private static long lastMb = 0;

    private CoverFetch() {}

    static final class Candidate {
        String source;     // Deezer / iTunes / MusicBrainz
        String title;      // album title as the service names it
        String artist;
        String url;        // full-size image
        String size;       // e.g. 1000x1000
    }

    static List<Candidate> find(String artist, String album, String title) {
        List<Candidate> out = new ArrayList<Candidate>();
        String a = artist == null ? "" : artist.trim();
        String al = album == null ? "" : album.trim();
        if (al.startsWith("Unknown")) al = "";
        String t = title == null ? "" : title.trim();
        deezer(out, a, al, t);
        if (out.size() < 3) itunes(out, a, al, t);
        if (out.isEmpty()) musicBrainz(out, a, al, t);
        return out;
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
                String url = o.optString("cover_xl", "");
                if (url.length() == 0) continue;
                Candidate c = new Candidate();
                c.source = "Deezer";
                c.title = o.optString("title");
                JSONObject ar = o.optJSONObject("artist");
                c.artist = ar == null ? "" : ar.optString("name");
                c.url = url;
                c.size = "1000x1000";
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
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestProperty("User-Agent", UA);
            c.setConnectTimeout(12000);
            c.setReadTimeout(20000);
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
