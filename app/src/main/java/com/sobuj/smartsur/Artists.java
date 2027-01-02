package com.sobuj.smartsur;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** গোল ছবিতে শিল্পী: নিজের শিল্পীদের তালিকা, নতুন শিল্পী বাছার পাতা, আর বাছার পরের "গান খোঁজা হচ্ছে" পর্দা। */
final class Artists {

    private static final String[] POPULAR = {"Arijit Singh", "Habib Wahid", "Tahsan", "James", "Minar Rahman", "Shreya Ghoshal",
            "Atif Aslam", "Imran Mahmudul", "Ayub Bachchu", "Warfaze", "Artcell", "Shironamhin", "Chirkutt", "Meghdol",
            "Shonar Bangla Circus", "Ashes Bangladesh", "Anupam Roy", "Bappa Mazumder", "Elita Karim", "Kona", "Andrew Kishore",
            "Runa Laila", "Sabina Yasmin", "KK", "Armaan Malik", "Mohit Chauhan", "Javed Ali", "Monali Thakur", "Pritam",
            "Jubin Nautiyal", "Neha Kakkar", "Kishore Kumar", "Lata Mangeshkar", "Taylor Swift", "The Weeknd", "Ed Sheeran"};

    private static final int MORE = 6;   // প্রতিবার বাছলে সর্বোচ্চ কজন নতুন আসবেন

    private static final ExecutorService work = Executors.newFixedThreadPool(3);
    private static final Handler ui = new Handler(Looper.getMainLooper());

    private Artists() { }

    // ---------- নিজের শিল্পী (অ্যাকাউন্ট ও বাছাই পাতায়) ----------

