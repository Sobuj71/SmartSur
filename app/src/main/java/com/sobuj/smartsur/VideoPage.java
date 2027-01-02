package com.sobuj.smartsur;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * YouTube গানের player (YMusic-স্টাইল + Audio-only টগল):
 * ভিডিও চলে YouTube-এর অফিসিয়াল embedded player-এ, নিয়ন্ত্রণ ও queue অ্যাপের নিজের।
 */
final class VideoPage {

    private static final int BAR = 64, PEEK = 72, MINI_W = 240, MINI_H = 200;   // YouTube-এর ন্যূনতম মাপ ২০০×২০০

    final FrameLayout view;
    private final FrameLayout heroSlot;
    private final TextView[] tabs = new TextView[2];   // এরপর, কাছাকাছি
    private final View[] pages = new View[2];
    private final FrameLayout body;
    private final Lists.Online near;
    private final TextView nearName;
    private int tab = 0;
    private boolean marked = false;
    private String nearOf = "", infoOf = "";
    private YouTube.Info info;
    private TextView likes, comments;
    private LinearLayout talkBtn, nextBox, fullBtn, dock, tabRow;
    private static final int NEXT_HEAD = 40, NEXT_ROW = 66;
    private final LinearLayout strip;   // প্লেয়ারের পাতাতেই পাশে সরানো সাজেশন
    private final HorizontalScrollView stripBox;
    private List<Track> sug = new ArrayList<>();
    private String sugOf = "", stripFor = "";
    private final Lists.Suggest more;
    private boolean wide = false;   // নিজের বোতামে পুরো পর্দা
    private final android.graphics.drawable.GradientDrawable sheet = new android.graphics.drawable.GradientDrawable();
    private final Glass.Plate plate = Ui.glassy ? Glass.sheet(0x4D000000, 18) : null;
    private float pageY = 0;
    private final Ui.Tint tint;
    private final LinearLayout mid, panel;
    private float listAt = 0;   // তালিকা নিয়ন্ত্রণের ওপর কতটা উঠেছে
    private android.animation.ValueAnimator listAnim, moveAnim;
    final FrameLayout stage;   // ভিডিওর জায়গা; পাতার উপরে ভাসে, তাই ছোট-বড় করলে ভিডিও থামে না
    private final MainActivity a;
    private final TextView title, sub, note, now, total, count, audioBtn;
    private final ImageView heart, play, repeat, shuffle, art, artBg;
    private final ImageView before, after;   // আগের আর পরের গানের ছবি, পাশে টানলে আসে
    private float side = 0;   // ছবি পাশে কতটা সরেছে
    private android.animation.ValueAnimator sideAnim;
    private final FrameLayout audioHero;
    private final WaveView wave;
    private final WaveBar seek;
    private final Lists.QueueList list;
    private final List<Track> queue = new ArrayList<>();
    private List<Track> unshuffled;
    private final Chrome chrome = new Chrome();
    private WebView web;
    private View full;
    private WebChromeClient.CustomViewCallback fullDone;
    private int index = -1, loop = PlayerService.REPEAT_OFF;
    private boolean active = false, big = false, ready = false, playing = false, dragging = false;
    private boolean hidden = false, audioOnly = true, inPip = false, userPaused = false;
    private float pos = 0, dur = 0;
    private String asked = "", shownArt = "";

