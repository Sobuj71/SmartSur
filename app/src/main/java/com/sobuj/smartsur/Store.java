package com.sobuj.smartsur;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/** পছন্দের গান, প্লেলিস্ট ও সাম্প্রতিক হিস্টরি ফোনে সংরক্ষণ। */
final class Store {

    private static final String PREF = "smartsur";
    private static final String FAV = "fav";
    private static final String RECENT = "recent";
    private static final String LISTS = "playlists";
    private static final int RECENT_MAX = 100;

    private Store() { }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
    }

    // ---------- সাধারণ সেটিং ----------

    static boolean flag(Context c, String k, boolean def) {
        return prefs(c).getBoolean("s_" + k, def);
    }

    static void setFlag(Context c, String k, boolean v) {
        prefs(c).edit().putBoolean("s_" + k, v).apply();
    }

    static long num(Context c, String k, long def) {
        return prefs(c).getLong("n_" + k, def);
    }

    static void setNum(Context c, String k, long v) {
        prefs(c).edit().putLong("n_" + k, v).apply();
    }

    static String str(Context c, String k) {
        return prefs(c).getString("t_" + k, "");
    }

    static void setStr(Context c, String k, String v) {
        prefs(c).edit().putString("t_" + k, v).apply();
    }

    static List<String> strings(Context c, String k) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("l_" + k, "[]"));
            for (int i = 0; i < a.length(); i++) {
                out.add(a.getString(i));
            }
        } catch (JSONException e) {
            // ভাঙা তথ্য হলে খালি তালিকা
        }
        return out;
    }

    static void setStrings(Context c, String k, List<String> v) {
        prefs(c).edit().putString("l_" + k, new JSONArray(v).toString()).apply();
    }

    static void addSearch(Context c, String q) {
        List<String> l = strings(c, "searches");
        l.remove(q);
        l.add(0, q);
        setStrings(c, "searches", l.subList(0, Math.min(12, l.size())));
    }

    // ---------- YouTube গানের তথ্য (পছন্দ/প্লেলিস্টে দেখানোর জন্য) ----------

    static void remember(Context c, Track t) {
        if (!t.online() && !t.radio()) {
            return;
        }
        try {
            JSONObject o = new JSONObject();
            o.put("t", t.title).put("a", t.artist).put("i", t.thumb)
                    .put("d", t.duration).put("s", t.stats).put("u", t.uri.toString());
            prefs(c).edit().putString(t.key(), o.toString()).apply();
        } catch (JSONException e) {
            // তথ্য না রাখলেও চলবে
        }
    }

    static Track onlineTrack(Context c, String key) {
        String j = prefs(c).getString(key, null);
        if (j == null) {
            return null;
        }
        try {
            JSONObject o = new JSONObject(j);
            // অন্য ভাষায় জমা হওয়া "কোটি ভিউ" জাতীয় লেখা না দেখানো
            String st = o.optString("s"), ar = o.optString("a");
            if (!L.fits(st)) st = "";
            if (key.startsWith("radio:")) {
                return Track.radio(key.substring(6), o.optString("t"), L.fits(ar) ? ar : "",
                        o.optString("u"), o.optString("i"), st);
            }
            return new Track(key.substring(3), o.optString("t"), ar,
                    o.optString("i"), o.optLong("d"), st);
        } catch (JSONException e) {
            return null;
        }
    }

    // ---------- পছন্দ ----------

    static boolean isFav(Context c, String key) {
        return prefs(c).getStringSet(FAV, Collections.<String>emptySet()).contains(key);
    }

    static void toggleFav(Context c, String key) {
        Set<String> cur = new HashSet<>(prefs(c).getStringSet(FAV, Collections.<String>emptySet()));
        if (!cur.remove(key)) {
            cur.add(key);
        }
        prefs(c).edit().putStringSet(FAV, cur).apply();
    }

    static Set<String> favs(Context c) {
        return new HashSet<>(prefs(c).getStringSet(FAV, Collections.<String>emptySet()));
    }

    // ---------- সাম্প্রতিক ----------

    static List<String> recent(Context c) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString(RECENT, "[]"));
            for (int i = 0; i < a.length(); i++) {
                out.add(a.getString(i));
            }
        } catch (JSONException e) {
            // ভাঙা তথ্য হলে খালি তালিকা
        }
        return out;
    }

    static void addRecent(Context c, String key) {
        List<String> r = recent(c);
        r.remove(key);
        r.add(0, key);
        while (r.size() > RECENT_MAX) {
            r.remove(r.size() - 1);
        }
        prefs(c).edit().putString(RECENT, new JSONArray(r).toString()).apply();
        count(c, key);
    }

    // ---------- কত বার শোনা হলো (শুধু এই ফোনে) ----------

    /** স্থানীয় সময়ে দিনের নম্বর। */
    static long today() {
        long t = System.currentTimeMillis();
        return Math.floorDiv(t + java.util.TimeZone.getDefault().getOffset(t), 86400000L);
    }

    private static JSONObject json(Context c, String k) {
        try {
            return new JSONObject(prefs(c).getString(k, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static void count(Context c, String key) {
        JSONObject p = json(c, "plays"), d = json(c, "days");
        long now = today();
        try {
            p.put(key, p.optInt(key) + 1);
            d.put(String.valueOf(now), d.optInt(String.valueOf(now)) + 1);
        } catch (JSONException e) {
            return;
        }
        for (java.util.Iterator<String> i = d.keys(); i.hasNext(); ) if (Long.parseLong(i.next()) < now - 30) i.remove();
        if (p.length() > 1500) for (java.util.Iterator<String> i = p.keys(); i.hasNext(); ) if (p.optInt(i.next()) < 2) i.remove();
        prefs(c).edit().putString("plays", p.toString()).putString("days", d.toString()).apply();
    }

    /** অন্তত min বার শোনা গান, বেশি শোনা আগে। */
    static List<String> top(Context c, int min) {
        JSONObject p = json(c, "plays");
        List<String> l = new ArrayList<>();
        for (java.util.Iterator<String> i = p.keys(); i.hasNext(); ) {
            String k = i.next();
            if (p.optInt(k) >= min) l.add(k);
        }
        Collections.sort(l, (x, y) -> p.optInt(y) - p.optInt(x));
        return l;
    }

    /** গত ৭ দিনের গণনা; শেষেরটা আজ। */
    static int[] week(Context c) {
        JSONObject d = json(c, "days");
        int[] out = new int[7];
        for (int i = 0; i < 7; i++) out[i] = d.optInt(String.valueOf(today() - 6 + i));
        return out;
    }

    // ---------- প্লেলিস্ট ----------

    private static JSONObject lists(Context c) {
        try {
            return new JSONObject(prefs(c).getString(LISTS, "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    private static void saveLists(Context c, JSONObject o) {
        prefs(c).edit().putString(LISTS, o.toString()).apply();
    }

    static List<String> playlistNames(Context c) {
        List<String> out = new ArrayList<>();
        Iterator<String> it = lists(c).keys();
        while (it.hasNext()) {
            out.add(it.next());
        }
        Collections.sort(out);
        return out;
    }

    /** নতুন প্লেলিস্ট। একই নাম থাকলে false। */
    static boolean createPlaylist(Context c, String name) {
        JSONObject o = lists(c);
        if (o.has(name)) {
            return false;
        }
        try {
            o.put(name, new JSONArray());
        } catch (JSONException e) {
            return false;
        }
        saveLists(c, o);
        return true;
    }

    static List<String> playlistKeys(Context c, String name) {
        List<String> out = new ArrayList<>();
        JSONArray a = lists(c).optJSONArray(name);
        if (a != null) {
            for (int i = 0; i < a.length(); i++) {
                out.add(a.optString(i));
            }
        }
        return out;
    }

    private static void setPlaylistKeys(Context c, String name, List<String> keys) {
        JSONObject o = lists(c);
        try {
            o.put(name, new JSONArray(keys));
        } catch (JSONException e) {
            return;
        }
        saveLists(c, o);
    }

    static void addToPlaylist(Context c, String name, String key) {
        List<String> k = playlistKeys(c, name);
        if (!k.contains(key)) {
            k.add(key);
            setPlaylistKeys(c, name, k);
        }
    }

    static void removeFromPlaylist(Context c, String name, String key) {
        List<String> k = playlistKeys(c, name);
        k.remove(key);
        setPlaylistKeys(c, name, k);
    }

    static void deletePlaylist(Context c, String name) {
        JSONObject o = lists(c);
        o.remove(name);
        saveLists(c, o);
    }

    static boolean renamePlaylist(Context c, String from, String to) {
        JSONObject o = lists(c);
        if (o.has(to) || !o.has(from)) {
            return false;
        }
        try {
            o.put(to, o.getJSONArray(from));
        } catch (JSONException e) {
            return false;
        }
        o.remove(from);
        saveLists(c, o);
        return true;
    }

    static void clearRecent(Context c) {
        prefs(c).edit().remove(RECENT).remove("plays").remove("days").apply();
    }
}
