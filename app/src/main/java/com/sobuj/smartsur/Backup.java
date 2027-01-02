package com.sobuj.smartsur;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * কী কী ব্যাকআপে যায় ও কীভাবে ফেরে। ফোনের গানের চাবি এক ফোন থেকে আরেক ফোনে বদলায়, তাই সাথে নাম, শিল্পী ও
 * দৈর্ঘ্য রাখা হয়। এখন না মিললে "lost:" চাবি হয়ে থাকে; গানটা পরে ফোনে এলে নিজেই জুড়ে যায়।
 */
final class Backup {

    private static final Set<String> FLAGS = new HashSet<>(Arrays.asList("s_auto_update", "s_fast_screen", "s_focus", "s_hide_rec", "s_eq_on"));
    private static final Set<String> NUMS = new HashSet<>(Arrays.asList("n_accent", "n_bass", "n_lang", "n_min_sec", "n_pitch", "n_repeat", "n_sort", "n_speed", "n_theme", "n_virt"));
    private static final int LYRICS_MAX = 600000;

    static boolean changed = false;   // ফেরানোর পর মূল পাতা নতুন করে আঁকতে হবে
    private static boolean running = false;

    private interface Key { String of(String k); }

    private Backup() { }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences("smartsur", Context.MODE_PRIVATE);
    }

    private static boolean onPhone(String k) { return !k.startsWith("yt:") && !k.startsWith("radio:") && !k.startsWith("lost:"); }

    private static JSONObject obj(SharedPreferences p, String k) {
        try {
            return new JSONObject(p.getString(k, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static List<String> list(JSONArray a) {
        List<String> l = new ArrayList<>();
        for (int i = 0; a != null && i < a.length(); i++) l.add(a.optString(i));
        return l;
    }

    private static List<String> list(SharedPreferences p, String k) {
        try {
            return list(new JSONArray(p.getString(k, "[]")));
        } catch (JSONException e) {
            return new ArrayList<>();
        }
    }

    // ---------- পাঠানো ----------

    /** ফোনের গান তালিকায় আছে অথচ গানগুলো এখনো পড়া হয়নি; তখন নাম ছাড়া ব্যাকআপ না নেওয়াই ভালো। */
    static boolean notReady(Context c) {
        if (!Library.all.isEmpty()) return false;
        for (String k : used(prefs(c))) if (onPhone(k)) return true;
        return false;
    }

    private static Set<String> used(SharedPreferences p) {
        Set<String> s = new LinkedHashSet<>(p.getStringSet("fav", new HashSet<>()));
        s.addAll(list(p, "recent"));
        s.addAll(list(p, "l_pins"));
        JSONObject l = obj(p, "playlists");
        for (Iterator<String> i = l.keys(); i.hasNext(); ) s.addAll(list(l.optJSONArray(i.next())));
        for (Iterator<String> i = obj(p, "plays").keys(); i.hasNext(); ) s.add(i.next());
        return s;
    }

    /** মূল থ্রেডে: Library ও তালিকা একই মুহূর্তের থাকে। */
    static String export(Context c) throws JSONException {
        SharedPreferences p = prefs(c);
        JSONObject o = new JSONObject();
        o.put("v", 2);
        o.put("fav", new JSONArray(p.getStringSet("fav", new HashSet<>())));
        o.put("recent", new JSONArray(list(p, "recent")));
        o.put("playlists", obj(p, "playlists"));
        o.put("pins", new JSONArray(list(p, "l_pins")));
        o.put("yt_lists", new JSONArray(list(p, "l_yt_lists")));
        o.put("taste_artists", new JSONArray(list(p, "l_" + Taste.ARTISTS)));
        o.put("taste_cats", new JSONArray(list(p, "l_" + Taste.CATS)));
        o.put("plays", obj(p, "plays"));
        o.put("days", obj(p, "days"));

        JSONObject tracks = new JSONObject(), local = new JSONObject(), set = new JSONObject(), words = new JSONObject();
        for (String k : used(p)) {
            if (onPhone(k)) {
                Track t = Library.find(c, k);
                if (t != null) local.put(k, meta(t));
            } else if (p.contains(k)) {
                tracks.put(k, p.getString(k, ""));
            }
        }
        int room = LYRICS_MAX;
        for (Track t : Library.all) {
            String s = Lyrics.mine(c, t.key());
            if (s.isEmpty() || s.length() > room) continue;
            room -= s.length();
            words.put(t.key(), s);
            local.put(t.key(), meta(t));
        }
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            String k = e.getKey();
            if (FLAGS.contains(k) && e.getValue() instanceof Boolean || setting(k) && e.getValue() instanceof Long) set.put(k, e.getValue());
        }
        o.put("tracks", tracks).put("local", local).put("settings", set).put("lyrics", words);
        return o.toString();
    }

    private static boolean setting(String k) { return NUMS.contains(k) || k.matches("n_eq_\\d+"); }

    private static JSONArray meta(Track t) { return new JSONArray().put(t.title).put(t.artist).put(t.duration); }

    // ---------- ফেরানো ----------

    /** ফোনের গান নাম দিয়ে খোঁজা; দৈর্ঘ্য ২ সেকেন্ডের বেশি আলাদা হলে অন্য গান ধরা হয়। */
    private static final class Finder {
        private final Map<String, List<Track>> by = new HashMap<>();

        Finder() { for (Track t : Library.all) by.computeIfAbsent(name(t.title, t.artist), k -> new ArrayList<>()).add(t); }

        private static String name(String t, String a) { return (t.trim() + "\n" + a.trim()).toLowerCase(Locale.ROOT); }

        String find(JSONArray m) {
            List<Track> l = by.get(name(m.optString(0), m.optString(1)));
            for (int i = 0; l != null && i < l.size(); i++) if (Math.abs(l.get(i).duration - m.optLong(2)) <= 2000) return l.get(i).key();
            return null;
        }
    }

    /** ব্যাকআপ আর ফোনের তথ্য মেলানো: কোনো দিকেরই কিছু হারায় না। ফল: ব্যাকআপে কতগুলো গান ও তালিকা ছিল। */
    static int restore(Context c, JSONObject o) throws JSONException {
        SharedPreferences p = prefs(c);
        SharedPreferences.Editor ed = p.edit();
        boolean old = !o.has("v");
        JSONObject local = o.optJSONObject("local") == null ? new JSONObject() : o.getJSONObject("local");
        Finder f = new Finder();
        Set<String> have = used(p);
        Key map = k -> {
            if (!onPhone(k)) return k;
            JSONArray m = local.optJSONArray(k);
            if (m == null) return old || have.contains(k) ? k : null;   // আগের ধরনের ব্যাকআপে নাম নেই
            String now = f.find(m);
            return now != null ? now : "lost:" + m;
        };
        int n = 0;

        Set<String> fav = new HashSet<>(p.getStringSet("fav", new HashSet<>()));
        List<String> got = moved(list(o.optJSONArray("fav")), map);
        n += got.size();
        fav.addAll(got);
        ed.putStringSet("fav", fav);
        ed.putString("recent", new JSONArray(join(list(p, "recent"), moved(list(o.optJSONArray("recent")), map), 100)).toString());
        ed.putString("l_pins", new JSONArray(join(list(p, "l_pins"), moved(list(o.optJSONArray("pins")), map), 50)).toString());
        ed.putString("l_yt_lists", new JSONArray(join(list(p, "l_yt_lists"), list(o.optJSONArray("yt_lists")), 500)).toString());

        for (String k : new String[]{Taste.ARTISTS, Taste.CATS})
            ed.putString("l_" + k, new JSONArray(join(list(p, "l_" + k), list(o.optJSONArray(k)), 100)).toString());

        JSONObject mine = obj(p, "playlists"), theirs = o.optJSONObject("playlists");
        if (theirs != null) for (Iterator<String> i = theirs.keys(); i.hasNext(); ) {
            String name = i.next();
            mine.put(name, new JSONArray(join(list(mine.optJSONArray(name)), moved(list(theirs.optJSONArray(name)), map), Integer.MAX_VALUE)));
            n++;
        }
        ed.putString("playlists", mine.toString());

        ed.putString("plays", most(obj(p, "plays"), o.optJSONObject("plays"), map).toString());
        ed.putString("days", most(obj(p, "days"), o.optJSONObject("days"), k -> k.matches("\\d+") ? k : null).toString());

        JSONObject tracks = o.optJSONObject("tracks");
        if (tracks != null) for (Iterator<String> i = tracks.keys(); i.hasNext(); ) {
            String k = i.next();
            if ((k.startsWith("yt:") || k.startsWith("radio:")) && !p.contains(k)) ed.putString(k, tracks.optString(k));
        }
        JSONObject set = o.optJSONObject("settings");
        if (set != null) for (Iterator<String> i = set.keys(); i.hasNext(); ) {
            String k = i.next();
            if (FLAGS.contains(k)) ed.putBoolean(k, set.optBoolean(k)); else if (setting(k)) ed.putLong(k, set.optLong(k));
        }
        ed.apply();
        JSONObject words = o.optJSONObject("lyrics");
        if (words != null) for (Iterator<String> i = words.keys(); i.hasNext(); ) {
            String k = i.next(), to = map.of(k);
            if (to != null && Lyrics.mine(c, to).isEmpty()) put(c, to, words.optString(k));
        }
        L.init(c);
        changed = true;
        return n;
    }

    /** গানের তালিকা নতুন করে পড়ার পর: আগে না মেলা গান এখন ফোনে থাকলে জুড়ে দেওয়া। */
    static void relink(Context c) {
        SharedPreferences p = prefs(c);
        Map<String, String> now = new HashMap<>();
        Finder f = null;
        for (String k : used(p)) {
            if (!k.startsWith("lost:")) continue;
            if (f == null) f = new Finder();
            try {
                String to = f.find(new JSONArray(k.substring(5)));
                if (to != null) now.put(k, to);
            } catch (JSONException e) {
                // ভাঙা চাবি যেমন আছে থাক
            }
        }
        if (now.isEmpty()) return;
        Key map = k -> now.containsKey(k) ? now.get(k) : k;
        SharedPreferences.Editor ed = p.edit();
        ed.putStringSet("fav", new HashSet<>(moved(new ArrayList<>(p.getStringSet("fav", new HashSet<>())), map)));
        for (String k : new String[]{"recent", "l_pins"}) ed.putString(k, new JSONArray(join(moved(list(p, k), map), new ArrayList<>(), Integer.MAX_VALUE)).toString());
        try {
            JSONObject l = obj(p, "playlists"), out = new JSONObject();
            for (Iterator<String> i = l.keys(); i.hasNext(); ) {
                String name = i.next();
                out.put(name, new JSONArray(join(moved(list(l.optJSONArray(name)), map), new ArrayList<>(), Integer.MAX_VALUE)));
            }
            ed.putString("playlists", out.toString());
            ed.putString("plays", most(new JSONObject(), obj(p, "plays"), map).toString());
        } catch (JSONException e) {
            return;
        }
        ed.apply();
        for (Map.Entry<String, String> e : now.entrySet()) {
            String s = Lyrics.mine(c, e.getKey());
            if (s.isEmpty()) continue;
            if (Lyrics.mine(c, e.getValue()).isEmpty()) put(c, e.getValue(), s);
            put(c, e.getKey(), "");
        }
    }

    private static void put(Context c, String key, String s) {
        try {
            Lyrics.save(c, key, s);
        } catch (IOException e) {
            // একটা গানের কথা না বসলেও বাকি সব চলে
        }
    }

    private static List<String> moved(List<String> l, Key map) {
        List<String> out = new ArrayList<>();
        for (String k : l) {
            String to = map.of(k);
            if (to != null) out.add(to);
        }
        return out;
    }

    private static List<String> join(List<String> a, List<String> b, int max) {
        Set<String> s = new LinkedHashSet<>(a);
        s.addAll(b);
        List<String> l = new ArrayList<>(s);
        return new ArrayList<>(l.subList(0, Math.min(max, l.size())));
    }

    /** একই চাবিতে দুই দিকের বড় সংখ্যাটা, যাতে বারবার ফেরালেও গণনা ফুলে না ওঠে। */
    private static JSONObject most(JSONObject a, JSONObject b, Key map) throws JSONException {
        if (b != null) for (Iterator<String> i = b.keys(); i.hasNext(); ) {
            String k = i.next(), to = map.of(k);
            if (to != null) a.put(to, Math.max(a.optInt(to), b.optInt(k)));
        }
        return a;
    }

    // ---------- নিজে থেকে ----------

    static boolean account(Context c) { return BackupClient.getToken(c) != null; }

    private static final Set<String> SAVED = new HashSet<>(Arrays.asList("fav", "playlists", "l_pins", "l_yt_lists",
            "l_" + Taste.ARTISTS, "l_" + Taste.CATS));
    private static final Handler main = new Handler(Looper.getMainLooper());
    private static SharedPreferences.OnSharedPreferenceChangeListener watcher;
    private static Runnable later;
    private static int edits = 0;

    /** like, প্লেলিস্ট বা বাছাই বদলালে একটু পরেই অ্যাকাউন্টে জমা। */
    static void watch(Context c) {
        if (watcher != null) return;
        Context app = c.getApplicationContext();
        later = () -> send(app);
        watcher = (p, k) -> {
            if (k == null || !SAVED.contains(k)) return;
            edits++;
            Store.setFlag(app, "unsaved", true);
            main.removeCallbacks(later);
            main.postDelayed(later, 4000);
        };
        prefs(app).registerOnSharedPreferenceChangeListener(watcher);
    }

    /** অ্যাপ খুললে: না পাঠানো বদল থাকলে বা নির্ধারিত সময় হলে। আগে না মিললে আগে অ্যাকাউন্টের তথ্য মিলিয়ে নেওয়া। */
    static void auto(Context c) {
        Context app = c.getApplicationContext();
        if (!account(app)) return;
        if (!BackupClient.synced(app)) {
            new Thread(() -> {
                try {
                    org.json.JSONObject res = BackupClient.restoreBackup(app);
                    if (!res.optBoolean("ok")) return;
                    main.post(() -> {
                        try {
                            org.json.JSONObject data = res.optJSONObject("data");
                            if (data != null) restore(app, data);
                            BackupClient.setSynced(app);
                            send(app);
                        } catch (JSONException e) {
                            // পরের বার আবার
                        }
                    });
                } catch (Exception e) {
                    // ইন্টারনেট না থাকলে পরের বার
                }
            }).start();
            return;
        }
        if (Store.flag(app, "unsaved", false) || BackupClient.isBackupDue(app)) send(app);
    }

    /** মূল থ্রেডে ডাকতে হয়। না পারলে "unsaved" থেকে যায়, পরের বার আবার। */
    private static void send(Context app) {
        if (!account(app) || !BackupClient.synced(app) || notReady(app)) return;
        if (running) {
            main.removeCallbacks(later);
            main.postDelayed(later, 4000);
            return;
        }
        String s;
        try {
            s = export(app);
        } catch (JSONException e) {
            return;
        }
        running = true;
        int seen = edits;
        new Thread(() -> {
            try {
                if (BackupClient.uploadBackup(app, s).optBoolean("ok") && seen == edits) Store.setFlag(app, "unsaved", false);
            } catch (Exception e) {
                // ইন্টারনেট না থাকলে পরের বার
            } finally {
                running = false;
            }
        }).start();
    }
}