    /** বাছা শিল্পীরা আর শেষে "যোগ করুন"; পাতায় ফিরলে নতুন করে সাজে। */
    static View mine(MainActivity a) {
        LinearLayout grid = Ui.col(a);
        Runnable fill = () -> {
            grid.removeAllViews();
            List<View> v = new ArrayList<>();
            for (String n : Taste.artists(a)) {
                View t = tile(a, n, "", null);
                t.setOnClickListener(x -> open(a, n, () -> Taste.artistMix(n)));
                v.add(t);
            }
            v.add(plus(a));
            rows(a, grid, v);
        };
        fill.run();
        grid.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View x) { fill.run(); }
            @Override public void onViewDetachedFromWindow(View x) { }
        });
        return grid;
    }

    /** গান এনে তারপর তালিকা খোলা। */
    static void open(MainActivity a, String name, java.util.concurrent.Callable<List<Track>> src) {
        a.toast(L.s("Loading…", "আনা হচ্ছে…"));
        work.execute(() -> {
            List<Track> l = new ArrayList<>();
            try {
                l.addAll(src.call());
            } catch (Exception e) {
                // নিচে জানানো হয়
            }
            ui.post(() -> {
                if (!a.onScreen()) return;
                if (l.isEmpty()) a.toast(L.s("Couldn't load right now. Try again.", "এখন আনা যাচ্ছে না, আবার চেষ্টা করুন।"));
                else a.openSongs(name, l);
            });
        });
    }

    private static View plus(MainActivity a) {
        LinearLayout c = Ui.col(a);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        ImageView i = Ui.icon(a, R.drawable.ic_add, Ui.TEXT, null, null);
        i.setPadding(Ui.dp(28), Ui.dp(28), Ui.dp(28), Ui.dp(28));
        i.setBackground(Ui.round(Ui.BAR, 46));
        c.addView(i, Ui.lp(Ui.dp(92), Ui.dp(92)));
        TextView t = Ui.text(a, L.s("Add artists", "শিল্পী যোগ করুন"), 13, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        c.addView(t, Ui.lp(-1, -2, 4, 6, 4, 0));
        c.setContentDescription(L.s("Add artists", "শিল্পী যোগ করুন"));
        c.setOnClickListener(x -> a.openArtistPicker());
        Ui.press(c);
        return c;
    }

    private static void rows(Context a, LinearLayout grid, List<View> v) {
        for (int i = 0; i < v.size(); i += 3) {
            LinearLayout row = Ui.row(a);
            row.setGravity(Gravity.TOP);
            for (int k = i; k < i + 3; k++) {
                row.addView(k < v.size() ? v.get(k) : new View(a), new LinearLayout.LayoutParams(0, -2, 1f));
            }
            grid.addView(row, Ui.lp(-1, -2, 0, 8, 0, 8));
        }
    }

    /** গোল ছবি ও নাম; toggle দিলে চাপে বাছা/বাদ, টিক চিহ্নসহ। */
    private static View tile(MainActivity a, String name, String url, Runnable toggled) {
        LinearLayout c = Ui.col(a);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout f = new FrameLayout(a);
        FrameLayout face = new FrameLayout(a);
        Ui.clip(face, 46);
        face.setBackgroundColor(Ui.SURFACE);
        TextView letter = Ui.text(a, name.substring(0, name.offsetByCodePoints(0, 1)), 28, Ui.SUB, true);
        letter.setGravity(Gravity.CENTER);
        face.addView(letter, Ui.fill());
        ImageView pic = new Pic(a);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        face.addView(pic, Ui.fill());
        f.addView(face, Ui.frame(Ui.dp(92), Ui.dp(92), Gravity.CENTER));
        ImageView tick = Ui.icon(a, R.drawable.ic_check, 0xFF000000, null, null);
        tick.setPadding(Ui.dp(5), Ui.dp(5), Ui.dp(5), Ui.dp(5));
        tick.setBackground(Ui.round(0xFFFFFFFF, 15));
        f.addView(tick, Ui.frame(Ui.dp(30), Ui.dp(30), Gravity.TOP | Gravity.END));
        c.addView(f, Ui.lp(Ui.dp(92), Ui.dp(92)));
        TextView n = Ui.text(a, name, 13, Ui.TEXT, true);
        n.setGravity(Gravity.CENTER);
        n.setMaxLines(2);
        n.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(n, Ui.lp(-1, -2, 4, 6, 4, 0));
        c.setContentDescription(name);
        Runnable paint = () -> {
            boolean on = toggled != null && Taste.artists(a).contains(name);
            tick.setVisibility(on ? View.VISIBLE : View.GONE);
            face.setScaleX(on ? .92f : 1f);
            face.setScaleY(on ? .92f : 1f);
            c.setSelected(on);
        };
        paint.run();
        if (toggled != null) {
            c.setOnClickListener(x -> {
                List<String> l = Taste.artists(a);
                boolean added = !l.remove(name);
                if (added) l.add(name);
                Store.setStrings(a, Taste.ARTISTS, l);
                a.tasteChanged();
                paint.run();
                if (added) toggled.run();
            });
        }
        Ui.press(c);
        photo(a, name, url, pic);
        return c;
    }

    static void photo(Context c, String name, String url, ImageView into) {
        Context app = c.getApplicationContext();
        String had = url.isEmpty() ? Store.str(app, "face_" + name) : url;
        if (!had.isEmpty()) {
            if (!url.isEmpty()) Store.setStr(app, "face_" + name, url);
            Art.into(into, new Track("face" + had.hashCode(), name, "", had, 0, ""), 160);
            return;
        }
        work.execute(() -> {
            try {
                String found = YTMusicClient.artistPhoto(name);
                if (found.isEmpty()) return;
                Store.setStr(app, "face_" + name, found);
                ui.post(() -> Art.into(into, new Track("face" + found.hashCode(), name, "", found, 0, ""), 160));
            } catch (Exception e) {
                // ছবি না এলে নামের প্রথম অক্ষরই থাকে
            }
        });
    }

    // ---------- বাছার পাতা ----------

    /** শিল্পী বাছার পুরো পাতা: খোঁজা, গোল ছবির ঘর, মিলের শিল্পী আর নিচে ভাসমান "হয়ে গেছে"। */
    static View picker(MainActivity a) {
        FrameLayout page = new FrameLayout(a);
        LinearLayout col = Ui.col(a);
        col.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), 0);
        page.addView(col, Ui.fill());
        LinearLayout top = Ui.row(a);
        top.addView(Ui.circle(a, R.drawable.ic_back, L.s("Back", "ফিরে যান"), v -> a.onBackPressed()), Ui.lp(Ui.dp(44), Ui.dp(44)));
        col.addView(top);
        TextView title = Ui.text(a, L.s("Choose artists you like", "পছন্দের শিল্পী বাছুন"), 28, Ui.TEXT, true);
        title.setTypeface(Ui.BOLD);
        col.addView(title, Ui.lp(-1, -2, 0, 8, 0, 12));

        LinearLayout find = Ui.row(a);
        find.setBackground(Ui.round(0xFFFFFFFF, 12));
        find.addView(Ui.icon(a, R.drawable.ic_search, 0xFF555555, null, null), Ui.lp(Ui.dp(44), Ui.dp(48)));
        EditText e = new EditText(a);
        e.setHint(L.s("Search", "খুঁজুন"));
        e.setHintTextColor(0xFF666666);
        e.setTextColor(0xFF111111);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        e.setBackground(null);
        e.setPadding(0, 0, Ui.dp(12), 0);
        find.addView(e, Ui.grow());
        col.addView(find, Ui.lp(-1, Ui.dp(48), 0, 0, 0, 8));

        ScrollView sc = new ScrollView(a);
        sc.setVerticalScrollBarEnabled(false);
        sc.setClipToPadding(false);
        sc.setPadding(0, 0, 0, Ui.dp(96));
        LinearLayout grid = Ui.col(a);
        sc.addView(grid);
        col.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));

        // পাতায় যে ক্রমে শিল্পীরা আছেন; প্রতিটা ঘর একবারই বানানো হয়
        List<String> names = new ArrayList<>(Taste.artists(a));
        for (String s : POPULAR) if (!names.contains(s)) names.add(s);
        java.util.Map<String, View> made = new java.util.HashMap<>();
        java.util.Map<String, String> pics = new java.util.HashMap<>();
        java.util.Set<String> loading = new java.util.HashSet<>();   // যাঁদের মিল খোঁজা চলছে
        List<String> found = new ArrayList<>();
        Runnable[] draw = new Runnable[1];
        draw[0] = () -> {
            grid.removeAllViews();
            List<View> v = new ArrayList<>();
            boolean searching = !e.getText().toString().trim().isEmpty();
            for (String n : searching ? found : names) {
                View t = made.get(n);
                if (t == null) {
                    t = tile(a, n, pics.containsKey(n) ? pics.get(n) : "", () -> {
                        if (!names.contains(n)) names.add(0, n);
                        more(a, n, names, pics, loading, draw[0]);
                    });
                    made.put(n, t);
                }
                if (t.getParent() != null) ((LinearLayout) t.getParent()).removeView(t);
                v.add(t);
                if (!searching && loading.contains(n)) v.add(waiting(a));
            }
            if (searching && found.isEmpty()) {
                grid.addView(Ui.text(a, L.s("Searching…", "খোঁজা হচ্ছে…"), 14, Ui.SUB, false), Ui.lp(-1, -2, 0, 16, 0, 0));
            }
            rows(a, grid, v);
        };
        draw[0].run();

        int[] asked = {0};
        Runnable search = () -> {
            String q = e.getText().toString().trim();
            int mine = ++asked[0];
            found.clear();
            draw[0].run();
            if (q.isEmpty()) return;
            work.execute(() -> {
                List<String[]> got = new ArrayList<>();
                try {
                    got.addAll(YTMusicClient.searchArtists(q));
                } catch (Exception x) {
                    // নিচে লেখা নামটাই বাছার সুযোগ থাকে
                }
                ui.post(() -> {
                    if (mine != asked[0]) return;
                    for (String[] g : got) {
                        if (found.contains(g[0])) continue;
                        found.add(g[0]);
                        pics.put(g[0], g[1]);
                    }
                    if (found.isEmpty()) found.add(q);
                    draw[0].run();
                });
            });
        };
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void onTextChanged(CharSequence s, int x, int y, int z) { }
            @Override public void afterTextChanged(Editable s) {
                ui.removeCallbacks(search);
                ui.postDelayed(search, 500);
            }
        });
        e.setOnEditorActionListener((t, k, x) -> { a.hideKeyboard(); return true; });

        TextView done = Ui.pill(a, L.s("Done", "হয়ে গেছে"), true, x -> {
            a.hideKeyboard();
            a.finishPicking();
        });
        done.setTextSize(16);
        done.setPadding(Ui.dp(40), Ui.dp(14), Ui.dp(40), Ui.dp(14));
        done.setElevation(Ui.dp(8));
        FrameLayout.LayoutParams dp = Ui.frame(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        dp.bottomMargin = Ui.dp(24);
        page.addView(done, dp);
        return page;
    }

    /** মিল খোঁজার সময় বাছা শিল্পীর পাশের গোলা। */
    private static View waiting(MainActivity a) {
        LinearLayout c = Ui.col(a);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView t = Ui.text(a, L.s("Finding similar…", "মিল খোঁজা হচ্ছে…"), 12, 0xFFFFFFFF, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dp(8), 0, Ui.dp(8), 0);
        GradientDrawable g = Ui.round(Ui.mix(Ui.ACCENT, 0xFF000000, .5f), 46);
        t.setBackground(g);
        c.addView(t, Ui.lp(Ui.dp(92), Ui.dp(92)));
        return c;
    }

    /** কাউকে বাছলেই তাঁর মতো শিল্পীরা তাঁর পাশে এসে যায়। */
    private static void more(MainActivity a, String name, List<String> names, java.util.Map<String, String> pics,
                             java.util.Set<String> loading, Runnable redraw) {
        if (!loading.add(name)) return;
        redraw.run();
        work.execute(() -> {
            List<String[]> got = Taste.similar(name);
            ui.post(() -> {
                loading.remove(name);
                int at = names.indexOf(name) + 1;
                int added = 0;
                java.util.Set<String> shown = new java.util.HashSet<>();
                for (String n : names) shown.add(n.toLowerCase(java.util.Locale.ROOT));
                // আগে একেবারে নতুন নাম
                for (String[] g : got) {
                    if (added == MORE || !shown.add(g[0].toLowerCase(java.util.Locale.ROOT))) continue;
                    if (!g[1].isEmpty()) pics.put(g[0], g[1]);
                    names.add(at + added++, g[0]);
                }
                // নতুন কেউ কম হলে নিচে থাকা মিলের শিল্পীদের কাছে আনা
                for (String[] g : got) {
                    int had = names.indexOf(g[0]);
                    if (added >= MORE || had < at + added || Taste.artists(a).contains(g[0])) continue;
                    names.remove(had);
                    names.add(at + added++, g[0]);
                }
                if (got.isEmpty()) a.toast(L.s("No similar artists found right now", "এখন মিলের শিল্পী পাওয়া গেল না"));
                redraw.run();
            });
        });
    }

    // ---------- বাছার পরে ----------

    /** "দারুণ পছন্দ!" দেখিয়ে গান খুঁজে রাখা, তারপর হোম। */
    static View finding(MainActivity a, Runnable ready) {
        LinearLayout v = Ui.col(a);
        v.setGravity(Gravity.CENTER);
        if (Ui.glassy) v.setBackground(new Ui.Backdrop());
        else v.setBackgroundColor(Ui.BG);
        v.setClickable(true);
        LinearLayout faces = Ui.row(a);
        faces.setGravity(Gravity.CENTER);
        List<String> l = Taste.artists(a);
        for (int i = Math.max(0, l.size() - 3); i < l.size(); i++) {
            FrameLayout face = new FrameLayout(a);
            Ui.clip(face, 36);
            face.setBackgroundColor(Ui.SURFACE);
            ImageView pic = new Pic(a);
            pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
            face.addView(pic, Ui.fill());
            photo(a, l.get(i), "", pic);
            faces.addView(face, Ui.lp(Ui.dp(72), Ui.dp(72), 4, 0, 4, 0));
        }
        v.addView(faces, Ui.lp(-1, -2));
        TextView t = Ui.text(a, L.s("Great picks!", "দারুণ পছন্দ!"), 24, Ui.TEXT, true);
        t.setTypeface(Ui.BOLD);
        t.setGravity(Gravity.CENTER);
        v.addView(t, Ui.lp(-1, -2, 24, 24, 24, 0));
        ProgressBar p = new ProgressBar(a);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        v.addView(p, Ui.lp(Ui.dp(36), Ui.dp(36), 0, 28, 0, 0));
        ui.postDelayed(() -> t.setText(L.s("Finding music for you…", "আপনার জন্য গান খোঁজা হচ্ছে…")), 1200);
        Context app = a.getApplicationContext();
        long from = System.currentTimeMillis();
        boolean[] gone = {false};
        Runnable go = () -> {
            if (gone[0]) return;
            gone[0] = true;
            ready.run();
        };
        work.execute(() -> {
            Taste.mix(app);
            ui.postDelayed(go, Math.max(0, 2400 - (System.currentTimeMillis() - from)));
        });
        ui.postDelayed(go, 10000);   // ইন্টারনেট ধীর হলেও আটকে না থাকা
        return v;
    }
}
