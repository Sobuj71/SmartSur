package com.sobuj.smartsur;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * ফোনে প্রতিটা অ্যাকাউন্টের তথ্য আলাদা রাখা। যে অ্যাকাউন্ট খোলা, তার তথ্যই অ্যাপ দেখায়; বাকিদেরটা আলাদা
 * ফাইলে তোলা থাকে, তাই sign out করলে বা অন্য কেউ sign in করলে কিছু মেশে না, হারায়ও না।
 */
final class Accounts {

    private static final String[] OWN = {"fav", "recent", "playlists", "plays", "days", "l_pins", "l_yt_lists",
            "l_taste_artists", "l_taste_cats", "l_searches", "l_queue", "n_queue_i", "n_queue_p", "s_unsaved"};

    static boolean switched = false;   // অ্যাকাউন্ট বদলেছে, পাতাগুলো নতুন করে আঁকতে হবে

    private Accounts() { }

    private static SharedPreferences main(Context c) {
        return c.getApplicationContext().getSharedPreferences("smartsur", Context.MODE_PRIVATE);
    }

    /** ফোনের এখনকার তথ্য কার; কারও না হলে খালি। */
    static String owner(Context c) {
        String o = Store.str(c, "owner");
        if (o.isEmpty() && BackupClient.getEmail(c) != null) {   // আগের সংস্করণ থেকে আসা sign in
            o = BackupClient.getEmail(c).toLowerCase(Locale.ROOT);
            Store.setStr(c, "owner", o);
        }
        return o;
    }

    /** sign in করা অ্যাকাউন্ট আর ফোনের তথ্যের মালিক এক কি না; না হলে কিছু পাঠানো বা মেশানো হয় না। */
    static boolean mine(Context c) {
        String email = BackupClient.getEmail(c);
        return email != null && email.equalsIgnoreCase(owner(c));
    }

    /** sign in-এর পর মূল থ্রেডে: ফোনে এই অ্যাকাউন্টের তথ্য আনা। */
    static void use(Context c, String email) {
        String now = owner(c), next = email.toLowerCase(Locale.ROOT);
        if (now.equals(next)) return;
        SharedPreferences kept = stash(c, next);
        String guest = null;   // sign in ছাড়া যা জমেছে
        if (now.isEmpty()) {
            // প্রথমবার sign in: ফোনে যা আছে তা এই অ্যাকাউন্টেই যায়
            if (kept.getAll().isEmpty() || Backup.notReady(c)) {
                Store.setStr(c, "owner", next);
                return;
            }
            try {
                guest = Backup.export(c);
            } catch (JSONException e) {
                Store.setStr(c, "owner", next);
                return;
            }
        }
        swap(c, now, next);
        if (guest != null) {
            try {
                Backup.quietly(c, new JSONObject(guest));
                Store.setFlag(c, "unsaved", true);
            } catch (JSONException e) {
                // মেলানো না গেলে অ্যাকাউন্টের তথ্যই থাকে
            }
        }
    }

    /** এই অ্যাকাউন্টের তথ্য তুলে রেখে ফোন খালি করা, তারপর sign out। */
    static void signOut(Context c) {
        String now = owner(c);
        if (!now.isEmpty()) swap(c, now, "");
        BackupClient.clearSession(c);
    }

    private static void swap(Context c, String from, String to) {
        PlayerService.forgetQueue();
        Backup.applying = true;
        try {
            if (!from.isEmpty()) move(main(c), stash(c, from));
            else clear(main(c));
            if (!to.isEmpty()) move(stash(c, to), main(c));
            Store.setStr(c, "owner", to);
        } finally {
            Backup.applying = false;
        }
        File lyrics = new File(c.getFilesDir(), "lyrics");
        if (!from.isEmpty()) rename(lyrics, new File(c.getFilesDir(), "lyrics_" + id(from)));
        else delete(lyrics);
        if (!to.isEmpty()) rename(new File(c.getFilesDir(), "lyrics_" + id(to)), lyrics);
        Taste.forget();
        switched = true;
    }

    private static String id(String email) { return Integer.toHexString(email.hashCode()) + "_" + email.length(); }

    private static SharedPreferences stash(Context c, String email) {
        return c.getApplicationContext().getSharedPreferences("account_" + id(email), Context.MODE_PRIVATE);
    }

    @SuppressWarnings("unchecked")
    private static void move(SharedPreferences from, SharedPreferences to) {
        Map<String, ?> all = from.getAll();
        SharedPreferences.Editor ed = to.edit();
        for (String k : OWN) {
            Object v = all.get(k);
            if (v == null) ed.remove(k);
            else if (v instanceof String) ed.putString(k, (String) v);
            else if (v instanceof Long) ed.putLong(k, (Long) v);
            else if (v instanceof Boolean) ed.putBoolean(k, (Boolean) v);
            else if (v instanceof Set) ed.putStringSet(k, new java.util.HashSet<>((Set<String>) v));
        }
        ed.apply();
        clear(from);
    }

    private static void clear(SharedPreferences p) {
        SharedPreferences.Editor ed = p.edit();
        for (String k : OWN) ed.remove(k);
        ed.apply();
    }

    private static void rename(File from, File to) {
        if (!from.exists()) return;
        delete(to);
        if (!from.renameTo(to)) android.util.Log.w("SmartSur", "lyrics not moved");
    }

    private static void delete(File dir) {
        File[] l = dir.listFiles();
        if (l != null) for (File f : l) if (!f.delete()) return;
        dir.delete();
    }
}
