package com.sobuj.smartsur;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.List;

/** পুরো পর্দার player: ছবির রঙের আভা, আর নিচ থেকে ওঠা "এরপর", "গানের কথা" ও "কাছাকাছি" পাতা। */
final class NowPlaying {

    private static final int TOP = 66, PEEK = 60;   // তালিকা কত নিচে থামে, বন্ধ থাকলে কতটুকু দেখা যায়

    final FrameLayout view;
    private final FrameLayout hero;
    private final Ui.Tint tint;
    private final GradientDrawable sheet = new GradientDrawable();
    private final GradientDrawable fade = new GradientDrawable();
    private float radius = Ui.dp(22);
    private final MainActivity a;
    private final ImageView art, heart, play, shuffle, repeat, sleep, miniPlay;
    private final TextView title, artist, now, total, speed, count, from, thumbTitle, thumbSub;
    private final LinearLayout seg, words, bar, rest, compact, panel, head, hr;
    private final TextView[] tabs = new TextView[3];   // এরপর, গানের কথা, কাছাকাছি গান
    private final View[] pages = new View[3];
    private final FrameLayout body;
    private final LyricView lyric;
    private final Lists.Tracks near;
    private final Lists.Suggest more;
    private int tab = 0;
    private String nearOf = "";
    private final WaveBar seek;
    private final Lists.QueueList list;
    private boolean open = false, dragging = false, queueOpen = false;
    private String shown = "";

    NowPlaying(MainActivity a) {
        this.a = a;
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
        bar.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(4));
        bar.addView(Ui.icon(a, R.drawable.ic_down, Ui.TEXT, L.s("Minimize", "নামান"), v -> close()), sq(48));
        // বাঁয়ে কোথা থেকে বাজছে, ডানে গান / ভিডিও; ভিডিও চাপলে এই গানের ভিডিও খোঁজা হয়
        LinearLayout where = Ui.col(a);
        TextView over = Ui.text(a, L.s("PLAYING FROM", "যেখান থেকে বাজছে"), 11, Ui.alpha(Ui.TEXT, 150), true);
        if (!L.bn) over.setLetterSpacing(.12f);
        where.addView(over);
        from = Ui.oneLine(Ui.text(a, "", 15, Ui.TEXT, true));
        where.addView(from, Ui.lp(-1, -2, 0, 3, 0, 0));
        LinearLayout.LayoutParams mp = Ui.grow();
        mp.setMarginStart(Ui.dp(4));
        mp.setMarginEnd(Ui.dp(8));
        bar.addView(where, mp);
        seg = Ui.row(a);
        seg.setBackground(Ui.round(Ui.alpha(Ui.TEXT, 28), 24));
        seg.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        TextView song = Ui.text(a, L.s("Song", "গান"), 14, Ui.BG, true);
        song.setGravity(Gravity.CENTER);
        song.setBackground(Ui.round(Ui.TEXT, 20));
        seg.addView(song, Ui.lp(Ui.dp(66), Ui.dp(40)));
        TextView clip = Ui.text(a, L.s("Video", "ভিডিও"), 14, Ui.TEXT, true);
        clip.setGravity(Gravity.CENTER);
        clip.setBackground(Ui.ripple(null, 20));
        clip.setContentDescription(L.s("Find the video", "এই গানের ভিডিও খুঁজুন"));
        clip.setOnClickListener(v -> {
            Track t = a.current();
            if (t != null) a.openSearch(t.artist.equals(Library.unknown()) ? t.title : t.title + " " + t.artist, 1);
        });
        seg.addView(clip, Ui.lp(Ui.dp(66), Ui.dp(40)));
        bar.addView(seg, Ui.lp(-2, -2, 0, 0, 4, 0));
        page.addView(bar);

