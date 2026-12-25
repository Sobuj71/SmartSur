package com.sobuj.smartsur;

import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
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
                r.sub.setText(Ui.time(t.duration) + " · " + t.artist);
            }
            v.setBackground(Ui.ripple(cur ? Ui.round(Ui.alpha(Ui.ACCENT, 28), 0) : null, 0));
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
            root.setPadding(Ui.dp(16), Ui.dp(wide ? 9 : 7), Ui.dp(4), Ui.dp(wide ? 9 : 7));
            FrameLayout box = new FrameLayout(a);
            Ui.clip(box, 8);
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
            root.addView(box, Ui.lp(Ui.dp(wide ? 148 : 52), Ui.dp(wide ? 84 : 52)));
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
            more = Ui.icon(a, R.drawable.ic_more, Ui.SUB, "আরও অপশন", x -> { });
            root.addView(more, Ui.lp(Ui.dp(44), Ui.dp(48)));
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

        Online(MainActivity a) {
            this.a = a;
            view = new FrameLayout(a);
            adapter = new Tracks(a, null);
            list = list(a);
            more = Ui.pill(a, "আরও দেখান", false, v -> run(next));
            LinearLayout foot = Ui.col(a);
            foot.addView(more, Ui.lp(-1, -2, 16, 10, 16, 10));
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
            if (token.isEmpty()) {
                view.removeAllViews();
                ProgressBar p = new ProgressBar(a);
                p.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT));
                view.addView(p, Ui.frame(Ui.dp(44), Ui.dp(44), Gravity.CENTER));
            } else {
                more.setText("আনা হচ্ছে…");
            }
            Fetch f = fetch;
            new Thread(() -> {
                try {
                    YouTube.Page pg = f.get(token);
                    ui.post(() -> { if (id == job) show(pg, token); });
                } catch (YouTube.ApiError e) {
                    ui.post(() -> { if (id == job) fail(e.getMessage(), token); });
                } catch (Exception e) {
                    ui.post(() -> { if (id == job) fail("ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।", token); });
                }
            }).start();
        }

        private void show(YouTube.Page pg, String token) {
            List<Track> l = new ArrayList<>(adapter.items);
            l.addAll(pg.tracks);
            adapter.set(l);
            next = pg.next;
            more.setText("আরও দেখান");
            more.setVisibility(next.isEmpty() ? View.GONE : View.VISIBLE);
            if (token.isEmpty()) {
                view.removeAllViews();
                view.addView(l.isEmpty() ? Ui.empty(a, R.drawable.ic_search, "কিছু পাওয়া যায়নি",
                        "অন্য শব্দ দিয়ে খুঁজে দেখুন।", null, null) : list);
            }
        }

        private void fail(String msg, String token) {
            if (!token.isEmpty()) {
                more.setText("আরও দেখান");
                a.toast(msg);
                return;
            }
            view.removeAllViews();
            view.addView(Ui.empty(a, R.drawable.ic_trending, "এখন আনা যাচ্ছে না", msg,
                    "আবার চেষ্টা করুন", () -> run("")));
        }
    }
}
