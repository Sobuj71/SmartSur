package com.sobuj.smartsur;

import android.content.Context;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** গানের কথা: নিজে যোগ করা, গানের পাশের .lrc ফাইল, অথবা MP3-এর ভেতরে রাখা (ID3 "SYLT"/"USLT")। না থাকলে খালি। */
final class Lyrics {

    private static final int MAX = 12 << 20;

    /** একটা লাইন; at ms, সময় জানা না থাকলে -1। */
    static final class Line {
        final long at;
        final String text;
        Line(long at, String text) { this.at = at; this.text = text; }
    }

    private Lyrics() { }

    private static File own(Context c, String key) { return new File(new File(c.getFilesDir(), "lyrics"), Integer.toHexString(key.hashCode()) + ".lrc"); }

    /** নিজে যোগ করা কথা; না থাকলে খালি। */
    static String mine(Context c, String key) {
        File f = own(c, key);
        if (!f.exists()) return "";
        try {
            return all(new java.io.FileInputStream(f));
        } catch (IOException e) {
            return "";
        }
    }

    static void save(Context c, String key, String s) throws IOException {
        File f = own(c, key);
        if (s.trim().isEmpty()) {
            if (f.exists() && !f.delete()) throw new IOException("delete");
            Backup.touched(c);
            return;
        }
        if (!f.getParentFile().isDirectory() && !f.getParentFile().mkdirs()) throw new IOException("mkdir");
        try (java.io.OutputStream o = new java.io.FileOutputStream(f)) { o.write(s.getBytes(StandardCharsets.UTF_8)); }
        Backup.touched(c);
    }

    static String read(Context c, Track t) {
        try {
            File f = own(c, t.key());
            if (f.exists()) return all(new java.io.FileInputStream(f));
        } catch (IOException e) {
            // নিচের উৎসগুলো দেখা হয়
        }
        String side = beside(c, t);
        if (!side.isEmpty()) return side;
        try (InputStream in = c.getContentResolver().openInputStream(t.uri)) {
            return in == null ? "" : parse(in);
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return "";
        }
    }