    VideoPage(MainActivity a) {
        this.a = a;
        view = new FrameLayout(a);
        LinearLayout page = Ui.col(a);
        page.setPadding(0, 0, 0, Ui.dp(PEEK));
        view.addView(page, Ui.fill());
        tint = new Ui.Tint(this::tinted);
        view.setBackground(tint);
        view.setClickable(true);
        view.setVisibility(View.GONE);

        // Top Bar (YMusic style: minimize on left; heart, sleep, Audio-only pill, more on right)
        LinearLayout bar = Ui.row(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(6));
        bar.addView(Ui.icon(a, R.drawable.ic_down, Ui.TEXT, L.s("Minimize video", "ছোট করুন"), v -> minimize()), sq(48));
        LinearLayout where = Ui.col(a);
        TextView over = Ui.text(a, L.s("PLAYING FROM", "যেখান থেকে বাজছে"), 11, Ui.alpha(Ui.TEXT, 150), true);
        if (!L.bn) over.setLetterSpacing(.12f);
        where.addView(over);
        where.addView(Ui.oneLine(Ui.text(a, "YouTube", 15, Ui.TEXT, true)), Ui.lp(-1, -2, 0, 3, 0, 0));
        bar.addView(where, Ui.lp(0, -2, 4, 0, 8, 0));
        ((LinearLayout.LayoutParams) where.getLayoutParams()).weight = 1;

        audioBtn = Ui.text(a, "Audio-only", 12, Ui.TEXT, true);
        audioBtn.setVisibility(View.GONE);
        bar.addView(Ui.icon(a, R.drawable.ic_cast, Ui.TEXT, L.s("Cast", "টিভিতে দেখান"), v -> Dialogs.system(a, android.provider.Settings.ACTION_CAST_SETTINGS)), sq(48));
        audioOnly = true;
        page.addView(bar, Ui.lp(-1, Ui.dp(BAR)));
        bar.setOnTouchListener(new Hold(false));
        mid = Ui.col(a);

        // Hero slot: video stage sits on top in Video mode; audioHero shows in Audio-only mode
        int vh = videoHeight();
        heroSlot = new FrameLayout(a);
        audioHero = new FrameLayout(a);
        artBg = new ImageView(a);
        artBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        View shade = new View(a);

        art = cover(a);
        before = cover(a);
        after = cover(a);
        audioHero.addView(before, Ui.frame(0, 0, Gravity.CENTER));
        audioHero.addView(after, Ui.frame(0, 0, Gravity.CENTER));
        audioHero.addView(art, Ui.frame(0, 0, Gravity.CENTER));
        wave = new WaveView(a);
        audioHero.setVisibility(View.GONE);
        heroSlot.addView(audioHero, Ui.fill());
        page.addView(heroSlot, new LinearLayout.LayoutParams(-1, 0, 1f));   // ভিডিও ঠিক বারের নিচে, ফাঁকা ছাড়া
        heroSlot.setOnTouchListener(new Hold(true));
        heroSlot.addOnLayoutChangeListener((v, l, t, x, y, ol, ot, or, ob) -> {
            int side = Math.min(x - l - Ui.dp(40), y - t - Ui.dp(12));
            if (side > 0 && art.getLayoutParams().width != side) {
                for (ImageView c : new ImageView[]{art, before, after}) {
                    c.getLayoutParams().width = side;
                    c.getLayoutParams().height = side;
                    c.post(c::requestLayout);
                }
                art.post(() -> sideTo(this.side));
            }
            if (y - t != ob - ot) view.post(this::place);
        });

        note = Ui.text(a, L.s("This video can't play here. Tap to open it in the YouTube app.", "এই ভিডিও এখানে চলছে না। YouTube অ্যাপে খুলতে এখানে চাপুন।"), 14, Ui.ON_ACCENT, true);
        note.setBackground(Ui.round(Ui.SURFACE, 16));
        note.setTextColor(Ui.TEXT);
        note.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        note.setOnClickListener(v -> a.openUrl(current().uri));
        note.setVisibility(View.GONE);
        FrameLayout.LayoutParams np = Ui.frame(-1, -2, Gravity.BOTTOM);   // ছবির ওপরেই, নিচের বোতাম সরে না
        np.setMargins(Ui.dp(28), 0, Ui.dp(28), Ui.dp(16));
        note.setElevation(Ui.dp(14));
        heroSlot.addView(note, np);

        LinearLayout nr = Ui.row(a);
        nr.setPadding(Ui.dp(24), Ui.dp(6), Ui.dp(20), Ui.dp(10));
        LinearLayout names = Ui.col(a);
        title = Ui.big(a);
        title.setTextSize(28);
        sub = Ui.oneLine(Ui.text(a, "", 16, Ui.SUB, false));
        names.addView(title, Ui.lp(-1, -2));
        names.addView(sub, Ui.lp(-1, -2, 0, 2, 0, 0));
        nr.addView(names, Ui.grow());
        nr.setOnTouchListener(new Hold(false));
        likes = Ui.text(a, "", 13, Ui.SUB, true);
        likes.setVisibility(View.GONE);
        heart = Ui.flat(a, R.drawable.ic_heart_off, L.s("Favorite video", "ভিডিও পছন্দ"), v -> a.toggleFav(current()));
        nr.addView(likes, Ui.lp(-2, -2, 8, 0, 0, 0));
        nr.addView(heart, Ui.lp(Ui.dp(52), Ui.dp(52)));
        nr.addView(Ui.flat(a, R.drawable.ic_more, L.s("Video menu", "ভিডিওর মেনু"), v -> a.trackMenu(current(), null)), Ui.lp(Ui.dp(48), Ui.dp(52)));
        mid.addView(nr);

        seek = new WaveBar(a);
        mid.addView(seek, Ui.lp(-1, Ui.dp(48)));
        LinearLayout times = Ui.row(a);
        times.setPadding(Ui.dp(24), 0, Ui.dp(24), 0);
        now = Ui.text(a, "0:00", 13, Ui.SUB, false);
        total = Ui.text(a, "0:00", 13, Ui.SUB, false);
        times.addView(now, Ui.grow());
        times.addView(total);
        mid.addView(times);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { if (user) now.setText(Ui.time(v * 1000L)); }
            @Override public void onStartTrackingTouch(SeekBar b) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar b) { dragging = false; seekTo(b.getProgress()); }
        });

        // Playback Controls (YMusic large white play/pause circle)
        LinearLayout ctl = Ui.row(a);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(Ui.dp(10), Ui.dp(4), Ui.dp(10), Ui.dp(12));
        repeat = Ui.icon(a, R.drawable.ic_repeat, Ui.SUB, L.s("Repeat video", "ভিডিও বারবার"), v -> { loop = (loop + 1) % 3; refresh(); });
        shuffle = Ui.icon(a, R.drawable.ic_shuffle, Ui.SUB, L.s("Shuffle videos", "ভিডিও এলোমেলো"), v -> toggleShuffle());
        ctl.setPadding(Ui.dp(12), Ui.dp(10), Ui.dp(12), Ui.dp(10));
        ctl.addView(shuffle, sq(48));
        ctl.addView(skip(R.drawable.ic_prev, L.s("Previous video", "আগের ভিডিও"), v -> { if (pos > 3) seekTo(0); else go(index - 1); }), new LinearLayout.LayoutParams(0, Ui.dp(76), 1f));
        play = Ui.playDisc(a, L.s("Play or pause video", "ভিডিও চালান বা থামান"), v -> toggle());
        play.setPadding(Ui.dp(25), Ui.dp(25), Ui.dp(25), Ui.dp(25));
        ctl.addView(play, Ui.lp(Ui.dp(84), Ui.dp(84), 6, 0, 6, 0));
        ctl.addView(skip(R.drawable.ic_next, L.s("Next video", "পরের ভিডিও"), v -> next()), new LinearLayout.LayoutParams(0, Ui.dp(76), 1f));
        ctl.addView(repeat, sq(48));
        mid.addView(ctl);

        // বাকি জায়গায় পরের কয়েকটা গান; যতটা ধরে ততটাই
        nextBox = Ui.col(a);
        LinearLayout nh = Ui.row(a);
        nh.setPadding(Ui.dp(24), 0, Ui.dp(20), 0);
        nh.addView(Ui.text(a, L.s("You may also like", "আরও শুনতে পারেন"), 17, Ui.TEXT, true), Ui.grow());
        TextView whole = Ui.text(a, L.s("See all", "সব দেখুন"), 13, Ui.TEXT, true);
        whole.setPadding(Ui.dp(13), Ui.dp(7), Ui.dp(13), Ui.dp(7));
        whole.setBackground(Ui.ripple(Ui.stroke(Ui.alpha(Ui.TEXT, 60), 17), 17));
        whole.setOnClickListener(v -> { pick(1); listTo(1, 0); });
        nh.addView(whole);
        nextBox.addView(nh, Ui.lp(-1, Ui.dp(NEXT_HEAD)));
        strip = Ui.row(a);
        strip.setGravity(Gravity.TOP);
        strip.setPadding(Ui.dp(20), 0, Ui.dp(12), 0);
        stripBox = new HorizontalScrollView(a);
        stripBox.setHorizontalScrollBarEnabled(false);
        stripBox.addView(strip);
        nextBox.addView(stripBox, Ui.lp(-1, -2));
        nextBox.addOnLayoutChangeListener((v, l, t, x, y, ol, ot, or, ob) -> { if (y - t != ob - ot) view.post(this::showNext); });
        if (Ui.glassy) {   // নাম, দাগ ও বোতাম একটা কাঁচের পাতে
            mid.setBackground(Glass.plate(Glass.FILL, 34));
            mid.setPadding(0, Ui.dp(6), 0, 0);
            page.addView(mid, Ui.lp(-1, -2, 12, 0, 12, 6));
        } else {
            page.addView(mid, new LinearLayout.LayoutParams(-1, -2));
        }   // "আরও" গানগুলো নিচের সাজেশন পাতায়

        panel = Ui.col(a);
        panel.setClickable(true);
        FrameLayout.LayoutParams pp = Ui.frame(-1, -1, Gravity.TOP);
        pp.topMargin = Ui.dp(BAR);   // তালিকা ভিডিওর নিচেই থামে, ভিডিও ঢাকে না
        view.addView(panel, pp);
        view.addOnLayoutChangeListener((v, l, t, x, y, ol, ot, or, ob) -> { if (y - t != ob - ot) view.post(this::place); });
        LinearLayout head = Ui.col(a);
        head.setOnTouchListener(new Hold(false));
        head.setOnClickListener(v -> listTo(listAt > .5f ? 0 : 1, 0));
        panel.addView(head);
        // Queue Header
        LinearLayout tr = Ui.row(a);
        tr.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
        String[] tn = {L.s("Up next", "এরপর"), L.s("Suggested", "সাজেশন")};
        for (int i = 0; i < 2; i++) {
            int k = i;
            TextView t = Ui.oneLine(Ui.text(a, tn[i], 14, Ui.SUB, true));
            t.setGravity(Gravity.CENTER);
            t.setOnTouchListener(new Hold(false));
            t.setOnClickListener(v -> {
                boolean same = tab == k, open = listAt > .5f;
                pick(k);
                if (!open) listTo(1, 0); else if (same) listTo(0, 0);
            });
            tabs[i] = t;
            tr.addView(t, new LinearLayout.LayoutParams(0, -1, 1f));
        }
        tabRow = tr;
        talkBtn = Ui.row(a);
        talkBtn.setGravity(Gravity.CENTER);
        talkBtn.setBackground(Ui.ripple(null, 26));
        talkBtn.addView(Ui.icon(a, R.drawable.ic_comment, Ui.TEXT, null, null), Ui.lp(Ui.dp(48), Ui.dp(52)));
        comments = Ui.text(a, "", 13, Ui.TEXT, true);
        talkBtn.setContentDescription(L.s("Show comments", "কমেন্ট দেখুন"));
        talkBtn.setOnClickListener(v -> talk());
        FrameLayout talkSlot = new FrameLayout(a);
        talkSlot.addView(talkBtn, Ui.fill());
        ImageView nap = Ui.flat(a, R.drawable.ic_sleep, L.s("Video sleep timer", "ভিডিওর sleep timer"), v -> Dialogs.sleep(a));
        ImageView keep = Ui.flat(a, R.drawable.ic_playlist_add, L.s("Save video to playlist", "ভিডিও প্লেলিস্টে রাখুন"), v -> Dialogs.addTo(a, current()));
        ImageView upNext = Ui.flat(a, R.drawable.ic_playlist, L.s("Video queue", "ভিডিওর তালিকা"), v -> { pick(0); listTo(1, 0); });
        dock = Ui.dock(a, talkSlot, nap, keep, upNext);
        for (View v : new View[]{talkSlot, talkBtn, nap, keep, upNext}) v.setOnTouchListener(new Hold(false));
        FrameLayout both = new FrameLayout(a);
        both.addView(tr, Ui.frame(-1, Ui.dp(PEEK - 20), Gravity.CENTER_VERTICAL));
        both.addView(dock, Ui.frame(-1, -2, Gravity.CENTER_VERTICAL));
        head.addView(both, Ui.lp(-1, Ui.dp(PEEK)));

        body = new FrameLayout(a);
        panel.addView(body, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout up = Ui.col(a);
        count = Ui.text(a, "", 13, Ui.SUB, false);
        up.addView(count, Ui.lp(-1, -2, 18, 10, 18, 4));
        HorizontalScrollView moodScroll = new HorizontalScrollView(a);
        moodScroll.setHorizontalScrollBarEnabled(false);
        moodScroll.setPadding(Ui.dp(14), Ui.dp(2), Ui.dp(14), Ui.dp(8));
        LinearLayout moodRow = Ui.row(a);
        String[] moods = new String[]{"All", "Familiar", "Discover", "Romance", "Downbeat"};
        for (String m : moods) {
            TextView chip = Ui.pill(a, m, "All".equals(m), v -> loadMoodQueue(m));
            moodRow.addView(chip, Ui.lp(-2, -2, 4, 0, 4, 0));
        }
        moodScroll.addView(moodRow);
        up.addView(moodScroll, Ui.lp(-1, -2));
        list = new Lists.QueueList(a) {
            @Override List<Track> q() { return queue; }
            @Override int cur() { return index; }
            @Override void pick(int i) { if (i == index) toggle(); else go(i); }
            @Override void move(int from, int to) {
                Track c = VideoPage.this.current();
                queue.add(to, queue.remove(from));
                index = queue.indexOf(c);
                VideoPage.this.refresh();
            }
            @Override void remove(int i) {
                Track t = queue.remove(i);
                if (unshuffled != null) unshuffled.remove(t);
                if (i < index) index--;
                VideoPage.this.refresh();
            }
        };
        up.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
        near = new Lists.Online(a);
        LinearLayout rel = Ui.col(a);
        LinearLayout rh = Ui.row(a);
        rh.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(12), Ui.dp(6));
        nearName = Ui.oneLine(Ui.text(a, "", 18, Ui.TEXT, true));
        rh.addView(nearName, Ui.grow());
        rh.addView(Ui.pill(a, L.s("Search online", "অনলাইনে খুঁজুন"), false, v -> a.openSearch(current().artist, 1)), Ui.lp(-2, -2, 10, 0, 0, 0));
        rel.addView(rh);
        rel.addView(near.view, new LinearLayout.LayoutParams(-1, 0, 1f));
        pages[0] = up;
        more = new Lists.Suggest(a, L.s("Songs", "গান"), rel);
        pages[1] = more.view;
        for (View v : pages) body.addView(v, Ui.fill());
        pick(0);

        stage = new FrameLayout(a);
        stage.setBackgroundColor(0xFF000000);
        stage.setVisibility(View.GONE);
        tinted();
        setAudioOnly(true);
    }

    // ---------- আঙুলের সাথে নড়া ----------

    private void tinted() {
        android.graphics.drawable.GradientDrawable g = sheet;
        if (!Ui.glassy) {
        g.setOrientation(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM);
        g.setColors(
                new int[]{Ui.mix(tint.at(.5f), Ui.light ? 0xFFFFFFFF : Ui.SURFACE, .35f), Ui.mix(tint.at(.75f), Ui.BAR, .4f)});
        float r = Ui.dp(18);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        }
        android.graphics.drawable.Drawable back = Ui.glassy ? plate : g;
        if (panel.getBackground() != back) panel.setBackground(back);
        if (big) a.bars(1 - view.getTranslationY() / Math.max(1, a.root.getHeight()), tint.top);
    }

    private float travel() { return Math.max(1, view.getHeight() - Ui.dp(BAR + PEEK)); }

    void skipBy(int sec) { seekTo(pos + sec); }

    /** ভিডিও মাঝখান থেকে ওপরে সরে, তালিকা তার নিচ পর্যন্ত ওঠে। */
    private void place() {
        float p = listAt;
        panel.setTranslationY(travel() * (1 - p));
        float t = Math.min(1, p * 2.5f);
        tabRow.setAlpha(t);
        tabRow.setVisibility(t == 0 ? View.INVISIBLE : View.VISIBLE);
        dock.setAlpha(1 - t);
        dock.setVisibility(t == 1 ? View.INVISIBLE : View.VISIBLE);
        heroSlot.setAlpha(Math.max(0, 1 - p * 2.2f));
        int shade = (int) (255 * Math.min(1, p * 4));
        sheet.setAlpha(shade);
        if (plate != null) plate.setAlpha(shade);
        body.setAlpha(Math.min(1, p * 3));
        body.setVisibility(p == 0 ? View.INVISIBLE : View.VISIBLE);
        boolean open = p > .5f;
        if (open != marked) mark(open);
        float out = Math.max(0, 1 - p * 2.2f);
        int layer = out > 0 && out < 1 ? View.LAYER_TYPE_HARDWARE : View.LAYER_TYPE_NONE;
        if (mid.getLayerType() != layer) mid.setLayerType(layer, null);
        mid.setAlpha(out);
        mid.setTranslationY(-travel() * .3f * p);
        mid.setVisibility(out == 0 ? View.INVISIBLE : View.VISIBLE);
        if (big && !inPip && !wide) stage.setTranslationY(pageY);
    }

    private ImageView skip(int res, String label, View.OnClickListener l) {
        ImageView v = Ui.icon(a, res, Ui.TEXT, label, l);
        v.setPadding(Ui.dp(17), Ui.dp(17), Ui.dp(17), Ui.dp(17));
        Ui.press(v);
        return v;
    }

    private static android.animation.ValueAnimator slide(android.animation.ValueAnimator old, float from, float to, float px, float speed,
                                                         java.util.function.Consumer<Float> step) {
        if (old != null) old.cancel();
        android.animation.ValueAnimator v = android.animation.ValueAnimator.ofFloat(from, to);
        v.setDuration((long) Math.max(140, Math.min(320, Math.abs(speed) > 200 ? 1600 * px / Math.abs(speed) : 320)));
        v.setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f));
        v.addUpdateListener(x -> step.accept((float) x.getAnimatedValue()));
        v.start();
        return v;
    }

    private void listTo(float to, float speed) {
        listAnim = slide(listAnim, listAt, to, Math.abs(to - listAt) * travel(), speed, v -> { listAt = v; place(); });
    }

    private void shift(float y) {
        view.setTranslationY(y);
        pageY = y;
        place();
        a.bars(1 - y / Math.max(1, a.root.getHeight()), tint.top);
    }

    private static ImageView cover(MainActivity a) {
        ImageView v = new ImageView(a);
        v.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clip(v, 22);
        v.setElevation(Ui.dp(10));
        return v;
    }

    // ---------- ছবি পাশে টেনে গান বদলানো ----------

    /** d: -১ আগের গান, ১ পরের গান। না থাকলে null। */
    private Track beside(int d) {
        int i = index + d;
        return index >= 0 && i >= 0 && i < queue.size() ? queue.get(i) : null;
    }

    private void sideTo(float x) {
        side = x;
        float step = art.getLayoutParams().width + Ui.dp(16);
        art.setTranslationX(x);
        before.setTranslationX(x - step);
        after.setTranslationX(x + step);
    }

    /** পাশের দুই ছবি আগেই এনে রাখা, যাতে টানার সময় ফাঁকা না থাকে। */
    private void peek() {
        peek(before, beside(-1));
        peek(after, beside(1));
    }

    private void peek(ImageView v, Track t) {
        String k = t == null ? "" : t.key();
        if (k.equals(v.getTag())) return;
        v.setTag(k);
        v.setImageBitmap(null);
        v.setVisibility(t == null ? View.INVISIBLE : View.VISIBLE);
        if (t != null) Art.load(a, t, 1080, b -> { if (k.equals(v.getTag())) v.setImageBitmap(b); });
    }

    /** যথেষ্ট টানলে বা ছুড়লে আগের/পরের গান; নইলে ছবি জায়গায় ফেরে। */
    private void swiped(float d, float v) {
        float w = view.getWidth(), step = art.getWidth() + Ui.dp(16);
        boolean far = Math.abs(d) > w * .24f || Math.abs(v) > Ui.dp(700) && Math.signum(v) == Math.signum(d);
        int dir = d < 0 ? 1 : -1;
        Track to = far ? beside(dir) : null, was = current();
        float end = to == null ? 0 : -dir * step;
        sideAnim = slide(sideAnim, side, end, Math.abs(end - side), v, this::sideTo);
        if (to == null) return;
        sideAnim.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) {
                // এর মধ্যে গান বা তালিকা বদলে গেলে আর কিছু নয়
                boolean same = current() == was && beside(dir) == to;
                if (same) art.setImageDrawable((dir > 0 ? after : before).getDrawable());   // পুরোনো ছবি যেন এক ঝলকও না ফেরে
                sideTo(0);
                if (same) go(index + dir);
            }
        });
    }

    /** নিচে টানলে ভিডিওসহ পাতা নামে, ওপরে টানলে তালিকা ওঠে, ছবি পাশে টানলে গান বদলায়। */
    private final class Hold extends Drag {
        private final boolean picture;
        private float from;
        private boolean down;

        Hold(boolean picture) { this.picture = picture; }

        private boolean swipes() { return picture && big && audioOnly && listAt == 0; }

        @Override void start(boolean side) {
            if (listAnim != null) listAnim.cancel();
            if (moveAnim != null) moveAnim.cancel();
            view.animate().cancel();
            if (sideAnim != null) sideAnim.end();   // আগের টানা শেষ করে তবে নতুনটা
            from = listAt;
            down = false;
        }

        @Override void to(float d, boolean side) {
            if (side) {
                // ওদিকে গান না থাকলে ছবি অল্পই সরে
                if (swipes()) sideTo(beside(d < 0 ? 1 : -1) == null ? d * .25f : d);
                return;
            }
            if (!big) return;
            down = d > 0 && from == 0;
            if (down) {
                shift(d);
            } else {
                if (view.getTranslationY() > 0) shift(0);
                listAt = Math.max(0, Math.min(1, from - d / travel()));
                place();
            }
        }

        @Override void end(float d, float v, boolean side) {
            if (side) {
                if (swipes()) swiped(d, v);
                return;
            }
            if (!big) return;
            if (down) {
                if (v > Ui.dp(700) || d > view.getHeight() * .28f && v > -Ui.dp(300)) minimize();
                else moveAnim = slide(moveAnim, view.getTranslationY(), 0, view.getTranslationY(), v, VideoPage.this::shift);
            } else {
                listTo((Math.abs(v) > Ui.dp(500) ? v < 0 : listAt > (from > .5f ? .75f : .25f)) ? 1 : 0, v);
            }
        }
    }

    private void showNext() {
        int fit = Math.min(3, Math.max(0, (nextBox.getHeight() - Ui.dp(NEXT_HEAD)) / Ui.dp(NEXT_ROW)));
        nextBox.setVisibility(fit > 0 && !sug.isEmpty() ? View.VISIBLE : View.INVISIBLE);
        String k = fit + sugOf + sug.size();
        if (fit == 0 || k.equals(stripFor)) return;
        stripFor = k;
        strip.removeAllViews();
        stripBox.scrollTo(0, 0);
        List<Track> all = sug;
        LinearLayout c = null;
        for (int i = 0; i < Math.min(18, all.size()); i++) {
            if (i % fit == 0) {
                c = Ui.col(a);
                strip.addView(c, Ui.lp(Ui.dp(288), -2));
            }
            int at = i;
            Track t = all.get(i);
            Lists.Row r = new Lists.Row(a);
            r.root.setPadding(Ui.dp(4), Ui.dp(6), 0, Ui.dp(6));
            Ui.card(r.root, false);
            Art.into(r.art, t, 160);
            r.title.setText(t.title);
            r.sub.setText(t.artist);
            r.root.setOnClickListener(v -> a.playSong(all, at));
            r.more.setOnClickListener(v -> a.trackMenu(t, null));
            c.addView(r.root, Ui.lp(-1, Ui.dp(NEXT_ROW)));
        }
    }

    /** গান শুরু হলেই সাজেশন আনা: একই channel-এর গান, তারপর নিজের শোনা ও পছন্দের গান। */
    private void suggest(Track t) {
        if (sugOf.equals(t.key())) return;
        sugOf = t.key();
        if (radioOf.equals(t.key())) return;
        List<Track> known = known(t, Lists.Suggest.lead(t));
        sug = known;   // ইন্টারনেট থেকে আসার আগে হাতের কাছের গান
        showNext();
        android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            try {
                YouTube.Info i = YouTube.info(app, t.videoId);
                if (!i.channelId.startsWith("UC")) return;
                List<Track> l = new ArrayList<>();
                java.util.Set<String> seen = new java.util.HashSet<>();
                seen.add(t.key());
                for (Track x : YouTube.playlist(app, new YouTube.Playlist("UU" + i.channelId.substring(2), "", "", "", 0), "").tracks) if (l.size() < 12 && seen.add(x.key())) l.add(x);
                for (Track x : known) if (seen.add(x.key())) l.add(x);
                a.runOnUiThread(() -> {
                    if (!sugOf.equals(t.key()) || radioOf.equals(t.key()) || l.isEmpty()) return;
                    sug = l;
                    showNext();
                });
            } catch (Exception e) {
                // না এলে হাতের কাছের গানগুলোই থাকে
            }
        }).start();
    }

    /** ভিডিও পুরো পর্দায়, ফোন আড়াআড়ি; Back-এ ফেরে। */
    private void wide(boolean on) {
        if (wide == on || on && (!active || !big || audioOnly || inPip)) return;
        wide = on;
        if (on) {
            stage.setLayoutParams(Ui.frame(-1, -1, Gravity.TOP));
            stage.setElevation(Ui.dp(20));
            stage.setTranslationY(0);
            a.root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
            return;
        }
        a.root.setSystemUiVisibility(0);
        a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        FrameLayout.LayoutParams p = Ui.frame(-1, videoHeight(), Gravity.TOP);
        p.topMargin = Ui.dp(BAR);
        stage.setLayoutParams(p);
        stage.setElevation(0);
        place();
    }

    // ---------- নিচের দুই পাতা, লাইক ও কমেন্ট ----------

    private void pick(int k) {
        tab = k;
        for (int i = 0; i < 2; i++) pages[i].setVisibility(i == k ? View.VISIBLE : View.GONE);
        mark(marked);
        related();
    }

    private void mark(boolean open) {
        marked = open;
        for (int i = 0; i < 2; i++) {
            boolean on = open && i == tab;
            tabs[i].setSelected(on);
            tabs[i].setTextColor(on || !open ? Ui.TEXT : Ui.SUB);
            android.graphics.drawable.LayerDrawable d = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{Ui.round(on ? Ui.TEXT : 0, 1)});
            d.setLayerGravity(0, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
            d.setLayerHeight(0, Ui.dp(2));
            tabs[i].setBackground(d);
        }
        if (open) related();
    }

    /** একই channel-এর আরও ভিডিও; পাতাটা সত্যি খোলা থাকলেই আনা হয়। */
    private void related() {
        if (tab != 1 || !marked || index < 0) return;
        Track t = current();
        if (nearOf.equals(t.key())) return;
        nearOf = t.key();
        more.of(t);
        nearName.setText(L.s("More from ", "আরও: ") + t.artist);
        android.content.Context app = a.getApplicationContext();
        String lead = t.artist.split(", | & | x |, | feat")[0].trim();   // অনেক শিল্পী হলে প্রথমজন
        java.util.List<Track> known = known(t, lead);
        near.load(tok -> {
            YouTube.Info i = YouTube.info(app, t.videoId);
            YouTube.Page p = new YouTube.Page();
            if (i.channelId.startsWith("UC")) {
                try {
                    p = YouTube.playlist(app, new YouTube.Playlist("UU" + i.channelId.substring(2), "", "", "", 0), tok);
                } catch (YouTube.ApiError e) {
                    if (!String.valueOf(e.getMessage()).contains("playlistNotFound")) throw e;
                }
            }
            // শুধু গানের channel-এর নিজের তালিকা থাকে না; তখন শিল্পীর নামে অ্যাপের সাধারণ খোঁজা
            if (p.tracks.isEmpty() && tok.isEmpty()) {
                try {
                    p = YouTube.search(app, lead, "");
                } catch (YouTube.ApiError e) {
                    p = new YouTube.Page();   // আজকের সীমা শেষ হলে নিচেরটা
                }
            }
            if (p.tracks.isEmpty() && tok.isEmpty()) p.tracks.addAll(known);
            p.tracks.removeIf(x -> x.key().equals(t.key()));
            return p;
        });
    }

    /** ইন্টারনেট ছাড়াই হাতে থাকা গান: একই শিল্পীর আগে, তারপর তালিকা, শোনা ও পছন্দের বাকিগুলো। */
    private java.util.List<Track> known(Track t, String lead) {
        java.util.List<Track> all = new java.util.ArrayList<>(queue), same = new java.util.ArrayList<>(), rest = new java.util.ArrayList<>();
        all.addAll(Library.resolve(a, Store.recent(a)));
        all.addAll(Library.resolve(a, Store.favs(a)));
        java.util.Set<String> seen = new java.util.HashSet<>();
        seen.add(t.key());
        for (Track x : all) if (x.online() && seen.add(x.key())) (!lead.isEmpty() && x.artist.contains(lead) ? same : rest).add(x);
        java.util.Collections.shuffle(rest);
        same.addAll(rest);
        return new java.util.ArrayList<>(same.subList(0, Math.min(30, same.size())));
    }

    /** লাইক ও কমেন্টের সংখ্যা; না এলে শুধু বোতাম থাকে। */
    private void loadInfo(Track t) {
        infoOf = t.key();
        info = null;
        likes.setVisibility(View.GONE);
        talkBtn.setVisibility(View.INVISIBLE);
        related();
        android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            try {
                YouTube.Info i = YouTube.info(app, t.videoId);
                a.runOnUiThread(() -> {
                    if (!infoOf.equals(t.key())) return;
                    info = i;
                    if (i.likes >= 0) {
                        likes.setText(Ui.count(i.likes));
                        likes.setVisibility(View.VISIBLE);
                    }
                    if (i.comments > 0) {   // কমেন্ট বন্ধ থাকলে বোতামই নেই
                        comments.setText(Ui.count(i.comments));
                        talkBtn.setVisibility(View.VISIBLE);
                    }
                });
            } catch (Exception e) {
                // সংখ্যা ছাড়াও সব চলে
            }
        }).start();
    }

    private void talk() {
        Track t = current();
        LinearLayout box = Ui.col(a);
        TextView wait = Ui.text(a, L.s("Loading…", "আনা হচ্ছে…"), 15, Ui.SUB, false);
        box.addView(wait, Ui.lp(-1, -2, 0, 12, 0, 24));
        new Ui.Sheet(a, info != null && info.comments >= 0 ? L.s("Comments", "কমেন্ট") + " · " + Ui.count(info.comments) : L.s("Comments", "কমেন্ট"), t.title).view(box).show();
        android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            java.util.List<YouTube.Comment> l = new java.util.ArrayList<>();
            String msg = L.s("No comments yet", "এখনো কোনো কমেন্ট নেই");
            try {
                l = YouTube.comments(app, t.videoId);
            } catch (YouTube.ApiError e) {
                msg = e.getMessage();
            } catch (Exception e) {
                msg = L.s("Check your internet connection and try again.", "ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।");
            }
            java.util.List<YouTube.Comment> got = l;
            String m = msg;
            a.runOnUiThread(() -> {
                if (got.isEmpty()) {
                    wait.setText(m);
                    return;
                }
                box.removeAllViews();
                for (YouTube.Comment c : got) {
                    LinearLayout r = Ui.row(a);
                    r.setGravity(Gravity.TOP);
                    ImageView pic = new ImageView(a);
                    pic.setBackgroundColor(Ui.SURFACE);
                    Ui.clip(pic, 16);
                    if (!c.pic.isEmpty()) Art.into(pic, new Track("me" + c.pic.hashCode(), "", "", c.pic, 0, ""), 160);
                    r.addView(pic, Ui.lp(Ui.dp(32), Ui.dp(32), 0, 2, 12, 0));
                    LinearLayout col = Ui.col(a);
                    col.addView(Ui.oneLine(Ui.text(a, c.author, 13, Ui.SUB, true)));
                    TextView x = Ui.text(a, c.text, 15, Ui.TEXT, false);
                    x.setMaxLines(6);
                    x.setEllipsize(android.text.TextUtils.TruncateAt.END);
                    x.setOnClickListener(v -> x.setMaxLines(Integer.MAX_VALUE));
                    col.addView(x, Ui.lp(-1, -2, 0, 2, 0, 0));
                    if (c.likes > 0) col.addView(Ui.text(a, L.n(c.likes, "like", "টি লাইক"), 12, Ui.SUB, false), Ui.lp(-1, -2, 0, 3, 0, 0));
                    r.addView(col, Ui.grow());
                    box.addView(r, Ui.lp(-1, -2, 0, 0, 0, 18));
                }
                box.addView(Ui.pill(a, L.s("See all on YouTube", "সব দেখুন YouTube-এ"), false, v -> a.openUrl(t.uri)), Ui.lp(-1, -2, 0, 0, 0, 8));
            });
        }).start();
    }

    /** YouTube quality বদলাতে দেয় শুধু তার নিজের player-এর মেনু থেকে। */
    private void quality() {
        new Ui.Sheet(a, L.s("Video quality", "ভিডিওর quality"), null)
                .view(Ui.text(a, L.s("Auto is on by default: YouTube picks the quality that suits your internet.\n\nTo choose it yourself, tap the video, then the gear ⚙ on it, then Quality.",
                        "শুরুতে Auto থাকে: ইন্টারনেট অনুযায়ী YouTube নিজেই ঠিক করে।\n\nনিজে বাছতে ভিডিওতে চাপুন, তারপর ভিডিওর ওপরের ⚙ চিহ্ন, তারপর Quality।"), 15, Ui.TEXT, false)).show();
    }

    private void setAudioOnly(boolean on) {
        audioOnly = on;
        Store.setFlag(a, "audio_only", on);
        audioBtn.setTextColor(on ? 0xFF1A1A1A : Ui.TEXT);
        audioBtn.setBackground(Ui.ripple(on ? Ui.round(0xFFF2F2F2, 16) : Ui.stroke(Ui.SUB, 16), 16));
        applyStageVisibility();
    }

    private void applyStageVisibility() {
        if (fullBtn != null) fullBtn.setVisibility(audioOnly ? View.GONE : View.VISIBLE);
        if (!active || (!big && !inPip)) {
            stage.setVisibility(View.GONE);
            audioHero.setVisibility(View.GONE);
            wave.setPlaying(false);
            return;
        }
        if (audioOnly) {
            // Audio-only: keep WebView running at 1% alpha so audio never stops, show audioHero
            stage.setAlpha(0f);
            stage.setClickable(false);
            stage.setVisibility(View.INVISIBLE);
            audioHero.setVisibility(big ? View.VISIBLE : View.GONE);
            wave.setPlaying(big && playing);
        } else {
            stage.setAlpha(1f);
            stage.setClickable(true);
            stage.setVisibility(View.VISIBLE);
            audioHero.setVisibility(View.GONE);
            wave.setPlaying(false);
        }
    }

    private static LinearLayout.LayoutParams sq(int d) { return Ui.lp(Ui.dp(d), Ui.dp(d)); }
    private static LinearLayout.LayoutParams cell() { return new LinearLayout.LayoutParams(0, Ui.dp(54), 1f); }

    private int tall = 0;   // খাড়া অবস্থার মাপ একবারই; আড়াআড়িতে পর্দার হিসাব একটু কম আসে

    private int videoHeight() {
        android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
        if (tall == 0) tall = Math.min(m.widthPixels, m.heightPixels) * 9 / 16;
        return tall;
    }

    boolean active() { return active; }
    boolean playing() { return playing; }
    boolean audioOnly() { return audioOnly; }
    boolean isCurrent(Track t) { Track c = current(); return active && c != null && t.key().equals(c.key()); }
    Track current() { return (index >= 0 && index < queue.size()) ? queue.get(index) : null; }
    float progress() { return dur > 0 ? pos / dur : 0; }

    // ---------- queue ----------

    /** mix: একটা গান বেছে চালানো, তাই পরের গানগুলো YouTube Music-এর রেডিও থেকে। */
    void open(List<Track> l, int i, boolean mix) {
        mixFor = mix ? l.get(i).key() : "";
        lastSugFor = "";
        List<Track> copy = new ArrayList<>(l);
        queue.clear();
        queue.addAll(copy);
        unshuffled = null;
        if (a.service != null && a.service.isPlaying()) a.service.pause();
        index = i;
        active = true;
        hidden = false;
        expand();
        go(i);
        list.setSelection(Math.max(0, i - 1));
    }

    void add(Track t, boolean next) {
        queue.add(next ? index + 1 : queue.size(), t);
        if (unshuffled != null) unshuffled.add(t);
        refresh();
    }

    private void toggleShuffle() {
        Track c = current();
        if (unshuffled == null) {
            unshuffled = new ArrayList<>(queue);
            queue.remove(index);
            Collections.shuffle(queue);
            queue.add(0, c);
        } else {
            queue.clear();
            queue.addAll(unshuffled);
            unshuffled = null;
        }
        index = queue.indexOf(c);
        refresh();
        list.setSelection(Math.max(0, index - 1));
    }

    void next() {
        if (index + 1 < queue.size()) go(index + 1);
        else if (loop == PlayerService.REPEAT_ALL) go(0);
        else if (a.onScreen() && Store.flag(a, "autoplay", true)) {   // অ্যাপ সামনে খোলা থাকলে সাজেশন থেকে চলে
            java.util.Set<String> in = new java.util.HashSet<>();
            for (Track q : queue) in.add(q.key());
            int at = queue.size();
            for (Track x : sug) {
                if (queue.size() == at + 10) break;
                if (!in.add(x.key())) continue;
                queue.add(x);
                if (unshuffled != null) unshuffled.add(x);
            }
            if (queue.size() > at) go(at);
        }
    }

    private void ended() {
        if (a.service != null && a.service.sleepAtEnd()) a.service.clearSleep();
        else if (loop == PlayerService.REPEAT_ONE) go(index);
        else next();
    }

    private void go(int i) {
        if (i < 0 || i >= queue.size()) return;
        index = i;
        Track t = current();
        title.setText(t.title);
        sub.setText(t.artist);
        if (!shownArt.equals(t.key())) {
            shownArt = t.key();
            Art.load(a, t, 1080, b -> {
                if (!shownArt.equals(t.key())) return;
                art.setImageBitmap(b);
                Bitmap soft = Art.blur(b);
                artBg.setImageBitmap(soft);
                tint.go(Ui.toneOf(b));
                tint.art(b);
            });
        }
        note.setVisibility(View.GONE);
        pos = 0;
        dur = t.duration / 1000f;
        loadSimilarSongs(t);
        Store.remember(a, t);
        Store.addRecent(a, t.key());
        loadInfo(t);
        suggest(t);
        load(t.videoId);
        showTime();
        refresh();
        syncNotification();
    }

    // ---------- বড়, ছোট, বন্ধ ----------

    void expand() {
        if (!active || big) return;
        big = true;
        stage.setLayoutParams(Ui.frame(-1, videoHeight(), Gravity.TOP));
        ((FrameLayout.LayoutParams) stage.getLayoutParams()).topMargin = Ui.dp(BAR);
        stage.setElevation(0);
        applyStageVisibility();
        view.setVisibility(View.VISIBLE);
        for (View v : new View[]{view, stage}) {
            v.animate().cancel();
            v.setTranslationY(a.root.getHeight());
        }
        listAt = 0;
        place();
        moveAnim = slide(moveAnim, a.root.getHeight(), 0, a.root.getHeight(), 0, this::shift);
        refresh();
    }

    void minimize() {
        if (!big) return;
        wide(false);
        big = false;
        FrameLayout.LayoutParams p = Ui.frame(Ui.dp(MINI_W), Ui.dp(MINI_H), Gravity.BOTTOM | Gravity.END);
        p.setMargins(0, 0, Ui.dp(10), Ui.dp(76));
        stage.animate().cancel();
        stage.setTranslationY(0);
        stage.setLayoutParams(p);
        stage.setElevation(Ui.dp(6));
        applyStageVisibility();
        slideAway();
        a.refreshPage();

        if (a.service != null) {
            a.service.bindExternal(
                () -> a.runOnUiThread(() -> { if (pos > 3) seekTo(0); else go(index - 1); }),
                () -> a.runOnUiThread(this::toggle),
                () -> a.runOnUiThread(this::next),
                () -> a.runOnUiThread(this::close)
            );
            if (audioOnly && current() != null) {
                Track t = current();
                a.service.updateExternal(t, playing, null);
                Art.load(a, t, 256, b -> {
                    if (b != null && active && audioOnly && current() != null && current().key().equals(t.key())) {
                        a.service.updateExternal(t, playing, b);
                    }
                });
            } else {
                a.service.clearExternal();
            }
        }
        syncNotification();
        a.refreshPlayer();
    }

    private void slideAway() {
        // ভিডিও নিজের ছোট জায়গায় চলে গেছে, তাই এখানে শুধু পাতাটা নামে
        moveAnim = slide(moveAnim, view.getTranslationY(), a.root.getHeight(), a.root.getHeight() - view.getTranslationY(), 0, y -> {
            view.setTranslationY(y);
            a.bars(1 - y / Math.max(1, a.root.getHeight()), tint.top);
            if (y >= a.root.getHeight() && !big) view.setVisibility(View.GONE);
        });
    }

    void close() {
        if (!active) return;
        active = false;
        playing = false;
        if (big) slideAway();
        big = false;
        applyStageVisibility();
        destroy();
        if (a.service != null) a.service.clearExternal();
        a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        a.refreshPlayer();
        a.refreshPage();
    }

    boolean back() {
        if (full != null) {
            WebChromeClient.CustomViewCallback cb = fullDone;
            chrome.onHideCustomView();
            if (cb != null) cb.onCustomViewHidden();
            return true;
        }
        if (wide) {
            wide(false);
            return true;
        }
        if (big && listAt > .5f) {
            listTo(0, 0);
            return true;
        }
        if (big) {
            minimize();
            return true;
        }
        return false;
    }

    // ---------- দেখানো ----------

    void refresh() {
        if (!active || index < 0) return;
        boolean f = Store.isFav(a, current().key());
        Ui.tint(heart, f ? R.drawable.ic_heart : R.drawable.ic_heart_off, f ? Ui.HEART : Ui.TEXT);
        Ui.tint(play, playing ? R.drawable.ic_pause : R.drawable.ic_play, Ui.BG);
        wave.setPlaying(big && audioOnly && playing);
        seek.moving(playing && big);
        Ui.tint(repeat, loop == PlayerService.REPEAT_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat,
                loop == PlayerService.REPEAT_OFF ? Ui.SUB : Ui.ACCENT);
        Ui.tint(shuffle, R.drawable.ic_shuffle, unshuffled != null ? Ui.ACCENT : Ui.SUB);
        count.setText(Ui.bn((index + 1) + " / " + queue.size()));
        near.adapter.notifyDataSetChanged();
        showNext();
        list.changed();
        peek();
        a.refreshPlayer();
    }


    private void syncNotification() {
        if (a.service == null) return;
        if (!active || current() == null) {
            a.service.clearExternal();
            return;
        }
        a.service.bindExternal(
            () -> a.runOnUiThread(() -> { if (pos > 3) seekTo(0); else go(index - 1); }),
            () -> a.runOnUiThread(this::toggle),
            () -> a.runOnUiThread(this::next),
            () -> a.runOnUiThread(this::close)
        );
        a.service.updateExternal(current(), playing, null);
    }

    private void showTime() {
        a.miniChanged();
        if (!big || dragging) return;
        seek.setMax(Math.max(1, (int) dur));
        seek.setProgress((int) pos);
        now.setText(Ui.time((long) (pos * 1000)));
        total.setText(Ui.time((long) (dur * 1000)));
    }

    // ---------- player ----------

    private void js(String code) {
        if (web != null && ready) web.evaluateJavascript(code, null);
    }

    void toggle() {
        boolean wantPlay = !playing;
        userPaused = !wantPlay;
        playing = wantPlay;
        if (web != null) {
            web.evaluateJavascript(wantPlay ? "if(window.pl && pl.playVideo) pl.playVideo();" : "if(window.pl && pl.pauseVideo) pl.pauseVideo();", null);
        }
        refresh();
        syncNotification();
    }

    private void seekTo(float s) {
        pos = Math.max(0, dur > 0 ? Math.min(s, dur) : s);
        js(String.format(Locale.US, "pl.seekTo(%.1f,true)", pos));
        showTime();
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void load(String id) {
        if (!id.matches("[A-Za-z0-9_-]{5,20}")) return;
        asked = id;
        if (web != null) {
            js("pl.loadVideoById('" + id + "')");
            return;
        }
        try {
            web = new BgWebView(a);
        } catch (RuntimeException e) {
            problem();
            return;
        }
        web.setBackgroundColor(0xFF000000);
        web.getSettings().setJavaScriptEnabled(true);
        web.getSettings().setDomStorageEnabled(true);
        web.getSettings().setMediaPlaybackRequiresUserGesture(false);
        web.addJavascriptInterface(new Bridge(), "App");
        web.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (r.isForMainFrame()) {
                    a.openUrl(r.getUrl());
                    return true;
                }
                return false;
            }
        });
        web.setWebChromeClient(chrome);
        stage.addView(web, Ui.fill());
        String origin = "https://" + a.getPackageName();
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<meta name='referrer' content='strict-origin-when-cross-origin'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p{width:100%;height:100%}</style>"
                + "</head><body><div id='p'></div><script>"
                + "Object.defineProperty(document,'hidden',{get:function(){return false;}});Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';}});document.addEventListener('visibilitychange',function(e){e.stopImmediatePropagation();},true);function onYouTubeIframeAPIReady(){window.pl=new YT.Player('p',{width:'100%',height:'100%',videoId:'" + id
                + "',playerVars:{controls:1,rel:0,fs:1,iv_load_policy:3,disablekb:1,autoplay:1,playsinline:1,origin:'" + origin + "'},events:{"
                + "onReady:function(){App.ready();setInterval(function(){"
                + "App.time(pl.getCurrentTime()||0,pl.getDuration()||0)},1000)},"
                + "onStateChange:function(e){App.state(e.data)},"
                + "onError:function(e){App.error(e.data)}}})}"
                + "</script><script src='https://www.youtube.com/iframe_api' onerror='App.error(-1)'></script></body></html>";
        web.loadDataWithBaseURL(origin + "/", html, "text/html", "utf-8", null);
    }

    private void problem() {
        note.setVisibility(View.VISIBLE);
        if (!big) a.toast(L.s("This video can't play here", "এই ভিডিও এখানে চলছে না"));
    }

    private final class Bridge {
        private final String first = asked;

        private void ui(Runnable r) { a.runOnUiThread(() -> { if (active && web != null) r.run(); }); }

        @JavascriptInterface public void ready() {
            ui(() -> {
                ready = true;
                js(first.equals(asked) ? "pl.playVideo()" : "pl.loadVideoById('" + asked + "')");
            });
        }

        @JavascriptInterface public void state(int s) {
            ui(() -> {
                boolean p = (s == 1) || (s == 3 && !userPaused);
                if (p && hidden && !audioOnly) {
                    js("pl.pauseVideo()");
                    return;
                }
                if (p && note.getVisibility() == View.VISIBLE) note.setVisibility(View.GONE);
                if (p != playing) {
                    playing = p;
                    if (p) a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    else a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                    refresh();
                }
                if (s == 2 && (inPip || audioOnly) && !userPaused) { web.postDelayed(() -> { if (!userPaused && active && (inPip || audioOnly)) js("pl.playVideo()"); }, 400); }
                if (s == 0) ended();
            });
        }

        @JavascriptInterface public void time(float p, float d) {
            ui(() -> {
                if (!playing) return;
                pos = p;
                if (d > 0) dur = d;
                showTime();
            });
        }

        @JavascriptInterface public void error(int code) { ui(VideoPage.this::problem); }
    }

    private final class Chrome extends WebChromeClient {
        @Override public void onShowCustomView(View v, CustomViewCallback cb) {
            full = v;
            fullDone = cb;
            v.setBackgroundColor(0xFF000000);
            v.setElevation(Ui.dp(20));
            a.root.addView(v, Ui.fill());
            a.root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }

        @Override public void onHideCustomView() {
            if (full == null) return;
            a.root.removeView(full);
            full = null;
            a.root.setSystemUiVisibility(0);
            a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
    }

    
    void setPip(boolean inPip) {
        wide(false);
        this.inPip = inPip;
        if (inPip) stage.setTranslationY(0);
        else view.post(this::place);
        if (!active) return;
        if (inPip) {
            view.setVisibility(View.GONE);
            audioHero.setVisibility(View.GONE);
            if (stage != null) {
                stage.setClipChildren(true);
                stage.setClipToOutline(true);
            }
            if (web != null) {
                web.setScaleX(1.55f);
                web.setScaleY(1.55f);
            }
            wave.setPlaying(false);
            stage.setAlpha(1f);
            stage.setVisibility(View.VISIBLE);
            stage.setLayoutParams(Ui.frame(-1, -1, Gravity.CENTER));
            stage.setElevation(Ui.dp(30));
        } else if (big) {
            view.setVisibility(View.VISIBLE);
            FrameLayout.LayoutParams p = Ui.frame(-1, videoHeight(), Gravity.TOP);
            p.topMargin = Ui.dp(BAR);
            stage.setLayoutParams(p);
            stage.setElevation(0);
            stage.requestLayout();
            applyStageVisibility();
            stage.postDelayed(() -> {
                if (!this.inPip && active && big) {
                    FrameLayout.LayoutParams np = Ui.frame(-1, videoHeight(), Gravity.TOP);
                    np.topMargin = Ui.dp(BAR);
                    stage.setLayoutParams(np);
                    stage.requestLayout();
                    if (web != null) {
                        web.requestLayout();
                        web.invalidate();
                    }
                    view.requestLayout();
                }
            }, 250);
        } else {
            if (web != null) {
                web.setScaleX(1.0f);
                web.setScaleY(1.0f);
            }
            stage.setElevation(0);
            stage.setAlpha(0f);
            stage.setVisibility(View.GONE);
            applyStageVisibility();
        }
    }

    void pause() { js("pl.pauseVideo()"); }

    void hide() { if (audioOnly) return;
        hidden = true;
        pause();
        if (web != null) web.postDelayed(() -> { if (hidden && web != null) web.onPause(); }, 400);
    }

    void resume() {
        hidden = false;
        if (web != null) web.onResume();
    }

    void destroy() {
        ready = false;
        if (web != null) {
            stage.removeView(web);
            web.destroy();
            web = null;
        }
    }

    /** হালকা অ্যানিমেটেড ওয়েভফর্ম ভিজ্যুয়ালাইজার (YMusic Audio-only স্টাইল)। */
    
    private final class BgWebView extends WebView {
        BgWebView(Context c) { super(c); }

        @Override
        protected void onWindowVisibilityChanged(int visibility) {
            if ((audioOnly || inPip) && visibility != View.VISIBLE) {
                super.onWindowVisibilityChanged(View.VISIBLE);
                return;
            }
            super.onWindowVisibilityChanged(visibility);
        }
    }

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

    private String lastSugFor = "";
    private String mixFor = "";     // যে গানের রেডিও দিয়ে তালিকা বদলাবে
    private String radioOf = "";    // sug-এ এখন যে গানের রেডিও আছে
    private void loadSimilarSongs(Track t) {
        if (t == null || t.videoId == null || t.videoId.isEmpty() || t.videoId.equals(lastSugFor)) return;
        lastSugFor = t.videoId;
        new Thread(() -> {
            List<YTMusicClient.Track> rel = YTMusicClient.getRelatedSongs(t.videoId);
            if (rel.isEmpty()) return;
            List<Track> found = new ArrayList<>();
            for (YTMusicClient.Track r : rel) {
                Track nt = new Track(r.videoId, r.title, r.artist, r.thumbnailUrl, 0, "");
                found.add(nt);
            }
            a.runOnUiThread(() -> {
                Track now = current();
                if (now == null || !now.key().equals(t.key())) return;   // ততক্ষণে অন্য গান
                radioOf = sugOf = t.key();
                sug = new ArrayList<>(found);
                stripFor = "";
                showNext();
                boolean mix = mixFor.equals(t.key()) && Store.flag(a, "autoplay", true);
                if (mix) {
                    mixFor = "";
                    queue.clear();
                    queue.add(now);
                    index = 0;
                    unshuffled = null;
                }
                if (queue.size() <= 1 && Store.flag(a, "autoplay", true)) {
                    java.util.Set<String> in = new java.util.HashSet<>();
                    for (Track q : queue) in.add(q.key());
                    for (Track x : found) {
                        if (queue.size() >= 25) break;
                        if (!in.add(x.key())) continue;
                        queue.add(x);
                        if (unshuffled != null) unshuffled.add(x);
                    }
                    refresh();
                    if (mix) {
                        list.changed();
                        list.setSelection(0);
                    }
                }
            });
        }).start();
    }


    private void loadMoodQueue(String mood) {
        Track t = current();
        if (t == null) return;
        if ("All".equals(mood)) {
            lastSugFor = "";
            loadSimilarSongs(t);
            return;
        }
        String q = (t.artist == null || t.artist.isEmpty() ? t.title : t.artist) + " " + mood + " songs";
        new Thread(() -> {
            try {
                List<YTMusicClient.Track> rel = YTMusicClient.searchSongs(q);
                if (rel == null || rel.isEmpty()) return;
                List<Track> found = new ArrayList<>();
                for (YTMusicClient.Track r : rel) {
                    found.add(new Track(r.videoId, r.title, r.artist, r.thumbnailUrl, 0, ""));
                }
                a.runOnUiThread(() -> {
                    Track cur = current();
                    if (cur == null) return;
                    queue.clear();
                    queue.add(cur);
                    index = 0;
                    java.util.Set<String> in = new java.util.HashSet<>();
                    in.add(cur.key());
                    for (Track x : found) {
                        if (queue.size() >= 16) break;
                        if (!in.add(x.key())) continue;
                        queue.add(x);
                    }
                    unshuffled = null;
                    refresh();
                    list.changed();
                });
            } catch (Exception ignored) {}
        }).start();
    }

}
