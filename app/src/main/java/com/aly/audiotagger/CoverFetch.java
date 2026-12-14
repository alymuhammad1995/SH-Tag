package com.aly.audiotagger;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

/** Looks a release up in MusicBrainz and pulls its front cover from the Cover Art Archive. */
final class CoverFetch {

    private static final String UA = "AudioTagger/1.0 ( https://github.com/alymuhammad1995/audio-tagger-aly )";

    private CoverFetch() {}

    static final class Result {
        byte[] bytes;
        String mime = "image/jpeg";
        String source;
    }

    static Result find(String artist, String album, String title) {
        try {
            String releaseId = null;
            if (album != null && album.trim().length() > 0 && !album.startsWith("Unknown")) {
                releaseId = firstRelease("release:\"" + q(album) + "\"" + (artist != null && artist.length() > 0 ? " AND artist:\"" + q(artist) + "\"" : ""));
            }
            if (releaseId == null && artist != null && artist.length() > 0 && title != null && title.length() > 0) {
                releaseId = releaseFromRecording("recording:\"" + q(title) + "\" AND artist:\"" + q(artist) + "\"");
            }
            if (releaseId == null) return null;
            byte[] art = get("https://coverartarchive.org/release/" + releaseId + "/front-500", true);
            if (art == null || art.length < 1000) return null;
            Result r = new Result();
            r.bytes = art;
            r.mime = art.length > 3 && (art[0] & 0xFF) == 0xFF && (art[1] & 0xFF) == 0xD8 ? "image/jpeg" : "image/png";
            r.source = "coverartarchive.org/release/" + releaseId;
            return r;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String q(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    private static String firstRelease(String query) {
        try {
            String json = new String(get("https://musicbrainz.org/ws/2/release/?fmt=json&limit=1&query=" + q(query), false), "UTF-8");
            int i = json.indexOf("\"id\"");
            if (i < 0) return null;
            int a = json.indexOf('"', i + 4);
            int b = json.indexOf('"', a + 1);
            if (a < 0 || b < 0) return null;
            String id = json.substring(a + 1, b);
            return id.length() == 36 ? id : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String releaseFromRecording(String query) {
        try {
            String json = new String(get("https://musicbrainz.org/ws/2/recording/?fmt=json&limit=1&inc=releases&query=" + q(query), false), "UTF-8");
            int i = json.indexOf("\"releases\"");
            if (i < 0) return null;
            int j = json.indexOf("\"id\"", i);
            if (j < 0) return null;
            int a = json.indexOf('"', j + 4);
            int b = json.indexOf('"', a + 1);
            if (a < 0 || b < 0) return null;
            String id = json.substring(a + 1, b);
            return id.length() == 36 ? id : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static byte[] get(String url, boolean follow) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setRequestProperty("User-Agent", UA);
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setInstanceFollowRedirects(true);
            int code = c.getResponseCode();
            if (code >= 400) return null;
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