    /** গানের পাশে একই নামের .lrc; নতুন Android-এ পড়ার অনুমতি না-ও থাকতে পারে। */
    private static String beside(Context c, Track t) {
        try (android.database.Cursor q = c.getContentResolver().query(t.uri, new String[]{android.provider.MediaStore.Audio.Media.DATA}, null, null, null)) {
            if (q == null || !q.moveToFirst() || q.getString(0) == null) return "";
            String p = q.getString(0);
            File f = new File(p.substring(0, Math.max(0, p.lastIndexOf('.'))) + ".lrc");
            return f.canRead() ? all(new java.io.FileInputStream(f)) : "";
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    /** ছোট লেখার ফাইল পুরোটা; ১ MB-র বেশি নয়। */
    static String all(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = i.read(b)) > 0; ) {
                o.write(b, 0, n);
                if (o.size() > 1 << 20) throw new IOException("too big");
            }
            byte[] d = o.toByteArray();
            boolean w = d.length > 1 && (d[0] == (byte) 0xFF && d[1] == (byte) 0xFE || d[0] == (byte) 0xFE && d[1] == (byte) 0xFF);
            String s = new String(d, w ? StandardCharsets.UTF_16 : StandardCharsets.UTF_8);
            return (s.startsWith("\uFEFF") ? s.substring(1) : s).replace("\r\n", "\n").replace('\r', '\n').trim();
        }
    }

    private static final Pattern STAMP = Pattern.compile("\\G\\s*\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern TAG = Pattern.compile("^\\s*\\[(ti|ar|al|au|by|re|ve|length|offset|la|id|#):(.*)\\]\\s*$", Pattern.CASE_INSENSITIVE);

    /** LRC হলে সময়সহ সাজানো লাইন, নাহলে সাদামাটা লাইন (-1)। */
    static List<Line> lines(String s) {
        List<Line> timed = new ArrayList<>(), plain = new ArrayList<>();
        long shift = 0;
        for (String l : s.split("\n")) {
            Matcher tag = TAG.matcher(l);
            if (tag.matches()) {
                if (tag.group(1).equalsIgnoreCase("offset")) {
                    try { shift = Long.parseLong(tag.group(2).trim().replace("+", "")); } catch (NumberFormatException e) { shift = 0; }
                }
                continue;
            }
            Matcher m = STAMP.matcher(l);
            List<Long> at = new ArrayList<>();
            int end = 0;
            while (m.find()) {
                String f = m.group(3);
                int ms = f == null ? 0 : Integer.parseInt(f) * (f.length() == 1 ? 100 : f.length() == 2 ? 10 : 1);
                at.add(Integer.parseInt(m.group(1)) * 60000L + Integer.parseInt(m.group(2)) * 1000L + ms);
                end = m.end();
            }
            String text = l.substring(end).replaceAll("<\\d+:\\d+(?:[.:]\\d+)?>", "").trim();
            for (long x : at) timed.add(new Line(x, text));
            plain.add(new Line(-1, text));
        }
        if (timed.isEmpty()) return plain;
        List<Line> out = new ArrayList<>();
        for (Line l : timed) out.add(new Line(Math.max(0, l.at - shift), l.text));
        Collections.sort(out, (x, y) -> Long.compare(x.at, y.at));
        return out;
    }

    /** এই মুহূর্তে কোন লাইন চলছে; শুরুর আগে -1। */
    static int now(List<Line> l, long ms) {
        int i = -1;
        while (i + 1 < l.size() && l.get(i + 1).at >= 0 && l.get(i + 1).at <= ms) i++;
        return i;
    }

    static String stamp(long ms) {
        return String.format(java.util.Locale.US, "[%02d:%02d.%02d]", ms / 60000, ms / 1000 % 60, ms / 10 % 100);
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
        String plain = "";
        int head = ver == 2 ? 6 : 10, idLen = ver == 2 ? 3 : 4;
        while (at >= 0 && at + head <= b.length && b[at] != 0) {
            String id = new String(b, at, idLen, StandardCharsets.ISO_8859_1);
            int n = ver == 2 ? big(b, at + 3, 3) : ver == 3 ? big(b, at + 4, 4) : safe(b, at + 4);
            int from = at + head;
            if (n < 0 || n > b.length - from) return plain;
            boolean timed = id.equals("SYLT") || id.equals("SLT");
            if (timed || plain.isEmpty() && (id.equals("USLT") || id.equals("ULT"))) {
                byte[] f = java.util.Arrays.copyOfRange(b, from, from + n);
                if (ver == 4) {
                    int fl = b[at + 9];
                    if ((fl & 0x0C) != 0) { at = from + n; continue; }   // চাপানো বা তালা দেওয়া
                    if ((fl & 0x01) != 0 && f.length > 4) f = java.util.Arrays.copyOfRange(f, 4, f.length);
                    if ((fl & 0x02) != 0) f = undo(f, 0, f.length);
                }
                String s = timed ? synced(f) : text(f);
                if (timed && !s.isEmpty()) return s;
                if (!timed) plain = s;
            }
            at = from + n;
        }
        return plain;
    }

    /** SYLT: লেখার টুকরো ও তার সময় (ms), LRC আকারে। */
    private static String synced(byte[] f) {
        if (f.length < 7 || f[4] != 2) return "";   // শুধু millisecond-এর হিসাব
        boolean wide = f[0] == 1 || f[0] == 2;
        Charset cs = f[0] == 0 ? StandardCharsets.ISO_8859_1 : f[0] == 1 ? StandardCharsets.UTF_16 : f[0] == 2 ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_8;
        List<Line> l = new ArrayList<>();
        boolean breaks = false, first = true;
        for (int i = 6; i < f.length; ) {
            int e = i;
            if (wide) while (e + 1 < f.length && (f[e] != 0 || f[e + 1] != 0)) e += 2; else while (e < f.length && f[e] != 0) e++;
            int next = e + (wide ? 2 : 1);
            if (first) {   // প্রথমটা বর্ণনা, সময় নেই
                first = false;
                i = next;
                continue;
            }
            if (next + 4 > f.length) break;
            String s = new String(f, i, e - i, cs).replace('\r', '\n');
            breaks |= s.contains("\n");
            l.add(new Line(big(f, next, 4) & 0xFFFFFFFFL, s));
            i = next + 4;
        }
        StringBuilder o = new StringBuilder();
        boolean open = false;
        for (Line x : l) {
            String s = x.text;
            if (!breaks || !open || s.startsWith("\n")) o.append(o.length() == 0 ? "" : "\n").append(stamp(x.at));
            o.append(s.replace("\n", ""));
            open = !s.endsWith("\n") || s.length() == 1;
        }
        return o.toString();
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
