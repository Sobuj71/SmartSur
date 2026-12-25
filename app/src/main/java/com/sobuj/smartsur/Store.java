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
    private static final int RECENT_MAX = 50;

    private Store() { }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREF, Context.MODE_PRIVATE);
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
}
