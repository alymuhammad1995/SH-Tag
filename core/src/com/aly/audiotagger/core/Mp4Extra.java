package com.aly.audiotagger.core;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/**
 * Keeps the custom iTunes atoms (the "----" freeform boxes) that the tag writer
 * would otherwise drop, by taking them out before a write and putting them back after.
 */
final class Mp4Extra {

    private Mp4Extra() {}

    /** Raw "----" atom bytes found inside moov/udta/meta/ilst. */
    static List<byte[]> grab(File f) {
        List<byte[]> out = new ArrayList<byte[]>();
        try {
            byte[] all = readAll(f);
            long[] ilst = findIlst(all);
            if (ilst == null) return out;
            int start = (int) ilst[0], end = (int) ilst[1];
            int p = start;
            while (p + 8 <= end) {
                int size = be32(all, p);
                if (size < 8 || p + size > end) break;
                String type = new String(all, p + 4, 4, "ISO-8859-1");
                if ("----".equals(type)) {
                    byte[] raw = new byte[size];
                    System.arraycopy(all, p, raw, 0, size);
                    out.add(raw);
                }
                p += size;
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** Puts the atoms back. Only safe when moov sits after mdat, so no chunk offsets move. */
    static boolean restore(File f, List<byte[]> atoms) {
        if (atoms == null || atoms.isEmpty()) return true;
        try {
            byte[] all = readAll(f);
            long[] moov = findBox(all, 0, all.length, "moov");
            if (moov == null) return false;
            long[] mdat = findBox(all, 0, all.length, "mdat");
            if (mdat == null || moov[0] < mdat[1]) return false;   // moov first: inserting would shift offsets
            long[] udta = findBox(all, (int) moov[0] + 8, (int) moov[1], "udta");
            if (udta == null) return false;
            long[] meta = findBox(all, (int) udta[0] + 8, (int) udta[1], "meta");
            if (meta == null) return false;
            long[] ilst = findBox(all, (int) meta[0] + 12, (int) meta[1], "ilst");
            if (ilst == null) return false;

            ByteArrayOutputStream add = new ByteArrayOutputStream();
            int p = (int) ilst[0] + 8;
            int ilstEnd = (int) ilst[1];
            while (p + 8 <= ilstEnd) {
                int size = be32(all, p);
                if (size < 8 || p + size > ilstEnd) break;
                String t = new String(all, p + 4, 4, "ISO-8859-1");
                if ("----".equals(t)) return true;                 // already there
                p += size;
            }
            for (byte[] a : atoms) if ("----".equals(new String(a, 4, 4, "ISO-8859-1"))) add.write(a);
            byte[] extra = add.toByteArray();
            if (extra.length == 0) return true;

            byte[] merged = new byte[all.length + extra.length];
            System.arraycopy(all, 0, merged, 0, ilstEnd);
            System.arraycopy(extra, 0, merged, ilstEnd, extra.length);
            System.arraycopy(all, ilstEnd, merged, ilstEnd + extra.length, all.length - ilstEnd);

            grow(merged, (int) ilst[0], extra.length);
            grow(merged, (int) meta[0], extra.length);
            grow(merged, (int) udta[0], extra.length);
            grow(merged, (int) moov[0], extra.length);

            FileOutputStream fo = new FileOutputStream(f);
            try {
                fo.write(merged);
            } finally {
                fo.close();
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void grow(byte[] merged, int pos, int added) {
        put32(merged, pos, be32(merged, pos) + added);
    }

    private static long[] findIlst(byte[] b) throws java.io.UnsupportedEncodingException {
        long[] moov = findBox(b, 0, b.length, "moov");
        if (moov == null) return null;
        long[] udta = findBox(b, (int) moov[0] + 8, (int) moov[1], "udta");
        if (udta == null) return null;
        long[] meta = findBox(b, (int) udta[0] + 8, (int) udta[1], "meta");
        if (meta == null) return null;
        long[] ilst = findBox(b, (int) meta[0] + 12, (int) meta[1], "ilst");
        if (ilst == null) return null;
        return new long[]{ilst[0] + 8, ilst[1]};
    }

    private static long[] findBox(byte[] b, int from, int to, String type) throws java.io.UnsupportedEncodingException {
        int p = from;
        while (p + 8 <= to) {
            int size = be32(b, p);
            if (size < 8 || p + size > to) return null;
            String t = new String(b, p + 4, 4, "ISO-8859-1");
            if (type.equals(t)) return new long[]{p, p + size};
            p += size;
        }
        return null;
    }

    private static int be32(byte[] b, int p) {
        return ((b[p] & 0xFF) << 24) | ((b[p + 1] & 0xFF) << 16) | ((b[p + 2] & 0xFF) << 8) | (b[p + 3] & 0xFF);
    }

    private static void put32(byte[] b, int p, int v) {
        b[p] = (byte) (v >>> 24);
        b[p + 1] = (byte) (v >>> 16);
        b[p + 2] = (byte) (v >>> 8);
        b[p + 3] = (byte) v;
    }

    private static byte[] readAll(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int r;
            while ((r = in.read(buf)) > 0) out.write(buf, 0, r);
            return out.toByteArray();
        } finally {
            in.close();
        }
    }
}
