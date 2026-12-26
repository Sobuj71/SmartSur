package com.sobuj.smartsur;

import android.content.Context;
import android.net.Uri;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

/** MP3 ফাইলের নিজের ভেতরে রাখা গানের কথা (ID3 "USLT") পড়া। না থাকলে খালি। */
final class Lyrics {

    private static final int MAX = 12 << 20;

    private Lyrics() { }

    static String read(Context c, Uri u) {
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            return in == null ? "" : parse(in);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return "";
        }
    }

    static String parse(InputStream in) throws IOException {
        DataInputStream d = new DataInputStream(in);
        byte[] h = new byte[10];
        d.readFully(h);
        if (h[0] != 'I' || h[1] != 'D' || h[2] != '3') return "";
        int ver = h[3], size = safe(h, 6);
        if (ver < 2 || ver > 4 || size <= 0 || size > MAX) return "";
        byte[] b = new byte[size];
        d.readFully(b);
        if ((h[5] & 0x80) != 0 && ver < 4) b = undo(b, 0, b.length);
        int at = 0;
        if ((h[5] & 0x40) != 0 && ver > 2) at = ver == 4 ? safe(b, 0) : big(b, 0, 4) + 4;
        int head = ver == 2 ? 6 : 10, idLen = ver == 2 ? 3 : 4;
        while (at >= 0 && at + head <= b.length && b[at] != 0) {
            String id = new String(b, at, idLen, StandardCharsets.ISO_8859_1);
            int n = ver == 2 ? big(b, at + 3, 3) : ver == 3 ? big(b, at + 4, 4) : safe(b, at + 4);
            int from = at + head;
            if (n < 0 || n > b.length - from) return "";
            if (id.equals("USLT") || id.equals("ULT")) {
                byte[] f = java.util.Arrays.copyOfRange(b, from, from + n);
                if (ver == 4) {
                    int fl = b[at + 9];
                    if ((fl & 0x0C) != 0) return "";   // চাপানো বা তালা দেওয়া
                    if ((fl & 0x01) != 0 && f.length > 4) f = java.util.Arrays.copyOfRange(f, 4, f.length);
                    if ((fl & 0x02) != 0) f = undo(f, 0, f.length);
                }
                String s = text(f);
                if (!s.isEmpty()) return s;
            }
            at = from + n;
        }
        return "";
    }

    /** encoding, ভাষা, বর্ণনা, তারপর আসল লেখা। */
    private static String text(byte[] f) {
        if (f.length < 5) return "";
        boolean wide = f[0] == 1 || f[0] == 2;
        Charset cs = f[0] == 0 ? StandardCharsets.ISO_8859_1 : f[0] == 1 ? StandardCharsets.UTF_16
                : f[0] == 2 ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_8;
        int i = 4;
        if (wide) {
            while (i + 1 < f.length && (f[i] != 0 || f[i + 1] != 0)) i += 2;
            i += 2;
        } else {
            while (i < f.length && f[i] != 0) i++;
            i++;
        }
        if (i >= f.length) return "";
        return new String(f, i, f.length - i, cs).replace("\u0000", "").replace("\r\n", "\n").replace('\r', '\n').trim();
    }

    private static byte[] undo(byte[] b, int from, int to) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(to - from);
        for (int i = from; i < to; i++) {
            o.write(b[i]);
            if (b[i] == (byte) 0xFF && i + 1 < to && b[i + 1] == 0) i++;
        }
        return o.toByteArray();
    }

    private static int safe(byte[] b, int i) {
        return (b[i] & 0x7F) << 21 | (b[i + 1] & 0x7F) << 14 | (b[i + 2] & 0x7F) << 7 | (b[i + 3] & 0x7F);
    }

    private static int big(byte[] b, int i, int n) {
        int v = 0;
        for (int k = 0; k < n; k++) v = v << 8 | (b[i + k] & 0xFF);
        return v;
    }
}
