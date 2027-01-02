package com.sobuj.smartsur;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** আপনার বাছাই: প্রিয় শিল্পী, গানের ধরন ও প্লেলিস্ট, আর সেই মতো সাজেশন। */
final class Taste {

    static final String ARTISTS = "taste_artists", CATS = "taste_cats";

    private static final Map<String, List<Track>> cache = new ConcurrentHashMap<>();

    private Taste() { }

    static List<String> artists(Context c) { return Store.strings(c, ARTISTS); }

    static List<String> cats(Context c) { return Store.strings(c, CATS); }

    static String catName(String query) {
        for (String[] m : Home.moodList()) if (m[1].equals(query)) return m[0];
        return query;
    }

    static void forget() { cache.clear(); }

    private static Context app;   // YouTube Music না দিলে YouTube-এ খোঁজার জন্য

    static void init(Context c) { app = c.getApplicationContext(); }

    // ---------- সাজেশন ----------

    private static Track track(YTMusicClient.Track t) {
        int cut = t.artist.indexOf(" • ");
        return new Track(t.videoId, t.title, cut > 0 ? t.artist.substring(0, cut) : t.artist, t.thumbnailUrl, 0, "YouTube Music");
    }

    /** মূল থ্রেডের বাইরে: একটা শিল্পী বা ধরনের গান। */
    static List<Track> songs(String query) throws Exception {
        List<Track> had = cache.get(query);
        if (had != null) return had;
        List<Track> out = new ArrayList<>();
        try {
            for (YTMusicClient.Track t : YTMusicClient.searchSongs(query)) out.add(track(t));
        } catch (Exception e) {
            // নিচে YouTube-এর খোঁজ
        }
        if (out.isEmpty() && app != null) {
            for (Track t : YouTube.search(app, query + " songs", "").tracks) if (t.duration <= 12 * 60000) out.add(t);   // ঘণ্টাখানেকের জুকবক্স বাদ
        }
        if (!out.isEmpty()) cache.put(query, out);
        return out;
    }

