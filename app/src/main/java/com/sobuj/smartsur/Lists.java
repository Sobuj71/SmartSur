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
import android.widget.ProgressBar;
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
        l.setPadding(0, Ui.dp(6), 0, Ui.dp(12));
        l.setFastScrollEnabled(false);
        return l;
    }

    /** ফোনের গান: চৌকো ছবি। YouTube: চওড়া ছবি ও সময়। */
    static final class Tracks extends BaseAdapter {
        final List<Track> items = new ArrayList<>();
        private final MainActivity a;
        private final String playlist;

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
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return items.get(i).online() ? 1 : 0; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            Track t = items.get(i);
            Row r;
            if (v == null) {
                r = new Row(a, t.online());
                v = r.root;
                v.setTag(r);
            } else {
                r = (Row) v.getTag();
            }
            boolean cur = a.isCurrent(t);
            Art.into(r.art, t, t.online() ? 320 : 160);
            r.title.setText(t.title);
            r.title.setTextColor(cur ? Ui.ACCENT : Ui.TEXT);
            if (t.online()) {
                r.sub.setText(t.stats.isEmpty() ? t.artist : t.artist + "\n" + t.stats);
                r.time.setText(Ui.time(t.duration));
                r.time.setVisibility(t.duration > 0 ? View.VISIBLE : View.GONE);
            } else {
                r.sub.setText(t.line());
            }
            Ui.card(v, cur);
            v.setOnClickListener(x -> a.playFrom(items, i, false));
            v.setOnLongClickListener(x -> { a.trackMenu(t, playlist); return true; });
            r.more.setOnClickListener(x -> a.trackMenu(t, playlist));
            return v;
        }
    }

    static final class Row {
        final LinearLayout root;
        final ImageView art, more;
        final TextView title, sub, time;

        Row(MainActivity a, boolean wide) {
            root = Ui.row(a);
            root.setPadding(Ui.dp(22), Ui.dp(13), Ui.dp(14), Ui.dp(13));
            FrameLayout box = new FrameLayout(a);
            Ui.clip(box, 12);
            box.setBackgroundColor(Ui.SURFACE);
            art = new ImageView(a);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            box.addView(art, Ui.fill());
            time = Ui.text(a, "", 12, 0xFFFFFFFF, true);
            time.setPadding(Ui.dp(6), Ui.dp(2), Ui.dp(6), Ui.dp(2));
            time.setBackground(Ui.round(0xCC101010, 5));
            time.setVisibility(View.GONE);
            FrameLayout.LayoutParams tp = Ui.frame(-2, -2, Gravity.BOTTOM | Gravity.END);
            tp.setMargins(0, 0, Ui.dp(5), Ui.dp(5));
            box.addView(time, tp);
            root.addView(box, Ui.lp(Ui.dp(wide ? 136 : 52), Ui.dp(wide ? 77 : 52)));
            LinearLayout c = Ui.col(a);
            title = Ui.text(a, "", wide ? 15 : 16, Ui.TEXT, true);
            title.setMaxLines(2);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            sub = Ui.text(a, "", 13, Ui.SUB, false);
            sub.setMaxLines(wide ? 2 : 1);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            c.addView(title);
            c.addView(sub, Ui.lp(-1, -2, 0, 3, 0, 0));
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
                r.sub.setText(t.artist);
                r.time.setText(t.radio() ? L.s("Live", "লাইভ") : t.duration > 0 ? Ui.time(t.duration) : "");
                Art.into(r.art, t, 160);
                r.bars.setVisibility(cur ? View.VISIBLE : View.GONE);
                Ui.card(r.root, cur || i == drag);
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
        final TextView title, sub, time;

        QRow(MainActivity a) {
            root = Ui.row(a);
            root.setTag(this);
            root.setPadding(Ui.dp(20), Ui.dp(11), Ui.dp(16), Ui.dp(11));
            FrameLayout f = new FrameLayout(a);
            Ui.clip(f, 10);
            art = new ImageView(a);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(art, Ui.fill());
            bars = Ui.icon(a, R.drawable.ic_bars, 0xFFFFFFFF, null, null);
            bars.setBackgroundColor(0x8C000000);
            bars.setPadding(Ui.dp(11), Ui.dp(11), Ui.dp(11), Ui.dp(11));
            f.addView(bars, Ui.fill());
            root.addView(f, Ui.lp(Ui.dp(44), Ui.dp(44)));
            LinearLayout c = Ui.col(a);
            title = Ui.oneLine(Ui.text(a, "", 15, Ui.TEXT, true));
            sub = Ui.oneLine(Ui.text(a, "", 13, Ui.SUB, false));
            c.addView(title);
            c.addView(sub, Ui.lp(-1, -2, 0, 2, 0, 0));
            LinearLayout.LayoutParams p = Ui.grow();
            p.setMarginStart(Ui.dp(12));
            root.addView(c, p);
            time = Ui.text(a, "", 13, Ui.SUB, false);
            root.addView(time, Ui.lp(-2, -2, 8, 0, 0, 0));
            remove = Ui.icon(a, R.drawable.ic_close, Ui.SUB, L.s("Remove from queue", "queue থেকে সরান"), x -> { });
            remove.setPadding(Ui.dp(11), Ui.dp(12), Ui.dp(11), Ui.dp(12));
            root.addView(remove, Ui.lp(Ui.dp(40), Ui.dp(42)));
            handle = Ui.icon(a, R.drawable.ic_drag, Ui.SUB, null, null);
            handle.setPadding(Ui.dp(8), Ui.dp(9), Ui.dp(8), Ui.dp(9));
            root.addView(handle, Ui.lp(Ui.dp(40), Ui.dp(42)));
        }
    }

    // ---------- YouTube প্লেলিস্ট ----------

    /** স্তূপ করা ছবির মতো প্লেলিস্ট সারি। */
    static View playlistRow(MainActivity a, YouTube.Playlist p) {
        LinearLayout r = Ui.row(a);
        r.setPadding(Ui.dp(22), Ui.dp(10), Ui.dp(22), Ui.dp(14));
        Ui.card(r, false);
        FrameLayout f = new FrameLayout(a);
        for (int i = 2; i > 0; i--) {
            View back = new View(a);
            back.setBackground(Ui.round(Ui.alpha(Ui.SUB, i == 2 ? 60 : 110), 9));
            FrameLayout.LayoutParams bp = Ui.frame(-1, Ui.dp(40), Gravity.TOP);
            bp.setMargins(Ui.dp(7 * i), Ui.dp(8 - 4 * i), Ui.dp(7 * i), 0);
            f.addView(back, bp);
        }
        FrameLayout box = new FrameLayout(a);
        Ui.clip(box, 9);
        box.setBackgroundColor(Ui.SURFACE);
        ImageView art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Art.into(art, new Track(p.id, p.title, p.channel, p.thumb, 0, ""), 320);
        box.addView(art, Ui.fill());
        if (p.count > 0) {
            TextView n = Ui.text(a, Ui.bn(p.count) + L.s("", "টি"), 12, 0xFFFFFFFF, true);
            n.setPadding(Ui.dp(7), Ui.dp(2), Ui.dp(7), Ui.dp(2));
            n.setBackground(Ui.round(0xCC101010, 5));
            FrameLayout.LayoutParams np = Ui.frame(-2, -2, Gravity.BOTTOM | Gravity.END);
            np.setMargins(0, 0, Ui.dp(5), Ui.dp(5));
            box.addView(n, np);
        }
        FrameLayout.LayoutParams xp = Ui.frame(-1, -1, Gravity.TOP);
        xp.topMargin = Ui.dp(8);
        f.addView(box, xp);
        r.addView(f, Ui.lp(Ui.dp(136), Ui.dp(85)));
        LinearLayout c = Ui.col(a);
        TextView t = Ui.text(a, p.title, 15, Ui.TEXT, true);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(t);
        c.addView(Ui.oneLine(Ui.text(a, p.channel, 13, Ui.SUB, false)), Ui.lp(-1, -2, 0, 3, 0, 0));
        LinearLayout.LayoutParams cp = Ui.grow();
        cp.setMarginStart(Ui.dp(14));
        r.addView(c, cp);
        r.setOnClickListener(v -> a.openYtPlaylist(p));
        return r;
    }

    /** খোঁজা প্লেলিস্টগুলো box-এ বসায়; প্রথমে first-টি, বাকিটা বোতামে। */
    static void playlists(MainActivity a, LinearLayout box, String q, int first) {
        playlists(a, box, () -> YouTube.playlists(a, q), first, L.s("No playlists found", "এই নামে প্লেলিস্ট পাওয়া যায়নি"));
    }

    static void playlists(MainActivity a, LinearLayout box, java.util.concurrent.Callable<List<YouTube.Playlist>> src,
                          int first, String none) {
        box.removeAllViews();
        ProgressBar p = new ProgressBar(a);
        p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
        LinearLayout.LayoutParams pp = Ui.lp(Ui.dp(36), Ui.dp(36), 0, 24, 0, 24);
        pp.gravity = Gravity.CENTER_HORIZONTAL;
        box.addView(p, pp);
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
            list = list(a);
            more = Ui.pill(a, L.s("Show more", "আরও দেখান"), false, v -> run(next));
            LinearLayout foot = Ui.col(a);
            foot.addView(more, Ui.lp(-1, -2, 16, 10, 16, 10));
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
                ProgressBar p = new ProgressBar(a);
                p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
                view.addView(p, Ui.frame(Ui.dp(44), Ui.dp(44), Gravity.CENTER));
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
