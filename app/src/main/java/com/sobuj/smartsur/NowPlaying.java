package com.sobuj.smartsur;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewOutlineProvider;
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

    private static final int TOP = 66, PEEK = 60;   // তালিকা কত নিচে থামে, বন্ধ থাকলে কতটুকু দেখা যায়

    final FrameLayout view;
    private final FrameLayout hero;
    private final Ui.Tint tint;
    private final GradientDrawable fade = new GradientDrawable();
    private float radius = Ui.dp(24);
    private final MainActivity a;
    private final ImageView art, glow, heart, play, shuffle, repeat, sleep, miniPlay;
    private final TextView title, artist, now, total, speed, count, songTab, lyricTab, thumbTitle, thumbSub, words;
    private final LinearLayout bar, rest, compact, panel, head;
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
        tint = new Ui.Tint(this::tinted);
        view.setBackground(tint);
        view.setClickable(true);
        view.setVisibility(View.GONE);
        LinearLayout page = Ui.col(a);
        page.setPadding(0, 0, 0, Ui.dp(PEEK));
        page.setClipChildren(false);
        page.setClipToPadding(false);
        view.addView(page, Ui.fill());
        rest = Ui.col(a);

        // উপরের বার
        bar = Ui.row(a);
        bar.setTranslationZ(Ui.dp(20));   // ছবি বড় হলেও বোতাম ওপরে থাকে
        bar.setPadding(Ui.dp(14), Ui.dp(10), Ui.dp(14), Ui.dp(6));
        bar.addView(Ui.circle(a, R.drawable.ic_down, L.s("Minimize", "নামান"), v -> close()), sq(44));
        FrameLayout mid = new FrameLayout(a);
        LinearLayout seg = Ui.row(a);
        seg.setBackground(Ui.glass(22, false));
        seg.setPadding(Ui.dp(3), Ui.dp(3), Ui.dp(3), Ui.dp(3));
        songTab = tab(L.s("Song", "গান"), v -> lyrics(false));
        lyricTab = tab(L.s("Lyrics", "গানের কথা"), v -> lyrics(true));
        seg.addView(songTab, Ui.lp(-2, -1));
        seg.addView(lyricTab, Ui.lp(-2, -1));
        mid.addView(seg, Ui.frame(-2, Ui.dp(40), Gravity.CENTER));
        LinearLayout.LayoutParams mp = Ui.grow();
        mp.setMargins(Ui.dp(10), 0, Ui.dp(10), 0);
        bar.addView(mid, mp);
        bar.addView(Ui.circle(a, R.drawable.ic_cast, L.s("Cast", "টিভিতে দেখান"), v -> system(Settings.ACTION_CAST_SETTINGS)), sq(44));
        bar.addView(Ui.circle(a, R.drawable.ic_more, L.s("More", "আরও"), v -> Dialogs.player(a)), Ui.lp(Ui.dp(44), Ui.dp(44), 8, 0, 0, 0));
        page.addView(bar);

        // ছবি, পেছনে তারই রঙের আভা; গানের কথাও এখানেই
        hero = new FrameLayout(a);
        hero.setClipChildren(false);
        glow = new ImageView(a);
        glow.setScaleType(ImageView.ScaleType.FIT_XY);
        hero.addView(glow, Ui.fill());
        art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setClipToOutline(true);
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View w, Outline o) { o.setRoundRect(0, 0, w.getWidth(), w.getHeight(), radius); }
        });
        art.setForeground(fade);
        art.setElevation(Ui.dp(10));
        hero.addView(art, Ui.frame(0, 0, Gravity.CENTER));
        hero.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int s = Math.min((r - l) * 74 / 100, (b - t) - Ui.dp(28));
            if (s > 0 && art.getLayoutParams().width != s) {
                art.getLayoutParams().width = s;
                art.getLayoutParams().height = s;
                art.post(art::requestLayout);
            }
            view.post(this::place);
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
        hero.setOnTouchListener(new Hold(true));
        hero.setOnClickListener(v -> { if (!lyricsOn && listAt == 0) zoomTo(zoom > .5f ? 0 : 1); });
        art.addOnLayoutChangeListener((v, l, t, x, y, ol, ot, or, ob) -> view.post(this::place));
        rest.setPadding(0, 0, 0, Ui.dp(12));
        page.addView(rest, Ui.lp(-1, -2));

        // নাম ও পছন্দ
        LinearLayout nr = Ui.row(a);
        nr.setPadding(Ui.dp(22), Ui.dp(4), Ui.dp(20), Ui.dp(8));
        nr.setOnTouchListener(new Hold(false));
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
        rest.addView(nr);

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
        rest.addView(acts);

        // ঢেউ ও সময়
        wave = new Wave(a);
        wave.setVisibility(tall ? View.VISIBLE : View.GONE);
        rest.addView(wave, Ui.lp(-1, Ui.dp(58), 22, 0, 22, 0));
        seek = new SeekBar(a);
        Ui.style(seek);
        seek.setPadding(Ui.dp(22), Ui.dp(8), Ui.dp(22), Ui.dp(4));
        rest.addView(seek, Ui.lp(-1, -2));
        LinearLayout times = Ui.row(a);
        times.setPadding(Ui.dp(22), 0, Ui.dp(22), 0);
        now = Ui.text(a, "0:00", 12, Ui.SUB, false);
        total = Ui.text(a, "0:00", 12, Ui.SUB, false);
        times.addView(now, Ui.grow());
        times.addView(total);
        rest.addView(times);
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
        rest.addView(ctl);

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
        rest.addView(vol);

        // ওপরের ছোট শিরোনাম, তালিকা পুরো উঠলে দেখা যায়
        compact = Ui.row(a);
        compact.setPadding(Ui.dp(72), 0, Ui.dp(10), 0);
        LinearLayout ct = Ui.col(a);
        thumbTitle = Ui.oneLine(Ui.text(a, "", 16, Ui.TEXT, true));
        thumbSub = Ui.oneLine(Ui.text(a, "", 13, Ui.SUB, false));
        ct.addView(thumbTitle);
        ct.addView(thumbSub);
        compact.addView(ct, Ui.grow());
        miniPlay = Ui.icon(a, R.drawable.ic_play, Ui.TEXT, L.s("Play or pause", "চালান বা থামান"), v -> with(PlayerService::toggle));
        compact.addView(miniPlay, sq(50));
        compact.addView(Ui.icon(a, R.drawable.ic_next, Ui.TEXT, L.s("Next track", "পরের গান"), v -> with(PlayerService::next)), sq(50));
        compact.setOnTouchListener(new Hold(false));
        compact.setOnClickListener(v -> queue(false));
        view.addView(compact, Ui.frame(-1, Ui.dp(TOP), Gravity.TOP));

        // নিচ থেকে আঙুলের সাথে ওঠা তালিকা
        panel = Ui.col(a);
        panel.setClickable(true);
        head = Ui.col(a);
        View grab = new View(a);
        grab.setBackground(Ui.round(Ui.alpha(Ui.TEXT, 90), 2));
        LinearLayout.LayoutParams gp = Ui.lp(Ui.dp(40), Ui.dp(4), 0, 9, 0, 0);
        gp.gravity = Gravity.CENTER_HORIZONTAL;
        head.addView(grab, gp);
        LinearLayout hr = Ui.row(a);
        hr.setPadding(Ui.dp(20), 0, Ui.dp(12), 0);
        hr.addView(Ui.text(a, L.s("Up Next", "এরপর"), 17, Ui.TEXT, true));
        count = Ui.text(a, "", 15, Ui.SUB, false);
        hr.addView(count, Ui.lp(-2, -2, 8, 0, 0, 0));
        hr.addView(new View(a), Ui.gap());
        hr.addView(Ui.icon(a, R.drawable.ic_playlist_add, Ui.TEXT, L.s("Save queue as playlist", "queue প্লেলিস্ট হিসেবে রাখুন"), v -> Dialogs.saveQueue(a)), sq(46));
        head.addView(hr, Ui.lp(-1, Ui.dp(47)));
        head.setOnTouchListener(new Hold(false));
        head.setOnClickListener(v -> queue(!queueOpen));
        head.setContentDescription(L.s("Open queue", "তালিকা খুলুন"));
        panel.addView(head, Ui.lp(-1, -2, 0, 0, 0, 4));
        list = new Lists.QueueList(a) {
            @Override List<Track> q() { return a.service == null ? java.util.Collections.emptyList() : a.service.queue(); }
            @Override int cur() { return a.service.index(); }
            @Override void pick(int i) { if (i == cur()) a.service.toggle(); else a.service.play(i); }
            @Override void move(int from, int to) { a.service.move(from, to); }
            @Override void remove(int i) { a.service.removeAt(i); }
        };
        panel.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        FrameLayout.LayoutParams pp = Ui.frame(-1, -1, Gravity.TOP);
        pp.topMargin = Ui.dp(TOP);
        view.addView(panel, pp);
        view.addOnLayoutChangeListener((v, l, t, x, y, ol, ot, or, ob) -> { if (y - t != ob - ot) view.post(this::place); });
        tinted();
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

    /** ছবির রঙ বদলালে তালিকা ও বড় ছবির কিনারাও মিলিয়ে নেওয়া। */
    private void tinted() {
        int c = tint.at(.5f);
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Ui.mix(c, Ui.light ? 0xFFFFFFFF : Ui.SURFACE, .35f), Ui.mix(tint.at(.75f), Ui.BAR, .4f)});
        float r = Ui.dp(24);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        panel.setBackground(g);
        int f = tint.at(.45f);
        fade.setOrientation(GradientDrawable.Orientation.BOTTOM_TOP);
        fade.setColors(new int[]{f, Ui.alpha(f, 0), Ui.alpha(f, 0)});
        if (open) a.bars(1 - view.getTranslationY() / Math.max(1, a.root.getHeight()), tint.top);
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
        if (on) zoom = 0;
        place();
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

    // ---------- নড়াচড়া ----------

    private float listAt = 0, zoom = 0, side = 0;   // তালিকা কতটা উঠেছে, ছবি কতটা বড়, ছবি পাশে কতটা
    private ValueAnimator listAnim, zoomAnim, sideAnim, openAnim;
    private boolean pinched = false;

    private interface Step { void at(float v); }

    private static ValueAnimator run(ValueAnimator old, float from, float to, long ms, Step s, Runnable done) {
        if (old != null) old.cancel();
        ValueAnimator v = ValueAnimator.ofFloat(from, to);
        v.setDuration(ms);
        v.setInterpolator(new DecelerateInterpolator(1.8f));
        v.addUpdateListener(x -> s.at((float) x.getAnimatedValue()));
        if (done != null) v.addListener(new AnimatorListenerAdapter() {
            private boolean cut = false;
            @Override public void onAnimationCancel(Animator x) { cut = true; }
            @Override public void onAnimationEnd(Animator x) { if (!cut) done.run(); }
        });
        v.start();
        return v;
    }

    private static void stop(ValueAnimator v) { if (v != null) v.cancel(); }

    /** পথ যত কম বাকি আর আঙুল যত দ্রুত, সময় তত কম। */
    private static long time(float left, float speed) {
        return (long) Math.max(140, Math.min(340, Math.abs(speed) > 200 ? 1600 * left / Math.abs(speed) : 340));
    }

    /** তালিকার পুরো ওঠার পথ, px। */
    private float travel() { return Math.max(1, view.getHeight() - Ui.dp(TOP) - Ui.dp(PEEK)); }

    /** এক জায়গা থেকে সব সাজানো: ছবি ছোট হয়ে ওপরের কোণে যায়, বাকিটা মিলিয়ে যায়, তালিকা ওঠে। */
    private void place() {
        float p = listAt, w = view.getWidth(), s0 = art.getWidth();
        panel.setTranslationY(travel() * (1 - p));
        float out = Math.max(0, 1 - p * 2.2f), in = Math.max(0, (p - .6f) / .4f);
        // মিলিয়ে যাওয়ার সময় একবার আঁকা ছবিটাই সরে, তাই প্রতি ফ্রেমে কাজ কম
        int layer = out > 0 && out < 1 ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE;
        if (rest.getLayerType() != layer) {
            rest.setLayerType(layer, null);
            bar.setLayerType(layer, null);
        }
        bar.setAlpha(out);
        bar.setVisibility(out == 0 ? View.INVISIBLE : View.VISIBLE);
        rest.setAlpha(out);
        rest.setTranslationY(-travel() * .3f * p);
        rest.setVisibility(out == 0 ? View.INVISIBLE : View.VISIBLE);
        compact.setAlpha(in);
        compact.setVisibility(in == 0 ? View.INVISIBLE : View.VISIBLE);
        wordsBox.setAlpha(out);
        glow.setAlpha(lyricsOn ? 0 : out * (1 - zoom));
        if (s0 == 0) return;
        float x0 = art.getLeft(), y0 = hero.getTop() + art.getTop();
        float size = Ui.lerp(Ui.lerp(s0, w, zoom), Ui.dp(46), p);
        float x = Ui.lerp(Ui.lerp(x0, 0, zoom), Ui.dp(14), p), y = Ui.lerp(Ui.lerp(y0, 0, zoom), Ui.dp(10), p);
        float k = size / s0;
        art.setPivotX(0);
        art.setPivotY(0);
        art.setScaleX(k);
        art.setScaleY(k);
        art.setTranslationX(x - x0 + side * (1 - p));
        art.setTranslationY(y - y0);
        art.setAlpha((lyricsOn ? in : 1) * (1 - Math.min(.7f, Math.abs(side) / Math.max(1, w))));
        radius = Ui.lerp(Ui.lerp(Ui.dp(24), 0, zoom), Ui.dp(9), p) / k;
        art.invalidateOutline();
        fade.setAlpha((int) (255 * zoom * (1 - p)));
    }

    private void listTo(float to, float speed) {
        if (to == 1 && !queueOpen && a.service != null) {
            list.changed();
            list.setSelection(Math.max(0, a.service.index() - 1));
        }
        queueOpen = to == 1;
        head.setContentDescription(queueOpen ? L.s("Close queue", "তালিকা বন্ধ করুন") : L.s("Open queue", "তালিকা খুলুন"));
        listAnim = run(listAnim, listAt, to, time(Math.abs(to - listAt) * travel(), speed), v -> { listAt = v; place(); }, null);
    }

    private void queue(boolean on) { if (queueOpen != on) listTo(on ? 1 : 0, 0); }

    private void zoomTo(float to) {
        zoomAnim = run(zoomAnim, zoom, to, 260, v -> { zoom = v; place(); }, null);
    }

    /** ছবি পাশে টানলে পরের বা আগের গান। */
    private void swiped(float d, float v) {
        PlayerService s = a.service;
        float w = view.getWidth();
        boolean far = Math.abs(d) > w * .24f || Math.abs(v) > Ui.dp(700) && Math.signum(v) == Math.signum(d);
        int to = s == null ? -1 : s.index() + (d < 0 ? 1 : -1);
        if (!far || s == null || to < 0 || to >= s.queue().size()) {
            sideAnim = run(sideAnim, side, 0, 240, x -> { side = x; place(); }, null);
            return;
        }
        float dir = Math.signum(d);
        sideAnim = run(sideAnim, side, dir * w, time(w - Math.abs(d), v) * 2 / 3, x -> { side = x; place(); }, () -> {
            s.play(to);
            sideAnim = run(null, -dir * w * .55f, 0, 280, x -> { side = x; place(); }, null);
        });
    }

    /** ওপরের অংশ: নিচে টানলে player নামে, ওপরে টানলে তালিকা ওঠে, পাশে টানলে গান বদলায়, দুই আঙুলে ছবি বড়। */
    private final class Hold extends Drag {
        private final boolean picture;
        private final ScaleGestureDetector pinch;
        private float from;
        private boolean down;

        Hold(boolean picture) {
            this.picture = picture;
            pinch = !picture ? null : new ScaleGestureDetector(a, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                private float z;
                @Override public boolean onScaleBegin(ScaleGestureDetector d) {
                    if (lyricsOn) return false;
                    stop(zoomAnim);
                    z = zoom;
                    pinched = true;
                    return true;
                }
                @Override public boolean onScale(ScaleGestureDetector d) {
                    zoom = Math.max(0, Math.min(1, z + (d.getScaleFactor() - 1) * 2));
                    place();
                    return false;   // শুরু থেকে মোট কত, সেটাই লাগে
                }
                @Override public void onScaleEnd(ScaleGestureDetector d) { zoomTo(zoom > (z > .5f ? .8f : .2f) ? 1 : 0); }
            });
        }

        @Override boolean extra(MotionEvent e) {
            if (pinch == null) return false;
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) pinched = false;
            pinch.onTouchEvent(e);
            return pinched || e.getPointerCount() > 1;
        }

        @Override void start(boolean sideways) {
            stop(sideways ? sideAnim : listAnim);
            from = listAt;
            down = false;
        }

        @Override void to(float d, boolean sideways) {
            if (sideways) {
                if (!picture || lyricsOn || listAt > 0) return;
                side = d;
                place();
                return;
            }
            down = d > 0 && from == 0;
            if (down) {
                stop(openAnim);
                shift(d);
            } else {
                if (view.getTranslationY() > 0) shift(0);
                listAt = Math.max(0, Math.min(1, from - d / travel()));
                place();
            }
        }

        @Override void end(float d, float v, boolean sideways) {
            if (sideways) {
                if (picture && !lyricsOn && listAt == 0) swiped(d, v);
            } else if (down) {
                if (v > Ui.dp(700) || view.getTranslationY() > view.getHeight() * .28f && v > -Ui.dp(300)) leave(v);
                else openTo(0, v, null);
            } else {
                boolean up = Math.abs(v) > Ui.dp(500) ? v < 0 : listAt > (from > .5f ? .75f : .25f);
                listTo(up ? 1 : 0, v);
            }
        }
    }

    // ---------- খোলা ও বন্ধ ----------

    private void shift(float y) {
        view.setTranslationY(y);
        a.bars(1 - y / Math.max(1, a.root.getHeight()), tint.top);
    }

    private void openTo(float y, float speed, Runnable done) {
        openAnim = run(openAnim, view.getTranslationY(), y, time(Math.abs(y - view.getTranslationY()), speed), this::shift, done);
    }

    private void leave(float speed) {
        open = false;
        openTo(a.root.getHeight(), speed, () -> {
            view.setVisibility(View.GONE);
            stop(listAnim);
            listAt = 0;
            queueOpen = false;
            head.setContentDescription(L.s("Open queue", "তালিকা খুলুন"));
            place();
        });
    }

    boolean isOpen() { return open; }

    /** Back চাপলে আগে তালিকা নামে, তারপর player। */
    void back() { if (queueOpen) queue(false); else close(); }

    /** ছোট player ধরে ওপরে টানার শুরু। */
    boolean grab() {
        if (a.current() == null) return false;
        stop(openAnim);
        if (!open) {
            open = true;
            refresh();
            tick();
            if (view.getVisibility() != View.VISIBLE) shift(a.root.getHeight());
            view.setVisibility(View.VISIBLE);
        }
        return true;
    }

    void pull(float up) { if (open) shift(Math.max(0, a.root.getHeight() - up)); }

    void release(float up, float v) {
        if (!open) return;
        if (v < -Ui.dp(500) || up > a.root.getHeight() * .25f && v < Ui.dp(300)) openTo(0, v, null);
        else leave(v);
    }

    void open() { if (!open && grab()) openTo(0, 0, null); }

    void close() { if (open) leave(0); }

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
                tint.go(Ui.toneOf(b));
                glow.setImageBitmap(Art.glow(b));
            });
        }
        boolean fav = Store.isFav(a, t.key());
        Ui.tint(heart, fav ? R.drawable.ic_heart : R.drawable.ic_heart_off, fav ? Ui.HEART : Ui.TEXT);
        Ui.tint(miniPlay, s.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play, Ui.TEXT);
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
