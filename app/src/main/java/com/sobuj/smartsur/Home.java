package com.sobuj.smartsur;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.Callable;

/** হোম: স্পিড ডায়াল, অনলাইনের গান, প্লেলিস্ট ও রেডিও। local হলে লাইব্রেরির "আপনার জন্য": ফোনের গানের মিক্স ও হিসাব। */
final class Home {

    /** শিরোনামসহ একটা অংশ; কিছু না থাকলে লুকানো। */
    private final class Section {
        final LinearLayout box = Ui.col(a);
        final Runnable build;   // ফোনের তথ্যের অংশ হলে
        boolean has = false, busy = false, wait = false;
        java.util.function.Supplier<String> mark;   // এটা না বদলালে অংশটা নতুন করে বানানোর দরকার নেই
        String made;

        Section(Runnable build) {
            this.build = build;
            sections.add(this);
            body.addView(box);
        }
    }

    private interface Cards<T> { View make(List<T> all, int i); }

    final ScrollView view;
    private final MainActivity a;
    private final LinearLayout body;
    private final TextView none;
    private final List<Section> sections = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Runnable> online = new ArrayList<>();
    private long tried = 0;
    private boolean again = false;
    private String shown = "";

    Home(MainActivity a, boolean local) {
        this.a = a;
        view = new ScrollView(a);
        view.setVerticalScrollBarEnabled(false);
        body = Ui.col(a);
        body.setPadding(0, 0, 0, Ui.dp(20));
        view.addView(body);
        if (local) {
            section(() -> Library.version + "|" + Store.today() + Store.favs(a).hashCode(), this::mixes);
            section(() -> Library.version + playing() + Store.top(a, 2), this::most);
            section(() -> "" + Library.version, this::fresh);
            section(() -> Store.today() + java.util.Arrays.toString(Store.week(a)), this::week);
        } else {
            section(() -> Library.version + "|" + recent(9) + Store.top(a, 2) + Store.strings(a, "pins") + Store.num(a, "queue_p", 0) / 1000, this::dial);
            fetch(L.s("Quick picks", "ঝটপট বাছাই"), () -> YouTube.popular(app(), "BD", "").tracks, this::picks);
            section(() -> Library.version + recent(12), this::again);
            lists(L.s("Bangla hits", "বাংলা হিট"), () -> YouTube.playlists(app(), "bangla hit songs playlist"));
            tracksOnline(L.s("Live radio", "লাইভ রেডিও"), () -> Radio.stations("countrycode=BD").tracks);
            if (Account.on(a)) lists(L.s("My YouTube playlists", "আমার YouTube প্লেলিস্ট"), () -> YouTube.myPlaylists(app()));
            lists(L.s("90s Hindi", "নব্বইয়ের হিন্দি"), () -> YouTube.playlists(app(), "90s bollywood hits playlist"));
            tracksOnline(L.s("Bollywood radio", "বলিউড রেডিও"), () -> Radio.stations("countrycode=IN&tag=bollywood").tracks);
        }

        none = Ui.text(a, "", 15, Ui.SUB, false);
        none.setGravity(Gravity.CENTER);
        none.setPadding(Ui.dp(32), Ui.dp(60), Ui.dp(32), Ui.dp(40));
        body.addView(none);
        refresh();
    }

    // ---------- নতুন করে দেখানো ----------

    void refresh() {
        for (Section s : sections) {
            if (s.build == null) continue;
            String m = s.mark.get();
            if (m.equals(s.made)) continue;
            s.made = m;
            s.box.removeAllViews();
            s.has = false;
            s.build.run();
            s.has = s.box.getChildCount() > 0;
        }
        shown = playing();
        if (System.currentTimeMillis() - tried > 20000) {
            tried = System.currentTimeMillis();
            // আগে পর্দা দেখানো, তারপর ইন্টারনেটের অংশ
            ui.postDelayed(() -> {
                for (Runnable r : online) r.run();
                again = false;
                apply();
            }, 60);
        }
        apply();
    }

    /** গান বদলালে ইতিহাস ও গণনার অংশ নতুন করে। */
    void player() {
        if (!shown.equals(playing())) refresh();
    }

    private String playing() {
        Track t = a.playingTrack();
        return t == null ? "" : t.key();
    }