    /** সব বাছাই থেকে পালা করে একটা করে গান; ক্রম দিনে একবার বদলায়। */
    static List<Track> mix(Context c) {
        List<String> who = artists(c), what = cats(c);
        Random r = new Random(Store.today());
        Collections.shuffle(who, r);
        Collections.shuffle(what, r);
        List<String> queries = new ArrayList<>(who.subList(0, Math.min(8, who.size())));
        queries.addAll(what.subList(0, Math.min(6, what.size())));
        ExecutorService pool = Executors.newFixedThreadPool(5);
        List<Future<List<Track>>> got = new ArrayList<>();
        for (String q : queries) got.add(pool.submit(() -> songs(q)));
        pool.shutdown();
        List<List<Track>> all = new ArrayList<>();
        for (Future<List<Track>> f : got) {
            try {
                all.add(f.get());
            } catch (Exception e) {
                // একটা না এলে বাকিগুলো থেকেই মিক্স
            }
        }
        List<Track> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 20 && out.size() < 40; i++) {
            for (List<Track> l : all) if (i < l.size() && out.size() < 40 && seen.add(l.get(i).key())) out.add(l.get(i));
        }
        return out;
    }

    /** like দেওয়া অনলাইন গানের একটা (দিনে একবার বদলায়); না থাকলে খালি। */
    static String likedSong(Context c) {
        List<String> l = new ArrayList<>();
        for (String k : Store.favs(c)) if (k.startsWith("yt:")) l.add(k.substring(3));
        if (l.isEmpty()) return "";
        Collections.sort(l);
        return l.get((int) (Store.today() % l.size()));
    }

    static List<Track> related(String videoId) {
        List<Track> out = new ArrayList<>();
        for (YTMusicClient.Track t : YTMusicClient.getRelatedSongs(videoId)) out.add(track(t));
        return out;
    }

    /** একজন শিল্পীর মিক্স: তাঁর গান আর সেগুলোর কাছাকাছি গান পালা করে। */
    static List<Track> artistMix(String name) throws Exception {
        String key = "mix:" + name;
        List<Track> had = cache.get(key);
        if (had != null) return had;
        List<Track> own = songs(name);
        List<Track> near = own.isEmpty() ? new ArrayList<>() : related(own.get(0).videoId);
        List<Track> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 40 && out.size() < 40; i++) {
            if (i < own.size() && seen.add(own.get(i).key())) out.add(own.get(i));
            if (i < near.size() && seen.add(near.get(i).key())) out.add(near.get(i));
        }
        if (!near.isEmpty()) cache.put(key, out);
        return out;
    }

    /** YouTube Music না দিলে এই দলগুলো থেকে "এর মতো" শিল্পী। */
    private static final String[][] ALIKE = {
            {"Arijit Singh", "Atif Aslam", "Armaan Malik", "Jubin Nautiyal", "Mohit Chauhan", "Javed Ali", "KK", "Pritam", "Darshan Raval", "Vishal Mishra", "Sachet Tandon", "B Praak"},
            {"Shreya Ghoshal", "Neha Kakkar", "Monali Thakur", "Sunidhi Chauhan", "Palak Muchhal", "Tulsi Kumar", "Jonita Gandhi", "Asees Kaur"},
            {"Habib Wahid", "Tahsan", "Minar Rahman", "Imran Mahmudul", "Kona", "Balam", "Arfin Rumey", "Hridoy Khan", "Elita Karim", "Bappa Mazumder", "Tanjib Sarowar", "Mahtim Shakib"},
            {"James", "Ayub Bachchu", "Warfaze", "Artcell", "Shironamhin", "Chirkutt", "Meghdol", "Shonar Bangla Circus", "Ashes Bangladesh", "LRB", "Black", "Aurthohin", "Nemesis"},
            {"Andrew Kishore", "Runa Laila", "Sabina Yasmin", "Syed Abdul Hadi", "Subir Nandi", "Khurshid Alam", "Kumar Bishwajit", "Samina Chowdhury"},
            {"Anupam Roy", "Rupam Islam", "Nachiketa Chakraborty", "Anjan Dutt", "Iman Chakraborty", "Arijit Singh", "Somlata", "Fossils"},
            {"Kishore Kumar", "Lata Mangeshkar", "Mohammed Rafi", "Asha Bhosle", "Mukesh", "Manna Dey", "Hemanta Mukherjee"},
            {"Taylor Swift", "Ed Sheeran", "The Weeknd", "Justin Bieber", "Dua Lipa", "Billie Eilish", "Ariana Grande", "Bruno Mars", "Shawn Mendes", "Charlie Puth"}};

    /** মূল থ্রেডের বাইরে: কাছাকাছি শিল্পী, প্রতিটায় {নাম, ছবির ঠিকানা বা খালি}; না পেলে খালি তালিকা। */
    static List<String[]> similar(String name) {
        List<String[]> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        seen.add(name.toLowerCase(java.util.Locale.ROOT));
        try {
            for (String[] a : YTMusicClient.relatedArtists(name)) {
                if (seen.add(a[0].toLowerCase(java.util.Locale.ROOT))) out.add(a);
            }
        } catch (Exception e) {
            // নিচের দল থেকে
        }
        android.util.Log.i("SmartSurArtists", "similar " + name + ": youtube-music=" + out.size());
        for (String[] group : ALIKE) {
            boolean in = false;
            for (String n : group) in |= n.equalsIgnoreCase(name);
            if (!in) continue;
            for (String n : group) if (seen.add(n.toLowerCase(java.util.Locale.ROOT))) out.add(new String[]{n, ""});
        }
        return out;
    }

    /** রাখা YouTube প্লেলিস্টের সংখ্যা (যেগুলো এখনো দেখানো যায়)। */
    static int savedLists(Context c) {
        int n = 0;
        for (String j : Store.strings(c, "yt_lists")) if (YouTube.Playlist.from(j) != null) n++;
        return n;
    }

    // ---------- বাছাই পাতা ----------

    static View view(MainActivity a) {
        ScrollView sc = new ScrollView(a);
        sc.setVerticalScrollBarEnabled(false);
        LinearLayout v = Ui.col(a);
        v.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(16), Ui.dp(24));
        sc.addView(v);
        v.addView(Ui.text(a, L.s("Pick what you love. Home suggestions follow your picks.", "যা ভালো লাগে বাছুন, হোমের সাজেশন সেই মতো আসবে।"), 14, Ui.SUB, false));

        // শিল্পী
        v.addView(head(a, L.s("Favorite singers", "প্রিয় শিল্পী")));
        v.addView(Artists.mine(a), Ui.lp(-1, -2, 0, 4, 0, 0));

        // ধরন
        v.addView(head(a, L.s("Song categories", "গানের ধরন")));
        String[][] mood = Home.moodList();
        for (int i = 0; i < mood.length; i += 2) {
            LinearLayout row = Ui.row(a);
            for (int k = i; k < i + 2; k++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(60), 1f);
                p.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
                row.addView(cat(a, mood[k][0], mood[k][1]), p);
            }
            v.addView(row);
        }

        // প্লেলিস্ট
        v.addView(head(a, L.s("Playlists", "প্লেলিস্ট")));
        v.addView(Ui.text(a, L.s("Keep the ones you like; they show on Home and stay in your account.", "যেগুলো রাখবেন সেগুলো হোমে আসবে আর অ্যাকাউন্টে জমা থাকবে।"), 13, Ui.SUB, false));
        LinearLayout lists = Ui.col(a);
        v.addView(lists, Ui.lp(-1, -2, 0, 8, 0, 0));
        playlists(a, lists);

        TextView done = Ui.pill(a, L.s("Show my suggestions", "সাজেশন দেখুন"), true, x -> a.go(MainActivity.HOME));
        done.setTextSize(16);
        done.setPadding(0, Ui.dp(15), 0, Ui.dp(15));
        v.addView(done, Ui.lp(-1, -2, 0, 24, 0, 0));
        return sc;
    }

    private static TextView head(Context c, String s) {
        TextView t = Ui.text(c, s, 21, Ui.TEXT, true);
        t.setTypeface(Ui.BOLD);
        t.setPadding(0, Ui.dp(24), 0, Ui.dp(8));
        return t;
    }

    private static View cat(MainActivity a, String name, String query) {
        LinearLayout c = Ui.row(a);
        TextView t = Ui.oneLine(Ui.text(a, name, 15, Ui.TEXT, true));
        c.addView(t, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView tick = Ui.icon(a, R.drawable.ic_check, Ui.ACCENT, null, null);
        tick.setPadding(0, 0, 0, 0);
        c.addView(tick, Ui.lp(Ui.dp(22), Ui.dp(22)));
        c.setPadding(Ui.dp(14), 0, Ui.dp(12), 0);
        Runnable paint = () -> {
            boolean on = cats(a).contains(query);
            android.graphics.drawable.Drawable g = Ui.glassy ? Glass.plate(on ? Ui.alpha(Ui.ACCENT, 0x59) : Glass.FILL, 20)
                    : Ui.round(on ? Ui.mix(Ui.BAR, Ui.ACCENT, .3f) : Ui.BAR, 20);
            if (on && g instanceof GradientDrawable) ((GradientDrawable) g).setStroke(Ui.dp(2), Ui.ACCENT);
            c.setBackground(Ui.ripple(g, 20));
            tick.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            c.setSelected(on);
        };
        paint.run();
        c.setOnClickListener(x -> {
            List<String> l = cats(a);
            if (!l.remove(query)) l.add(query);
            Store.setStrings(a, CATS, l);
            a.tasteChanged();
            paint.run();
        });
        c.setContentDescription(name);
        return c;
    }

    /** রাখা প্লেলিস্ট আগে, তারপর বাছাই করা ধরন অনুযায়ী খোঁজা কিছু। */
    private static void playlists(MainActivity a, LinearLayout box) {
        box.removeAllViews();
        Set<String> seen = new HashSet<>();
        for (String j : Store.strings(a, "yt_lists")) {
            YouTube.Playlist p = YouTube.Playlist.from(j);
            if (p != null && seen.add(p.id)) box.addView(playlist(a, p));
        }
        List<String> what = cats(a);
        String q = (what.isEmpty() ? "bangla hit songs" : what.get(what.size() - 1)) + " playlist";
        TextView wait = Ui.text(a, L.s("Loading…", "আনা হচ্ছে…"), 14, Ui.SUB, false);
        box.addView(wait);
        Context app = a.getApplicationContext();
        Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            List<YouTube.Playlist> l = new ArrayList<>();
            try {
                l.addAll(YouTube.playlists(app, q));
            } catch (Exception e) {
                // নিচে জানানো হয়
            }
            ui.post(() -> {
                box.removeView(wait);
                for (int i = 0, n = 0; i < l.size() && n < 8; i++) {
                    if (!seen.add(l.get(i).id)) continue;
                    box.addView(playlist(a, l.get(i)));
                    n++;
                }
                if (box.getChildCount() == 0) box.addView(Ui.text(a, L.s("Couldn't load playlists right now.", "এখন প্লেলিস্ট আনা যাচ্ছে না।"), 14, Ui.SUB, false));
            });
        }).start();
    }

    private static int savedAt(Context c, String id) {
        List<String> l = Store.strings(c, "yt_lists");
        for (int i = 0; i < l.size(); i++) {
            YouTube.Playlist p = YouTube.Playlist.from(l.get(i));
            if (p != null && p.id.equals(id)) return i;
        }
        return -1;
    }

    private static View playlist(MainActivity a, YouTube.Playlist p) {
        LinearLayout r = Ui.row(a);
        r.setPadding(0, Ui.dp(6), 0, Ui.dp(6));
        ImageView i = new Pic(a);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clip(i, 14);
        Art.into(i, new Track(p.id, p.title, p.channel, p.thumb, 0, ""), 160);
        r.addView(i, Ui.lp(Ui.dp(56), Ui.dp(56), 0, 0, 12, 0));
        LinearLayout c = Ui.col(a);
        c.addView(Ui.oneLine(Ui.text(a, p.title, 15, Ui.TEXT, true)));
        c.addView(Ui.oneLine(Ui.text(a, p.count > 0 ? L.n(p.count, "song", "টি গান") : p.channel, 13, Ui.SUB, false)));
        r.addView(c, Ui.grow());
        ImageView keep = Ui.icon(a, R.drawable.ic_add, Ui.TEXT, L.s("Keep playlist", "প্লেলিস্ট রাখুন"), x -> { });
        Runnable paint = () -> {
            boolean on = savedAt(a, p.id) >= 0;
            Ui.tint(keep, on ? R.drawable.ic_check : R.drawable.ic_add, on ? Ui.ACCENT : Ui.TEXT);
            keep.setSelected(on);
        };
        paint.run();
        Runnable save = () -> {
            List<String> l = Store.strings(a, "yt_lists");
            if (savedAt(a, p.id) < 0) l.add(0, p.json());
            Store.setStrings(a, "yt_lists", l);
            a.tasteChanged();
            paint.run();
        };
        keep.setOnClickListener(x -> {
            int at = savedAt(a, p.id);
            if (at < 0) {
                a.needAccount(save);
                return;
            }
            List<String> l = Store.strings(a, "yt_lists");
            l.remove(at);
            Store.setStrings(a, "yt_lists", l);
            a.tasteChanged();
            paint.run();
        });
        r.addView(keep, Ui.lp(Ui.dp(48), Ui.dp(48)));
        r.setBackground(Ui.ripple(null, 14));
        r.setOnClickListener(x -> a.openYtPlaylist(p));
        return r;
    }
}
