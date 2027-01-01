package com.sobuj.smartsur;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** গানের তালিকা দেখানোর অংশ। */
final class Lists {

    private Lists() { }

    static ListView list(MainActivity a) {
        ListView l = new ListView(a);
        l.setDivider(null);
        l.setSelector(android.R.color.transparent);
        l.setClipToPadding(false);
        l.setPadding(0, Ui.dp(8), 0, Ui.dp(12));
        l.setFastScrollEnabled(false);
        return l;
    }

    /** চৌকো ছবি, নাম, আর এক লাইনে শিল্পী ও সময়। */
    static final class Tracks extends BaseAdapter {
        final List<Track> items = new ArrayList<>();
        private final MainActivity a;
        private final String playlist;
        boolean mix;   // খোঁজা বা হিস্টরির তালিকা: চাপলে সেই গানের রেডিও

        Tracks(MainActivity a, String playlist) {
            this.a = a;
            this.playlist = playlist;
        }

        void set(List<Track> l) {
            List<Track> copy = new ArrayList<>(l);
            items.clear();
            items.addAll(copy);
            notifyDataSetChanged();
        }

        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            Track t = items.get(i);
            Row r;
            if (v == null) {
                r = new Row(a);
                v = r.root;
                v.setTag(r);
            } else {
                r = (Row) v.getTag();
            }
            boolean cur = a.isCurrent(t);
            Art.into(r.art, t, t.online() ? 320 : 160);
            r.title.setText(t.title);
            r.bars.setVisibility(cur ? View.VISIBLE : View.GONE);
            if (t.online()) {
                r.sub.setText(t.artist + (t.stats.isEmpty() ? "" : " • " + t.stats) + (t.duration > 0 ? " • " + Ui.time(t.duration) : ""));
            } else {
                r.sub.setText(t.line());
            }
            if (r.on == null || r.on != cur) {   // পটভূমি শুধু অবস্থা বদলালে নতুন করে
                Ui.card(v, cur);
                r.title.setTextColor(cur ? Ui.ACCENT : Ui.TEXT);
                r.on = cur;
            }
            v.setOnClickListener(x -> { if (mix) a.playSong(items, i); else a.playFrom(items, i, false); });
            v.setOnLongClickListener(x -> { a.trackMenu(t, playlist); return true; });
            r.more.setOnClickListener(x -> a.trackMenu(t, playlist));
            return v;
        }
    }

    static final class Row {
        final LinearLayout root;
        final ImageView art, more, bars;
        final TextView title, sub;
        Boolean on;

        Row(MainActivity a) {
            root = Ui.row(a);
            root.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(8), Ui.dp(8));
            FrameLayout box = new FrameLayout(a);
            Ui.clip(box, 16);
            box.setBackgroundColor(Ui.SURFACE);
            art = new Pic(a);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            box.addView(art, Ui.fill());
            bars = Ui.icon(a, R.drawable.ic_bars, 0xFFFFFFFF, null, null);
            bars.setBackgroundColor(0x8C000000);
            bars.setVisibility(View.GONE);
            box.addView(bars, Ui.fill());
            root.addView(box, Ui.lp(Ui.dp(56), Ui.dp(56)));
            LinearLayout c = Ui.col(a);
            title = Ui.text(a, "", 16, Ui.TEXT, true);
            sub = Ui.text(a, "", 14, Ui.SUB, false);
            for (TextView t : new TextView[]{title, sub}) {   // setSingleLine-এর চেয়ে হালকা, দ্রুত সরালে বোঝা যায়
                t.setMaxLines(1);
                t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            }
            c.addView(title);
            c.addView(sub, Ui.lp(-1, -2));
            LinearLayout.LayoutParams p = Ui.grow();
            p.setMarginStart(Ui.dp(14));
            root.addView(c, p);
            more = Ui.icon(a, R.drawable.ic_more, Ui.SUB, L.s("More options", "আরও অপশন"), x -> { });
            root.addView(more, Ui.lp(Ui.dp(44), Ui.dp(48)));
        }
    }

    /** "এরপর" তালিকা: হাতল ধরে টেনে সাজানো, চাপলে চলা, X দিয়ে সরানো। */
    abstract static class QueueList extends ListView {
        private final MainActivity a;
        private int drag = -1;
        private final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return q().size(); }
            @Override public Object getItem(int i) { return q().get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) {
                QRow r = v == null ? new QRow(a) : (QRow) v.getTag();
                Track t = q().get(i);
                boolean cur = i == cur();
                r.title.setText(t.title);
                r.sub.setText(t.artist + (t.radio() ? " • " + L.s("Live", "লাইভ") : t.duration > 0 ? " • " + Ui.time(t.duration) : ""));
                Art.into(r.art, t, 160);
                r.bars.setVisibility(cur ? View.VISIBLE : View.GONE);
                int look = i == drag ? 2 : cur ? 1 : 0;
                if (r.look != look) {
                    r.look = look;
                    r.root.setBackground(look > 0 ? Ui.row(look == 1) : Ui.ripple(null, 0));
                    r.title.setTextColor(look == 1 ? Ui.ACCENT : Ui.TEXT);
                }
                r.root.setOnClickListener(x -> pick(i));
                r.remove.setVisibility(cur ? View.INVISIBLE : View.VISIBLE);
                r.remove.setOnClickListener(x -> remove(i));
                return r.root;
            }
        };

        QueueList(MainActivity a) {
            super(a);
            this.a = a;
            setDivider(null);
            setSelector(android.R.color.transparent);
            setAdapter(adapter);
        }

        abstract List<Track> q();
        abstract int cur();
        abstract void pick(int i);
        abstract void move(int from, int to);
        abstract void remove(int i);
        void changed() { adapter.notifyDataSetChanged(); }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN && e.getX() > getWidth() - Ui.dp(56)) {
                drag = pointToPosition((int) e.getX(), (int) e.getY());
                if (drag >= 0) {
                    changed();
                    return true;
                }
            }
            return super.onInterceptTouchEvent(e);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (drag < 0) return super.onTouchEvent(e);
            int act = e.getAction();
            if (act == MotionEvent.ACTION_MOVE) {
                int to = pointToPosition(getWidth() / 2, (int) e.getY());
                if (to >= 0 && to != drag) {
                    int from = drag;
                    drag = to;
                    move(from, to);
                }
                if (e.getY() < Ui.dp(40)) scrollListBy(-Ui.dp(10));
                else if (e.getY() > getHeight() - Ui.dp(40)) scrollListBy(Ui.dp(10));
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                drag = -1;
                changed();
            }
            return true;
        }
    }

    private static final class QRow {
        final LinearLayout root;
        final ImageView art, bars, handle, remove;
        final TextView title, sub;
        int look = -1;

        QRow(MainActivity a) {
            root = Ui.row(a);
            root.setTag(this);
            root.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(12), Ui.dp(8));
            FrameLayout f = new FrameLayout(a);
            Ui.clip(f, 14);
            art = new Pic(a);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(art, Ui.fill());
            bars = Ui.icon(a, R.drawable.ic_bars, 0xFFFFFFFF, null, null);
            bars.setBackgroundColor(0x8C000000);
            bars.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
            f.addView(bars, Ui.fill());
            root.addView(f, Ui.lp(Ui.dp(48), Ui.dp(48)));
            LinearLayout c = Ui.col(a);
            title = Ui.oneLine(Ui.text(a, "", 15, Ui.TEXT, true));
            sub = Ui.oneLine(Ui.text(a, "", 13, Ui.SUB, false));
            c.addView(title);
            c.addView(sub, Ui.lp(-1, -2));
            LinearLayout.LayoutParams p = Ui.grow();
            p.setMarginStart(Ui.dp(15));
            root.addView(c, p);
            remove = Ui.icon(a, R.drawable.ic_close, Ui.SUB, L.s("Remove from queue", "queue থেকে সরান"), x -> { });
            remove.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
            root.addView(remove, Ui.lp(Ui.dp(48), Ui.dp(48)));
            handle = Ui.icon(a, R.drawable.ic_drag, Ui.SUB, null, null);
            handle.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
            root.addView(handle, Ui.lp(Ui.dp(48), Ui.dp(48)));
        }
    }

    // ---------- YouTube প্লেলিস্ট ----------

    static View playlistRow(MainActivity a, YouTube.Playlist p) {
        Row r = new Row(a);
        Art.into(r.art, new Track(p.id, p.title, p.channel, p.thumb, 0, ""), 160);
        r.title.setText(p.title);
        r.sub.setText(L.s("Playlist", "প্লেলিস্ট") + " • " + (p.count > 0 ? L.n(p.count, "song", "টি গান") + " • " : "") + p.channel);
        r.more.setVisibility(View.GONE);
        Ui.card(r.root, false);
        r.root.setOnClickListener(v -> a.openYtPlaylist(p));
        return r.root;
    }

    /** খোঁজা প্লেলিস্টগুলো box-এ বসায়; প্রথমে first-টি, বাকিটা বোতামে। */
    static void playlists(MainActivity a, LinearLayout box, String q, int first) {
        playlists(a, box, () -> YouTube.playlists(a, q), first, L.s("No playlists found", "এই নামে প্লেলিস্ট পাওয়া যায়নি"));
    }

    static void playlists(MainActivity a, LinearLayout box, java.util.concurrent.Callable<List<YouTube.Playlist>> src,
                          int first, String none) {
        box.removeAllViews();
        box.addView(Ui.skeleton(a, false, Math.min(first, 6)));
        Handler ui = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            List<YouTube.Playlist> l = new ArrayList<>();
            String err = none;
            try {
                l = src.call();
            } catch (YouTube.ApiError e) {
                err = e.getMessage();
            } catch (Exception e) {
                err = L.s("Check your internet connection and try again.", "ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।");
            }
            List<YouTube.Playlist> got = l;
            String msg = err;
            ui.post(() -> {
                box.removeAllViews();
                if (got.isEmpty()) {
                    TextView t = Ui.text(a, msg, 14, Ui.SUB, false);
                    box.addView(t, Ui.lp(-1, -2, 16, 8, 16, 8));
                    box.addView(Ui.pill(a, L.s("Try again", "আবার চেষ্টা করুন"), false, v -> playlists(a, box, src, first, none)),
                            Ui.lp(-2, -2, 16, 0, 16, 12));
                    return;
                }
                for (int i = 0; i < Math.min(first, got.size()); i++) box.addView(playlistRow(a, got.get(i)));
                if (got.size() > first) {
                    TextView[] m = new TextView[1];
                    m[0] = Ui.pill(a, L.s("Show more (", "আরও দেখান (") + Ui.bn(got.size() - first) + ")", false, v -> {
                        box.removeView(m[0]);
                        for (int i = first; i < got.size(); i++) box.addView(playlistRow(a, got.get(i)));
                    });
                    box.addView(m[0], Ui.lp(-1, -2, 16, 8, 16, 12));
                }
            });
        }).start();
    }

    /** চলতি গানের সাজেশন: এক ট্যাবে গান, আরেকটায় প্লেলিস্ট। প্লেলিস্ট খোঁজা হয় শুধু ট্যাবটা খুললে, যাতে দৈনিক সীমা বাঁচে। */
    static final class Suggest {
        final LinearLayout view;
        private final MainActivity a;
        private final LinearLayout box;
        private final ScrollView lists;
        private int mode = 0;
        private String q = "", got = "";

        Suggest(MainActivity a, String songsName, View songs) {
            this.a = a;
            view = Ui.col(a);
            box = Ui.col(a);
            box.setPadding(0, 0, 0, Ui.dp(16));
            lists = new ScrollView(a);
            lists.addView(box);
            lists.setVisibility(View.GONE);
            view.addView(Ui.tabs(a, new String[]{songsName, L.s("Playlists", "প্লেলিস্ট")}, 0, i -> {
                mode = i;
                songs.setVisibility(i == 0 ? View.VISIBLE : View.GONE);
                lists.setVisibility(i == 1 ? View.VISIBLE : View.GONE);
                fill();
            }));
            FrameLayout f = new FrameLayout(a);
            f.addView(songs, Ui.fill());
            f.addView(lists, Ui.fill());
            view.addView(f, new LinearLayout.LayoutParams(-1, 0, 1f));
        }

        /** পাতাটা সত্যি খোলা হলে ডাকা হয়। */
        void of(Track t) {
            String who = lead(t);
            q = (who.isEmpty() ? t.title : who) + " songs";
            fill();
        }

        private void fill() {
            if (mode != 1 || q.isEmpty() || q.equals(got)) return;
            got = q;
            String s = q;
            playlists(a, box, () -> YouTube.playlists(a.getApplicationContext(), s), 12, L.s("No playlists for this song", "এই গানের কোনো প্লেলিস্ট পাওয়া যায়নি"));
        }

        /** অনেক শিল্পী হলে প্রথমজন; জানা না থাকলে খালি। */
        static String lead(Track t) {
            return t.artist.equals(Library.unknown()) ? "" : t.artist.split(", | & | x |, | feat| • ")[0].trim();
        }
    }

    interface Fetch { YouTube.Page get(String token) throws Exception; }

    /** ইন্টারনেট থেকে আনা তালিকা: লোডিং, ত্রুটি ও "আরও দেখান" সহ। */
    static final class Online {
        final FrameLayout view;
        final Tracks adapter;
        private final MainActivity a;
        private final ListView list;
        private final TextView more;
        private final Handler ui = new Handler(Looper.getMainLooper());
        private Fetch fetch;
        private String next = "";
        private int job = 0;

        private final View head;
        private final boolean all;   // সব পাতা নিজে থেকে আনা (প্লেলিস্টে)
        Runnable loaded = () -> { };

        Online(MainActivity a) { this(a, null, false); }

        Online(MainActivity a, View head, boolean all) {
            this.a = a;
            this.head = head;
            this.all = all;
            view = new FrameLayout(a);
            adapter = new Tracks(a, null);
            adapter.mix = !all;
            list = list(a);
            more = Ui.pill(a, L.s("Show more", "আরও দেখান"), false, v -> run(next));
            LinearLayout foot = Ui.col(a);
            foot.addView(more, Ui.lp(-1, -2, 16, 12, 16, 12));
            if (head != null) list.addHeaderView(head, null, false);
            list.addFooterView(foot, null, false);
            list.setAdapter(adapter);
        }

        void load(Fetch f) {
            fetch = f;
            adapter.set(new ArrayList<>());
            run("");
        }

        private void run(String token) {
            int id = ++job;
            if (token.isEmpty() && head != null) {
                view.removeAllViews();
                view.addView(list);
                more.setText(L.s("Loading…", "আনা হচ্ছে…"));
                more.setVisibility(View.VISIBLE);
            } else if (token.isEmpty()) {
                view.removeAllViews();
                view.addView(Ui.skeleton(a, false, 9), Ui.frame(-1, -1, Gravity.TOP));
            } else {
                more.setText(L.s("Loading…", "আনা হচ্ছে…"));
            }
            Fetch f = fetch;
            new Thread(() -> {
                try {
                    YouTube.Page pg = f.get(token);
                    ui.post(() -> { if (id == job) show(pg, token); });
                } catch (YouTube.ApiError e) {
                    ui.post(() -> { if (id == job) fail(e.getMessage(), token); });
                } catch (Exception e) {
                    ui.post(() -> { if (id == job) fail(L.s("Check your internet connection and try again.", "ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।"), token); });
                }
            }).start();
        }

        private void show(YouTube.Page pg, String token) {
            List<Track> l = new ArrayList<>(adapter.items);
            l.addAll(pg.tracks);
            adapter.set(l);
            next = pg.next;
            more.setText(L.s("Show more", "আরও দেখান"));
            more.setVisibility(next.isEmpty() ? View.GONE : View.VISIBLE);
            loaded.run();
            if (all && !next.isEmpty() && l.size() < 300) run(next);
            if (token.isEmpty() && head == null) {
                view.removeAllViews();
                view.addView(l.isEmpty() ? Ui.empty(a, R.drawable.ic_search, L.s("Nothing found", "কিছু পাওয়া যায়নি"),
                        L.s("Try different words.", "অন্য শব্দ দিয়ে খুঁজে দেখুন।"), null, null) : list);
            }
        }

        private void fail(String msg, String token) {
            if (!token.isEmpty() || head != null) {
                more.setText(L.s("Try again", "আবার চেষ্টা করুন"));
                a.toast(msg);
                return;
            }
            view.removeAllViews();
            view.addView(Ui.empty(a, R.drawable.ic_trending, L.s("Couldn't load right now", "এখন আনা যাচ্ছে না"), msg,
                    L.s("Try again", "আবার চেষ্টা করুন"), () -> run("")));
        }
    }
}
