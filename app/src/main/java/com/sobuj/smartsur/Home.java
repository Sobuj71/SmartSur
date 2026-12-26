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

/** হোম: শোনার ইতিহাস, মিক্স, রেডিও ও YouTube তালিকা এক পাতায়। */
final class Home {

    private static final int ALL = 0, PHONE = 1, RADIO = 2, TUBE = 3;

    /** শিরোনামসহ একটা অংশ; কিছু না থাকলে লুকানো। */
    private final class Section {
        final LinearLayout box = Ui.col(a);
        final int kind;
        final Runnable build;   // ফোনের তথ্যের অংশ হলে
        boolean has = false, busy = false, wait = false;
        java.util.function.Supplier<String> mark;   // এটা না বদলালে অংশটা নতুন করে বানানোর দরকার নেই
        String made;

        Section(int kind, Runnable build) {
            this.kind = kind;
            this.build = build;
            sections.add(this);
            body.addView(box);
        }
    }

    private interface Cards<T> { View make(List<T> all, int i); }

    final ScrollView view;
    private final MainActivity a;
    private final LinearLayout body, chips;
    private final TextView none;
    private final List<Section> sections = new ArrayList<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final List<Runnable> online = new ArrayList<>();
    private int filter = ALL;
    private long tried = 0;
    private String shown = "";

    Home(MainActivity a) {
        this.a = a;
        view = new ScrollView(a);
        view.setVerticalScrollBarEnabled(false);
        body = Ui.col(a);
        body.setPadding(0, 0, 0, Ui.dp(20));
        view.addView(body);
        HorizontalScrollView hs = scroller();
        chips = Ui.row(a);
        chips.setPadding(Ui.dp(14), Ui.dp(4), Ui.dp(8), Ui.dp(10));
        hs.addView(chips);
        body.addView(hs);
        chips();

        section(ALL, () -> {
            StringBuilder m = new StringBuilder().append(Library.version).append('|').append(Store.favs(a).size()).append('|').append(recent(6));
            for (String n : Store.playlistNames(a)) m.append('|').append(n).append(Store.playlistKeys(a, n));
            return m.toString();
        }, this::quick);
        section(ALL, () -> Library.version + recent(12), this::again);
        section(PHONE, () -> Library.version + "|" + Store.today() + Store.favs(a).hashCode(), this::mixes);
        tracksOnline(TUBE, L.s("Popular in Bangladesh", "বাংলাদেশে এখন জনপ্রিয়"), () -> YouTube.popular(app(), "BD", "").tracks);
        tracksOnline(RADIO, L.s("Live radio", "লাইভ রেডিও"), () -> Radio.stations("countrycode=BD").tracks);
        lists(L.s("Bangla hits", "বাংলা হিট"), () -> YouTube.playlists(app(), "bangla hit songs playlist"));
        section(PHONE, () -> Library.version + playing() + Store.top(a, 2), this::most);
        section(PHONE, () -> "" + Library.version, this::fresh);
        if (Account.on(a)) lists(L.s("My YouTube playlists", "আমার YouTube প্লেলিস্ট"), () -> YouTube.myPlaylists(app()));
        lists(L.s("90s Hindi", "নব্বইয়ের হিন্দি"), () -> YouTube.playlists(app(), "90s bollywood hits playlist"));
        tracksOnline(RADIO, L.s("Bollywood radio", "বলিউড রেডিও"), () -> Radio.stations("countrycode=IN&tag=bollywood").tracks);
        section(ALL, () -> Store.today() + java.util.Arrays.toString(Store.week(a)), this::week);

        none = Ui.text(a, "", 15, Ui.SUB, false);
        none.setGravity(Gravity.CENTER);
        none.setPadding(Ui.dp(32), Ui.dp(60), Ui.dp(32), Ui.dp(40));
        body.addView(none);
        refresh();
    }

