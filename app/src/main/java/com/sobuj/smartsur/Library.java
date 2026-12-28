package com.sobuj.smartsur;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** ফোনের গানের তালিকা এবং অ্যালবাম/শিল্পী/ফোল্ডার ভাগ। */
final class Library {

    static final int SORT_TITLE = 0, SORT_NEW = 1, SORT_ARTIST = 2, SORT_LONG = 3;
    static String unknown() { return L.s("Unknown artist", "অজানা শিল্পী"); }

    static final class Group {
        final String name;
        final List<Track> tracks = new ArrayList<>();
        Group(String name) { this.name = name; }
    }

    static final List<Track> all = new ArrayList<>();
    private static final Map<String, Track> byKey = new HashMap<>();
    static int hidden = 0;

    private Library() { }

    /** মূল থ্রেডের বাইরে চালানো হয়। ফল পরে apply() দিয়ে বসে। */
    static List<Track> scan(Context c, int[] hiddenOut) {
        List<Track> out = new ArrayList<>();
        boolean hideRec = Store.flag(c, "hide_rec", true);
        long min = Store.num(c, "min_sec", 0) * 1000L;
        String[] proj = {
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
                MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DATA};
        Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        try (Cursor q = c.getContentResolver().query(base, proj,
                MediaStore.Audio.Media.IS_MUSIC + " != 0", null, null)) {
            while (q != null && q.moveToNext()) {
                String title = q.getString(1), path = q.getString(7);
                String folder = "";
                if (path != null && new File(path).getParentFile() != null) {
                    folder = new File(path).getParentFile().getName();
                }
                long dur = q.getLong(5);
                if (title == null) {
                    title = path == null ? "?" : new File(path).getName();
                }
                if ((hideRec && isRecording(title, path)) || (dur > 0 && dur < min)) {
                    hiddenOut[0]++;
                    continue;
                }
                String artist = q.getString(2);
                if (artist == null || artist.equals("<unknown>")) {
                    artist = unknown();
                }
                String album = q.getString(3);
                out.add(new Track(title, artist, album == null ? folder : album, folder,
                        ContentUris.withAppendedId(base, q.getLong(0)), q.getLong(4), dur, q.getLong(6)));
            }
        }
        sort(out, (int) Store.num(c, "sort", SORT_TITLE));
        return out;
    }

    static int version = 0;   // গানের তালিকা সত্যি বদলালে বাড়ে

    static boolean same(List<Track> l) {
        if (l.size() != all.size()) return false;
        for (int i = 0; i < l.size(); i++) {
            Track x = l.get(i), y = all.get(i);
            if (!x.key().equals(y.key()) || x.added != y.added || !x.title.equals(y.title) || !x.artist.equals(y.artist)
                    || !x.album.equals(y.album) || x.duration != y.duration) return false;
        }
        return true;
    }

    static void apply(List<Track> list, int hiddenCount) {
        version++;
        all.clear();
        all.addAll(list);
        hidden = hiddenCount;
        byKey.clear();
        for (Track t : list) {
            byKey.put(t.key(), t);
        }
    }

    /** কল রেকর্ডিং ও ভয়েস নোট চেনা: ফোল্ডারের নাম বা "নম্বর_তারিখ_সময়" ধাঁচের নাম। */
    static boolean isRecording(String title, String path) {
        if (title.matches("^\\+?[\\d\\s-]{3,}(\\(.*\\))?_\\d{8,}(_\\d+)?.*")) {
            return true;
        }
        String p = path == null ? "" : path.toLowerCase(Locale.ROOT);
        int cut = p.lastIndexOf('/');
        p = cut > 0 ? p.substring(0, cut) : "";
        return p.contains("record") || p.contains("voice note") || p.contains("/call");
    }

    static void sort(List<Track> l, int mode) {
        Collections.sort(l, (a, b) -> {
            int r = 0;
            if (mode == SORT_NEW) {
                r = Long.compare(b.added, a.added);
            } else if (mode == SORT_ARTIST) {
                r = a.artist.compareToIgnoreCase(b.artist);
            } else if (mode == SORT_LONG) {
                r = Long.compare(b.duration, a.duration);
            }
            return r != 0 ? r : a.title.compareToIgnoreCase(b.title);
        });
    }

    static Track find(Context c, String key) {
        return key.startsWith("yt:") || key.startsWith("radio:") ? Store.onlineTrack(c, key) : byKey.get(key);
    }

    static List<Track> resolve(Context c, Iterable<String> keys) {
        List<Track> out = new ArrayList<>();
        for (String k : keys) {
            Track t = find(c, k);
            if (t != null) {
                out.add(t);
            }
        }
        return out;
    }

    /** kind: 0 অ্যালবাম, 1 শিল্পী, 2 ফোল্ডার */
    static List<Group> groups(int kind) {
        Map<String, Group> m = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Track t : all) {
            String n = kind == 0 ? t.album : kind == 1 ? t.artist : t.folder;
            Group g = m.get(n);
            if (g == null) {
                g = new Group(n);
                m.put(n, g);
            }
            g.tracks.add(t);
        }
        return new ArrayList<>(m.values());
    }

    static List<Track> search(String q) {
        String s = q.trim().toLowerCase(Locale.ROOT);
        List<Track> out = new ArrayList<>();
        if (s.isEmpty()) {
            return out;
        }
        for (Track t : all) {
            if ((t.title + " " + t.artist + " " + t.album).toLowerCase(Locale.ROOT).contains(s)) {
                out.add(t);
            }
        }
        return out;
    }

    /** কাছাকাছি গান: একই শিল্পী ও অ্যালবাম আগে, তারপর বাকিগুলো এলোমেলো। */
    static List<Track> near(Track t) {
        List<Track> near = new ArrayList<>(), rest = new ArrayList<>();
        for (Track x : all) {
            if (x.key().equals(t.key())) continue;
            boolean same = !x.artist.equals(unknown()) && x.artist.equalsIgnoreCase(t.artist) || !x.album.isEmpty() && x.album.equalsIgnoreCase(t.album);
            (same ? near : rest).add(x);
        }
        Collections.shuffle(near);
        Collections.shuffle(rest);
        near.addAll(rest);
        return new ArrayList<>(near.subList(0, Math.min(49, near.size())));
    }
}
