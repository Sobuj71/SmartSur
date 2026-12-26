package com.sobuj.smartsur;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.List;

/** YMusic-স্টাইলের পুরো পর্দার player ও "এরপর" queue। */
final class NowPlaying {

    final LinearLayout view;
    private final MainActivity a;
    private final ImageView art, back, heart, play, shuffle, repeat, sleep;
    private final TextView title, artist, now, total, speed, count;
    private final SeekBar seek;
    private final Lists.QueueList list;
    private final WaveView wave;
    private boolean open = false, dragging = false;
    private String shown = "";

    NowPlaying(MainActivity a) {
        this.a = a;
        view = Ui.col(a);
        view.setBackgroundColor(Ui.BG);
        view.setClickable(true);
        view.setVisibility(View.GONE);

        // Top Bar (YMusic style: minimize on left; heart, sleep, pill-button, more on right)
        LinearLayout bar = Ui.row(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(4), Ui.dp(6), Ui.dp(4), Ui.dp(6));
        bar.addView(Ui.icon(a, R.drawable.ic_down, Ui.TEXT, L.s("Minimize", "নামান"), v -> close()), sq(48));
        bar.addView(new View(a), Ui.gap());

        heart = Ui.icon(a, R.drawable.ic_heart_off, Ui.SUB, L.s("Favorite", "পছন্দ"), v -> {
            Track t = a.current();
            if (t != null) a.toggleFav(t);
        });
        bar.addView(heart, sq(44));

        sleep = Ui.icon(a, R.drawable.ic_sleep, Ui.TEXT, "Sleep timer", v -> Dialogs.sleep(a));
        bar.addView(sleep, sq(44));

        speed = Ui.text(a, "1×", 13, Ui.TEXT, true);
        speed.setGravity(Gravity.CENTER);
        speed.setBackground(Ui.ripple(Ui.stroke(Ui.SUB, 16), 16));
        speed.setContentDescription(L.s("Speed & pitch", "গতি ও পিচ"));
        speed.setOnClickListener(v -> {
            if (a.service != null && a.service.live()) a.toast(L.s("Speed can't be changed for live radio", "লাইভ রেডিওর গতি বদলানো যায় না"));
            else Dialogs.speed(a);
        });
        bar.addView(speed, Ui.lp(Ui.dp(56), Ui.dp(30), 6, 0, 6, 0));
        bar.addView(Ui.icon(a, R.drawable.ic_more, Ui.TEXT, L.s("More", "আরও"), v -> Dialogs.player(a)), sq(44));
        view.addView(bar);

        // Hero Area: Blurred BG + Left Square Art + Right Waveform Visualizer
        FrameLayout hero = new FrameLayout(a);
        back = new ImageView(a);
        back.setScaleType(ImageView.ScaleType.CENTER_CROP);
        hero.addView(back, Ui.fill());

        View shade = new View(a);
        shade.setBackgroundColor(Ui.alpha(Ui.BG, 0x88));
        hero.addView(shade, Ui.fill());

        LinearLayout heroRow = Ui.row(a);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroRow.setPadding(Ui.dp(18), Ui.dp(16), Ui.dp(18), Ui.dp(16));

        int artSize = Math.min(Ui.dp(132), a.getResources().getDisplayMetrics().widthPixels * 34 / 100);
        art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clip(art, 12);
        art.setElevation(Ui.dp(8));
        heroRow.addView(art, Ui.lp(artSize, artSize, 0, 0, 16, 0));

        wave = new WaveView(a);
        heroRow.addView(wave, new LinearLayout.LayoutParams(0, Ui.dp(88), 1f));

        hero.addView(heroRow, Ui.fill());
        int h = Math.min(Ui.dp(230), a.getResources().getDisplayMetrics().heightPixels * 26 / 100);
        view.addView(hero, Ui.lp(-1, h));
        swipeDown(hero);

        // Centered Title & Artist (YMusic clean look)
        LinearLayout names = Ui.col(a);
        names.setGravity(Gravity.CENTER_HORIZONTAL);
        names.setPadding(Ui.dp(24), Ui.dp(18), Ui.dp(24), Ui.dp(6));

        title = Ui.oneLine(Ui.text(a, "", 19, Ui.TEXT, true));
        title.setGravity(Gravity.CENTER);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        title.setMarqueeRepeatLimit(-1);
        title.setSelected(true);

        artist = Ui.oneLine(Ui.text(a, "", 14, Ui.SUB, false));
        artist.setGravity(Gravity.CENTER);

        names.addView(title, Ui.lp(-1, -2));
        names.addView(artist, Ui.lp(-1, -2, 0, 4, 0, 0));
        view.addView(names);

        // Seekbar & Time labels
        seek = new SeekBar(a);
        Ui.style(seek);
        seek.setPadding(Ui.dp(20), Ui.dp(12), Ui.dp(20), Ui.dp(4));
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

        // Playback Controls (YMusic large white play/pause circle)
        LinearLayout ctl = Ui.row(a);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(14));
        ctl.addView(Ui.icon(a, R.drawable.ic_rewind, Ui.TEXT, L.s("Back 10 seconds", "১০ সেকেন্ড পেছনে"), v -> with(s -> s.skip(-10000))), cell());
        ctl.addView(Ui.icon(a, R.drawable.ic_prev, Ui.TEXT, L.s("Previous track", "আগের গান"), v -> with(PlayerService::prev)), cell());