    static String greeting() {
        int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return h >= 5 && h < 12 ? L.s("Good morning", "শুভ সকাল") : h >= 12 && h < 17 ? L.s("Good afternoon", "শুভ দুপুর")
                : L.s("Good evening", h >= 17 && h < 21 ? "শুভ সন্ধ্যা" : "শুভ রাত্রি");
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
            boolean on = (s.has || s.wait) && (filter == ALL || filter == s.kind);
            s.box.setVisibility(on ? View.VISIBLE : View.GONE);
            any |= on;
            busy |= s.busy;
        }
        none.setVisibility(any ? View.GONE : View.VISIBLE);
        none.setText(busy ? L.s("Loading…", "আনা হচ্ছে…") : filter == PHONE ? L.s("No songs found on this phone yet.", "ফোনে এখনো কোনো গান পাওয়া যায়নি।")
                : L.s("Couldn't load right now. Check your internet connection.", "এখন আনা যাচ্ছে না। ইন্টারনেট সংযোগ দেখুন।"));
    }

    private void chips() {
        chips.removeAllViews();
        String[] n = {L.s("All", "সব"), L.s("On phone", "ফোনে"), L.s("Radio", "রেডিও"), "YouTube"};
        for (int i = 0; i < n.length; i++) {
            int k = i;
            chips.addView(Ui.pill(a, n[i], i == filter, v -> {
                filter = k;
                chips();
                apply();
                view.scrollTo(0, 0);
            }), Ui.lp(-2, -2, 0, 0, 8, 0));
        }
    }

    private Section now;   // এখন যে অংশ বানানো হচ্ছে

    private String recent(int n) {
        List<String> l = Store.recent(a);
        return l.subList(0, Math.min(n, l.size())).toString();
    }

    private void section(int kind, java.util.function.Supplier<String> mark, Runnable build) {
        Section[] s = new Section[1];
        s[0] = new Section(kind, () -> { now = s[0]; build.run(); });
        s[0].mark = mark;
    }

    // ---------- ফোনের তথ্যের অংশ ----------

    private void quick() {
        List<View> l = new ArrayList<>();
        int fav = Store.favs(a).size();
        l.add(tile(L.s("Favorites", "পছন্দ"), L.n(fav, "song", "টি গান"), R.drawable.ic_heart, null, () -> a.go(MainActivity.FAV)));
        l.add(tile(L.s("Phone songs", "ফোনের গান"), L.n(Library.all.size(), "song", "টি গান"), R.drawable.ic_library, null, () -> a.go(MainActivity.LIBRARY)));
        for (String n : Store.playlistNames(a)) {
            if (l.size() >= 4) break;
            List<Track> t = Library.resolve(a, Store.playlistKeys(a, n));
            l.add(tile(n, L.n(t.size(), "song", "টি গান"), R.drawable.ic_playlist, t.isEmpty() ? null : t.get(0), () -> a.openPlaylist(n)));
        }
        List<Track> rec = Library.resolve(a, Store.recent(a));
        for (int i = 0; i < rec.size() && l.size() < 6; i++) {
            int k = i;
            l.add(tile(rec.get(i).title, rec.get(i).artist, 0, rec.get(i), () -> a.playFrom(rec, k, false)));
        }
        if (l.size() < 4 || l.size() % 2 == 1) {
            l.add(tile(L.s("Live stations", "লাইভ স্টেশন"), L.s("Bangla and Hindi", "বাংলা ও হিন্দি"), R.drawable.ic_radio, null, () -> a.go(MainActivity.RADIO)));
        }
        if (l.size() % 2 == 1) {
            l.add(tile(L.s("My YouTube", "আমার YouTube"), L.s("Playlists and likes", "প্লেলিস্ট ও like"), R.drawable.ic_person, null, () -> a.go(MainActivity.MINE)));
        }
        for (int i = 0; i + 1 < l.size(); i += 2) {
            LinearLayout r = Ui.row(a);
            r.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
            for (int k = i; k < i + 2; k++) {
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(60), 1f);
                p.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
                r.addView(l.get(k), p);
            }
            now.box.addView(r);
        }
    }

    private View tile(String name, String sub, int icon, Track t, Runnable act) {
        LinearLayout r = Ui.row(a);
        r.setBackground(Ui.ripple(Ui.glass(14, false), 14));
        Ui.clip(r, 14);
        ImageView i;
        if (t != null) {
            i = new Pic(a);
            i.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Art.into(i, t, 160);
        } else {
            i = Ui.icon(a, icon, 0xFFFFFFFF, null, null);
            i.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(18));
            i.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, tone(icon)));
        }
        r.addView(i, Ui.lp(Ui.dp(60), Ui.dp(60)));
        LinearLayout c = Ui.col(a);
        c.addView(Ui.oneLine(Ui.text(a, name, 14, Ui.TEXT, true)));
        c.addView(Ui.oneLine(Ui.text(a, sub, 12, Ui.SUB, false)));
        LinearLayout.LayoutParams p = Ui.grow();
        p.setMargins(Ui.dp(10), 0, Ui.dp(8), 0);
        r.addView(c, p);
        r.setOnClickListener(v -> act.run());
        return r;
    }

    private static int[] tone(int icon) {
        return icon == R.drawable.ic_heart ? new int[]{0xFFE0527F, 0xFF7A3FC4} : icon == R.drawable.ic_library ? new int[]{0xFF159FB8, 0xFF2B5CC4}
                : icon == R.drawable.ic_radio ? new int[]{0xFFD97732, 0xFFB03A5B} : new int[]{0xFF4F6BD8, 0xFF7A3FC4};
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
        head(now, L.s("Made for you", "আপনার জন্য মিক্স"), null);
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
        Ui.clip(f, 18);
        f.setForeground(Ui.ripple(null, 18));
        f.setOnClickListener(v -> a.openSongs(name, songs));
        f.setLayoutParams(Ui.lp(Ui.dp(156), Ui.dp(156), 0, 0, 12, 0));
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
            r.setPadding(Ui.dp(20), Ui.dp(11), Ui.dp(14), Ui.dp(11));
            Ui.card(r, a.isCurrent(t));
            TextView n = Ui.text(a, Ui.bn(i + 1), 20, Ui.ACCENT, true);
            n.setGravity(Gravity.CENTER);
            r.addView(n, Ui.lp(Ui.dp(34), -2));
            ImageView p = new Pic(a);
            p.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.clip(p, 10);
            Art.into(p, t, 160);
            r.addView(p, Ui.lp(Ui.dp(46), Ui.dp(46), 6, 0, 12, 0));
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
        c.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(14), Ui.dp(14));
        c.setBackground(Ui.glass(20, false));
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
            b.addView(Ui.text(a, L.bn ? bn[w] : en[w], 11, i == 6 ? Ui.TEXT : Ui.SUB, true), Ui.lp(-2, -2, 0, 5, 0, 0));
            c.addView(b, Ui.lp(Ui.dp(24), Ui.dp(82)));
            cal.add(Calendar.DAY_OF_YEAR, 1);
        }
        now.box.addView(c, Ui.lp(-1, -2, 16, 0, 16, 0));
    }

    // ---------- ইন্টারনেটের অংশ ----------

    private void tracksOnline(int kind, String name, Callable<List<Track>> src) {
        fetch(kind, name, src, this::trackCard, l -> a.openSongs(name, l));
    }

    private void lists(String name, Callable<List<YouTube.Playlist>> src) {
        fetch(TUBE, name, src, this::listCard, null);
    }

    private interface Open<T> { void at(List<T> l); }

    /** না এলে অংশটা চুপচাপ লুকানো থাকে, পরে আবার চেষ্টা হয়। */
    private <T> void fetch(int kind, String name, Callable<List<T>> src, Cards<T> card, Open<T> all) {
        Section s = new Section(kind, null);
        online.add(() -> {
            if (s.busy || s.has) return;
            s.busy = true;
            s.wait = true;   // আসার আগেই জায়গা ধরে রাখা, পরে যেন পাতা লাফ না দেয়
            s.box.removeAllViews();
            head(s, name, null);
            s.box.addView(Ui.skeleton(a, true, 3));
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
                    s.box.removeAllViews();
                    if (!l.isEmpty()) {
                        head(s, name, all == null ? null : () -> all.at(l));
                        row(s, l, 12, card);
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

    private void head(Section s, String name, Runnable all) {
        LinearLayout r = Ui.row(a);
        r.setPadding(Ui.dp(16), Ui.dp(18), Ui.dp(8), Ui.dp(4));
        r.setMinimumHeight(Ui.dp(58));
        r.addView(Ui.oneLine(Ui.text(a, name, 20, Ui.TEXT, true)), Ui.grow());
        if (all != null) {
            TextView t = Ui.text(a, L.s("See all", "সব দেখুন"), 13, Ui.ACCENT, true);
            t.setPadding(Ui.dp(10), Ui.dp(9), Ui.dp(10), Ui.dp(9));
            t.setBackground(Ui.ripple(null, 18));
            t.setContentDescription(L.s("See all", "সব দেখুন") + ": " + name);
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
        boolean wide = t.online();
        LinearLayout c = card(wide ? 196 : 136, wide ? 110 : 136, t, t.title, t.radio() ? L.s("Live", "লাইভ") : t.artist, true);
        c.setOnClickListener(v -> a.playFrom(l, i, false));
        c.setOnLongClickListener(v -> { a.trackMenu(t, null); return true; });
        return c;
    }

    private View listCard(List<YouTube.Playlist> l, int i) {
        YouTube.Playlist p = l.get(i);
        LinearLayout c = card(196, 110, new Track(p.id, p.title, p.channel, p.thumb, 0, ""), p.title,
                p.count > 0 ? L.n(p.count, "video", "টি ভিডিও") : p.channel, false);
        c.setOnClickListener(v -> a.openYtPlaylist(p));
        return c;
    }

    private LinearLayout card(int w, int h, Track t, String name, String sub, boolean play) {
        LinearLayout c = Ui.col(a);
        FrameLayout f = new FrameLayout(a);
        Ui.clip(f, 16);
        f.setBackgroundColor(Ui.SURFACE);
        ImageView i = new Pic(a);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Art.into(i, t, 320);
        f.addView(i, Ui.fill());
        ImageView b = Ui.icon(a, play ? R.drawable.ic_play : R.drawable.ic_playlist, 0xFFFFFFFF, null, null);
        b.setPadding(Ui.dp(7), Ui.dp(7), Ui.dp(7), Ui.dp(7));
        b.setBackground(Ui.round(0xB3101622, 17));
        FrameLayout.LayoutParams bp = Ui.frame(Ui.dp(34), Ui.dp(34), Gravity.BOTTOM | Gravity.END);
        bp.setMargins(0, 0, Ui.dp(7), Ui.dp(7));
        f.addView(b, bp);
        c.addView(f, Ui.lp(-1, Ui.dp(h)));
        TextView n = Ui.text(a, name, 14, Ui.TEXT, true);
        n.setMaxLines(2);
        n.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(n, Ui.lp(-1, -2, 2, 8, 2, 0));
        c.addView(Ui.oneLine(Ui.text(a, sub, 12, Ui.SUB, false)), Ui.lp(-1, -2, 2, 2, 2, 0));
        c.setForeground(Ui.ripple(null, 16));
        c.setLayoutParams(Ui.lp(Ui.dp(w), -2, 0, 0, 12, 0));
        return c;
    }
}