    private Context app() { return a.getApplicationContext(); }

    private void apply() {
        boolean any = false, busy = false;
        for (Section s : sections) {
            boolean on = s.has || s.wait;
            s.box.setVisibility(on ? View.VISIBLE : View.GONE);
            any |= on;
            busy |= s.busy;
        }
        none.setVisibility(any ? View.GONE : View.VISIBLE);
        none.setText(busy ? L.s("Loading…", "আনা হচ্ছে…") : online.isEmpty() ? L.s("No songs found on this phone yet.", "ফোনে এখনো কোনো গান পাওয়া যায়নি।")
                : L.s("Couldn't load right now. Check your internet connection.", "এখন আনা যাচ্ছে না। ইন্টারনেট সংযোগ দেখুন।"));
    }

    /** মেজাজ ও ধরন: নাম, আর খোঁজার কথা। */
    static String[][] moodList() {
        return new String[][]{{L.s("Romantic", "রোমান্টিক"), "romantic bangla songs"}, {L.s("Relax", "শান্ত"), "bangla lofi songs"}, {L.s("Sad", "মন খারাপ"), "sad bangla songs"},
                {L.s("Party", "পার্টি"), "party dance songs hindi bangla"}, {L.s("Sleep", "ঘুম"), "calm sleep music"}, {L.s("Energize", "চনমনে"), "energetic workout songs"},
                {L.s("Islamic", "ইসলামিক"), "bangla islamic gojol"}, {L.s("Rabindra Sangeet", "রবীন্দ্রসঙ্গীত"), "rabindra sangeet"}, {L.s("Nazrul Geeti", "নজরুলগীতি"), "nazrul geeti"},
                {L.s("Bangla band", "বাংলা ব্যান্ড"), "bangla band songs"}, {L.s("Folk", "লোকগীতি"), "bangla folk songs"}, {L.s("Hindi", "হিন্দি"), "new hindi songs"}};
    }

    /** সময় অনুযায়ী শুভেচ্ছা। */
    /** শেষবার এই গান কোথায় থেমেছিল (মিলিসেকেন্ড); জানা না থাকলে বা রেডিওতে ০। */
    private int stoppedAt(Track t) {
        List<String> keys = Store.strings(a, "queue");
        int i = (int) Store.num(a, "queue_i", -1);
        if (t.radio() || i < 0 || i >= keys.size() || !keys.get(i).equals(t.key())) return 0;
        return (int) Store.num(a, "queue_p", 0);
    }

    /** আগের queue ফিরিয়ে থামার জায়গা থেকে চালায়; সম্ভব না হলে false। */
    private boolean resume(Track t) {
        if (a.service == null) return false;
        Track cur = a.service.current();
        if (cur != null) {
            if (!cur.key().equals(t.key())) return false;
            if (!a.service.isPlaying()) a.service.resume();
            return true;
        }
        int pos = stoppedAt(t);
        if (pos <= 0) return false;
        List<Track> q = Library.resolve(a, Store.strings(a, "queue"));
        for (int i = 0; i < q.size(); i++) {
            if (!q.get(i).key().equals(t.key())) continue;
            a.service.restore(q, i, pos);
            a.service.resume();
            return true;
        }
        return false;
    }

    /** টেনে রিফ্রেশ: অনলাইনের অংশগুলো আবার আনা; না এলে আগেরটাই থাকে। */
    void reload() {
        again = true;
        tried = 0;
        refresh();
    }

    private Section now;   // এখন যে অংশ বানানো হচ্ছে

    private String recent(int n) {
        List<String> l = Store.recent(a);
        return l.subList(0, Math.min(n, l.size())).toString();
    }

    private void section(java.util.function.Supplier<String> mark, Runnable build) {
        Section[] s = new Section[1];
        s[0] = new Section(() -> { now = s[0]; build.run(); });
        s[0].mark = mark;
    }

    // ---------- ফোনের তথ্যের অংশ ----------

