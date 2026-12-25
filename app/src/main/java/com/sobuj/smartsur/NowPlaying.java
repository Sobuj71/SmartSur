package com.sobuj.smartsur;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.List;

/** পুরো পর্দার player ও "এরপর" queue। */
final class NowPlaying {

    final LinearLayout view;
    private final MainActivity a;
    private final ImageView art, back, heart, play, shuffle, repeat, sleep;
    private final TextView title, artist, now, total, speed, count;
    private final SeekBar seek;
    private final DragList list;
    private final Queue adapter = new Queue();
    private boolean open = false, dragging = false;
    private String shown = "";

    NowPlaying(MainActivity a) {
        this.a = a;
        view = Ui.col(a);
        view.setBackgroundColor(Ui.BG);
        view.setClickable(true);
        view.setVisibility(View.GONE);

        LinearLayout bar = Ui.row(a);
        bar.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        bar.addView(Ui.icon(a, R.drawable.ic_down, Ui.TEXT, "নামান", v -> close()), sq(48));
        bar.addView(new View(a), Ui.grow());
        sleep = Ui.icon(a, R.drawable.ic_sleep, Ui.TEXT, "Sleep timer", v -> Dialogs.sleep(a));
        bar.addView(sleep, sq(48));
        speed = Ui.text(a, "1×", 14, Ui.TEXT, true);
        speed.setGravity(Gravity.CENTER);
        speed.setBackground(Ui.ripple(Ui.stroke(Ui.SUB, 9), 9));
        speed.setContentDescription("গতি ও পিচ");
        speed.setOnClickListener(v -> Dialogs.speed(a));
        bar.addView(speed, Ui.lp(Ui.dp(58), Ui.dp(32), 6, 0, 6, 0));
        bar.addView(Ui.icon(a, R.drawable.ic_more, Ui.TEXT, "আরও", v -> Dialogs.player(a)), sq(48));
        view.addView(bar);

        FrameLayout hero = new FrameLayout(a);
        back = new ImageView(a);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.addView(back, Ui.fill());
        View shade = new View(a);
        shade.setBackgroundColor(Ui.alpha(Ui.BG, 0x73));
        hero.addView(shade, Ui.fill());
        art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clip(art, 14);
        art.setElevation(Ui.dp(10));
        int h = Math.min(Ui.dp(260), a.getResources().getDisplayMetrics().heightPixels * 28 / 100);
        hero.addView(art, Ui.frame(h - Ui.dp(36), h - Ui.dp(36), Gravity.CENTER));
        view.addView(hero, Ui.lp(-1, h));
        swipeDown(hero);

        LinearLayout names = Ui.row(a);
        names.setPadding(Ui.dp(20), Ui.dp(14), Ui.dp(8), 0);
        LinearLayout nc = Ui.col(a);
        title = Ui.oneLine(Ui.text(a, "", 20, Ui.TEXT, true));
        title.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        title.setMarqueeRepeatLimit(-1);
        title.setSelected(true);
        artist = Ui.oneLine(Ui.text(a, "", 14, Ui.SUB, false));
        nc.addView(title);
        nc.addView(artist, Ui.lp(-1, -2, 0, 3, 0, 0));
        names.addView(nc, Ui.grow());
        heart = Ui.icon(a, R.drawable.ic_heart_off, Ui.SUB, "পছন্দ", v -> {
            Track t = a.current();
            if (t != null) a.toggleFav(t);
        });
        names.addView(heart, sq(48));
        view.addView(names);

        seek = new SeekBar(a);
        Ui.style(seek);
        seek.setPadding(Ui.dp(20), Ui.dp(12), Ui.dp(20), Ui.dp(6));
        view.addView(seek, Ui.lp(-1, -2));
        LinearLayout times = Ui.row(a);
        times.setPadding(Ui.dp(20), 0, Ui.dp(20), 0);
        now = Ui.text(a, "0:00", 12, Ui.SUB, false);
        total = Ui.text(a, "0:00", 12, Ui.SUB, false);
        times.addView(now, Ui.grow());
        times.addView(total);
        view.addView(times);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) {
                if (user) now.setText(Ui.time(v));
            }
            @Override public void onStartTrackingTouch(SeekBar b) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar b) {
                dragging = false;
                if (a.service != null) a.service.seekTo(b.getProgress());
            }
        });

        LinearLayout ctl = Ui.row(a);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(Ui.dp(12), Ui.dp(4), Ui.dp(12), Ui.dp(8));
        ctl.addView(Ui.icon(a, R.drawable.ic_rewind, Ui.TEXT, "১০ সেকেন্ড পেছনে", v -> with(s -> s.skip(-10000))), cell());
        ctl.addView(Ui.icon(a, R.drawable.ic_prev, Ui.TEXT, "আগের গান", v -> with(PlayerService::prev)), cell());
        play = Ui.icon(a, R.drawable.ic_play, Ui.ON_ACCENT, "চালান বা থামান", v -> with(PlayerService::toggle));
        play.setBackground(Ui.ripple(Ui.round(Ui.ACCENT, 32), 32));
        play.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(16));
        play.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ctl.addView(play, Ui.lp(Ui.dp(64), Ui.dp(64), 6, 0, 6, 0));
        ctl.addView(Ui.icon(a, R.drawable.ic_next, Ui.TEXT, "পরের গান", v -> with(PlayerService::next)), cell());
        ctl.addView(Ui.icon(a, R.drawable.ic_forward, Ui.TEXT, "১০ সেকেন্ড সামনে", v -> with(s -> s.skip(10000))), cell());
        view.addView(ctl);

        view.addView(Ui.line(a));
        LinearLayout up = Ui.row(a);
        up.setPadding(Ui.dp(20), 0, Ui.dp(8), 0);
        up.addView(Ui.text(a, "এরপর", 16, Ui.TEXT, true));
        count = Ui.text(a, "", 14, Ui.SUB, false);
        up.addView(count, Ui.lp(-2, -2, 10, 0, 0, 0));
        up.addView(new View(a), Ui.grow());
        repeat = Ui.icon(a, R.drawable.ic_repeat, Ui.SUB, "বারবার", v -> with(PlayerService::cycleRepeat));
        shuffle = Ui.icon(a, R.drawable.ic_shuffle, Ui.SUB, "এলোমেলো", v -> with(PlayerService::toggleShuffle));
        up.addView(repeat, sq(48));
        up.addView(shuffle, sq(48));
        view.addView(up);

        list = new DragList(a);
        list.setAdapter(adapter);
        view.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private interface Act { void on(PlayerService s); }
    private void with(Act x) { if (a.service != null) x.on(a.service); }
    private static LinearLayout.LayoutParams sq(int d) { return Ui.lp(Ui.dp(d), Ui.dp(d)); }
    private static LinearLayout.LayoutParams cell() { return new LinearLayout.LayoutParams(0, Ui.dp(56), 1f); }

    boolean isOpen() { return open; }

    void open() {
        if (open || a.current() == null) return;
        open = true;
        refresh();
        tick();
        list.setSelection(Math.max(0, a.service.index() - 1));
        view.setVisibility(View.VISIBLE);
        view.setTranslationY(a.root.getHeight());
        view.animate().translationY(0).setDuration(240).setInterpolator(new DecelerateInterpolator()).start();
    }

    void close() {
        if (!open) return;
        open = false;
        view.animate().translationY(a.root.getHeight()).setDuration(200)
                .withEndAction(() -> { if (!open) view.setVisibility(View.GONE); }).start();
    }

    /** ছবির অংশ ধরে নিচে টানলে player নামে। */
    private void swipeDown(View v) {
        float[] y = new float[1];
        v.setOnTouchListener((w, e) -> {
            float dy = e.getRawY() - y[0];
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                y[0] = e.getRawY();
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                view.setTranslationY(Math.max(0, dy));
            } else {
                if (dy > Ui.dp(90)) close();
                else view.animate().translationY(0).setDuration(150).start();
            }
            return true;
        });
    }

    void refresh() {
        PlayerService s = a.service;
        Track t = a.current();
        if (s == null || t == null) {
            close();
            return;
        }
        if (!shown.equals(t.key())) {
            shown = t.key();
            title.setText(t.title);
            artist.setText(t.artist);
            Art.load(a, t, 512, b -> {
                if (!shown.equals(t.key())) return;
                art.setImageBitmap(b);
                Bitmap soft = Art.blur(b);
                back.setImageBitmap(soft);
            });
        }
        boolean fav = Store.isFav(a, t.key());
        Ui.tint(heart, fav ? R.drawable.ic_heart : R.drawable.ic_heart_off, fav ? Ui.ACCENT : Ui.SUB);
        Ui.tint(play, s.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play, Ui.ON_ACCENT);
        int r = s.getRepeat();
        Ui.tint(repeat, r == PlayerService.REPEAT_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat,
                r == PlayerService.REPEAT_OFF ? Ui.SUB : Ui.ACCENT);
        Ui.tint(shuffle, R.drawable.ic_shuffle, s.isShuffle() ? Ui.ACCENT : Ui.SUB);
        count.setText(Ui.bn((s.index() + 1) + " / " + s.queue().size()));
        boolean sl = s.sleepAt() > 0 || s.sleepAtEnd();
        Ui.tint(sleep, R.drawable.ic_sleep, sl ? Ui.ACCENT : Ui.TEXT);
        float sp = s.speed();
        speed.setText((sp == (int) sp ? String.valueOf((int) sp) : String.valueOf(sp)) + "×");
        speed.setTextColor(sp == 1f ? Ui.TEXT : Ui.ACCENT);
        if (open) adapter.notifyDataSetChanged();
    }

    void tick() {
        PlayerService s = a.service;
        if (!open || s == null || dragging) return;
        seek.setMax(Math.max(1, s.getDuration()));
        seek.setProgress(s.getPosition());
        now.setText(Ui.time(s.getPosition()));
        total.setText(Ui.time(s.getDuration()));
    }

    // ---------- queue ----------

    private final class Queue extends BaseAdapter {
        private List<Track> q() { return a.service == null ? java.util.Collections.emptyList() : a.service.queue(); }
        @Override public int getCount() { return q().size(); }
        @Override public Object getItem(int i) { return q().get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View v, ViewGroup parent) {
            QRow r;
            if (v == null) {
                r = new QRow();
                v = r.root;
                v.setTag(r);
            } else {
                r = (QRow) v.getTag();
            }
            Track t = q().get(i);
            boolean cur = i == a.service.index();
            Art.into(r.art, t, 160);
            r.title.setText(t.title);
            r.title.setTextColor(cur ? Ui.ACCENT : Ui.TEXT);
            r.sub.setText(Ui.time(t.duration) + " · " + t.artist);
            Ui.tint(r.handle, R.drawable.ic_drag, cur ? Ui.ACCENT : Ui.SUB);
            int base = i == list.drag ? Ui.SURFACE : cur ? Ui.alpha(Ui.ACCENT, 34) : Ui.BG;
            v.setBackground(Ui.ripple(Ui.round(base, 0), 0));
            v.setOnClickListener(x -> { if (cur) a.service.toggle(); else a.service.play(i); });
            r.remove.setVisibility(cur ? View.INVISIBLE : View.VISIBLE);
            r.remove.setOnClickListener(x -> a.service.removeAt(i));
            return v;
        }
    }

    private final class QRow {
        final LinearLayout root = Ui.row(a);
        final ImageView art = new ImageView(a), handle, remove;
        final TextView title, sub;

        QRow() {
            root.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(4), Ui.dp(6));
            handle = Ui.icon(a, R.drawable.ic_drag, Ui.SUB, null, null);
            root.addView(handle, sq(44));
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.clip(art, 7);
            root.addView(art, sq(46));
            LinearLayout c = Ui.col(a);
            title = Ui.oneLine(Ui.text(a, "", 15, Ui.TEXT, true));
            sub = Ui.oneLine(Ui.text(a, "", 13, Ui.SUB, false));
            c.addView(title);
            c.addView(sub, Ui.lp(-1, -2, 0, 2, 0, 0));
            LinearLayout.LayoutParams p = Ui.grow();
            p.setMarginStart(Ui.dp(12));
            root.addView(c, p);
            remove = Ui.icon(a, R.drawable.ic_close, Ui.SUB, "queue থেকে সরান", x -> { });
            remove.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(14), Ui.dp(14));
            root.addView(remove, sq(46));
        }
    }

    /** বাঁ দিকের হাতল ধরে গান উপরে-নিচে সরানো। */
    private final class DragList extends ListView {
        int drag = -1;

        DragList(Context c) {
            super(c);
            setDivider(null);
            setSelector(android.R.color.transparent);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN && e.getX() < Ui.dp(50)) {
                drag = pointToPosition((int) e.getX(), (int) e.getY());
                if (drag >= 0) {
                    adapter.notifyDataSetChanged();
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
                    a.service.move(from, to);
                }
                if (e.getY() < Ui.dp(40)) scrollListBy(-Ui.dp(10));
                else if (e.getY() > getHeight() - Ui.dp(40)) scrollListBy(Ui.dp(10));
            } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                drag = -1;
                adapter.notifyDataSetChanged();
            }
            return true;
        }
    }
}