        play = Ui.icon(a, R.drawable.ic_play, 0xFF1A1A1A, L.s("Play or pause", "চালান বা থামান"), v -> with(PlayerService::toggle));
        play.setBackground(Ui.ripple(Ui.round(0xFFF2F2F2, 34), 34));
        play.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(18));
        play.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ctl.addView(play, Ui.lp(Ui.dp(68), Ui.dp(68), 8, 0, 8, 0));

        ctl.addView(Ui.icon(a, R.drawable.ic_next, Ui.TEXT, L.s("Next track", "পরের গান"), v -> with(PlayerService::next)), cell());
        ctl.addView(Ui.icon(a, R.drawable.ic_forward, Ui.TEXT, L.s("Forward 10 seconds", "১০ সেকেন্ড সামনে"), v -> with(s -> s.skip(10000))), cell());
        view.addView(ctl);

        // Queue Header
        view.addView(Ui.line(a));
        LinearLayout up = Ui.row(a);
        up.setGravity(Gravity.CENTER_VERTICAL);
        up.setPadding(Ui.dp(20), 0, Ui.dp(8), 0);
        up.addView(Ui.text(a, L.s("Up next", "এরপর"), 15, Ui.TEXT, true));
        count = Ui.text(a, "", 13, Ui.SUB, false);
        up.addView(count, Ui.lp(-2, -2, 10, 0, 0, 0));
        up.addView(new View(a), Ui.gap());
        repeat = Ui.icon(a, R.drawable.ic_repeat, Ui.SUB, L.s("Repeat", "বারবার"), v -> with(PlayerService::cycleRepeat));
        shuffle = Ui.icon(a, R.drawable.ic_shuffle, Ui.SUB, L.s("Shuffle", "এলোমেলো"), v -> with(PlayerService::toggleShuffle));
        up.addView(repeat, sq(46));
        up.addView(shuffle, sq(46));
        view.addView(up);

        // Queue List
        list = new Lists.QueueList(a) {
            @Override List<Track> q() { return a.service == null ? java.util.Collections.emptyList() : a.service.queue(); }
            @Override int cur() { return a.service.index(); }
            @Override void pick(int i) { if (i == cur()) a.service.toggle(); else a.service.play(i); }
            @Override void move(int from, int to) { a.service.move(from, to); }
            @Override void remove(int i) { a.service.removeAt(i); }
        };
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
        wave.setPlaying(false);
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
        Ui.tint(play, s.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play, 0xFF1A1A1A);
        wave.setPlaying(open && s.isPlaying());
        int r = s.getRepeat();
        Ui.tint(repeat, r == PlayerService.REPEAT_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat,
                r == PlayerService.REPEAT_OFF ? Ui.SUB : Ui.ACCENT);
        Ui.tint(shuffle, R.drawable.ic_shuffle, s.isShuffle() ? Ui.ACCENT : Ui.SUB);
        count.setText(Ui.bn((s.index() + 1) + " / " + s.queue().size()));
        boolean sl = s.sleepAt() > 0 || s.sleepAtEnd();
        Ui.tint(sleep, R.drawable.ic_sleep, sl ? Ui.ACCENT : Ui.TEXT);
        float sp = s.speed();
        speed.setText(Ui.times(sp));
        speed.setTextColor(sp == 1f ? Ui.TEXT : Ui.ACCENT);
        if (open) list.changed();
    }

    void tick() {
        PlayerService s = a.service;
        if (!open || s == null || dragging) return;
        wave.setPlaying(s.isPlaying());
        seek.setEnabled(!s.live());
        if (s.live()) {
            seek.setProgress(0);
            now.setText(s.loading() ? L.s("Connecting…", "সংযোগ হচ্ছে…") : s.isPlaying() ? L.s("Live now", "লাইভ চলছে") : L.s("Paused", "থামানো"));
            total.setText(L.s("Live", "লাইভ"));
            return;
        }
        seek.setMax(Math.max(1, s.getDuration()));
        seek.setProgress(s.getPosition());
        now.setText(Ui.time(s.getPosition()));
        total.setText(Ui.time(s.getDuration()));
    }

    /** হালকা অ্যানিমেটেড ওয়েভফর্ম ভিজ্যুয়ালাইজার (YMusic স্টাইল)। */
    private static final class WaveView extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float[] seeds = {0.25f, 0.55f, 0.35f, 0.80f, 0.45f, 0.95f, 0.60f, 0.30f, 0.85f, 0.50f,
                0.70f, 0.40f, 0.90f, 0.32f, 0.68f, 0.48f, 0.78f, 0.28f, 0.58f, 0.36f, 0.44f, 0.22f};
        private boolean playing = false;
        private float phase = 0f;

        WaveView(Context c) {
            super(c);
            p.setColor(0xE6FFFFFF);
        }

        void setPlaying(boolean active) {
            if (playing == active) return;
            playing = active;
            if (playing) postInvalidateOnAnimation();
        }

        @Override
        protected void onDraw(Canvas c) {
            super.onDraw(c);
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            int n = seeds.length;
            float gap = w / (float) n;
            float bw = Math.max(Ui.dp(2), gap * 0.48f);
            float cy = h / 2f;
            float maxH = h * 0.82f;

            for (int i = 0; i < n; i++) {
                float base = seeds[i];
                float wave = playing ? (float) (0.35 + 0.65 * Math.abs(Math.sin(phase + i * 0.55f))) : 0.22f;
                float bh = Math.max(Ui.dp(4), maxH * base * wave);
                float left = i * gap + (gap - bw) / 2f;
                r.set(left, cy - bh / 2f, left + bw, cy + bh / 2f);
                c.drawRoundRect(r, bw / 2f, bw / 2f, p);
            }
            if (playing) {
                phase += 0.14f;
                postInvalidateOnAnimation();
            }
        }
    }
}