        // ছবি, পেছনে তারই রঙের আভা
        hero = new FrameLayout(a);
        hero.setClipChildren(false);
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
            int s = Math.min((r - l) - Ui.dp(40), (b - t) - Ui.dp(20));
            if (s > 0 && art.getLayoutParams().width != s) {
                art.getLayoutParams().width = s;
                art.getLayoutParams().height = s;
                art.post(art::requestLayout);
            }
            view.post(this::place);
        });
        page.addView(hero, new LinearLayout.LayoutParams(-1, 0, 1f));
        hero.setOnTouchListener(new Hold(true));
        hero.setOnClickListener(v -> { if (listAt == 0) zoomTo(zoom > .5f ? 0 : 1); });
        art.addOnLayoutChangeListener((v, l, t, x, y, ol, ot, or, ob) -> view.post(this::place));
        rest.setPadding(0, 0, 0, Ui.dp(12));
        page.addView(rest, Ui.lp(-1, -2));

        // বড় নাম; চাপলে শিল্পীর সব গান
        LinearLayout nr = Ui.row(a);
        nr.setPadding(Ui.dp(24), Ui.dp(2), Ui.dp(20), Ui.dp(16));
        nr.setOnTouchListener(new Hold(false));
        nr.setOnClickListener(v -> {
            Track t = a.current();
            if (t != null && !t.radio() && !t.artist.equals(Library.unknown())) a.openGroup(1, t.artist);
        });
        LinearLayout names = Ui.col(a);
        title = Ui.big(a);
        title.setTextSize(28);
        artist = Ui.oneLine(Ui.text(a, "", 17, Ui.alpha(Ui.TEXT, 175), false));
        names.addView(title, Ui.lp(-1, -2));
        names.addView(artist, Ui.lp(-1, -2, 0, 2, 0, 0));
        nr.addView(names, Ui.grow());
        heart = Ui.icon(a, R.drawable.ic_heart_off, Ui.TEXT, L.s("Favorite", "পছন্দ"), v -> {
            if (a.current() != null) a.toggleFav(a.current());
        });
        Ui.press(heart);
        nr.addView(heart, Ui.lp(Ui.dp(52), Ui.dp(52), 8, 0, 0, 0));
        nr.addView(Ui.icon(a, R.drawable.ic_more, Ui.TEXT, L.s("More", "আরও"), v -> Dialogs.player(a)), Ui.lp(Ui.dp(48), Ui.dp(52)));
        rest.addView(nr);

        // ছোট বোতামের সারি, পাশে সরে
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout acts = Ui.row(a);
        acts.setPadding(Ui.dp(24), 0, Ui.dp(16), 0);
        words = Ui.chip(a, R.drawable.ic_lyrics, L.s("Lyrics", "গানের কথা"), L.s("Show lyrics", "কথা দেখুন"), v -> { pick(1); queue(true); });
        acts.addView(words);
        acts.addView(Ui.chip(a, R.drawable.ic_playlist_add, L.s("Save", "রাখুন"), L.s("Add to playlist", "প্লেলিস্টে যোগ"), v -> { if (a.current() != null) Dialogs.addTo(a, a.current()); }));
        LinearLayout nap = Ui.chip(a, R.drawable.ic_sleep, null, "Sleep timer", v -> Dialogs.sleep(a));
        sleep = (ImageView) nap.getChildAt(0);
        acts.addView(nap);
        LinearLayout rate = Ui.chip(a, 0, "1×", L.s("Speed & pitch", "গতি ও পিচ"), v -> {
            if (a.service != null && a.service.live()) a.toast(L.s("Speed can't be changed for live radio", "লাইভ রেডিওর গতি বদলানো যায় না"));
            else Dialogs.speed(a);
        });
        speed = (TextView) rate.getChildAt(0);
        acts.addView(rate);
        acts.addView(Ui.chip(a, R.drawable.ic_cast, null, L.s("Cast", "টিভিতে দেখান"), v -> system(Settings.ACTION_CAST_SETTINGS)));
        acts.addView(Ui.chip(a, R.drawable.ic_share, L.s("Share", "শেয়ার"), L.s("Share", "শেয়ার"), v -> { if (a.current() != null) Dialogs.share(a, a.current()); }));
        acts.addView(Ui.chip(a, R.drawable.ic_eq, L.s("Equalizer", "ইকুয়ালাইজার"), L.s("Equalizer", "ইকুয়ালাইজার"), v -> Dialogs.equalizer(a)));
        acts.addView(Ui.chip(a, R.drawable.ic_back10, null, L.s("Back 10 seconds", "১০ সেকেন্ড পেছনে"), v -> with(x -> x.skip(-10000))));
        acts.addView(Ui.chip(a, R.drawable.ic_fwd10, null, L.s("Forward 10 seconds", "১০ সেকেন্ড সামনে"), v -> with(x -> x.skip(10000))));
        acts.addView(Ui.chip(a, R.drawable.ic_headphones, "Bluetooth", L.s("Bluetooth & headphones", "Bluetooth ও headphone"), v -> system(Settings.ACTION_BLUETOOTH_SETTINGS)));
        hs.addView(acts);

        // সময়ের দাগ
        seek = new WaveBar(a);
        rest.addView(seek, Ui.lp(-1, Ui.dp(48)));
        LinearLayout times = Ui.row(a);
        times.setPadding(Ui.dp(24), 0, Ui.dp(24), 0);
        now = Ui.text(a, "0:00", 13, Ui.SUB, false);
        total = Ui.text(a, "0:00", 13, Ui.SUB, false);
        times.addView(now, Ui.grow());
        times.addView(total);
        rest.addView(times);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { if (user) now.setText(Ui.time(v)); }
            @Override public void onStartTrackingTouch(SeekBar b) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar b) {
                dragging = false;
                with(s -> s.seekTo(b.getProgress()));
            }
        });

        // চালানোর বোতাম
        LinearLayout ctl = Ui.row(a);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(Ui.dp(12), Ui.dp(tall ? 12 : 4), Ui.dp(12), Ui.dp(tall ? 16 : 8));
        shuffle = Ui.icon(a, R.drawable.ic_shuffle, Ui.SUB, L.s("Shuffle", "এলোমেলো"), v -> with(PlayerService::toggleShuffle));
        repeat = Ui.icon(a, R.drawable.ic_repeat, Ui.SUB, L.s("Repeat", "বারবার"), v -> with(PlayerService::cycleRepeat));
        play = Ui.playDisc(a, L.s("Play or pause", "চালান বা থামান"), v -> with(PlayerService::toggle));
        play.setPadding(Ui.dp(25), Ui.dp(25), Ui.dp(25), Ui.dp(25));
        ctl.addView(shuffle, sq(48));
        ctl.addView(side(R.drawable.ic_prev, L.s("Previous track", "আগের গান"), v -> with(PlayerService::prev)), wide(1));
        ctl.addView(play, Ui.lp(Ui.dp(84), Ui.dp(84), 6, 0, 6, 0));
        ctl.addView(side(R.drawable.ic_next, L.s("Next track", "পরের গান"), v -> with(PlayerService::next)), wide(1));
        ctl.addView(repeat, sq(48));
        rest.addView(ctl);
        rest.addView(hs, Ui.lp(-1, -2, 0, 4, 0, 0));

        // ওপরের ছোট শিরোনাম, তালিকা পুরো উঠলে দেখা যায়
        compact = Ui.row(a);
        compact.setPadding(Ui.dp(72), 0, Ui.dp(12), 0);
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
        LinearLayout tr = Ui.row(a);
        tr.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
        String[] tn = {L.s("Up next", "এরপর"), L.s("Lyrics", "গানের কথা"), L.s("Suggested", "সাজেশন")};
        for (int i = 0; i < 3; i++) {
            int k = i;
            TextView t = Ui.oneLine(Ui.text(a, tn[i], 14, Ui.SUB, true));
            t.setGravity(Gravity.CENTER);
            t.setOnTouchListener(new Hold(false));
            t.setOnClickListener(v -> {
                boolean same = tab == k;
                pick(k);
                if (!queueOpen) queue(true); else if (same) queue(false);
            });
            tabs[i] = t;
            tr.addView(t, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        head.addView(tr, Ui.lp(-1, Ui.dp(PEEK - 8)));
        head.setOnTouchListener(new Hold(false));
        panel.addView(head, Ui.lp(-1, -2, 0, 4, 0, 4));
        body = new FrameLayout(a);
        panel.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));

        LinearLayout up = Ui.col(a);
        hr = Ui.row(a);
        hr.setPadding(Ui.dp(16), 0, Ui.dp(8), 0);
        count = Ui.text(a, "", 14, Ui.SUB, false);
        hr.addView(count, Ui.grow());
        hr.addView(Ui.icon(a, R.drawable.ic_playlist_add, Ui.TEXT, L.s("Save queue as playlist", "queue প্লেলিস্ট হিসেবে রাখুন"), v -> Dialogs.saveQueue(a)), sq(44));
        up.addView(hr);
        list = new Lists.QueueList(a) {
            @Override List<Track> q() { return a.service == null ? java.util.Collections.emptyList() : a.service.queue(); }
            @Override int cur() { return a.service.index(); }
            @Override void pick(int i) { if (i == cur()) a.service.toggle(); else a.service.play(i); }
            @Override void move(int from, int to) { a.service.move(from, to); }
            @Override void remove(int i) {
                List<Track> q = a.service.queue();
                if (i == a.service.index() || i < 0 || i >= q.size()) return;
                Track gone = q.get(i);
                a.service.removeAt(i);
                a.undo(L.s("Removed from queue", "queue থেকে সরানো হয়েছে"), () -> { if (a.service != null) a.service.putBack(gone, i); });
            }
        };
        up.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        lyric = new LyricView(a);
        near = new Lists.Tracks(a, null);
        android.widget.ListView nl = Lists.list(a);
        LinearLayout nh = Ui.row(a);
        nh.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(12), Ui.dp(8));
        TextView nt = Ui.text(a, L.s("More like this", "এর কাছাকাছি গান"), 20, Ui.TEXT, true);
        nh.addView(nt, Ui.grow());
        nh.addView(Ui.pill(a, L.s("Search online", "অনলাইনে খুঁজুন"), false, v -> { if (a.current() != null) a.openSearch(a.current().title, 1); }));
        nl.addHeaderView(nh, null, false);
        nl.setAdapter(near);
        pages[0] = up;
        pages[1] = lyric;
        more = new Lists.Suggest(a, L.s("On this phone", "ফোনের গান"), nl);
        pages[2] = more.view;
        for (View v : pages) body.addView(v, Ui.fill());
        FrameLayout.LayoutParams pp = Ui.frame(-1, -1, Gravity.TOP);
        pp.topMargin = Ui.dp(TOP);
        view.addView(panel, pp);
        view.addOnLayoutChangeListener((v, l, t, x, y, ol, ot, or, ob) -> { if (y - t != ob - ot) view.post(this::place); });
        tinted();
        pick(0);
    }

    private interface Act { void on(PlayerService s); }
    private void with(Act x) { if (a.service != null) x.on(a.service); }
    private static LinearLayout.LayoutParams sq(int d) { return Ui.lp(Ui.dp(d), Ui.dp(d)); }
    private static LinearLayout.LayoutParams cell() { return new LinearLayout.LayoutParams(0, Ui.dp(50), 1f); }
    private static LinearLayout.LayoutParams wide(float w) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(76), w);
        p.setMargins(Ui.dp(3), 0, Ui.dp(3), 0);
        return p;
    }
    private ImageView side(int res, String label, View.OnClickListener l) {
        ImageView v = skip(res, label, l);
        v.setPadding(Ui.dp(17), Ui.dp(17), Ui.dp(17), Ui.dp(17));
        v.setBackground(Ui.ripple(null, 38));
        return v;
    }
    private ImageView skip(int res, String label, View.OnClickListener l) {
        ImageView v = Ui.icon(a, res, Ui.TEXT, label, l);
        v.setPadding(Ui.dp(8), Ui.dp(8), Ui.dp(8), Ui.dp(8));
        Ui.press(v);
        return v;
    }

    /** ছবির রঙ বদলালে তালিকা ও বড় ছবির কিনারাও মিলিয়ে নেওয়া। */
    private void tinted() {
        int c = tint.at(.5f);
        GradientDrawable g = sheet;
        g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
        g.setColors(
                new int[]{Ui.mix(c, Ui.light ? 0xFFFFFFFF : Ui.SURFACE, .35f), Ui.mix(tint.at(.75f), Ui.BAR, .4f)});
        float r = Ui.dp(32);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        if (panel.getBackground() != g) panel.setBackground(g);
        int f = tint.at(.45f);
        fade.setOrientation(GradientDrawable.Orientation.BOTTOM_TOP);
        fade.setColors(new int[]{f, Ui.alpha(f, 0), Ui.alpha(f, 0)});
        if (open) a.bars(1 - view.getTranslationY() / Math.max(1, a.root.getHeight()), tint.top);
    }

    private void system(String action) {
        try {
            a.startActivity(new Intent(action));
        } catch (ActivityNotFoundException | SecurityException e) {
            a.toast(L.s("This phone doesn't have that screen", "এই ফোনে এই সুবিধা নেই"));
        }
    }

    // ---------- নিচের পাতাগুলো ----------

    private void pick(int k) {
        tab = k;
        for (int i = 0; i < 3; i++) pages[i].setVisibility(i == k ? View.VISIBLE : View.GONE);
        mark();
        Track t = a.current();
        if (t == null || t.radio()) return;
        if (k == 1) lyric.load(t);
        if (k == 2 && !nearOf.equals(t.key())) {
            nearOf = t.key();
            near.set(a.near(t));
            more.of(t);
        }
        lyric.shown(k == 1 && queueOpen && open);
    }

    private void mark() {
        for (int i = 0; i < 3; i++) {
            boolean on = queueOpen && i == tab;
            tabs[i].setSelected(on);
            tabs[i].setTextColor(on || !queueOpen ? Ui.TEXT : Ui.SUB);
            GradientDrawable g = Ui.round(on ? Ui.TEXT : 0, 1);
            android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{g});
            d.setLayerGravity(0, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
            d.setLayerHeight(0, Ui.dp(2));
            tabs[i].setBackground(d);
        }
        tabs[0].setContentDescription(queueOpen ? L.s("Close queue", "তালিকা বন্ধ করুন") : L.s("Open queue", "তালিকা খুলুন"));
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
        sheet.setAlpha((int) (255 * Math.min(1, p * 4)));   // নামানো অবস্থায় আলাদা পাত নয়, শুধু হাতল ও নাম
        body.setAlpha(Math.min(1, p * 3));
        body.setVisibility(p == 0 ? View.INVISIBLE : View.VISIBLE);
        lyric.shown(p > .5f && tab == 1 && open);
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
        art.setAlpha((1 - Math.min(.7f, Math.abs(side) / Math.max(1, w))));
        radius = Ui.lerp(Ui.lerp(Ui.dp(22), 0, zoom), Ui.dp(14), p) / k;
        art.invalidateOutline();
        fade.setAlpha((int) (255 * zoom * (1 - p)));
    }

    private void listTo(float to, float speed) {
        if (to == 1 && !queueOpen && a.service != null) {
            list.changed();
            list.setSelection(Math.max(0, a.service.index() - 1));
        }
        queueOpen = to == 1;
        mark();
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
            pinch.setQuickScaleEnabled(false);   // চাপার পরপর এক আঙুলে টানা যেন zoom না ধরে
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
                if (!picture || listAt > 0) return;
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
                if (picture && listAt == 0) swiped(d, v);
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
            mark();
            place();
        });
    }

    boolean isOpen() { return open; }

    void lyricFile(android.net.Uri u) { lyric.file(u); }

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
            artist.setText(t.artist);
            thumbTitle.setText(t.title);
            thumbSub.setText(t.artist);
            from.setText(t.radio() ? L.s("Live radio", "লাইভ রেডিও") : t.online() ? "YouTube Music"
                    : t.album.isEmpty() ? L.s("Your library", "আপনার লাইব্রেরি") : t.album);
            seg.setVisibility(t.radio() ? View.GONE : View.VISIBLE);
            words.setVisibility(t.radio() ? View.GONE : View.VISIBLE);
            for (int i = 1; i < 3; i++) tabs[i].setVisibility(t.radio() ? View.GONE : View.VISIBLE);
            pick(t.radio() ? 0 : tab);
            Art.load(a, t, 512, b -> {
                if (!shown.equals(t.key())) return;
                art.setImageBitmap(b);
                tint.go(Ui.toneOf(b));
            });
        }
        boolean fav = Store.isFav(a, t.key());
        Ui.tint(heart, fav ? R.drawable.ic_heart : R.drawable.ic_heart_off, fav ? Ui.HEART : Ui.TEXT);
        Ui.tint(miniPlay, s.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play, Ui.TEXT);
        seek.moving(s.isPlaying() && open);
        Ui.tint(play, s.isPlaying() ? R.drawable.ic_pause : R.drawable.ic_play, Ui.BG);
        int r = s.getRepeat();
        Ui.tint(repeat, r == PlayerService.REPEAT_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat,
                r == PlayerService.REPEAT_OFF ? Ui.alpha(Ui.TEXT, 120) : Ui.TEXT);
        Ui.tint(shuffle, R.drawable.ic_shuffle, s.isShuffle() ? Ui.TEXT : Ui.alpha(Ui.TEXT, 120));
        count.setText(Ui.bn((s.index() + 1) + " / " + s.queue().size()));
        Ui.tint(sleep, R.drawable.ic_sleep, s.sleepAt() > 0 || s.sleepAtEnd() ? Ui.ACCENT : Ui.TEXT);
        float sp = s.speed();
        speed.setText(Ui.times(sp));
        speed.setTextColor(sp == 1f ? Ui.TEXT : Ui.ACCENT);
        if (open) {
            list.changed();
            near.notifyDataSetChanged();
        }
    }

    void tick() {
        PlayerService s = a.service;
        if (!open || s == null || dragging) return;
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
}
