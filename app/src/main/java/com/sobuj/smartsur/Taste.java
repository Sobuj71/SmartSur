package com.sobuj.smartsur;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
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

    private static final String[] SINGERS = {"Arijit Singh", "Habib Wahid", "Tahsan", "James", "Minar Rahman", "Shreya Ghoshal",
            "Atif Aslam", "Imran Mahmudul", "Ayub Bachchu", "Anupam Roy", "Kona", "Andrew Kishore", "Runa Laila", "Sabina Yasmin",
            "Kishore Kumar", "Lata Mangeshkar", "Jubin Nautiyal", "Neha Kakkar", "Taylor Swift", "The Weeknd", "Ed Sheeran"};

    private static final Map<String, List<Track>> cache = new ConcurrentHashMap<>();
    private static final ExecutorService photos = Executors.newFixedThreadPool(3);

    private Taste() { }

    static List<String> artists(Context c) { return Store.strings(c, ARTISTS); }

    static List<String> cats(Context c) { return Store.strings(c, CATS); }

    static String catName(String query) {
        for (String[] m : Home.moodList()) if (m[1].equals(query)) return m[0];
        return query;
    }

    static void forget() { cache.clear(); }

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
            android.util.Log.i("SmartSurTaste", query + " = " + out.size());
        } catch (Throwable e) {
            android.util.Log.i("SmartSurTaste", query + " " + android.util.Log.getStackTraceString(e) + e);
            throw e;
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
        LinearLayout grid = Ui.col(a);
        EditText e = new EditText(a);
        e.setHint(L.s("Add another singer", "অন্য শিল্পীর নাম লিখুন"));
        e.setHintTextColor(Ui.SUB);
        e.setTextColor(Ui.TEXT);
        e.setTextSize(15);
        e.setSingleLine(true);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setBackground(Ui.round(Ui.BAR, 22));
        e.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        Runnable add = () -> {
            String n = e.getText().toString().trim();
            if (n.isEmpty()) return;
            List<String> l = artists(a);
            if (!l.contains(n)) l.add(0, n);
            Store.setStrings(a, ARTISTS, l);
            a.tasteChanged();
            e.setText("");
            a.hideKeyboard();
            singers(a, grid);
        };
        e.setOnEditorActionListener((t, k, x) -> { add.run(); return true; });
        LinearLayout r = Ui.row(a);
        r.addView(e, Ui.grow());
        r.addView(Ui.pill(a, L.s("Add", "যোগ"), false, x -> add.run()), Ui.lp(-2, -2, 8, 0, 0, 0));
        v.addView(r);
        v.addView(grid, Ui.lp(-1, -2, 0, 8, 0, 0));
        singers(a, grid);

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

    private static void singers(MainActivity a, LinearLayout grid) {
        grid.removeAllViews();
        List<String> names = artists(a);
        for (String s : SINGERS) if (!names.contains(s)) names.add(s);
        for (int i = 0; i < names.size(); i += 3) {
            LinearLayout row = Ui.row(a);
            row.setGravity(Gravity.TOP);
            for (int k = i; k < i + 3; k++) {
                View c = k < names.size() ? singer(a, names.get(k)) : new View(a);
                row.addView(c, new LinearLayout.LayoutParams(0, -2, 1f));
            }
            grid.addView(row, Ui.lp(-1, -2, 0, 8, 0, 8));
        }
    }

    private static View singer(MainActivity a, String name) {
        LinearLayout c = Ui.col(a);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout f = new FrameLayout(a);
        FrameLayout face = new FrameLayout(a);
        Ui.clip(face, 42);
        face.setBackgroundColor(Ui.SURFACE);
        TextView letter = Ui.text(a, name.substring(0, name.offsetByCodePoints(0, 1)), 26, Ui.SUB, true);
        letter.setGravity(Gravity.CENTER);
        face.addView(letter, Ui.fill());
        ImageView pic = new Pic(a);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        face.addView(pic, Ui.fill());
        f.addView(face, Ui.frame(Ui.dp(84), Ui.dp(84), Gravity.CENTER));
        View ring = new View(a);
        GradientDrawable g = Ui.round(0, 46);
        g.setStroke(Ui.dp(3), Ui.ACCENT);
        ring.setBackground(g);
        f.addView(ring, Ui.frame(Ui.dp(92), Ui.dp(92), Gravity.CENTER));
        ImageView tick = Ui.icon(a, R.drawable.ic_check, 0xFF000000, null, null);
        tick.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        tick.setBackground(Ui.round(Ui.ACCENT, 14));
        f.addView(tick, Ui.frame(Ui.dp(28), Ui.dp(28), Gravity.BOTTOM | Gravity.END));
        c.addView(f, Ui.lp(Ui.dp(92), Ui.dp(92)));
        TextView n = Ui.text(a, name, 13, Ui.TEXT, true);
        n.setGravity(Gravity.CENTER);
        n.setMaxLines(2);
        n.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(n, Ui.lp(-1, -2, 4, 6, 4, 0));
        Runnable paint = () -> {
            boolean on = artists(a).contains(name);
            ring.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            tick.setVisibility(on ? View.VISIBLE : View.INVISIBLE);
            c.setSelected(on);
        };
        paint.run();
        c.setOnClickListener(x -> {
            List<String> l = artists(a);
            if (!l.remove(name)) l.add(name);
            Store.setStrings(a, ARTISTS, l);
            a.tasteChanged();
            paint.run();
        });
        c.setContentDescription(name);
        Ui.press(c);
        photo(a, name, pic);
        return c;
    }

    private static void photo(Context c, String name, ImageView into) {
        Context app = c.getApplicationContext();
        String had = Store.str(app, "face_" + name);
        if (!had.isEmpty()) {
            Art.into(into, new Track("face" + had.hashCode(), name, "", had, 0, ""), 160);
            return;
        }
        Handler ui = new Handler(Looper.getMainLooper());
        photos.execute(() -> {
            try {
                String url = YTMusicClient.artistPhoto(name);
                if (url.isEmpty()) return;
                Store.setStr(app, "face_" + name, url);
                ui.post(() -> Art.into(into, new Track("face" + url.hashCode(), name, "", url, 0, ""), 160));
            } catch (Exception e) {
                // ছবি না এলে নামের প্রথম অক্ষরই থাকে
            }
        });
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
            GradientDrawable g = Ui.round(on ? Ui.mix(Ui.BAR, Ui.ACCENT, .3f) : Ui.BAR, 20);
            if (on) g.setStroke(Ui.dp(2), Ui.ACCENT);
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
