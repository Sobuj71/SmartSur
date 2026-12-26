package com.sobuj.smartsur;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.media.AudioManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.List;
import java.util.Random;

/** পুরো পর্দার player: কাচের বোতাম, ছবির রঙের আভা, ঢেউ, শব্দের মাত্রা ও "এরপর" প্যানেল। */
final class NowPlaying {

    final FrameLayout view;
    private final MainActivity a;
    private final ImageView art, glow, heart, play, shuffle, repeat, sleep, thumb;
    private final TextView title, artist, now, total, speed, count, songTab, lyricTab, thumbTitle, thumbSub, words;
    private final LinearLayout seg, compact, panel;
    private final ScrollView wordsBox;
    private final SeekBar seek, volume;
    private final Lists.QueueList list;
    private final Wave wave;
    private final AudioManager audio;
    private boolean open = false, dragging = false, queueOpen = false, lyricsOn = false;
    private String shown = "", wordsOf = "";

    NowPlaying(MainActivity a) {
        this.a = a;
        audio = a.getSystemService(AudioManager.class);
        android.util.DisplayMetrics dm = a.getResources().getDisplayMetrics();
        boolean tall = dm.heightPixels / dm.density >= 700;
        view = new FrameLayout(a);
        view.setBackground(new Ui.Backdrop(view));
        view.setClickable(true);
        view.setVisibility(View.GONE);
        LinearLayout page = Ui.col(a);
        view.addView(page, Ui.fill());

        // উপরের বার
        LinearLayout bar = Ui.row(a);
        bar.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(6));
        bar.addView(Ui.circle(a, R.drawable.ic_down, L.s("Minimize", "নামান"), v -> { if (queueOpen) queue(false); else close(); }), sq(44));
        FrameLayout mid = new FrameLayout(a);
        seg = Ui.row(a);
        seg.setBackground(Ui.glass(22, false));
        seg.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(3));
        songTab = tab(L.s("Song", "গান"), v -> lyrics(false));
        lyricTab = tab(L.s("Lyrics", "গানের কথা"), v -> lyrics(true));
        seg.addView(songTab, Ui.lp(-2, -1));
        seg.addView(lyricTab, Ui.lp(-2, -1));
        mid.addView(seg, Ui.frame(-2, Ui.dp(40), Gravity.CENTER));
        compact = Ui.row(a);
        thumb = new ImageView(a);
        thumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clip(thumb, 8);
        compact.addView(thumb, sq(42));
        LinearLayout ct = Ui.col(a);
        thumbTitle = Ui.oneLine(Ui.text(a, "", 15, Ui.TEXT, true));
        thumbSub = Ui.oneLine(Ui.text(a, "", 12, Ui.SUB, false));
        ct.addView(thumbTitle);
        ct.addView(thumbSub);
        LinearLayout.LayoutParams cp = Ui.grow();
        cp.setMarginStart(Ui.dp(10));
        compact.addView(ct, cp);
        compact.setVisibility(View.GONE);
        mid.addView(compact, Ui.frame(-1, -2, Gravity.CENTER));
        LinearLayout.LayoutParams mp = Ui.grow();
        mp.setMargins(Ui.dp(10), 0, Ui.dp(10), 0);
        bar.addView(mid, mp);
        bar.addView(Ui.circle(a, R.drawable.ic_cast, L.s("Cast", "টিভিতে দেখান"), v -> system(Settings.ACTION_CAST_SETTINGS)), sq(44));
        bar.addView(Ui.circle(a, R.drawable.ic_more, L.s("More", "আরও"), v -> Dialogs.player(a)), Ui.lp(Ui.dp(44), Ui.dp(44), 8, 0, 0, 0));
        page.addView(bar);

        // ছবি, পেছনে তারই রঙের আভা; গানের কথাও এখানেই
        FrameLayout hero = new FrameLayout(a);
        glow = new ImageView(a);
        glow.setScaleType(ImageView.ScaleType.FIT_XY);
        hero.addView(glow, Ui.fill());
        art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clip(art, 24);
        art.setElevation(Ui.dp(10));
        hero.addView(art, Ui.frame(0, 0, Gravity.CENTER));
        hero.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int s = Math.min((r - l) * 74 / 100, (b - t) - Ui.dp(28));
            if (s > 0 && art.getLayoutParams().width != s) {
                art.getLayoutParams().width = s;
                art.getLayoutParams().height = s;
                art.post(art::requestLayout);
            }
        });
        wordsBox = new ScrollView(a);
        wordsBox.setBackground(Ui.glass(22, true));
        words = Ui.text(a, "", 18, Ui.TEXT, true);
        words.setLineSpacing(Ui.dp(6), 1f);
        words.setPadding(Ui.dp(20), Ui.dp(18), Ui.dp(20), Ui.dp(18));
        wordsBox.addView(words);
        wordsBox.setVisibility(View.GONE);
        FrameLayout.LayoutParams wp = Ui.frame(-1, -1, Gravity.CENTER);
        wp.setMargins(Ui.dp(20), Ui.dp(12), Ui.dp(20), Ui.dp(12));
        hero.addView(wordsBox, wp);
        page.addView(hero, new LinearLayout.LayoutParams(-1, 0, 1f));
        swipeDown(hero, this::close, view);

        // নাম ও পছন্দ
        LinearLayout nr = Ui.row(a);
        nr.setPadding(Ui.dp(22), Ui.dp(4), Ui.dp(20), Ui.dp(8));
        LinearLayout names = Ui.col(a);
        title = Ui.oneLine(Ui.text(a, "", 21, Ui.TEXT, true));
        title.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        title.setMarqueeRepeatLimit(-1);
        title.setSelected(true);
        artist = Ui.oneLine(Ui.text(a, "", 14, Ui.SUB, false));
        names.addView(title, Ui.lp(-1, -2));
        names.addView(artist, Ui.lp(-1, -2, 0, 3, 0, 0));
        nr.addView(names, Ui.grow());
        heart = Ui.circle(a, R.drawable.ic_heart_off, L.s("Favorite", "পছন্দ"), v -> {
            Track t = a.current();
            if (t != null) a.toggleFav(t);
        });
        nr.addView(heart, Ui.lp(Ui.dp(46), Ui.dp(46), 12, 0, 0, 0));
        page.addView(nr);

        // ছোট বোতামের সারি
        LinearLayout acts = Ui.row(a);
        acts.setPadding(Ui.dp(18), 0, Ui.dp(18), Ui.dp(8));
        acts.addView(Ui.capsule(a, R.drawable.ic_playlist_add, L.s("Add to playlist", "প্লেলিস্টে যোগ"), v -> { if (a.current() != null) Dialogs.addTo(a, a.current()); }), act());
        acts.addView(Ui.capsule(a, R.drawable.ic_share, L.s("Share", "শেয়ার"), v -> { if (a.current() != null) Dialogs.share(a, a.current()); }), act());
        sleep = Ui.capsule(a, R.drawable.ic_sleep, "Sleep timer", v -> Dialogs.sleep(a));
        acts.addView(sleep, act());
        acts.addView(Ui.capsule(a, R.drawable.ic_eq, L.s("Equalizer", "ইকুয়ালাইজার"), v -> Dialogs.equalizer(a)), act());
        speed = Ui.text(a, "1×", 14, Ui.TEXT, true);
        speed.setGravity(Gravity.CENTER);
        speed.setBackground(Ui.ripple(Ui.glass(20, false), 20));
        speed.setContentDescription(L.s("Speed & pitch", "গতি ও পিচ"));
        speed.setOnClickListener(v -> {
            if (a.service != null && a.service.live()) a.toast(L.s("Speed can't be changed for live radio", "লাইভ রেডিওর গতি বদলানো যায় না"));
            else Dialogs.speed(a);
        });
        acts.addView(speed, act());
        page.addView(acts);

        // ঢেউ ও সময়
        wave = new Wave(a);
        wave.setVisibility(tall ? View.VISIBLE : View.GONE);
        page.addView(wave, Ui.lp(-1, Ui.dp(58), 22, 0, 22, 0));
        seek = new SeekBar(a);
        Ui.style(seek);
        seek.setPadding(Ui.dp(22), Ui.dp(8), Ui.dp(22), Ui.dp(4));
        page.addView(seek, Ui.lp(-1, -2));
        LinearLayout times = Ui.row(a);
        times.setPadding(Ui.dp(22), 0, Ui.dp(22), 0);
        now = Ui.text(a, "0:00", 12, Ui.SUB, false);
        total = Ui.text(a, "0:00", 12, Ui.SUB, false);
        times.addView(now, Ui.grow());
        times.addView(total);
        page.addView(times);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) {
                if (user) now.setText(Ui.time(v));
                wave.set(v / (float) Math.max(1, b.getMax()));
            }
            @Override public void onStartTrackingTouch(SeekBar b) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar b) {
                dragging = false;
                with(s -> s.seekTo(b.getProgress()));
            }
        });
        wave.setOnTouchListener((w, e) -> {
            if (!seek.isEnabled()) return false;
            int at = (int) (Math.max(0, Math.min(1, e.getX() / w.getWidth())) * seek.getMax());
            dragging = e.getAction() != MotionEvent.ACTION_UP && e.getAction() != MotionEvent.ACTION_CANCEL;
            if (e.getAction() != MotionEvent.ACTION_CANCEL) {
                seek.setProgress(at);
                now.setText(Ui.time(at));
            }
            if (e.getAction() == MotionEvent.ACTION_UP) with(s -> s.seekTo(at));
            return true;
        });

        // চালানোর বোতাম
        LinearLayout ctl = Ui.row(a);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(Ui.dp(12), Ui.dp(2), Ui.dp(12), Ui.dp(2));
        shuffle = Ui.icon(a, R.drawable.ic_shuffle, Ui.SUB, L.s("Shuffle", "এলোমেলো"), v -> with(PlayerService::toggleShuffle));
        repeat = Ui.icon(a, R.drawable.ic_repeat, Ui.SUB, L.s("Repeat", "বারবার"), v -> with(PlayerService::cycleRepeat));
        play = Ui.playButton(a, L.s("Play or pause", "চালান বা থামান"), v -> with(PlayerService::toggle));
        ctl.addView(shuffle, cell());
        ctl.addView(Ui.icon(a, R.drawable.ic_prev, Ui.TEXT, L.s("Previous track", "আগের গান"), v -> with(PlayerService::prev)), cell());
        ctl.addView(Ui.icon(a, R.drawable.ic_back10, Ui.TEXT, L.s("Back 10 seconds", "১০ সেকেন্ড পেছনে"), v -> with(s -> s.skip(-10000))), cell());
        ctl.addView(play, sq(92));
        ctl.addView(Ui.icon(a, R.drawable.ic_fwd10, Ui.TEXT, L.s("Forward 10 seconds", "১০ সেকেন্ড সামনে"), v -> with(s -> s.skip(10000))), cell());
        ctl.addView(Ui.icon(a, R.drawable.ic_next, Ui.TEXT, L.s("Next track", "পরের গান"), v -> with(PlayerService::next)), cell());
        ctl.addView(repeat, cell());
        page.addView(ctl);

        // শব্দের মাত্রা ও headphone
        LinearLayout vol = Ui.row(a);
        vol.setPadding(Ui.dp(14), 0, Ui.dp(18), 0);
        vol.addView(Ui.icon(a, R.drawable.ic_vol_low, Ui.SUB, null, null), sq(44));
        volume = Ui.slider(a, audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0,
                i -> audio.setStreamVolume(AudioManager.STREAM_MUSIC, i, 0));
        volume.setContentDescription(L.s("Volume", "শব্দের মাত্রা"));
        volume.setProgressTintList(android.content.res.ColorStateList.valueOf(Ui.SUB));
        volume.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.light ? Ui.SUB : 0xFFC9D3E3));
        vol.addView(volume, Ui.grow());
        vol.addView(Ui.icon(a, R.drawable.ic_vol, Ui.SUB, null, null), sq(44));
        vol.addView(Ui.circle(a, R.drawable.ic_headphones, L.s("Bluetooth & headphones", "Bluetooth ও headphone"), v -> system(Settings.ACTION_BLUETOOTH_SETTINGS)), sq(44));
        vol.setVisibility(tall ? View.VISIBLE : View.GONE);
        page.addView(vol);

        // "এরপর" বোতাম
        LinearLayout up = Ui.row(a);
        up.setGravity(Gravity.CENTER);
        up.setBackground(Ui.ripple(Ui.glass(22, false), 22));
        up.setPadding(Ui.dp(10), 0, Ui.dp(20), 0);
        up.addView(Ui.icon(a, R.drawable.ic_playlist, Ui.TEXT, null, null), sq(44));
        up.addView(Ui.text(a, L.s("Up Next / Queue", "এরপর যা বাজবে"), 15, Ui.TEXT, true));
        up.setContentDescription(L.s("Open queue", "তালিকা খুলুন"));
        up.setOnClickListener(v -> queue(true));
        LinearLayout.LayoutParams upp = Ui.lp(-2, Ui.dp(44), 0, 8, 0, 14);
        upp.gravity = Gravity.CENTER_HORIZONTAL;
        page.addView(up, upp);

        // নিচ থেকে ওঠা প্যানেল
        panel = Ui.col(a);
        panel.setBackground(Ui.sheet());
        panel.setClickable(true);
        panel.setElevation(Ui.dp(16));
        LinearLayout ph = Ui.col(a);
        View grab = new View(a);
        grab.setBackground(Ui.round(Ui.alpha(Ui.TEXT, 70), 2));
        LinearLayout.LayoutParams gp = Ui.lp(Ui.dp(40), Ui.dp(4), 0, 10, 0, 0);
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        ph.addView(grab, gp);
        LinearLayout hr = Ui.row(a);
        hr.setPadding(Ui.dp(20), Ui.dp(12), Ui.dp(12), Ui.dp(8));
        hr.addView(Ui.text(a, L.s("Up Next", "এরপর"), 18, Ui.TEXT, true));
        count = Ui.text(a, "", 16, Ui.SUB, false);
        hr.addView(count, Ui.lp(-2, -2, 8, 0, 0, 0));
        ph.addView(hr);
        panel.addView(ph);
        swipeDown(ph, () -> queue(false), panel);
        list = new Lists.QueueList(a) {
            @Override List<Track> q() { return a.service == null ? java.util.Collections.emptyList() : a.service.queue(); }
            @Override int cur() { return a.service.index(); }
            @Override void pick(int i) { if (i == cur()) a.service.toggle(); else a.service.play(i); }
            @Override void move(int from, int to) { a.service.move(from, to); }
            @Override void remove(int i) { a.service.removeAt(i); }
        };
        panel.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        panel.setVisibility(View.GONE);
        view.addView(panel, Ui.frame(-1, dm.heightPixels * 60 / 100, Gravity.BOTTOM));
        lyrics(false);
    }

    private interface Act { void on(PlayerService s); }
    private void with(Act x) { if (a.service != null) x.on(a.service); }
    private static LinearLayout.LayoutParams sq(int d) { return Ui.lp(Ui.dp(d), Ui.dp(d)); }
    private static LinearLayout.LayoutParams cell() { return new LinearLayout.LayoutParams(0, Ui.dp(54), 1f); }
    private static LinearLayout.LayoutParams act() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(42), 1f);
        p.setMargins(Ui.dp(4), 0, Ui.dp(4), 0);
        return p;
    }

    private TextView tab(String s, View.OnClickListener l) {
        TextView t = Ui.text(a, s, 14, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setSingleLine(true);
        t.setPadding(Ui.dp(14), 0, Ui.dp(14), 0);
        t.setOnClickListener(l);
        return t;
    }

    private void system(String action) {
        try {
            a.startActivity(new Intent(action));
        } catch (ActivityNotFoundException | SecurityException e) {
            a.toast(L.s("This phone doesn't have that screen", "এই ফোনে এই সুবিধা নেই"));
        }
    }

    // ---------- গানের কথা ----------

    private void lyrics(boolean on) {
        lyricsOn = on;
        for (TextView t : new TextView[]{songTab, lyricTab}) {
            boolean me = (t == lyricTab) == on;
            t.setSelected(me);
            t.setTextColor(me ? Ui.TEXT : Ui.SUB);
            t.setBackground(Ui.ripple(me ? Ui.glass(19, true) : null, 19));
        }
        art.setVisibility(on ? View.INVISIBLE : View.VISIBLE);
        wordsBox.setVisibility(on ? View.VISIBLE : View.GONE);
        Track t = a.current();
        if (!on || t == null || wordsOf.equals(t.key())) return;
        String k = t.key();
        wordsOf = k;
        words.setText(L.s("Loading…", "আনা হচ্ছে…"));
        Context app = a.getApplicationContext();
        new Thread(() -> {
            String s = Lyrics.read(app, t.uri);
            a.runOnUiThread(() -> {
                if (!wordsOf.equals(k)) return;
                words.setTextColor(s.isEmpty() ? Ui.SUB : Ui.TEXT);
                words.setText(s.isEmpty() ? L.s("This song's file has no lyrics in it.", "এই গানের ফাইলে গানের কথা রাখা নেই।") : s);
                wordsBox.scrollTo(0, 0);
            });
        }).start();
    }

    // ---------- খোলা ও বন্ধ ----------

    private void queue(boolean on) {
        if (queueOpen == on) return;
        queueOpen = on;
        seg.setVisibility(on ? View.GONE : View.VISIBLE);
        compact.setVisibility(on ? View.VISIBLE : View.GONE);
        int h = panel.getLayoutParams().height;
        if (on) {
            list.changed();
            list.setSelection(Math.max(0, a.service.index() - 1));
            panel.setVisibility(View.VISIBLE);
            panel.setTranslationY(h);
            panel.animate().translationY(0).setDuration(240).setInterpolator(new DecelerateInterpolator()).withEndAction(null).start();
        } else {
            panel.animate().translationY(h).setDuration(190)
                    .withEndAction(() -> { if (!queueOpen) panel.setVisibility(View.GONE); }).start();
        }
    }

    boolean isOpen() { return open; }

    /** Back চাপলে আগে তালিকা নামে, তারপর player। */
    void back() { if (queueOpen) queue(false); else close(); }

    void open() {
        if (open || a.current() == null) return;
        open = true;
        refresh();
        tick();
        view.setVisibility(View.VISIBLE);
        view.setTranslationY(a.root.getHeight());
        view.animate().translationY(0).setDuration(240).setInterpolator(new DecelerateInterpolator()).withEndAction(null).start();
    }

    void close() {
        if (!open) return;
        open = false;
        queue(false);
        view.animate().translationY(a.root.getHeight()).setDuration(200)
                .withEndAction(() -> { if (!open) view.setVisibility(View.GONE); }).start();
    }

    /** ধরে নিচে টানলে target নামে। */
    private static void swipeDown(View v, Runnable done, View target) {
        float[] y = new float[1];
        v.setOnTouchListener((w, e) -> {
            float dy = e.getRawY() - y[0];
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                y[0] = e.getRawY();
            } else if (e.getAction() == MotionEvent.ACTION_MOVE) {
                target.setTranslationY(Math.max(0, dy));
            } else {
                if (dy > Ui.dp(90)) done.run();
                else target.animate().translationY(0).setDuration(150).withEndAction(null).start();
            }
            return true;
        });
    }

    // ---------- দেখানো ----------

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
            artist.setText(t.album.isEmpty() || t.album.equals(t.artist) || t.radio() ? t.artist : t.artist + " · " + t.album);
            thumbTitle.setText(t.title);
            thumbSub.setText(t.artist);
            wave.song(t.key());
            lyricTab.setVisibility(t.radio() ? View.GONE : View.VISIBLE);
            songTab.setText(t.radio() ? L.s("Live radio", "লাইভ রেডিও") : L.s("Song", "গান"));
            lyrics(lyricsOn && !t.radio());
            Art.load(a, t, 512, b -> {
                if (!shown.equals(t.key())) return;
                art.setImageBitmap(b);
                thumb.setImageBitmap(b);
                glow.setImageBitmap(Art.glow(b));
            });
        }
        boolean fav = Store.isFav(a, t.key());
        Ui.tint(heart, fav ? R.drawable.ic_heart : R.drawable.ic_heart_off, fav ? Ui.HEART : Ui.TEXT);
        Ui.tint(play, s.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play, Ui.TEXT);
        int r = s.getRepeat();
        Ui.tint(repeat, r == PlayerService.REPEAT_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat,
                r == PlayerService.REPEAT_OFF ? Ui.SUB : Ui.ACCENT);
        Ui.tint(shuffle, R.drawable.ic_shuffle, s.isShuffle() ? Ui.ACCENT : Ui.SUB);
        count.setText(Ui.bn("(" + (s.index() + 1) + " / " + s.queue().size() + ")"));
        Ui.tint(sleep, R.drawable.ic_sleep, s.sleepAt() > 0 || s.sleepAtEnd() ? Ui.ACCENT : Ui.TEXT);
        float sp = s.speed();
        speed.setText(Ui.times(sp));
        speed.setTextColor(sp == 1f ? Ui.TEXT : Ui.ACCENT);
        if (open) list.changed();
    }

    void tick() {
        PlayerService s = a.service;
        if (!open || s == null || dragging) return;
        volumeChanged();
        seek.setEnabled(!s.live());
        if (s.live()) {
            seek.setProgress(0);
            wave.set(s.isPlaying() && !s.loading() ? 1 : 0);
            now.setText(s.loading() ? L.s("Connecting…", "সংযোগ হচ্ছে…") : s.isPlaying() ? L.s("Live now", "লাইভ চলছে") : L.s("Paused", "থামানো"));
            total.setText(L.s("Live", "লাইভ"));
            return;
        }
        seek.setMax(Math.max(1, s.getDuration()));
        seek.setProgress(s.getPosition());
        wave.set(s.getPosition() / (float) Math.max(1, s.getDuration()));
        now.setText(Ui.time(s.getPosition()));
        total.setText(Ui.time(s.getDuration()));
    }

    /** ফোনের পাশের বোতামে শব্দ বাড়ালে-কমালে slider-ও সরে। */
    void volumeChanged() {
        if (!volume.isPressed()) volume.setProgress(audio.getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    /** গানভেদে আলাদা আকারের ঢেউ; যতটুকু বেজেছে ততটুকু রঙিন। আকারটা সাজানো, আসল শব্দ মাপা নয়। */
    private static final class Wave extends View {
        private static final int N = 58;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float[] h = new float[N];
        private float part = 0;

        Wave(Context c) {
            super(c);
            song("");
        }

        void song(String key) {
            Random rnd = new Random(key.hashCode());
            float a = 5 + rnd.nextFloat() * 5, b = rnd.nextFloat() * 6;
            for (int i = 0; i < N; i++) {
                float x = i / (float) (N - 1);
                float swell = (float) Math.abs(Math.sin(x * a + b));
                float edge = Math.min(1, Math.min(x, 1 - x) * 9 + .15f);
                h[i] = Math.max(.07f, (.2f + .8f * swell) * edge * (.45f + .55f * rnd.nextFloat()));
            }
            invalidate();
        }

        void set(float v) {
            if (v == part) return;
            part = v;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas c) {
            float step = getWidth() / (float) N, w = step * .42f, mid = getHeight() / 2f;
            for (int i = 0; i < N; i++) {
                float x = i * step + (step - w) / 2, half = h[i] * getHeight() * .46f;
                boolean on = part > 0 && (i + .5f) / N <= part;
                if (on) {
                    p.setColor(Ui.alpha(Ui.ACCENT, 46));
                    r.set(x - w * .7f, mid - half - w * .7f, x + w * 1.7f, mid + half + w * .7f);
                    c.drawRoundRect(r, w * 1.2f, w * 1.2f, p);
                }
                p.setColor(on ? Ui.ACCENT : Ui.alpha(Ui.SUB, 105));
                r.set(x, mid - half, x + w, mid + half);
                c.drawRoundRect(r, w / 2, w / 2, p);
            }
        }
    }
}