    /** হোমের মুখ: বড় ঘরে শেষ শোনা গান (থামার জায়গা থেকে চলে), পাশে ও নিচে নিজের রাখা আর বেশি শোনা গান। */
    private void dial() {
        List<Track> past = Library.resolve(a, Store.recent(a));
        Track lead = past.isEmpty() ? null : past.get(0);
        List<Track> l = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        if (lead != null) seen.add(lead.key());
        for (List<String> k : java.util.Arrays.asList(Store.strings(a, "pins"), Store.top(a, 2), Store.recent(a))) {
            for (Track t : Library.resolve(a, k)) if (l.size() < 5 && seen.add(t.key())) l.add(t);
        }
        List<View> v = new ArrayList<>();
        if (lead != null) {
            int stop = stoppedAt(lead);
            View c = tile(lead.title, L.s("Keep listening", "শোনা চালিয়ে যান") + (stop > 0 ? " · " + Ui.bn(Ui.time(stop)) : ""), 0, lead, true,
                    () -> { if (!resume(lead)) a.playFrom(past, 0, false); });
            c.setOnLongClickListener(x -> { a.trackMenu(lead, null); return true; });
            v.add(c);
        }
        for (int i = 0; i < l.size(); i++) {
            Track t = l.get(i);
            int at = i;
            View c = tile(t.title, null, 0, t, false, () -> a.playFrom(l, at, false));
            c.setOnLongClickListener(x -> { a.trackMenu(t, null); return true; });
            v.add(c);
        }
        if (v.isEmpty()) v.add(tile(L.s("Library", "লাইব্রেরি"), L.s("Songs on this phone", "এই ফোনের গান"), R.drawable.ic_library, null, true, () -> a.go(MainActivity.LIBRARY)));
        if (v.size() < 6) v.add(tile(L.s("Favorites", "পছন্দ"), null, R.drawable.ic_heart, null, false, () -> a.go(MainActivity.FAV)));
        if (v.size() < 6) v.add(tile(L.s("Live stations", "লাইভ স্টেশন"), null, R.drawable.ic_radio, null, false, () -> a.go(MainActivity.RADIO)));
        // এক সারিতে বড় ১ + ছোট ২, পরের সারিতে ছোট ৩
        int gap = Ui.dp(8), unit = (a.getResources().getDisplayMetrics().widthPixels - Ui.dp(32) - 2 * gap) / 3;
        LinearLayout box = Ui.col(a);
        box.setContentDescription(L.s("Speed dial", "স্পিড ডায়াল"));
        LinearLayout r = Ui.row(a);
        r.addView(v.get(0), new LinearLayout.LayoutParams(unit * 2 + gap, unit * 2 + gap));
        LinearLayout side = Ui.col(a);
        for (int i = 1; i < 3; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(unit, unit);
            if (i == 2) p.topMargin = gap;
            side.addView(v.get(i), p);
        }
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(unit, -2);
        sp.setMarginStart(gap);
        r.addView(side, sp);
        box.addView(r);
        if (v.size() >= 6) {
            LinearLayout b = Ui.row(a);
            for (int i = 3; i < 6; i++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(unit, unit);
                if (i > 3) p.setMarginStart(gap);
                b.addView(v.get(i), p);
            }
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, -2);
            bp.topMargin = gap;
            box.addView(b, bp);
        }
        now.box.addView(box, Ui.lp(-1, -2, 16, 8, 16, 4));
    }

    private View tile(String name, String over, int icon, Track t, boolean lead, Runnable act) {
        FrameLayout f = new FrameLayout(a);
        Ui.clip(f, lead ? 32 : 24);
        int ink = t != null ? 0xFFFFFFFF : Ui.TEXT;
        if (t != null) {
            f.setBackgroundColor(Ui.SURFACE);
            ImageView i = new Pic(a);
            i.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Art.into(i, t, lead ? 640 : 320);
            f.addView(i, Ui.fill());
            View shade = new View(a);
            shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP, new int[]{0xE6000000, 0x73000000, 0x0A000000}));
            f.addView(shade, Ui.fill());
        } else {
            f.setBackgroundColor(lead ? Ui.CONTAINER : Ui.BAR);
            int d = Ui.dp(lead ? 28 : 24);
            ImageView i = Ui.icon(a, icon, Ui.ACCENT, null, null);
            i.setPadding(0, 0, 0, 0);
            FrameLayout.LayoutParams ip = Ui.frame(d, d, Gravity.TOP | Gravity.START);
            ip.setMargins(Ui.dp(lead ? 20 : 14), Ui.dp(lead ? 20 : 14), 0, 0);
            f.addView(i, ip);
        }
        LinearLayout c = Ui.col(a);
        int pad = Ui.dp(lead ? 20 : 12);
        c.setPadding(pad, 0, pad, pad);
        if (over != null) c.addView(Ui.oneLine(Ui.text(a, over, 12, Ui.alpha(ink, 215), true)), Ui.lp(-1, -2, 0, 0, 0, 4));
        TextView n = Ui.text(a, name, lead ? 22 : 12, ink, true);
        if (lead) n.setTypeface(Ui.BOLD);
        n.setMaxLines(2);
        n.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(n);
        f.addView(c, Ui.frame(-1, -2, Gravity.BOTTOM));
        if (lead && t != null) {
            ImageView play = Ui.icon(a, R.drawable.ic_play, Ui.ON_ACCENT, null, null);
            play.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(14), Ui.dp(14));
            play.setBackground(Ui.round(Ui.ACCENT, 18));
            FrameLayout.LayoutParams pp = Ui.frame(Ui.dp(52), Ui.dp(52), Gravity.TOP | Gravity.END);
            pp.setMargins(0, Ui.dp(12), Ui.dp(12), 0);
            f.addView(play, pp);
        }
        f.setForeground(Ui.ripple(null, lead ? 32 : 24));
        f.setContentDescription(over == null ? name : over + ": " + name);
        f.setOnClickListener(v -> act.run());
        Ui.press(f);
        return f;
    }

    /** চারটা করে সারির পাতা, পাশে টানলে পরের চারটা। */
    private void picks(Section s, List<Track> l) {
        LinearLayout h = Ui.row(a);
        h.setPadding(Ui.dp(16), Ui.dp(28), Ui.dp(8), Ui.dp(4));
        h.addView(title(L.s("Quick picks", "ঝটপট বাছাই")), Ui.grow());
        TextView all = Ui.text(a, L.s("Play all", "সব চালান"), 13, Ui.TEXT, true);
        all.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        all.setTextColor(Ui.ACCENT);
        all.setBackground(Ui.ripple(null, 24));
        all.setMinHeight(Ui.dp(48));
        all.setGravity(Gravity.CENTER);
        all.setOnClickListener(v -> a.playFrom(l, 0, false));
        h.addView(all);
        s.box.addView(h);
        int w = a.getResources().getDisplayMetrics().widthPixels - Ui.dp(40);
        HorizontalScrollView sc = new HorizontalScrollView(a) {
            private final Runnable snap = () -> smoothScrollTo(Math.round(getScrollX() / (float) w) * w, 0);
            @Override public void fling(int v) {
                removeCallbacks(snap);
                int at = getScrollX() / w;
                smoothScrollTo((v > 0 ? at + 1 : at) * w, 0);
            }
            @android.annotation.SuppressLint("ClickableViewAccessibility")
            @Override public boolean onTouchEvent(android.view.MotionEvent e) {
                int act = e.getActionMasked();
                if (act == android.view.MotionEvent.ACTION_UP || act == android.view.MotionEvent.ACTION_CANCEL) post(snap);   // আস্তে ছাড়লে কাছের পাতায়
                return super.onTouchEvent(e);
            }
        };
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout cols = Ui.row(a);
        cols.setGravity(Gravity.TOP);
        cols.setPadding(0, 0, Ui.dp(40), 0);
        for (int i = 0; i < Math.min(20, l.size()); i += 4) {
            LinearLayout c = Ui.col(a);
            for (int k = i; k < Math.min(i + 4, l.size()); k++) {
                int at = k;
                Track t = l.get(k);
                Lists.Row r = new Lists.Row(a);
                Art.into(r.art, t, 160);
                r.title.setText(t.title);
                r.sub.setText(t.artist + (t.stats.isEmpty() ? "" : " • " + t.stats));
                Ui.card(r.root, false);
                r.root.setOnClickListener(v -> a.playFrom(l, at, false));
                r.root.setOnLongClickListener(v -> { a.trackMenu(t, null); return true; });
                r.more.setOnClickListener(v -> a.trackMenu(t, null));
                c.addView(r.root);
            }
            cols.addView(c, Ui.lp(w, -2));
        }
        sc.addView(cols);
        s.box.addView(sc);
    }

    private void again() {
        List<Track> l = Library.resolve(a, Store.recent(a));
        if (l.isEmpty()) return;
        head(now, L.s("Jump back in", "আবার শুনুন"), () -> a.go(MainActivity.HISTORY));
        row(now, l, 12, this::trackCard);
    }

    private void mixes() {
        if (Library.all.size() < 3) return;
        List<View> v = new ArrayList<>();
        List<Track> day = new ArrayList<>(Library.all);
        Collections.sort(day, (x, y) -> x.key().compareTo(y.key()));
        Collections.shuffle(day, new Random(Store.today()));   // দিনে একবার বদলায়
        v.add(mix(L.s("Daily mix", "আজকের মিক্স"), L.s("New every day", "প্রতিদিন নতুন"), day.subList(0, Math.min(40, day.size())), 0xFF0E7C93));
        List<Track> love = new ArrayList<>();
        for (Track t : Library.all) if (Store.isFav(a, t.key())) love.add(t);
        if (love.size() > 1) v.add(mix(L.s("Favorites mix", "পছন্দের মিক্স"), L.n(love.size(), "song", "টি গান"), love, 0xFFB03A6B));
        List<Library.Group> g = new ArrayList<>(Library.groups(1));
        Collections.sort(g, (x, y) -> y.tracks.size() - x.tracks.size());
        int[] col = {0xFF6A3FB5, 0xFF2B5CC4, 0xFFB4562A, 0xFF23805A, 0xFF8A3A78};
        int n = 0;
        for (Library.Group x : g) {
            if (n == col.length || x.tracks.size() < 2) break;
            if (x.name.equals(Library.unknown())) continue;
            v.add(mix(x.name, L.s("Artist mix", "শিল্পীর মিক্স"), x.tracks, col[n++]));
        }
        head(now, L.s("Mixed for you", "আপনার জন্য মিক্স"), null);
        row(now, v, v.size(), (all, i) -> all.get(i));
    }

    private View mix(String name, String sub, List<Track> l, int color) {
        List<Track> songs = new ArrayList<>(l);
        FrameLayout f = new FrameLayout(a);
        ImageView i = new Pic(a);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Art.into(i, songs.get(0), 320);
        f.addView(i, Ui.fill());
        View shade = new View(a);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{color, Ui.alpha(color, 215), Ui.alpha(color, 20)}));
        f.addView(shade, Ui.fill());
        LinearLayout c = Ui.col(a);
        c.setPadding(Ui.dp(12), 0, Ui.dp(12), Ui.dp(12));
        TextView t = Ui.text(a, name, 18, 0xFFFFFFFF, true);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(t);
        c.addView(Ui.oneLine(Ui.text(a, sub, 12, 0xE6FFFFFF, false)), Ui.lp(-1, -2, 0, 2, 0, 0));
        f.addView(c, Ui.frame(-1, -2, Gravity.BOTTOM));
        Ui.clip(f, 24);
        f.setForeground(Ui.ripple(null, 24));
        f.setOnClickListener(v -> a.openSongs(name, songs));
        f.setLayoutParams(Ui.lp(Ui.dp(172), Ui.dp(172), 0, 0, 12, 0));
        return f;
    }

    /** সবচেয়ে বেশি শোনা ৫টা, নম্বরসহ। */
    private void most() {
        List<Track> l = new ArrayList<>();
        for (Track t : Library.resolve(a, Store.top(a, 2))) if (!t.radio() && !t.online()) l.add(t);
        if (l.size() < 3) return;
        head(now, L.s("Your top songs", "আপনার বেশি শোনা গান"), () -> a.openSongs(L.s("Your top songs", "আপনার বেশি শোনা গান"), l));
        for (int i = 0; i < Math.min(5, l.size()); i++) {
            int k = i;
            Track t = l.get(i);
            LinearLayout r = Ui.row(a);
            r.setPadding(Ui.dp(20), Ui.dp(12), Ui.dp(16), Ui.dp(12));
            Ui.card(r, a.isCurrent(t));
            TextView n = Ui.text(a, Ui.bn(i + 1), 18, Ui.TEXT, true);
            n.setGravity(Gravity.CENTER);
            r.addView(n, Ui.lp(Ui.dp(34), -2));
            ImageView p = new Pic(a);
            p.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.clip(p, 12);
            Art.into(p, t, 160);
            r.addView(p, Ui.lp(Ui.dp(46), Ui.dp(46), 8, 0, 12, 0));
            LinearLayout c = Ui.col(a);
            c.addView(Ui.oneLine(Ui.text(a, t.title, 15, Ui.TEXT, true)));
            c.addView(Ui.oneLine(Ui.text(a, t.artist, 13, Ui.SUB, false)));
            r.addView(c, Ui.grow());
            r.addView(Ui.icon(a, R.drawable.ic_more, Ui.SUB, L.s("More options", "আরও অপশন"), v -> a.trackMenu(t, null)), Ui.lp(Ui.dp(44), Ui.dp(44)));
            r.setOnClickListener(v -> a.playFrom(l, k, false));
            now.box.addView(r);
        }
    }

    private void fresh() {
        List<Track> l = new ArrayList<>(Library.all);
        if (l.isEmpty()) return;
        Collections.sort(l, (x, y) -> Long.compare(y.added, x.added));
        head(now, L.s("Recently added", "নতুন যোগ হওয়া গান"), () -> a.openSongs(L.s("Recently added", "নতুন যোগ হওয়া গান"), l));
        row(now, l, 12, this::trackCard);
    }

    /** গত ৭ দিনে কোন দিন কত গান। */
    private void week() {
        int[] d = Store.week(a);
        int sum = 0, max = 1;
        for (int x : d) { sum += x; max = Math.max(max, x); }
        if (sum == 0) return;
        head(now, L.s("Your week", "আপনার এই সপ্তাহ"), null);
        LinearLayout c = Ui.row(a);
        c.setGravity(Gravity.BOTTOM);
        c.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(16));
        c.setBackground(Ui.round(Ui.BAR, 28));
        LinearLayout t = Ui.col(a);
        t.addView(Ui.text(a, Ui.bn(sum), 34, Ui.TEXT, true));
        t.addView(Ui.text(a, L.s(sum == 1 ? "play in 7 days" : "plays in 7 days", "বার গান চলেছে ৭ দিনে"), 13, Ui.SUB, false));
        c.addView(t, Ui.grow());
        String[] en = {"S", "M", "T", "W", "T", "F", "S"}, bn = {"র", "সো", "ম", "বু", "বৃ", "শু", "শ"};
        Calendar cal = Calendar.getInstance();
        cal.add(Calendar.DAY_OF_YEAR, -6);
        for (int i = 0; i < 7; i++) {
            LinearLayout b = Ui.col(a);
            b.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            View bar = new View(a);
            bar.setBackground(Ui.round(i == 6 ? Ui.ACCENT : Ui.alpha(Ui.ACCENT, d[i] == 0 ? 40 : 120), 4));
            b.addView(bar, Ui.lp(Ui.dp(12), Ui.dp(4 + 56f * d[i] / max)));
            int w = cal.get(Calendar.DAY_OF_WEEK) - 1;
            b.addView(Ui.text(a, L.bn ? bn[w] : en[w], 11, i == 6 ? Ui.TEXT : Ui.SUB, true), Ui.lp(-2, -2, 0, 4, 0, 0));
            c.addView(b, Ui.lp(Ui.dp(24), Ui.dp(82)));
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        now.box.addView(c, Ui.lp(-1, -2, 16, 0, 16, 0));
    }

    // ---------- ইন্টারনেটের অংশ ----------

    private void tracksOnline(String name, Callable<List<Track>> src) {
        fetch(name, src, (s, l) -> { head(s, name, () -> a.openSongs(name, l)); row(s, l, 12, this::trackCard); });
    }

    private void lists(String name, Callable<List<YouTube.Playlist>> src) {
        fetch(name, src, (s, l) -> { head(s, name, null); row(s, l, 12, this::listCard); });
    }

    private interface Show<T> { void at(Section s, List<T> l); }

    /** না এলে অংশটা চুপচাপ লুকানো থাকে, পরে আবার চেষ্টা হয়। */
    private <T> void fetch(String name, Callable<List<T>> src, Show<T> show) {
        Section s = new Section(null);
        online.add(() -> {
            if (s.busy || (s.has && !again)) return;
            s.busy = true;
            if (!s.has) {
                s.wait = true;   // আসার আগেই জায়গা ধরে রাখা, পরে যেন পাতা লাফ না দেয়
                s.box.removeAllViews();
                head(s, name, null);
                s.box.addView(Ui.skeleton(a, true, 3));
            }
            new Thread(() -> {
                List<T> l = new ArrayList<>();
                try {
                    l.addAll(src.call());
                } catch (Exception e) {
                    // নিচে খালি হিসেবেই ধরা হয়
                }
                ui.post(() -> {
                    s.busy = false;
                    s.wait = false;
                    if (!l.isEmpty() || !s.has) s.box.removeAllViews();
                    if (!l.isEmpty()) {
                        show.at(s, l);
                        s.has = true;
                    }
                    apply();
                });
            }).start();
        });
    }

    // ---------- আঁকার অংশ ----------

    private HorizontalScrollView scroller() {
        HorizontalScrollView h = new HorizontalScrollView(a);
        h.setHorizontalScrollBarEnabled(false);
        return h;
    }

    private TextView title(String s) {
        TextView t = Ui.oneLine(Ui.text(a, s, 23, Ui.TEXT, true));
        t.setTypeface(Ui.BOLD);
        return t;
    }

    private void head(Section s, String name, Runnable all) {
        LinearLayout r = Ui.row(a);
        r.setPadding(Ui.dp(16), Ui.dp(28), Ui.dp(8), Ui.dp(8));
        r.addView(title(name), Ui.grow());
        if (all != null) {
            TextView t = Ui.text(a, L.s("See all", "সব দেখুন"), 13, Ui.TEXT, true);
            t.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(8));
            t.setTextColor(Ui.ACCENT);
        t.setBackground(Ui.ripple(null, 24));
            t.setContentDescription(L.s("See all", "সব দেখুন") + ": " + name);
            t.setMinHeight(Ui.dp(48));
            t.setGravity(Gravity.CENTER);
            t.setOnClickListener(v -> all.run());
            r.addView(t);
        }
        s.box.addView(r);
    }

    private <T> void row(Section s, List<T> l, int max, Cards<T> card) {
        HorizontalScrollView h = scroller();
        LinearLayout r = Ui.row(a);
        r.setGravity(Gravity.TOP);
        r.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(4), 0);
        for (int i = 0; i < Math.min(max, l.size()); i++) r.addView(card.make(l, i));
        h.addView(r);
        s.box.addView(h);
    }

    private View trackCard(List<Track> l, int i) {
        Track t = l.get(i);
        LinearLayout c = card(160, t, t.title, t.radio() ? L.s("Live", "লাইভ") : t.artist);
        c.setOnClickListener(v -> a.playFrom(l, i, false));
        c.setOnLongClickListener(v -> { a.trackMenu(t, null); return true; });
        return c;
    }

    private View listCard(List<YouTube.Playlist> l, int i) {
        YouTube.Playlist p = l.get(i);
        LinearLayout c = card(160, new Track(p.id, p.title, p.channel, p.thumb, 0, ""), p.title,
                p.count > 0 ? L.n(p.count, "song", "টি গান") : p.channel);
        c.setOnClickListener(v -> a.openYtPlaylist(p));
        return c;
    }

    private LinearLayout card(int w, Track t, String name, String sub) {
        LinearLayout c = Ui.col(a);
        FrameLayout f = new FrameLayout(a);
        Ui.clip(f, 24);
        f.setBackgroundColor(Ui.SURFACE);
        ImageView i = new Pic(a);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Art.into(i, t, 320);
        f.addView(i, Ui.fill());
        c.addView(f, Ui.lp(-1, Ui.dp(w)));
        TextView n = Ui.text(a, name, 14, Ui.TEXT, true);
        n.setMaxLines(2);
        n.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(n, Ui.lp(-1, -2, 2, 8, 2, 0));
        c.addView(Ui.oneLine(Ui.text(a, sub, 12, Ui.SUB, false)), Ui.lp(-1, -2, 2, 2, 2, 0));
        c.setForeground(Ui.ripple(null, 24));
        c.setLayoutParams(Ui.lp(Ui.dp(w), -2, 0, 0, 12, 0));
        return c;
    }
}
