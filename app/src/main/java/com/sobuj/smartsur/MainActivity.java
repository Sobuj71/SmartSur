package com.sobuj.smartsur;

import android.Manifest;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** মূল পর্দা: উপরের বার, side menu, পাতা ও নিচের ছোট player। */
public class MainActivity extends Activity {

    private static final int REQ = 7;
    static final int HOME = 0, DISCOVER = 1, LIBRARY = 2, TASTE = 3, FAV = 4, LISTS = 5, HISTORY = 6, MINE = 7,
            SETTINGS = 8, ACCOUNT = 9;
    private static final int[] NAV = {HOME, DISCOVER, TASTE, ACCOUNT};
    private static String[] menu() {
        return new String[]{L.s("Home", "হোম"), L.s("Explore", "আবিষ্কার"), L.s("Phone songs", "ফোনের গান"), L.s("Taste", "বাছাই"), L.s("Favorites", "পছন্দ"), L.s("Playlists", "প্লেলিস্ট"), L.s("History", "আবার শুনুন"), L.s("My YouTube", "আমার YouTube"),
            L.s("Settings", "সেটিংস"), L.s("Account", "অ্যাকাউন্ট")};
    }
    private static final int[] ICONS = {R.drawable.ic_home, R.drawable.ic_explore, R.drawable.ic_library, R.drawable.ic_playlist_add_on, R.drawable.ic_heart,
            R.drawable.ic_playlist, R.drawable.ic_history, R.drawable.ic_person, R.drawable.ic_tune, R.drawable.ic_person_on};
    private static final int[] QUIET = {R.drawable.ic_home_off, R.drawable.ic_explore_off, R.drawable.ic_library_off, R.drawable.ic_playlist_add,
            0, 0, 0, 0, 0, R.drawable.ic_person};   // নিচের বারে বন্ধ অবস্থা
    private static final List<Integer> past = new ArrayList<>();   // Back চাপলে যে পাতাগুলোয় ফেরা
    private long backAt = 0;
    private static int reopen = -1;   // থিম বদলালে একই পাতায় ফেরা

    /** একটি পাতা। */
    private static final class Page {
        String title;
        View view;
        int root = -1;
        int glow = 0;   // ওপরের আভার রঙ
        boolean ownBar = false;
        Runnable refresh = () -> { };
        Runnable reload;   // নিচে টেনে রিফ্রেশ; null হলে টানা যাবে না
        Runnable player = () -> { };
        java.util.function.BooleanSupplier back = () -> false;   // পাতার ভেতরের কিছু আগে বন্ধ করার থাকলে
    }

    private interface Source { List<Track> get(); }

    FrameLayout root;
    private Ui.Backdrop backdrop;
    private View miniCard;
    PlayerService service;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Page> stack = new ArrayList<>();
    private boolean loaded = false, restored = false;
    private Runnable onService;

    private NavBar nav;
    private LinearLayout topBar, mini;
    private FrameLayout content;
    private View miniLine;
    private ImageView navBtn, logo, menuBtn, miniArt, miniPlay, miniClose;
    private TextView barTitle, miniTitle, miniSub;
    private NowPlaying nowPlaying;
    private VideoPage video;
    private Toast toast;
    private String miniOf = "";   // ছোট player-এর রঙ কোন গানের
    private boolean miniHidden = false;   // গান বন্ধ করলে ছোট player সরে, আবার বাজলে ফেরে
    private boolean visible = false, installOnReturn = false;
    private static String offered = "";

    private final ServiceConnection conn = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName n, IBinder b) {
            service = ((PlayerService.LocalBinder) b).service();
            service.setListener(new PlayerService.Listener() {
                @Override public void onChanged() { refreshPlayer(); }
                @Override public void onError(String m) { toast(m); }
                @Override public void onSleep() { video.pause(); }
            });
            restoreQueue();
            refreshPlayer();
            if (onService != null) onService.run();
            onService = null;
        }
        @Override public void onServiceDisconnected(ComponentName n) { service = null; }
    };

    private final Runnable ticker = new Runnable() {
        @Override public void run() {
            if (service != null && service.current() != null) {
                miniLine.invalidate();
                if (service.isPlaying()) nowPlaying.tick();
            }
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        t0 = android.os.SystemClock.elapsedRealtime();
        Ui.init(this);
        Backup.watch(this);
        Backup.pulled = () -> handler.post(() -> {
            kept.clear();
            if (onScreen() && !video.active()) refreshPage();
        });
        Taste.init(this);
        backdrop = new Ui.Backdrop();
        getWindow().setBackgroundDrawable(backdrop);
        getWindow().setStatusBarColor(0);
        getWindow().setNavigationBarColor(0);
        if (Build.VERSION.SDK_INT >= 29) getWindow().setNavigationBarContrastEnforced(false);
        getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        root = new FrameLayout(this);
        if (Ui.light) {
            int f = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) f |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            getWindow().getDecorView().setSystemUiVisibility(f);
        }
        lap("init");
        handler.postDelayed(() -> {
            fastScreen();
            new Thread(() -> { Art.trim(getApplicationContext()); YouTube.tidy(getApplicationContext()); }).start();
        }, 1500);
        buildShell();
        lap("shell");
        nowPlaying = new NowPlaying(this);
        root.addView(nowPlaying.view, Ui.fill());
        lap("player");
        video = new VideoPage(this);
        lap("video");
        root.addView(video.view, Ui.fill());
        root.addView(video.stage);
        setContentView(root);

        bindService(new Intent(this, PlayerService.class), conn, BIND_AUTO_CREATE);
        int first = reopen >= 0 ? reopen : HOME;
        if (reopen < 0) past.clear();
        reopen = -1;
        lap("rest");
        showRoot(first);
        lap("page");
        if (!hasAudio()) {
            requestPermissions(perms(), REQ);
        } else if (Build.VERSION.SDK_INT >= 33 && !Store.flag(this, "asked_notes", false)
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Store.setFlag(this, "asked_notes", true);   // গানের অনুমতি আগে থেকে থাকলে এটা কখনো চাওয়াই হতো না
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ);
        }
        openFromNotification(getIntent());
        handler.post(ticker);
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        openFromNotification(i);
    }

    /** ফোনের পর্দা ৯০/১২০Hz হলে সেটাই চাওয়া; অনেক ফোন নিজে থেকে অ্যাপকে ৬০Hz-এ রাখে। */
    @SuppressWarnings("deprecation")
    private void fastScreen() {
        android.view.Display d = getWindowManager().getDefaultDisplay();
        android.view.Display.Mode now = d.getMode(), best = now;
        for (android.view.Display.Mode m : d.getSupportedModes()) {
            if (m.getPhysicalWidth() == now.getPhysicalWidth() && m.getPhysicalHeight() == now.getPhysicalHeight()
                    && m.getRefreshRate() > best.getRefreshRate()) best = m;
        }
        WindowManager.LayoutParams p = getWindow().getAttributes();
        p.preferredDisplayModeId = Store.flag(this, "fast_screen", true) ? best.getModeId() : 0;
        getWindow().setAttributes(p);
    }

    private long t0;

    /** শুধু পরীক্ষার build-এ: খোলার কোন ধাপে কত সময়। */
    private void lap(String what) {
        if (!BuildConfig.DEBUG) return;
        long n = android.os.SystemClock.elapsedRealtime();
        android.util.Log.i("SmartSurPerf", what + "=" + (n - t0));
        t0 = n;
    }

    private void openFromNotification(Intent i) {
        if (i == null || !i.getBooleanExtra("player", false)) return;
        i.removeExtra("player");
        whenService(() -> root.post(() -> nowPlaying.open()));
    }

    private void whenService(Runnable r) {
        if (service != null) r.run();
        else onService = r;
    }

    // ---------- কাঠামো ----------

    private void buildShell() {
        LinearLayout main = Ui.col(this);
        topBar = Ui.row(this);
        topBar.setPadding(Ui.dp(8), Ui.dp(12), Ui.dp(8), Ui.dp(8));
        navBtn = Ui.circle(this, R.drawable.ic_back, L.s("Back", "ফিরে যান"), v -> onBackPressed());
        topBar.addView(navBtn, Ui.lp(Ui.dp(44), Ui.dp(44)));
        logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo_mark);
        topBar.addView(logo, Ui.lp(Ui.dp(40), Ui.dp(40), 8, 0, 4, 0));
        barTitle = Ui.oneLine(Ui.text(this, "", 22, Ui.TEXT, true));
        barTitle.setTypeface(Ui.BOLD);
        LinearLayout.LayoutParams tp = Ui.grow();
        tp.setMarginStart(Ui.dp(8));
        topBar.addView(barTitle, tp);
        topBar.addView(Ui.circle(this, R.drawable.ic_search, L.s("Search", "খুঁজুন"), v -> openSearch("", 1)),
                Ui.lp(Ui.dp(44), Ui.dp(44)));
        menuBtn = Ui.icon(this, R.drawable.ic_person, Ui.TEXT, L.s("Menu", "মেনু"), v -> openMenu());
        menuBtn.setClipToOutline(true);
        menuBtn.setOutlineProvider(new android.view.ViewOutlineProvider() {   // ছোঁয়ার জায়গা ৪৮, দেখা যায় ৩২
            @Override public void getOutline(View v, android.graphics.Outline o) {
                o.setOval(Ui.dp(8), Ui.dp(8), v.getWidth() - Ui.dp(8), v.getHeight() - Ui.dp(8));
            }
        });
        topBar.addView(menuBtn, Ui.lp(Ui.dp(48), Ui.dp(48)));
        avatar();
        main.addView(topBar);
        content = new FrameLayout(this);
        main.addView(content, new LinearLayout.LayoutParams(-1, 0, 1f));

        mini = Ui.col(this);
        mini.setBackground(miniPlate(Ui.BAR));
        // গান কতটা হয়েছে: নিচে সরু দাগ, মাথায় ছোট বিন্দু
        miniLine = new View(this) {
            private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(android.graphics.Canvas c) {
                if (service == null) return;
                boolean v = video.active();
                float part = v ? video.progress() : service.live() ? 0
                        : service.getPosition() / (float) Math.max(1, service.getDuration());
                float y = getHeight() / 2f, w = getWidth() - Ui.dp(6), x = Ui.dp(3) + w * Math.max(0, Math.min(1, part)) - Ui.dp(0);
                paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
                paint.setStrokeWidth(Ui.dp(2));
                paint.setColor(Ui.alpha(Ui.TEXT, 46));
                c.drawLine(Ui.dp(3), y, Ui.dp(3) + w, y, paint);
                if (part <= 0) return;
                paint.setColor(Ui.ACCENT);
                c.drawLine(Ui.dp(3), y, x, y, paint);
                paint.setColor(Ui.TEXT);
                c.drawCircle(x, y, Ui.dp(3), paint);
            }
        };
        LinearLayout r = Ui.row(this);
        r.setBackground(Ui.ripple(null, 0));
        r.setPadding(Ui.dp(10), Ui.dp(10), Ui.dp(4), Ui.dp(4));
        miniArt = new ImageView(this);
        miniArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clip(miniArt, 12);
        r.addView(miniArt, Ui.lp(Ui.dp(50), Ui.dp(50)));
        LinearLayout c = Ui.col(this);
        miniTitle = Ui.oneLine(Ui.text(this, "", 15, Ui.TEXT, true));
        miniSub = Ui.oneLine(Ui.text(this, "", 13, Ui.SUB, false));
        c.addView(miniTitle);
        c.addView(miniSub);
        LinearLayout.LayoutParams cp = Ui.grow();
        cp.setMarginStart(Ui.dp(12));
        r.addView(c, cp);
        miniPlay = Ui.icon(this, R.drawable.ic_play, Ui.TEXT, L.s("Play or pause", "চালান বা থামান"), v -> {
            if (video.active()) video.toggle(); else service.toggle();
        });
        miniPlay.setPadding(Ui.dp(11), Ui.dp(11), Ui.dp(11), Ui.dp(11));
        r.addView(miniPlay, Ui.lp(Ui.dp(48), Ui.dp(48)));
        r.addView(Ui.icon(this, R.drawable.ic_next, Ui.TEXT, L.s("Next track", "পরের গান"), v -> {
            if (video.active()) video.next(); else service.next();
        }), Ui.lp(Ui.dp(48), Ui.dp(48)));
        miniClose = Ui.icon(this, R.drawable.ic_close, Ui.SUB, L.s("Close", "বন্ধ করুন"), v -> {
            if (video.active()) {
                video.close();
            } else {
                miniHidden = true;
                service.close();
                refreshPlayer();
            }
        });
        miniClose.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(12), Ui.dp(12));
        r.addView(miniClose, Ui.lp(Ui.dp(40), Ui.dp(48)));
        r.setOnClickListener(v -> { if (video.active()) video.expand(); else nowPlaying.open(); });
        r.setOnTouchListener(new Drag() {
            @Override void start(boolean side) { if (!side && !video.active()) nowPlaying.grab(); }
            @Override void to(float d, boolean side) {
                if (side) r.setTranslationX(d * .6f);
                else if (!video.active()) nowPlaying.pull(-d);
            }
            @Override void end(float d, float v, boolean side) {
                if (!side) {
                    if (!video.active()) nowPlaying.release(-d, v);
                    else if (d < 0) video.expand();
                    return;
                }
                r.animate().translationX(0).setDuration(200).start();
                if (Math.abs(d) < Ui.dp(70)) return;
                if (video.active()) { if (d < 0) video.next(); }
                else if (d < 0) service.next();
                else service.prev();
            }
        });
        r.setContentDescription(L.s("Open player", "player খুলুন"));
        mini.addView(r);
        mini.addView(miniLine, Ui.lp(-1, Ui.dp(8), 12, 0, 12, 6));
        mini.setVisibility(View.GONE);
        Ui.clip(mini, 22);
        // নিচে ভাসমান দুটো পাত: চলতি গান, তার নিচে পাতার বোতাম
        LinearLayout dock = Ui.col(this);
        dock.setPadding(Ui.dp(12), Ui.dp(4), Ui.dp(12), Ui.dp(10));
        dock.addView(mini, Ui.lp(-1, -2, 0, 0, 0, 8));
        nav = new NavBar(this);
        dock.setClipChildren(false);
        dock.setClipToPadding(false);
        main.setClipChildren(false);
        nav.setPadding(Ui.dp(6), Ui.dp(6), Ui.dp(6), Ui.dp(6));
        android.graphics.drawable.GradientDrawable ng = Ui.round(Ui.BAR, 34);
        ng.setStroke(Ui.dp(1), Ui.alpha(Ui.TEXT, 20));
        nav.setBackground(Ui.glassy ? Glass.plate(Glass.FILL, 34) : ng);
        dock.addView(nav, Ui.lp(-1, -2));
        content.setFadingEdgeLength(0);
        main.addView(dock);
        getWindow().setNavigationBarColor(Ui.glassy ? 0 : Ui.BG);
        root.addView(main, Ui.fill());
    }

    private static android.graphics.drawable.Drawable miniPlate(int color) {
        if (Ui.glassy) return Glass.plate(color == Ui.BAR ? 0xB31C242C : Ui.alpha(color, 0xB3), 28);
        android.graphics.drawable.GradientDrawable g = Ui.round(color, 22);
        g.setStroke(Ui.dp(1), Ui.alpha(Ui.TEXT, 26));
        return g;
    }

    private static String greeting() {
        int h = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return h >= 5 && h < 12 ? L.s("Good morning", "সুপ্রভাত") : h >= 12 && h < 17 ? L.s("Good afternoon", "শুভ অপরাহ্ন")
                : h >= 17 && h < 21 ? L.s("Good evening", "শুভ সন্ধ্যা") : L.s("Good night", "শুভ রাত্রি");
    }

    /** নিচের বার: সবচেয়ে লাগা পাঁচটা পাতা। */
    private void drawNav() {
        nav.setVisibility(top().ownBar ? View.GONE : View.VISIBLE);   // খোঁজার সময় keyboard-এর জায়গা লাগে
        nav.removeAllViews();
        int cur = stack.get(0).root;
        int[] lit = new int[NAV.length], dim = new int[NAV.length];
        int sel = -1;   // বারে নেই এমন পাতায় গোলক থাকে না
        for (int n = 0; n < NAV.length; n++) {
            int id = NAV[n];
            lit[n] = ICONS[id];
            dim[n] = QUIET[id];
            if (id == cur) sel = n;
            boolean on = id == cur;
            LinearLayout c = Ui.col(this);
            c.setGravity(Gravity.CENTER);
            ImageView i = Ui.icon(this, on ? ICONS[id] : QUIET[id], on ? Ui.TEXT : Ui.SUB, null, null);
            i.setPadding(0, 0, 0, 0);
            c.addView(i, Ui.lp(Ui.dp(24), Ui.dp(24)));
            TextView name = Ui.oneLine(Ui.text(this, menu()[id], 11, on ? Ui.TEXT : Ui.SUB, true));
            name.setGravity(Gravity.CENTER);
            c.addView(name, Ui.lp(-1, -2, 0, 3, 0, 0));
                        c.setSelected(on);
            c.setOnClickListener(v -> { if (id != stack.get(0).root || stack.size() > 1) openRoot(id); else toTop(top().view); });
            nav.addView(c, new LinearLayout.LayoutParams(0, Ui.dp(54), 1f));
        }
        nav.show(sel, lit, dim);
    }

    /** sign in করা থাকলে নিজের ছবি, নাহলে মানুষের চিহ্ন। */
    private void avatar() {
        String u = Account.on(this) ? Store.str(this, "yt_pic") : "";
        int p = Ui.dp(u.isEmpty() ? 12 : 8);
        menuBtn.setBackground(Ui.ripple(new android.graphics.drawable.InsetDrawable(Ui.glass(16, true), Ui.dp(8)), 24));
        menuBtn.setPadding(p, p, p, p);   // পটভূমি বসানোর পরে, নাহলে inset-এর padding থেকে যায়
        if (u.isEmpty()) {
            Ui.tint(menuBtn, R.drawable.ic_person, Ui.TEXT);
        } else {
            menuBtn.setImageTintList(null);
            Art.into(menuBtn, new Track("me" + u.hashCode(), "", "", u, 0, ""), 160);
        }
    }

    private void openMenu() {
        Ui.Sheet s = new Ui.Sheet(this, "SmartSur", L.s("Version ", "সংস্করণ ") + BuildConfig.VERSION_NAME);
        for (int id : new int[]{LIBRARY, MINE, FAV, LISTS, HISTORY, SETTINGS}) {
            s.item(ICONS[id], menu()[id], null, false, () -> go(id));
        }
        s.show();
    }

    // ---------- পাতা বদল ----------

    /** player যতটা উঠেছে, ওপর-নিচের সিস্টেম বার ততটা তার রঙে। */
    void bars(float k, int color) {
        int a = (int) (255 * Math.max(0, Math.min(1, k)));
        getWindow().setStatusBarColor(Ui.alpha(color, a));
        getWindow().setNavigationBarColor(Ui.glassy ? 0 : Ui.BG);
    }

    void go(int id) {
        if (id == LIBRARY) openSub(id);
        else openRoot(id);
    }

    /** নিচের বারে নেই এমন পাতা: এখনকার পাতার ওপরে খোলে, Back-এ ফেরে। */
    private void openSub(int id) {
        Page p = kept.get(id);
        if (p == null) {
            p = makeRoot(id);
            kept.put(id, p);
        }
        if (stack.contains(p)) return;
        p.root = id;
        p.title = menu()[id];
        push(p);
    }

    /** শিল্পী বাছার পুরো পাতা। */
    void openArtistPicker() {
        Page p = new Page();
        p.ownBar = true;
        p.view = Artists.picker(this);
        push(p);
    }

    /** বাছা শেষ: কিছু বাছা থাকলে গান খোঁজার পর্দা, তারপর হোম। */
    void finishPicking() {
        if (Taste.artists(this).isEmpty()) {
            onBackPressed();
            return;
        }
        View[] wait = new View[1];
        wait[0] = Artists.finding(this, () -> {
            root.removeView(wait[0]);
            kept.remove(HOME);
            kept.remove(TASTE);
            openRoot(HOME);
        });
        root.addView(wait[0], Ui.fill());
    }

    /** বাছাই বা প্লেলিস্ট বদলালে হোম নতুন করে সাজবে। */
    void tasteChanged() { kept.remove(HOME); }

    private Runnable afterSignIn;   // sign in হয়ে ফিরলে যে কাজটা করা হবে

    /** like আর প্লেলিস্ট অ্যাকাউন্টে জমা থাকে, তাই আগে sign in। */
    void needAccount(Runnable then) {
        if (Backup.account(this)) {
            then.run();
            return;
        }
        new Ui.Sheet(this, L.s("Sign in to your account", "অ্যাকাউন্টে sign in করুন"),
                L.s("Likes and playlists are saved to your SmartSur account.", "like ও প্লেলিস্ট আপনার SmartSur অ্যাকাউন্টে জমা থাকে।"))
                .buttons(L.s("Later", "পরে"), null, L.s("Sign in", "Sign in"), () -> {
                    afterSignIn = then;
                    openAccount();
                }).show();
    }

    void openAccount() { startActivity(new Intent(this, CloudBackupActivity.class)); }

    private Page home() {
        Page p = new Page();
        Home h = new Home(this, false);
        h.onTone = c -> { p.glow = c; if (!stack.isEmpty() && top() == p) backdrop.glow(c); };
        p.glow = h.tone;
        boolean[] first = {true};
        androidx.swiperefreshlayout.widget.SwipeRefreshLayout srl = new androidx.swiperefreshlayout.widget.SwipeRefreshLayout(this);
        srl.setColorSchemeColors(Ui.ACCENT, Ui.TEXT);
        srl.setProgressBackgroundColorSchemeColor(Ui.SURFACE);
        srl.addView(h.view);
        srl.setOnRefreshListener(() -> {
            h.reload();
            handler.postDelayed(() -> srl.setRefreshing(false), 1200);
        });
        p.view = srl;
        p.refresh = () -> { if (first[0]) first[0] = false; else h.refresh(); };
        p.player = h::player;
        return p;
    }

    /** হোম থেকে খোলা গানের তালিকা: মিক্স, নতুন যোগ হওয়া ইত্যাদি। */
    void openSongs(String name, List<Track> l) {
        Page p = tracksPage(name, () -> l, R.drawable.ic_playlist, L.s("No songs here", "এখানে কোনো গান নেই"), "");
        p.title = "";
        push(p);
    }

    boolean onScreen() { return visible; }

    Track playingTrack() { return video.active() ? video.current() : current(); }

    private void openRoot(int id) {
        int from = stack.isEmpty() ? id : stack.get(0).root;
        past.remove(Integer.valueOf(from));
        if (id == HOME) past.clear();
        else if (from != id) past.add(from);
        past.remove(Integer.valueOf(id));
        showRoot(id);
    }

    private final java.util.Map<Integer, Page> kept = new java.util.HashMap<>();   // খোলা পাতা রেখে দেওয়া: ফিরলে সঙ্গে সঙ্গে, আগের জায়গায়

    private void showRoot(int id) {
        stack.clear();
        Page p = kept.get(id);
        if (p == null) {
            p = makeRoot(id);
            p.root = id;
            if (id != SETTINGS && id != MINE) kept.put(id, p);
        }
        p.title = id == HOME ? "SmartSur" : menu()[id];
        push(p);
    }

    /** খোলা পাতার বোতামে আবার চাপলে ওপরে ফেরা। */
    private static boolean toTop(View v) {
        if (!v.isShown()) return false;
        if (v instanceof ScrollView) {
            ((ScrollView) v).smoothScrollTo(0, 0);
            return true;
        }
        if (v instanceof android.widget.AbsListView) {
            ((android.widget.AbsListView) v).smoothScrollToPositionFromTop(0, 0, 260);
            return true;
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (toTop(((ViewGroup) v).getChildAt(i))) return true;
        return false;
    }


    private Page wrapRefresh(Page p) {
        if (p == null || p.view == null) return p;
        androidx.swiperefreshlayout.widget.SwipeRefreshLayout srl = new androidx.swiperefreshlayout.widget.SwipeRefreshLayout(this);
        srl.setColorSchemeColors(Ui.ACCENT, Ui.TEXT);
        srl.setProgressBackgroundColorSchemeColor(Ui.SURFACE);
        srl.addView(p.view);
        // তালিকা ওপরে না থাকলে টান দিলে স্ক্রলই হবে, রিফ্রেশ নয়
        srl.setOnChildScrollUpCallback((parent, child) -> canScrollUp(child));
        srl.setOnRefreshListener(() -> {
            p.reload.run();
            handler.postDelayed(() -> srl.setRefreshing(false), 1200);
        });
        p.view = srl;
        return p;
    }

    private static boolean canScrollUp(View v) {
        if (v.getVisibility() != View.VISIBLE) return false;
        if (v.canScrollVertically(-1)) return true;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (canScrollUp(((ViewGroup) v).getChildAt(i))) return true;
        return false;
    }

    private Page makeRoot(int id) {
        Page p = newRoot(id);
        return p.reload == null ? p : wrapRefresh(p);
    }

    private Page newRoot(int id) {
        return id == HOME ? home() : id == DISCOVER ? discover() : id == LIBRARY ? library() : id == LISTS ? playlists()
                : id == SETTINGS ? settings() : id == MINE ? mine() : id == TASTE ? taste() : id == ACCOUNT ? account()
                : id == FAV ? tracksPage(null, () -> Library.resolve(this, sortedFavs()),
                        R.drawable.ic_heart_off, L.s("No favorites yet", "এখনো কোনো পছন্দ নেই"), L.s("Tap the thumbs up on a song to add it here.", "গানের 'পছন্দ' বোতামে চাপলে এখানে জমা হবে।"))
                : tracksPage(null, () -> Library.resolve(this, Store.recent(this)),
                        R.drawable.ic_history, L.s("Nothing played yet", "এখনো কিছু শোনেননি"), L.s("Songs you play will appear here.", "যা শুনবেন, তা এখানে জমা হবে।"));
    }

    private List<String> sortedFavs() {
        List<String> l = new ArrayList<>(Store.favs(this));
        Collections.sort(l);
        return l;
    }

    private void push(Page p) {
        stack.add(p);
        show();
    }

    private void show() {
        Page p = stack.get(stack.size() - 1);
        boolean first = content.getChildCount() == 0;   // অ্যাপ খোলার সময় নয়, শুধু পাতা বদলে
        content.removeAllViews();
        content.addView(p.view, Ui.fill());
        p.view.animate().cancel();
        p.view.setAlpha(first ? 1 : 0);
        p.view.setTranslationY(first ? 0 : Ui.dp(14));
        if (!first) p.view.animate().alpha(1).translationY(0).setDuration(190)
                .setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
        topBar.setVisibility(p.ownBar ? View.GONE : View.VISIBLE);
        boolean sub = stack.size() > 1;
        barTitle.setText(p.title);
        barTitle.setTextSize(sub ? 20 : p.root == HOME ? 24 : 32);
        backdrop.glow(p.glow);
        navBtn.setVisibility(sub ? View.VISIBLE : View.GONE);
        menuBtn.setVisibility(sub ? View.GONE : View.VISIBLE);
        logo.setVisibility(!sub && p.root == HOME ? View.VISIBLE : View.GONE);
        drawNav();
        p.refresh.run();
        p.player.run();
    }

    private Page top() { return stack.get(stack.size() - 1); }

    void refreshPage() {
        top().refresh.run();
        video.refresh();
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (video.back()) return;
        if (nowPlaying.isOpen()) nowPlaying.back();
        else if (top().back.getAsBoolean()) {
            hideKeyboard();
        } else if (stack.size() > 1) {
            hideKeyboard();
            stack.remove(stack.size() - 1);
            show();
        } else if (!past.isEmpty()) {
            showRoot(past.remove(past.size() - 1));
        } else if (stack.get(0).root != HOME) {
            showRoot(HOME);
        } else if (System.currentTimeMillis() - backAt < 2500) {
            if (toast != null) toast.cancel();
            backAt = 0;
            moveTaskToBack(true);
        } else {
            // ভুলে একবার বেশি চাপলে যেন অ্যাপ বন্ধ না হয়
            backAt = System.currentTimeMillis();
            toast(L.s("Press back again to exit", "বের হতে আবার Back চাপুন"));
        }
    }

    // ---------- আবিষ্কার ----------

    private Page discover() {
        Page p = new Page();
        LinearLayout v = Ui.col(this);
        Lists.Online on = new Lists.Online(this);
        String[] region = {"BD", "IN", "PK", "US"};
        FrameLayout box = new FrameLayout(this);
        View[] home = {picks()};
        int[] tab = {0};
        Ui.Pick load = i -> {
            tab[0] = i;
            box.removeAllViews();
            box.addView(i == 0 ? home[0] : on.view);
            if (i > 0) on.load(tok -> YouTube.popular(this, region[i - 1], tok));
        };
        v.addView(Ui.tabs(this, new String[]{L.s("Picks", "বাছাই"), L.s("Bangladesh", "বাংলাদেশ"), L.s("India", "ভারত"), L.s("Pakistan", "পাকিস্তান"), L.s("World", "বিশ্ব")}, 0, load));
        v.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));
        p.view = v;
        p.player = on.adapter::notifyDataSetChanged;
        p.reload = () -> {
            if (tab[0] == 0) home[0] = picks();
            load.at(tab[0]);
        };
        load.at(0);
        return p;
    }

    /** সাজানো প্লেলিস্ট, শিরোনামে চাপলে খোলে। বন্ধ অংশ খোলার আগে কিছু আনে না। */
    private View picks() {
        String[][] sec = {{L.s("Bangla hits", "বাংলা হিট"), "bangla hit songs playlist"},
                {L.s("90s Hindi", "নব্বইয়ের হিন্দি"), "90s bollywood hits playlist"},
                {L.s("Bangla lofi", "বাংলা লোফি"), "bangla lofi songs playlist"},
                {L.s("Romantic Hindi", "রোমান্টিক হিন্দি"), "bollywood romantic songs playlist"},
                {L.s("Bangla band", "বাংলা ব্যান্ড"), "bangla band songs playlist"},
                {L.s("Rabindra Sangeet", "রবীন্দ্রসঙ্গীত"), "rabindra sangeet playlist"},
                {L.s("Islamic gojol", "ইসলামিক গজল"), "bangla islamic gojol playlist"},
                {L.s("English hits", "ইংরেজি হিট"), "english pop hits playlist"}};
        ScrollView sc = new ScrollView(this);
        LinearLayout v = Ui.col(this);
        v.setPadding(0, 0, 0, Ui.dp(16));
        v.addView(big(L.s("Moods & genres", "মেজাজ ও ধরন")), Ui.lp(-1, -2, 16, 12, 16, 12));
        String[][] mood = Home.moodList();
        int[] edge = {0xFFB5475B, 0xFF2F7F77, 0xFF4C64A6, 0xFFB8722C, 0xFF67539E, 0xFFB24A35, 0xFF33784D, 0xFF9A7A26, 0xFF82488F, 0xFF93384E, 0xFF667F2C, 0xFF2B7199};
        for (int i = 0; i < mood.length; i += 2) {
            LinearLayout r = Ui.row(this);
            r.setPadding(Ui.dp(12), 0, Ui.dp(12), 0);
            for (int k = i; k < i + 2; k++) {
                String find = mood[k][1];
                LinearLayout c = Ui.row(this);
                c.setBackground(Ui.ripple(Ui.glassy ? Glass.plate(Ui.alpha(edge[k % edge.length], 0x80), 22)
                        : Ui.round(Ui.mix(Ui.BAR, edge[k % edge.length], Ui.light ? .28f : .62f), 22), 22));
                c.addView(Ui.oneLine(Ui.text(this, mood[k][0], 15, Ui.TEXT, true)), Ui.lp(-1, -2, 16, 0, 8, 0));
                c.setOnClickListener(x -> openSearch(find, 1));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Ui.dp(68), 1f);
                p.setMargins(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
                r.addView(c, p);
            }
            v.addView(r);
        }
        for (int i = 0; i < sec.length; i++) {
            String q = sec[i][1];
            LinearLayout h = Ui.row(this);
            h.setBackground(Ui.ripple(null, 0));
            h.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(8), Ui.dp(4));
            h.addView(big(sec[i][0]), Ui.grow());
            ImageView arrow = Ui.icon(this, R.drawable.ic_down, Ui.SUB, null, null);
            h.addView(arrow, Ui.lp(Ui.dp(48), Ui.dp(48)));
            LinearLayout body = Ui.col(this);
            Ui.Pick open = on -> {
                body.setVisibility(on == 1 ? View.VISIBLE : View.GONE);
                arrow.setRotation(on == 1 ? 180 : 0);
                if (on == 1 && body.getChildCount() == 0) Lists.playlists(this, body, q, 4);
            };
            h.setOnClickListener(x -> open.at(body.getVisibility() == View.VISIBLE ? 0 : 1));
            open.at(i < 2 ? 1 : 0);
            v.addView(h);
            v.addView(body);
        }
        sc.addView(v);
        return sc;
    }

    private TextView big(String s) {
        TextView t = Ui.oneLine(Ui.text(this, s, 21, Ui.TEXT, true));
        t.setTypeface(Ui.BOLD);
        return t;
    }

    // ---------- বাছাই ও অ্যাকাউন্ট ----------

    private Page taste() {
        Page p = new Page();
        p.view = Taste.view(this);
        return p;
    }

    private Page account() {
        Page p = new Page();
        FrameLayout box = new FrameLayout(this);
        p.view = box;
        p.refresh = () -> {
            box.removeAllViews();
            box.addView(AccountPage.view(this));
        };
        return p;
    }

    /** গানটা YouTube Music অ্যাপে; অ্যাপ না থাকলে browser-এ। */
    void openYtMusic(Track t) {
        Uri u = Uri.parse("https://music.youtube.com/watch?v=" + t.videoId);
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u).setPackage("com.google.android.apps.youtube.music"));
        } catch (ActivityNotFoundException e) {
            openUrl(u);
        }
    }

    // ---------- আমার YouTube ----------

    private Page mine() {
        Page p = new Page();
        FrameLayout box = new FrameLayout(this);
        p.view = box;
        Boolean[] shown = {null};
        p.refresh = () -> {
            boolean on = Account.on(this);
            if (shown[0] != null && shown[0] == on) return;
            shown[0] = on;
            box.removeAllViews();
            box.addView(on ? myYoutube() : signInPage());
        };
        return p;
    }

    private View signInPage() {
        ScrollView sc = new ScrollView(this);
        LinearLayout v = Ui.col(this);
        v.setPadding(Ui.dp(20), Ui.dp(20), Ui.dp(20), Ui.dp(24));
        LinearLayout h = Ui.row(this);
        ImageView i = Ui.icon(this, R.drawable.ic_person, Ui.TEXT, null, null);
        i.setBackground(Ui.round(Ui.alpha(Ui.TEXT, 22), 30));
        h.addView(i, Ui.lp(Ui.dp(60), Ui.dp(60)));
        LinearLayout c = Ui.col(this);
        c.addView(Ui.text(this, L.s("Sign in to YouTube", "YouTube-এ sign in"), 21, Ui.TEXT, true));
        c.addView(Ui.text(this, L.s("Bring your own music to SmartSur", "আপনার নিজের গান SmartSur-এ আনুন"), 14, Ui.SUB, false), Ui.lp(-1, -2, 0, 3, 0, 0));
        LinearLayout.LayoutParams cp = Ui.grow();
        cp.setMarginStart(Ui.dp(16));
        h.addView(c, cp);
        v.addView(h);
        v.addView(Ui.line(this), Ui.lp(-1, 1, 0, 24, 0, 16));
        v.addView(Ui.text(this, L.s("Signing in gives you", "Sign in করলে যা পাবেন"), 15, Ui.SUB, true), Ui.lp(-1, -2, 0, 0, 0, 8));
        for (String s : new String[]{L.s("Videos you liked on YouTube", "YouTube-এ like দেওয়া ভিডিও"), L.s("All your playlists, including private ones", "আপনার সব প্লেলিস্ট, private সহ"),
                L.s("New videos from your subscriptions", "Subscribe করা channel-এর নতুন ভিডিও")}) {
            LinearLayout r = Ui.row(this);
            View dot = new View(this);
            dot.setBackground(Ui.round(Ui.TEXT, 5));
            r.addView(dot, Ui.lp(Ui.dp(10), Ui.dp(10), 0, 0, 16, 0));
            r.addView(Ui.text(this, s, 16, Ui.TEXT, false), Ui.grow());
            v.addView(r, Ui.lp(-1, -2, 0, 8, 0, 8));
        }
        TextView b = Ui.pill(this, L.s("Sign in with Google", "Google দিয়ে sign in"), true, x -> Account.signIn(this, this::signedIn));
        b.setTextSize(17);
        b.setPadding(0, Ui.dp(16), 0, Ui.dp(16));
        v.addView(b, Ui.lp(-1, -2, 0, 24, 0, 16));
        v.addView(Ui.text(this, L.s("You enter your password only on Google's own screen; SmartSur never sees it. ", "Password শুধু Google-এর নিজের পর্দায় দেবেন, SmartSur সেটা পায় না। ")
                + L.s("SmartSur asks for view-only access and can't change anything in your account.", "SmartSur শুধু দেখার অনুমতি নেয়, account-এ কিছু বদলাতে পারে না।"), 13, Ui.SUB, false));
        sc.addView(v);
        return sc;
    }

    private void signedIn(String error) {
        if (error != null) {
            new Ui.Sheet(this, L.s("Sign in failed", "Sign in হয়নি"), null).view(Ui.text(this, error, 15, Ui.TEXT, false)).show();
            return;
        }
        kept.remove(HOME);   // হোমে নিজের তালিকা আসবে
        avatar();
        toast(L.s("Signed in", "Sign in হয়েছে"));
        refreshPage();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == LyricView.REQ) {
            if (res == RESULT_OK && data != null && data.getData() != null) nowPlaying.lyricFile(data.getData());
            return;
        }
        if (req != Account.REQ) return;
        if (data == null) signedIn(L.s("Sign in was cancelled", "Sign in বাতিল হয়েছে"));
        else Account.returned(this, data, this::signedIn);
    }

    private View myYoutube() {
        ScrollView sc = new ScrollView(this);
        LinearLayout v = Ui.col(this);
        v.setPadding(0, Ui.dp(8), 0, Ui.dp(16));
        LinearLayout h = Ui.row(this);
        h.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(12), Ui.dp(12));
        ImageView pic = Ui.icon(this, R.drawable.ic_person, Ui.ACCENT, null, null);
        pic.setBackground(Ui.round(Ui.SURFACE, 26));
        Ui.clip(pic, 26);
        h.addView(pic, Ui.lp(Ui.dp(52), Ui.dp(52)));
        TextView name = Ui.oneLine(Ui.text(this, "YouTube account", 18, Ui.TEXT, true));
        LinearLayout.LayoutParams np = Ui.grow();
        np.setMarginStart(Ui.dp(14));
        h.addView(name, np);
        h.addView(Ui.pill(this, "Sign out", false, x -> askSignOut()));
        v.addView(h);
        Runnable fill = () -> {
            String n = Store.str(this, "yt_name"), u = Store.str(this, "yt_pic");
            if (!n.isEmpty()) name.setText(n);
            avatar();
            if (!u.isEmpty()) {
                pic.setImageTintList(null);
                pic.setPadding(0, 0, 0, 0);
                Art.into(pic, new Track("me" + u.hashCode(), n, "", u, 0, ""), 160);
            }
        };
        fill.run();
        new Thread(() -> {
            try {
                YouTube.loadProfile(getApplicationContext());
                handler.post(fill);
            } catch (Exception e) {
                // নাম না এলেও নিচের তালিকা নিজের ত্রুটি দেখাবে
            }
        }).start();
        LinearLayout like = groupRow(R.drawable.ic_heart, L.s("Liked videos", "Like দেওয়া ভিডিও"), L.s("Videos you liked on YouTube", "YouTube-এ যেগুলোতে like দিয়েছেন"), null);
        like.setOnClickListener(x -> openYtPlaylist(new YouTube.Playlist("LL", L.s("Liked videos", "Like দেওয়া ভিডিও"), L.s("My YouTube", "আমার YouTube"), "", 0, true)));
        v.addView(like);
        Context app = getApplicationContext();
        v.addView(Ui.text(this, L.s("My playlists", "আমার প্লেলিস্ট"), 19, Ui.TEXT, true), Ui.lp(-1, -2, 16, 16, 16, 8));
        LinearLayout a = Ui.col(this);
        v.addView(a);
        Lists.playlists(this, a, () -> YouTube.myPlaylists(app), 6, L.s("This account has no playlists", "এই account-এ কোনো প্লেলিস্ট নেই"));
        v.addView(Ui.text(this, L.s("Subscriptions", "Subscribe করা channel"), 19, Ui.TEXT, true), Ui.lp(-1, -2, 16, 16, 16, 8));
        LinearLayout b = Ui.col(this);
        v.addView(b);
        Lists.playlists(this, b, () -> YouTube.subscriptions(app), 6, L.s("No subscriptions", "কোনো channel subscribe করা নেই"));
        sc.addView(v);
        return sc;
    }

    private void askSignOut() {
        Dialogs.confirm(this, L.s("Sign out?", "Sign out করবেন?"), L.s("Songs on your phone and playlists in the app will stay.", "ফোনের গান ও অ্যাপের প্লেলিস্ট থেকে যাবে।"), "Sign out", () -> {
            Account.signOut(this);
            avatar();
            kept.remove(HOME);
            refreshPage();
        });
    }

    /** YouTube প্লেলিস্টের পাতা। */
    void openYtPlaylist(YouTube.Playlist y) {
        nowPlaying.close();
        video.minimize();
        Page p = new Page();
        p.title = L.s("Playlist", "প্লেলিস্ট");
        LinearLayout h = Ui.col(this);
        TextView info = Ui.text(this, (y.count > 0 ? L.n(y.count, "song", "টি গান") + " • " : "") + y.channel, 14, Ui.SUB, false);
        Art.into(cover(h, y.title, info), new Track(y.id, y.title, y.channel, y.thumb, 0, ""), 512);
        LinearLayout r = Ui.row(this);
        r.setGravity(Gravity.CENTER);
        Lists.Online[] on = new Lists.Online[1];
        LinearLayout main = Ui.row(this);
        main.addView(wideButton(R.drawable.ic_play, L.s("Play", "চালান"), L.s("Play all", "সব চালান"), true, x -> playFrom(on[0].adapter.items, 0, false)), new LinearLayout.LayoutParams(0, Ui.dp(52), 1f));
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(0, Ui.dp(52), 1f);
        mp.setMarginStart(Ui.dp(12));
        main.addView(wideButton(R.drawable.ic_shuffle, L.s("Shuffle", "এলোমেলো"), L.s("Shuffle play", "এলোমেলো চালান"), false, x -> playShuffled(on[0].adapter.items)), mp);
        h.addView(main, Ui.lp(-1, -2));
        ImageView save = round(R.drawable.ic_heart_off, L.s("Save playlist", "প্লেলিস্ট জমা রাখুন"), x -> { });
        Runnable mark = () -> {
            boolean s = savedAt(y.id) >= 0;
            Ui.tint(save, s ? R.drawable.ic_heart : R.drawable.ic_heart_off, s ? Ui.HEART : Ui.TEXT);
        };
        save.setOnClickListener(x -> {
            List<String> l = Store.strings(this, "yt_lists");
            int i = savedAt(y.id);
            if (i >= 0) {
                l.remove(i);
                Store.setStrings(this, "yt_lists", l);
                mark.run();
                tasteChanged();
                toast(L.s("Removed from saved", "জমা থেকে সরানো হয়েছে"));
                return;
            }
            needAccount(() -> {
                List<String> now = Store.strings(this, "yt_lists");
                if (savedAt(y.id) < 0) now.add(0, y.json());
                Store.setStrings(this, "yt_lists", now);
                mark.run();
                tasteChanged();
                toast(L.s("Saved to Playlists", "'প্লেলিস্ট' পাতায় জমা হয়েছে"));
            });
        });
        mark.run();
        r.addView(save, Ui.lp(Ui.dp(48), Ui.dp(48), 6, 0, 6, 0));
        r.addView(round(R.drawable.ic_playlist_add, L.s("Copy to my playlist", "নিজের প্লেলিস্টে কপি"), x -> copyAll(on[0].adapter.items)), Ui.lp(Ui.dp(48), Ui.dp(48), 6, 0, 6, 0));
        r.addView(round(R.drawable.ic_share, L.s("Share", "শেয়ার"), x -> startActivity(Intent.createChooser(
                new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, y.title + "\n" + y.url()), L.s("Share", "শেয়ার")))), Ui.lp(Ui.dp(48), Ui.dp(48), 6, 0, 6, 0));
        r.addView(round(R.drawable.ic_open, L.s("Open in YouTube", "YouTube-এ খুলুন"), x -> openUrl(Uri.parse(y.url()))),
                Ui.lp(Ui.dp(48), Ui.dp(48), 6, 0, 6, 0));
        h.addView(r, Ui.lp(-1, -2, 0, 12, 0, 0));
        on[0] = new Lists.Online(this, h, true);
        on[0].load(tok -> YouTube.playlist(this, y, tok));
        p.view = on[0].view;
        p.player = on[0].adapter::notifyDataSetChanged;
        hideKeyboard();
        push(p);
    }

    private int savedAt(String id) {
        List<String> l = Store.strings(this, "yt_lists");
        for (int i = 0; i < l.size(); i++) {
            YouTube.Playlist p = YouTube.Playlist.from(l.get(i));
            if (p != null && p.id.equals(id)) return i;
        }
        return -1;
    }

    // ---------- লাইব্রেরি ----------

    private Page library() {
        Page p = new Page();
        LinearLayout v = Ui.col(this);
        FrameLayout box = new FrameLayout(this);
        int[] tab = {0};
        Home[] you = {null};
        Page lists = playlists();
        Page[] in = new Page[1];
        Runnable fill = () -> {
            box.removeAllViews();
            if (!hasAudio()) {
                box.addView(Ui.empty(this, R.drawable.ic_library, L.s("Permission needed", "গান দেখতে অনুমতি লাগবে"),
                        L.s("Allow audio access to see the songs on your phone.", "ফোনের গান পড়তে অডিও অনুমতি দিন।"), L.s("Allow", "অনুমতি দিন"), this::askAudio));
                in[0] = null;
                return;
            }
            in[0] = tab[0] == 0 ? tracksPage(null, () -> Library.all, R.drawable.ic_note,
                    loaded ? L.s("No songs on this phone", "ফোনে কোনো গান নেই") : L.s("Looking for songs…", "গান খোঁজা হচ্ছে…"),
                    loaded ? L.s("Open Explore to listen from YouTube.", "YouTube থেকে শুনতে 'আবিষ্কার' খুলুন।") : "")
                    : tab[0] == 1 ? lists : tab[0] < 5 ? groups(tab[0] - 2) : new Page();
            if (tab[0] == 5) {
                if (you[0] == null) you[0] = new Home(this, true);
                in[0].view = you[0].view;
                in[0].refresh = you[0]::refresh;
                in[0].player = you[0]::player;
            }
            box.addView(in[0].view);
            in[0].refresh.run();
        };
        View tabs = Ui.tabs(this, new String[]{L.s("Songs", "গান"), L.s("Playlists", "প্লেলিস্ট"), L.s("Albums", "অ্যালবাম"), L.s("Artists", "শিল্পী"), L.s("Folders", "ফোল্ডার"), L.s("For you", "আপনার জন্য")}, 0,
                i -> { tab[0] = i; fill.run(); });
        // ফোনের গান খোঁজা এখানেই: লেখার সাথে সাথে ফল
        LinearLayout find = Ui.row(this);
        find.setBackground(Ui.plate(Ui.BAR, 22));
        find.addView(Ui.icon(this, R.drawable.ic_search, Ui.SUB, null, null), Ui.lp(Ui.dp(44), Ui.dp(44)));
        EditText e = new EditText(this);
        e.setHint(L.s("Search your library", "লাইব্রেরিতে খুঁজুন"));
        e.setHintTextColor(Ui.SUB);
        e.setTextColor(Ui.TEXT);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        e.setBackground(null);
        e.setPadding(0, 0, 0, 0);
        find.addView(e, Ui.grow());
        ImageView wipe = Ui.icon(this, R.drawable.ic_close, Ui.SUB, L.s("Clear search", "খোঁজা মুছুন"), x -> { e.setText(""); e.clearFocus(); hideKeyboard(); });
        wipe.setVisibility(View.GONE);
        find.addView(wipe, Ui.lp(Ui.dp(44), Ui.dp(44)));
        v.setFocusableInTouchMode(true);   // পাতা খুললেই যেন কীবোর্ড না ওঠে
        v.addView(find, Ui.lp(-1, Ui.dp(52), 16, 4, 16, 4));
        v.addView(tabs);
        v.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));
        Lists.Tracks hits = new Lists.Tracks(this, null);
        ListView hitList = Lists.list(this);
        hitList.setAdapter(hits);
        Runnable look = () -> {
            hits.set(Library.search(e.getText().toString()));
            box.removeAllViews();
            box.addView(hits.items.isEmpty() ? Ui.empty(this, R.drawable.ic_search, L.s("Not on this phone", "ফোনে এই গান নেই"),
                    L.s("Look for it online instead.", "অনলাইনে খুঁজে দেখতে পারেন।"), L.s("Search online", "অনলাইনে খুঁজুন"), () -> openSearch(e.getText().toString().trim(), 1)) : hitList);
        };
        java.util.function.BooleanSupplier finding = () -> !e.getText().toString().trim().isEmpty();
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                boolean on = finding.getAsBoolean();
                wipe.setVisibility(on ? View.VISIBLE : View.GONE);
                tabs.setVisibility(on ? View.GONE : View.VISIBLE);
                if (on) look.run(); else fill.run();
            }
        });
        e.setOnEditorActionListener((t, k, x) -> { hideKeyboard(); return true; });
        p.back = () -> {
            boolean on = finding.getAsBoolean();
            if (on) e.setText("");
            return on;
        };
        p.view = v;
        boolean[] was = {false};
        p.refresh = () -> {
            // অনুমতি বা স্ক্যান শেষ হলে নতুন করে, নাহলে স্ক্রল ধরে রেখে
            if (finding.getAsBoolean()) look.run();
            else if (in[0] == null || was[0] != loaded) fill.run(); else in[0].refresh.run();
            was[0] = loaded;
        };
        p.player = () -> { if (finding.getAsBoolean()) hits.notifyDataSetChanged(); else if (in[0] != null) in[0].player.run(); };
        p.reload = () -> {
            if (tab[0] == 5 && you[0] != null) you[0].reload();
            else if (hasAudio()) scan();
        };
        return p;
    }

    private Page groups(int kind) {
        Page p = new Page();
        List<Library.Group> data = new ArrayList<>();
        BaseAdapter ad = new BaseAdapter() {
            @Override public int getCount() { return data.size(); }
            @Override public Object getItem(int i) { return data.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View v, ViewGroup parent) {
                Library.Group g = data.get(i);
                View out = kind == 0 ? albumCard(v, g)
                        : groupRow(kind == 1 ? R.drawable.ic_person : R.drawable.ic_folder, g.name,
                                L.n(g.tracks.size(), "song", "টি গান"), null);
                out.setOnClickListener(x -> openGroup(kind, g.name));
                return out;
            }
        };
        if (kind == 0) {
            GridView gv = new GridView(this);
            gv.setNumColumns(2);
            gv.setHorizontalSpacing(Ui.dp(14));
            gv.setVerticalSpacing(Ui.dp(16));
            gv.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(16));
            gv.setClipToPadding(false);
            gv.setSelector(android.R.color.transparent);
            gv.setAdapter(ad);
            p.view = new FrameLayout(this);
            ((FrameLayout) p.view).addView(gv, Ui.fill());
            withEmpty((FrameLayout) p.view, gv);
        } else {
            ListView l = Lists.list(this);
            l.setAdapter(ad);
            p.view = new FrameLayout(this);
            ((FrameLayout) p.view).addView(l, Ui.fill());
            withEmpty((FrameLayout) p.view, l);
        }
        p.refresh = () -> {
            data.clear();
            data.addAll(Library.groups(kind));
            ad.notifyDataSetChanged();
        };
        return p;
    }

    private void withEmpty(FrameLayout box, android.widget.AdapterView<?> list) {
        View e = Ui.empty(this, R.drawable.ic_note, loaded ? L.s("No songs on this phone", "ফোনে কোনো গান নেই") : L.s("Looking for songs…", "গান খোঁজা হচ্ছে…"), "", null, null);
        box.addView(e, Ui.fill());
        list.setEmptyView(e);
    }

    private View albumCard(View v, Library.Group g) {
        LinearLayout c = (LinearLayout) v;
        if (c == null) {
            c = Ui.col(this);
            ImageView art = new ImageView(this) {
                @Override protected void onMeasure(int w, int h) { super.onMeasure(w, w); }
            };
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            Ui.clip(art, 24);
            c.setBackground(Ui.ripple(null, 12));
            c.addView(art, Ui.lp(-1, -2));
            c.addView(Ui.oneLine(Ui.text(this, "", 15, Ui.TEXT, true)), Ui.lp(-1, -2, 2, 8, 2, 0));
            c.addView(Ui.oneLine(Ui.text(this, "", 13, Ui.SUB, false)), Ui.lp(-1, -2, 2, 1, 2, 0));
        }
        Art.into((ImageView) c.getChildAt(0), g.tracks.get(0), 400);
        ((TextView) c.getChildAt(1)).setText(g.name);
        ((TextView) c.getChildAt(2)).setText(L.n(g.tracks.size(), "song", "টি গান"));
        return c;
    }

    LinearLayout groupRow(int icon, String name, String sub, Runnable more) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(16), Ui.dp(8), Ui.dp(8), Ui.dp(8));
        Ui.card(r, false);
        ImageView i = Ui.icon(this, icon, Ui.TEXT, null, null);
        i.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(16));
        i.setBackground(Ui.round(Ui.alpha(Ui.TEXT, Ui.light ? 14 : 22), icon == R.drawable.ic_person ? 28 : 16));
        r.addView(i, Ui.lp(Ui.dp(56), Ui.dp(56)));
        LinearLayout c = Ui.col(this);
        c.addView(Ui.oneLine(Ui.text(this, name, 16, Ui.TEXT, true)));
        c.addView(Ui.text(this, sub, 13, Ui.SUB, false), Ui.lp(-1, -2, 0, 2, 0, 0));
        LinearLayout.LayoutParams p = Ui.grow();
        p.setMarginStart(Ui.dp(14));
        r.addView(c, p);
        if (more != null) {
            r.addView(Ui.icon(this, R.drawable.ic_more, Ui.SUB, L.s("More options", "আরও অপশন"), v -> more.run()),
                    Ui.lp(Ui.dp(44), Ui.dp(48)));
        }
        return r;
    }

    void openGroup(int kind, String name) {
        nowPlaying.close();
        video.minimize();
        Page p = tracksPage(name, () -> {
            for (Library.Group g : Library.groups(kind)) {
                if (g.name.equalsIgnoreCase(name)) return g.tracks;
            }
            return Collections.emptyList();
        }, R.drawable.ic_note, L.s("No songs here", "এখানে কোনো গান নেই"), "");
        p.title = kind == 0 ? L.s("Album", "অ্যালবাম") : kind == 1 ? L.s("Artist", "শিল্পী") : L.s("Folder", "ফোল্ডার");
        push(p);
    }

    // ---------- প্লেলিস্ট ----------

    /** এখন কী চলছে: 1 YouTube, 2 ফোনের গান, 0 কিছুই না বা রেডিও। */
    private int source() {
        if (video.active()) return 1;
        return service != null && service.current() != null && !service.live() && !miniHidden ? 2 : 0;
    }

    /** YouTube চললে শুধু ফোনের গানের তালিকা, আর ফোনের গান চললে শুধু YouTube-এর তালিকা লুকানো; কিছুই মোছে না। */
    private static boolean fits(List<String> keys, int from) {
        if (from == 0 || keys.isEmpty()) return true;
        for (String k : keys) if (k.startsWith("yt:") == (from == 1)) return true;
        return false;
    }

    private Page playlists() {
        Page p = new Page();
        ScrollView sc = new ScrollView(this);
        LinearLayout v = Ui.col(this);
        v.setPadding(0, Ui.dp(8), 0, Ui.dp(16));
        sc.addView(v);
        p.view = sc;
        int[] made = {-1};
        p.player = () -> { if (made[0] >= 0 && made[0] != source()) p.refresh.run(); };
        p.refresh = () -> {
            int from = made[0] = source();
            boolean hid = false;
            v.removeAllViews();
            LinearLayout add = groupRow(R.drawable.ic_add, L.s("New playlist", "নতুন প্লেলিস্ট"), L.s("Arrange songs your way", "নিজের মতো গান সাজান"), null);
            add.setOnClickListener(x -> Dialogs.newPlaylist(this, this::openPlaylist));
            v.addView(add);
            LinearLayout fav = groupRow(R.drawable.ic_heart, menu()[FAV], L.n(Store.favs(this).size(), "song", "টি গান"), null);
            fav.setOnClickListener(x -> openRoot(FAV));
            v.addView(fav);
            LinearLayout old = groupRow(R.drawable.ic_history, L.s("Recently played", "সম্প্রতি শোনা"), L.n(Store.recent(this).size(), "song", "টি গান"), null);
            old.setOnClickListener(x -> openRoot(HISTORY));
            v.addView(old);
            for (String n : Store.playlistNames(this)) {
                if (!fits(Store.playlistKeys(this, n), from)) {
                    hid = true;
                    continue;
                }
                LinearLayout r = groupRow(R.drawable.ic_playlist, n,
                        L.n(Store.playlistKeys(this, n).size(), "song", "টি গান"), () -> playlistMenu(n));
                r.setOnClickListener(x -> openPlaylist(n));
                v.addView(r);
            }
            List<String> saved = Store.strings(this, "yt_lists");
            if (from == 2 && !saved.isEmpty()) {
                hid = true;
                saved = new ArrayList<>();
            }
            if (!saved.isEmpty()) {
                v.addView(Ui.text(this, L.s("Saved from YouTube", "YouTube থেকে জমা রাখা"), 18, Ui.TEXT, true), Ui.lp(-1, -2, 16, 16, 16, 8));
            }
            for (String j : saved) {
                YouTube.Playlist y = YouTube.Playlist.from(j);
                if (y != null) v.addView(Lists.playlistRow(this, y));
            }
            if (hid) v.addView(Ui.text(this, from == 1 ? L.s("YouTube is playing, so playlists of phone songs are hidden. Nothing is deleted.", "YouTube চলছে, তাই ফোনের গানের প্লেলিস্ট এখন লুকানো। কিছু মোছেনি।")
                    : L.s("A phone song is playing, so YouTube playlists are hidden. Nothing is deleted.", "ফোনের গান চলছে, তাই YouTube-এর প্লেলিস্ট এখন লুকানো। কিছু মোছেনি।"), 13, Ui.SUB, false), Ui.lp(-1, -2, 16, 16, 16, 8));
        };
        return p;
    }

    void openPlaylist(String name) {
        Page p = tracksPage(name, () -> Library.resolve(this, Store.playlistKeys(this, name)),
                R.drawable.ic_playlist_add, L.s("This playlist is empty", "প্লেলিস্ট এখনো ফাঁকা"),
                L.s("Tap the three dots on any song and choose 'Add to playlist'.", "যেকোনো গানের তিন বিন্দুতে চেপে 'প্লেলিস্টে যোগ' বেছে নিন।"), name);
        p.title = L.s("Playlist", "প্লেলিস্ট");
        push(p);
    }

    private void playlistMenu(String n) {
        new Ui.Sheet(this, n, null)
                .item(R.drawable.ic_edit, L.s("Rename", "নাম বদলান"), null, false, () -> Dialogs.ask(this, L.s("Rename", "নাম বদলান"), n, L.s("Save", "রাখুন"), to -> {
                    if (!to.equals(n) && !Store.renamePlaylist(this, n, to)) toast(L.s("A playlist with this name already exists", "এই নামে প্লেলিস্ট আগে থেকেই আছে"));
                    refreshPage();
                }))
                .item(R.drawable.ic_delete, L.s("Delete playlist", "প্লেলিস্ট মুছুন"), null, false, () -> Dialogs.confirm(this,
                        L.s("Delete '" + n + "'?", "'" + n + "' মুছবেন?"), L.s("Only this list is deleted, not the song files.", "গানের ফাইল মুছবে না, শুধু এই তালিকা মুছবে।"), L.s("Delete", "মুছুন"), () -> {
                            Store.deletePlaylist(this, n);
                            refreshPage();
                        }))
                .show();
    }

    // ---------- গানের তালিকার পাতা ----------

    private Page tracksPage(String heading, Source src, int icon, String none, String hint) {
        return tracksPage(heading, src, icon, none, hint, null);
    }

    private Page tracksPage(String heading, Source src, int icon, String none, String hint, String playlist) {
        Page p = new Page();
        FrameLayout box = new FrameLayout(this);
        Lists.Tracks ad = new Lists.Tracks(this, playlist);
        ad.mix = icon == R.drawable.ic_history;
        ListView l = Lists.list(this);
        LinearLayout head = Ui.col(this);
        TextView info = Ui.text(this, "", 14, Ui.SUB, false);
        ImageView cover = heading == null ? null : cover(head, heading, info);
        LinearLayout r = Ui.row(this);
        ImageView hero = null;
        if (heading == null) {
            head.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(16), Ui.dp(8));
            FrameLayout card = new FrameLayout(this);
            Ui.clip(card, 26);
            card.setBackgroundColor(Ui.BAR);
            hero = new Pic(this);
            hero.setScaleType(ImageView.ScaleType.CENTER_CROP);
            card.addView(hero, Ui.fill());
            View shade = new View(this);
            shade.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.BOTTOM_TOP,
                    new int[]{0xF0000000, 0x8C000000, 0x33000000}));
            card.addView(shade, Ui.fill());
            LinearLayout words = Ui.col(this);
            TextView name = Ui.oneLine(Ui.text(this, headName(icon, playlist), 23, 0xFFFFFFFF, true));
            name.setTypeface(Ui.BOLD);
            words.addView(name);
            info.setTextColor(0xCCFFFFFF);
            words.addView(info, Ui.lp(-2, -2, 0, 4, 0, 0));
            r.addView(words, Ui.grow());
            if (playlist == null && icon == R.drawable.ic_note) {
                r.addView(overArt(R.drawable.ic_sort, L.s("Sort", "সাজান"), v -> sortMenu()), Ui.lp(Ui.dp(44), Ui.dp(44), 0, 0, 8, 0));
            }
            r.addView(overArt(R.drawable.ic_shuffle, L.s("Shuffle play", "এলোমেলো চালান"), v -> playShuffled(ad.items)), Ui.lp(Ui.dp(44), Ui.dp(44), 0, 0, 10, 0));
            ImageView play = Ui.icon(this, R.drawable.ic_play, 0xFF000000, L.s("Play all", "সব চালান"), v -> playFrom(ad.items, 0, false));
            play.setBackground(Ui.ripple(Ui.round(0xFFFFFFFF, 30), 30));
            play.setPadding(Ui.dp(15), Ui.dp(15), Ui.dp(15), Ui.dp(15));
            Ui.press(play);
            r.addView(play, Ui.lp(Ui.dp(56), Ui.dp(56)));
            r.setPadding(Ui.dp(18), 0, Ui.dp(14), Ui.dp(14));
            card.addView(r, Ui.frame(-1, -2, Gravity.BOTTOM));
            head.addView(card, Ui.lp(-1, Ui.dp(148)));
        } else {
            r.setGravity(Gravity.CENTER);
            r.addView(wideButton(R.drawable.ic_play, L.s("Play", "চালান"), L.s("Play all", "সব চালান"), true, v -> playFrom(ad.items, 0, false)), new LinearLayout.LayoutParams(0, Ui.dp(52), 1f));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, Ui.dp(52), 1f);
            sp.setMarginStart(Ui.dp(12));
            r.addView(wideButton(R.drawable.ic_shuffle, L.s("Shuffle", "এলোমেলো"), L.s("Shuffle play", "এলোমেলো চালান"), false, v -> playShuffled(ad.items)), sp);
        }
        ImageView art = hero;
        if (heading != null) {
            head.addView(r, Ui.lp(-1, -2));
            LinearLayout copy = wideButton(R.drawable.ic_playlist_add, L.s("Save as playlist", "প্লেলিস্ট করে রাখুন"), L.s("Copy to a new playlist", "নতুন প্লেলিস্টে কপি"), false, v -> copyAll(ad.items));
            copy.setPadding(Ui.dp(22), 0, Ui.dp(22), 0);
            head.addView(copy, Ui.lp(-2, Ui.dp(46), 0, 12, 0, 0));
        }
        l.addHeaderView(head, null, false);
        l.setAdapter(ad);
        p.view = box;
        p.refresh = () -> {
            List<Track> data = src.get();
            ad.set(data);
            long ms = 0;
            for (Track t : data) ms += t.duration;
            if (cover != null && !data.isEmpty()) {
                Art.into(cover, data.get(0), 512);
                Art.load(this, data.get(0), 160, b -> {
                    p.glow = Ui.toneOf(b);
                    if (!stack.isEmpty() && top() == p) backdrop.glow(p.glow);
                });
            }
            if (art != null) {
                if (data.isEmpty()) art.setImageDrawable(null);
                else Art.into(art, data.get(0), 512);
            }
            long min = ms / 60000;
            info.setText(L.n(data.size(), "song", "টি গান") + " · " + (min >= 60 ? Ui.bn(min / 60) + L.s(" hr ", " ঘণ্টা ") : "")
                    + Ui.bn(min % 60) + L.s(" min", " মিনিট"));
            View want = data.isEmpty() ? Ui.empty(this, icon, none, hint, null, null) : l;
            if (want != l || box.getChildCount() == 0 || box.getChildAt(0) != l) {
                box.removeAllViews();
                box.addView(want);
            }
        };
        p.player = ad::notifyDataSetChanged;
        return p;
    }

    /** পাতার মাথা: মাঝখানে বড় ছবি, নিচে নাম ও তথ্য। */
    private ImageView cover(LinearLayout head, String name, TextView info) {
        head.setPadding(Ui.dp(24), Ui.dp(8), Ui.dp(24), Ui.dp(20));
        head.setGravity(Gravity.CENTER_HORIZONTAL);
        FrameLayout f = new FrameLayout(this);
        Ui.clip(f, 24);
        f.setBackgroundColor(Ui.SURFACE);
        ImageView i = new Pic(this);
        i.setScaleType(ImageView.ScaleType.CENTER_CROP);
        f.addView(i, Ui.fill());
        int side = Math.min(Ui.dp(300), getResources().getDisplayMetrics().widthPixels - Ui.dp(96));
        head.addView(f, Ui.lp(side, side));
        TextView t = Ui.text(this, name, 28, Ui.TEXT, true);
        t.setTypeface(Ui.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setMaxLines(2);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        head.addView(t, Ui.lp(-1, -2, 0, 20, 0, 0));
        info.setGravity(Gravity.CENTER);
        head.addView(info, Ui.lp(-1, -2, 0, 6, 0, 20));
        return i;
    }

    /** ছবি ও লেখাসহ চওড়া গোল বোতাম; filled হলে সাদা পাত। */
    private LinearLayout wideButton(int icon, String text, String label, boolean filled, View.OnClickListener l) {
        LinearLayout b = Ui.row(this);
        b.setGravity(Gravity.CENTER);
        int ink = filled ? Ui.BG : Ui.TEXT;
        b.setBackground(Ui.ripple(Ui.round(filled ? Ui.TEXT : Ui.alpha(Ui.TEXT, Ui.light ? 16 : 28), 28), 28));
        ImageView i = Ui.icon(this, icon, ink, null, null);
        i.setPadding(0, 0, 0, 0);
        b.addView(i, Ui.lp(Ui.dp(20), Ui.dp(20), 0, 0, 8, 0));
        b.addView(Ui.oneLine(Ui.text(this, text, 16, ink, true)));
        b.setContentDescription(label);
        b.setOnClickListener(l);
        Ui.press(b);
        return b;
    }

    private ImageView round(int icon, String label, View.OnClickListener l) {
        ImageView v = Ui.icon(this, icon, Ui.TEXT, label, l);
        v.setBackground(Ui.ripple(Ui.glass(24, false), 24));
        return v;
    }

    private ImageView overArt(int icon, String label, View.OnClickListener l) {
        ImageView v = Ui.icon(this, icon, 0xFFFFFFFF, label, l);
        v.setBackground(Ui.ripple(Ui.round(0x33FFFFFF, 22), 22));
        v.setPadding(Ui.dp(11), Ui.dp(11), Ui.dp(11), Ui.dp(11));
        return v;
    }

    private String headName(int icon, String playlist) {
        return icon == R.drawable.ic_heart_off ? L.s("Liked songs", "পছন্দের গান")
                : icon == R.drawable.ic_history ? L.s("Recently played", "সম্প্রতি শোনা") : L.s("All songs", "সব গান");
    }

    private void copyAll(List<Track> from) {
        List<Track> l = new ArrayList<>(from);
        if (l.isEmpty()) return;
        Dialogs.newPlaylist(this, n -> {
            for (Track k : l) {
                Store.remember(this, k);
                Store.addToPlaylist(this, n, k.key());
            }
            toast(L.s(L.n(l.size(), "song", "") + " saved to '" + n + "'", Ui.bn(l.size()) + "টি গান '" + n + "'-এ রাখা হয়েছে"));
        });
    }

    /** একই শিল্পী বা অ্যালবামের গান আগে, তারপর বাকিগুলো থেকে কয়েকটা। */
    List<Track> near(Track t) { return Library.near(t); }

    /** একটা গান থেকে মিক্স: আগে একই শিল্পী ও অ্যালবাম, তারপর বাকি গান এলোমেলো। */
    void startMix(Track t) {
        List<Track> l = near(t);
        l.add(0, t);
        playFrom(l, 0, false);
        toast(L.s("Mix started", "মিক্স চালু হয়েছে"));
    }

    private void sortMenu() {
        Dialogs.choose(this, L.s("Sort by", "যেভাবে সাজাবেন"), new String[]{L.s("Name", "নাম অনুযায়ী"), L.s("Newest first", "নতুন আগে"), L.s("Artist", "শিল্পী অনুযায়ী"), L.s("Longest first", "লম্বা আগে")},
                (int) Store.num(this, "sort", 0), i -> {
                    Store.setNum(this, "sort", i);
                    Library.sort(Library.all, i);
                    refreshPage();
                });
    }

    // ---------- খোঁজা ----------

    /** অনলাইনে খোঁজা; tab 1 গান, 2 প্লেলিস্ট। ফোনের গান খোঁজা লাইব্রেরির ভেতরে। */
    void openSearch(String q, int tab) {
        nowPlaying.close();
        video.minimize();
        if (top().ownBar) stack.remove(stack.size() - 1);
        Page p = new Page();
        p.ownBar = true;
        LinearLayout v = Ui.col(this);
        LinearLayout top = Ui.row(this);
        top.setPadding(Ui.dp(12), Ui.dp(12), Ui.dp(16), 0);
        ImageView up = Ui.circle(this, R.drawable.ic_back, L.s("Back", "ফিরে যান"), x -> onBackPressed());
        up.setBackground(Ui.ripple(Ui.round(Ui.alpha(Ui.TEXT, 22), 22), 22));
        top.addView(up, Ui.lp(Ui.dp(44), Ui.dp(44), 0, 0, 14, 0));
        TextView name = Ui.text(this, L.s("Search", "খোঁজা"), 32, Ui.TEXT, true);
        name.setTypeface(Ui.BOLD);
        top.addView(name);
        v.addView(top);
        LinearLayout bar = Ui.row(this);
        bar.setPadding(Ui.dp(16), Ui.dp(14), Ui.dp(16), Ui.dp(4));
        EditText e = new EditText(this);
        e.setHint(L.s("Search songs, artists, playlists", "গান, শিল্পী বা প্লেলিস্ট খুঁজুন"));
        e.setHintTextColor(Ui.SUB);
        e.setTextColor(Ui.TEXT);
        e.setTextSize(16);
        e.setSingleLine(true);
        e.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        e.setBackground(Ui.plate(Ui.BAR, 22));
        e.setPadding(Ui.dp(14), Ui.dp(14), Ui.dp(16), Ui.dp(14));
        android.graphics.drawable.Drawable glass = getDrawable(R.drawable.ic_search).mutate();
        glass.setTint(Ui.SUB);
        glass.setBounds(0, 0, Ui.dp(22), Ui.dp(22));
        e.setCompoundDrawables(glass, null, null, null);
        e.setCompoundDrawablePadding(Ui.dp(12));
        bar.addView(e, Ui.grow());
        v.addView(bar);
        FrameLayout box = new FrameLayout(this);
        int[] at = {tab};
        String[] sent = {""};
        Lists.Online on = new Lists.Online(this);
        String[] sentList = {""};
        LinearLayout plBox = Ui.col(this);
        ScrollView pl = new ScrollView(this);
        pl.addView(plBox);
        LinearLayout sugBox = Ui.col(this);
        ScrollView sugScroll = new ScrollView(this);
        sugScroll.addView(sugBox);
        String[] lastSugQuery = {""};
        Runnable[] sugJob = {null};
        Runnable update = () -> {
            String query = e.getText().toString().trim();
            box.removeAllViews();
            if (at[0] == 1 && !query.isEmpty() && query.equals(sent[0])) {
                box.addView(on.view);
            } else if (at[0] == 2 && !query.isEmpty() && query.equals(sentList[0])) {
                box.addView(pl);
            } else if (!query.isEmpty()) {
                box.addView(sugScroll);
                if (!query.equals(lastSugQuery[0])) {
                    lastSugQuery[0] = query;
                    if (sugJob[0] != null) handler.removeCallbacks(sugJob[0]);
                    sugJob[0] = () -> new Thread(() -> {
                        java.util.List<String> list = YTMusicClient.getSearchSuggestions(query);
                        handler.post(() -> {
                            if (!query.equals(e.getText().toString().trim())) return;
                            sugBox.removeAllViews();
                            for (String item : list) {
                                LinearLayout row = Ui.row(this);
                                row.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(20), Ui.dp(4));
                                row.setBackground(Ui.ripple(null, 0));
                                row.addView(Ui.icon(this, R.drawable.ic_search, Ui.SUB, null, null), Ui.lp(Ui.dp(48), Ui.dp(48)));
                                row.addView(Ui.oneLine(Ui.text(this, item, 16, Ui.TEXT, false)), Ui.grow());
                                row.setOnClickListener(x -> {
                                    e.setText(item);
                                    e.setSelection(item.length());
                                    sent[0] = "";
                                    sentList[0] = "";
                                    hideKeyboard();
                                    Store.addSearch(this, item);
                                    if (at[0] == 1) {
                                        sent[0] = item;
                                        on.load(tok -> YouTube.search(this, item, tok));
                                    } else if (at[0] == 2) {
                                        sentList[0] = item;
                                        Lists.playlists(this, plBox, item, 12);
                                    }
                                    box.removeAllViews();
                                    box.addView(at[0] == 1 ? on.view : pl);
                                });
                                sugBox.addView(row);
                            }
                        });
                    }).start();
                    handler.postDelayed(sugJob[0], 250);
                }
            } else {
                lastSugQuery[0] = "";
                box.addView(recentSearches(e));
            }
        };
        Runnable submit = () -> {
            String s = e.getText().toString().trim();
            if (s.isEmpty()) return;
            hideKeyboard();
            Store.addSearch(this, s);
            if (at[0] == 1 && !s.equals(sent[0])) {
                sent[0] = s;
                on.load(tok -> YouTube.search(this, s, tok));
            } else if (at[0] == 2 && !s.equals(sentList[0])) {
                sentList[0] = s;
                Lists.playlists(this, plBox, s, 12);
            }
            update.run();
        };
        v.addView(Ui.tabs(this, new String[]{L.s("Songs", "গান"), L.s("Playlists", "প্লেলিস্ট")}, tab - 1, i -> {
            at[0] = i + 1;
            submit.run();
            update.run();
        }));
        v.addView(box, new LinearLayout.LayoutParams(-1, 0, 1f));
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { update.run(); }
        });
        e.setOnEditorActionListener((t, a, k) -> { submit.run(); return true; });
        e.setTag(submit);
        p.view = v;
        p.player = on.adapter::notifyDataSetChanged;
        push(p);
        e.setText(q);
        e.setSelection(q.length());
        if (q.isEmpty()) {
            e.requestFocus();
            e.postDelayed(() -> getSystemService(InputMethodManager.class)
                    .showSoftInput(e, InputMethodManager.SHOW_IMPLICIT), 150);
        } else {
            submit.run();
        }
    }

    private View recentSearches(EditText e) {
        List<String> old = Store.strings(this, "searches");
        if (old.isEmpty()) {
            return Ui.empty(this, R.drawable.ic_search, L.s("What do you want to hear?", "কী শুনতে চান?"), L.s("Type a name and press search on the keyboard. To find songs on this phone, open Library.", "নাম লিখে কীবোর্ডের খোঁজা বোতাম চাপুন। ফোনের গান খুঁজতে লাইব্রেরি খুলুন।"), null, null);
        }
        ScrollView sc = new ScrollView(this);
        LinearLayout v = Ui.col(this);
        v.setPadding(0, Ui.dp(8), 0, Ui.dp(8));
        for (String s : old) {
            LinearLayout r = Ui.row(this);
            r.setPadding(Ui.dp(16), Ui.dp(4), Ui.dp(20), Ui.dp(4));
            Ui.card(r, false);
            r.addView(Ui.icon(this, R.drawable.ic_history, Ui.SUB, null, null), Ui.lp(Ui.dp(48), Ui.dp(48)));
            r.addView(Ui.oneLine(Ui.text(this, s, 16, Ui.TEXT, false)), Ui.grow());
            r.setOnClickListener(x -> {
                e.setText(s);
                e.setSelection(s.length());
                ((Runnable) e.getTag()).run();
            });
            v.addView(r);
        }
        sc.addView(v);
        return sc;
    }

    void hideKeyboard() {
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(root.getWindowToken(), 0);
    }

    // ---------- সেটিংস ----------

    private Page settings() {
        Page p = new Page();
        ScrollView sc = new ScrollView(this);
        LinearLayout v = Ui.col(this);
        v.setPadding(Ui.dp(16), 0, Ui.dp(16), Ui.dp(24));
        sc.addView(v);
        p.view = sc;
        p.refresh = () -> {
            v.removeAllViews();
            v.addView(about());
            LinearLayout c = section(v, L.s("Appearance", "চেহারা"));
            mark = R.drawable.ic_edit;
            setting(c, "Language / ভাষা", null, value(L.bn ? "বাংলা" : "English"), () -> Dialogs.choose(this,
                    "Language / ভাষা", new String[]{"English", "বাংলা"}, L.bn ? 1 : 0, i -> {
                        L.set(this, i == 1);
                        if (service != null) service.languageChanged();
                        restyle();
                    }));
            int th = (int) Store.num(this, "theme", 0), ac = (int) Store.num(this, "accent", 5);
            String[] styles = {L.s("Classic", "সাধারণ"), L.s("Glass", "কাঁচ (Glass)")};
            int st = Ui.glassy ? 1 : 0;
            mark = R.drawable.ic_album;
            setting(c, L.s("Style", "ধরন"), Ui.glassy ? L.s("Glass is always dark", "কাঁচ ধরন সবসময় গাঢ়") : null, value(styles[st]),
                    () -> Dialogs.choose(this, L.s("Style", "ধরন"), styles, st,
                            i -> { Store.setNum(this, "style", i); restyle(); }));
            if (!Ui.glassy) {
                mark = R.drawable.ic_tune;
                setting(c, L.s("Theme", "থিম"), null, value(Ui.themes()[th]), () -> Dialogs.choose(this, L.s("Theme", "থিম"), Ui.themes(), th,
                        i -> { Store.setNum(this, "theme", i); restyle(); }));
            }
            View dot = new View(this);
            dot.setBackground(Ui.round(Ui.ACCENT, 11));
            dot.setLayoutParams(Ui.lp(Ui.dp(22), Ui.dp(22)));
            mark = R.drawable.ic_palette;
            setting(c, L.s("Accent color", "মূল রঙ"), Ui.accentNames()[ac], dot, () -> Dialogs.choose(this, L.s("Accent color", "মূল রঙ"), Ui.accentNames(), ac,
                    i -> { Store.setNum(this, "accent", i); restyle(); }));

            mark = R.drawable.ic_trending;
            check(c, L.s("Extra smooth motion", "বেশি মসৃণ নড়াচড়া"), L.s("Uses your screen's fastest refresh rate; takes a little more battery", "পর্দার সবচেয়ে দ্রুত গতি (৯০/১২০Hz) ব্যবহার করে; চার্জ একটু বেশি লাগে"),
                    "fast_screen", true, this::fastScreen);

            c = section(v, L.s("Playback", "চালানো"));
            mark = R.drawable.ic_speed;
            setting(c, L.s("Speed & pitch", "গতি ও পিচ"), L.s("Play slower or faster", "ধীরে বা দ্রুত শুনুন"), value(Ui.times(Store.num(this, "speed", 100) / 100f)),
                    () -> Dialogs.speed(this));
            mark = R.drawable.ic_eq;
            setting(c, L.s("Equalizer", "ইকুয়ালাইজার"), L.s("Bass, 3D and presets", "Bass, 3D ও তৈরি করা সেটিং"),
                    value(Store.flag(this, "eq_on", false) ? L.s("On", "চালু") : L.s("Off", "বন্ধ")), () -> Dialogs.equalizer(this));
            mark = R.drawable.ic_sleep;
            setting(c, "Sleep timer", L.s("Stops the music after a set time", "নির্দিষ্ট সময় পরে গান থামবে"), null, () -> Dialogs.sleep(this));
            mark = R.drawable.ic_vol_low;
            check(c, L.s("Pause for other sounds", "অন্য শব্দে থামা"), L.s("Pauses for calls or when another app plays", "কল এলে বা অন্য অ্যাপ বাজলে গান থামবে"), "focus", true, () -> { });
            mark = R.drawable.ic_radio;
            check(c, L.s("Autoplay suggestions", "সাজেশন নিজে চলবে"), L.s("When the list ends, similar songs keep playing", "তালিকা শেষ হলে কাছাকাছি গান চলতে থাকবে"), "autoplay", true, () -> { });
            boolean shown = notes();
            mark = R.drawable.ic_note;
            setting(c, L.s("Notification & lock screen", "নোটিফিকেশন ও লক স্ক্রিন"), shown ? L.s("If controls don't show on the lock screen, allow it here", "লক স্ক্রিনে বোতাম না এলে এখান থেকে অনুমতি দিন")
                            : L.s("Notifications are turned off for SmartSur", "SmartSur-এর নোটিফিকেশন বন্ধ করা আছে"), value(shown ? L.s("On", "চালু") : L.s("Off", "বন্ধ")), this::openNotes);

            c = section(v, L.s("Library", "লাইব্রেরি"));
            mark = R.drawable.ic_folder;
            check(c, L.s("Hide call recordings", "কল রেকর্ডিং লুকান"), Library.hidden > 0
                            ? L.n(Library.hidden, "file", "টি ফাইল") + L.s(" hidden", " এখন লুকানো") : L.s("Keeps recordings and voice notes out of your songs", "রেকর্ডিং ও ভয়েস নোট গানের তালিকায় আসবে না"),
                    "hide_rec", true, this::scan);
            int[] secs = {0, 30, 60, 120};
            String[] names = {L.s("Off", "বন্ধ"), L.s("30 seconds", "৩০ সেকেন্ড"), L.s("1 minute", "১ মিনিট"), L.s("2 minutes", "২ মিনিট")};
            int cur = 0;
            for (int i = 0; i < secs.length; i++) if (secs[i] == Store.num(this, "min_sec", 0)) cur = i;
            int k = cur;
            mark = R.drawable.ic_sort;
            setting(c, L.s("Skip short files", "ছোট ফাইল বাদ"), L.s("Hides audio shorter than this", "এর চেয়ে ছোট অডিও দেখাবে না"), value(names[k]),
                    () -> Dialogs.choose(this, L.s("Skip short files", "ছোট ফাইল বাদ"), names, k, i -> { Store.setNum(this, "min_sec", secs[i]); scan(); }));
            mark = R.drawable.ic_search;
            setting(c, L.s("Rescan songs", "আবার গান খুঁজুন"), L.n(Library.all.size(), "song", "টি গান") + L.s(" found", " আছে"), null, () -> { scan(); toast(L.s("Looking for songs", "গান খোঁজা হচ্ছে")); });
            mark = R.drawable.ic_delete;
            setting(c, L.s("Clear play history", "শোনার হিস্টরি মুছুন"), null, null, () -> Dialogs.confirm(this, L.s("Clear history?", "হিস্টরি মুছবেন?"),
                    L.s("Your History list will be emptied.", "'আবার শুনুন' তালিকা খালি হবে।"), L.s("Delete", "মুছুন"), () -> { Store.clearRecent(this); toast(L.s("History cleared", "হিস্টরি মোছা হয়েছে")); }));

            c = section(v, "Account");
            boolean in = Account.on(this);
            String who = Store.str(this, "yt_name");
            mark = R.drawable.ic_person;
            setting(c, "YouTube account", in ? (who.isEmpty() ? L.s("Signed in", "Sign in করা আছে") : who) : L.s("Bring in your playlists and likes", "নিজের প্লেলিস্ট ও like আনুন"),
                    Ui.pill(this, in ? "Sign out" : "Sign in", !in, x -> { if (in) askSignOut(); else openRoot(MINE); }), null);

            c = section(v, L.s("Updates", "আপডেট"));
            if (Updater.supported()) {
                mark = R.drawable.ic_down;
            check(c, L.s("Auto update", "নিজে থেকে আপডেট"), L.s("Downloads and installs new versions for you", "নতুন সংস্করণ এলে নিজেই নামাবে ও বসাবে"), "auto_update", true, () -> {
                    if (Updater.auto(this)) Updater.check(this);
                });
                TextView b = Ui.pill(this, Updater.state == Updater.READY ? L.s("Install", "বসান") : L.s("Check", "দেখুন"), Updater.state == Updater.READY,
                        x -> { if (Updater.state == Updater.READY) installUpdate(); else Updater.check(this); });
                mark = R.drawable.ic_history;
                setting(c, L.s("Version ", "সংস্করণ ") + BuildConfig.VERSION_NAME, updateText(), b, null);
            } else {
                mark = R.drawable.ic_history;
                setting(c, L.s("Version ", "সংস্করণ ") + BuildConfig.VERSION_NAME, L.s("Updates aren't available in this test build", "এই পরীক্ষামূলক build-এ আপডেট নেই"), null, null);
            }

            c = section(v, L.s("App", "অ্যাপ"));
            String cloudEmail = BackupClient.getEmail(this);
            mark = R.drawable.ic_cloud;
            setting(c, L.s("SmartSur account", "SmartSur অ্যাকাউন্ট"),
                    cloudEmail != null ? cloudEmail + (BackupClient.getToken(this) == null ? L.s(" · sign in again", " · আবার লগইন করুন") : "") : L.s("Your likes, playlists and taste, saved by themselves", "like, প্লেলিস্ট, বাছাই নিজে থেকে জমা থাকে"),
                    null, this::openAccount);
            mark = R.drawable.ic_lock;
            setting(c, L.s("Privacy", "গোপনীয়তা"), L.s("Favorites, playlists and history stay on this phone, unless you sign in to your SmartSur account. Videos and search run through YouTube.", "পছন্দ, প্লেলিস্ট ও হিস্টরি এই ফোনেই থাকে; অ্যাকাউন্টে sign in করলে সেখানেও জমা হয়। ভিডিও ও খোঁজা YouTube-এর মাধ্যমে চলে।"), null, null);
        };
        return p;
    }

    // ---------- আপডেট ----------

    private String updateText() {
        switch (Updater.state) {
            case Updater.CHECKING: return L.s("Checking for a new version…", "নতুন সংস্করণ খোঁজা হচ্ছে…");
            case Updater.LATEST: return L.s("You have the latest version", "এটাই সবচেয়ে নতুন");
            case Updater.DOWNLOADING: return Updater.version + L.s(" is downloading… ", " নামছে… ") + (Updater.progress > 0 ? Updater.progress + "% (" + Updater.sizeText + ")" : Updater.sizeText);
            case Updater.READY: return Updater.version + L.s(" is ready to install", " বসানোর জন্য তৈরি");
            case Updater.INSTALLING: return Updater.version + L.s(" is installing…", " বসছে…");
            case Updater.FAILED: return Updater.error;
            default: return L.s("Check for a new version", "নতুন সংস্করণ আছে কি না দেখুন");
        }
    }

    private void updateChanged() {
        if (top().root == SETTINGS) refreshPage();
        if (Updater.confirm != null && visible) {
            Intent i = Updater.confirm;
            Updater.confirm = null;
            startActivity(i);
        } else if (Updater.state == Updater.READY && visible && Updater.auto(this)
                && !Updater.version.equals(offered)) {
            offered = Updater.version;
            // নীরবে বসানো গেলে অ্যাপ থেকে বেরোলে বসবে, নাহলে একবার জিজ্ঞেস
            if (!Updater.silent(this)) offerUpdate();
        }
    }

    private void offerUpdate() {
        new Ui.Sheet(this, L.s("New update ", "নতুন আপডেট ") + Updater.version, null)
                .view(Ui.text(this, Updater.notes.isEmpty() ? L.s("Installs over the current version. Nothing is deleted.", "আগেরটার ওপরেই বসবে, কিছু মুছবে না।")
                        : Updater.notes + L.s("\n\nInstalls over the current version. Nothing is deleted.", "\n\nআগেরটার ওপরেই বসবে, কিছু মুছবে না।"), 15, Ui.TEXT, false))
                .buttons(L.s("Later", "পরে"), null, L.s("Install", "বসান"), this::installUpdate).show();
    }

    private void installUpdate() {
        if (Updater.allowed(this)) {
            Updater.install(this);
            return;
        }
        new Ui.Sheet(this, L.s("One-time permission needed", "একবার অনুমতি লাগবে"), null)
                .view(Ui.text(this, L.s("On the next screen, turn on the switch for SmartSur and come back. ", "পরের পর্দায় SmartSur-এর পাশের সুইচ চালু করে ফিরে আসুন। ")
                        + L.s("Android needs this before an app can install its own updates.", "এই অনুমতি ছাড়া Android অ্যাপকে নিজের আপডেট বসাতে দেয় না।"), 15, Ui.TEXT, false))
                .buttons(L.s("Later", "পরে"), null, L.s("Open", "খুলুন"), () -> {
                    installOnReturn = true;
                    startActivity(Updater.allowScreen(this));
                }).show();
    }

    /** গান বা ভিডিও না চললে, অ্যাপ থেকে বেরোনোর পর চুপচাপ বসানো। */
    private void installQuietly() {
        if (visible || Updater.state != Updater.READY || !Updater.auto(this) || !Updater.silent(this)) return;
        if (service != null && service.isPlaying() || video.active()) return;
        Updater.install(this);
    }

    private void restyle() {
        reopen = SETTINGS;
        recreate();
    }

    private TextView value(String s) { return Ui.text(this, s, 14, Ui.SUB, false); }

    /** সেটিংসের মাথায় অ্যাপের পরিচয়। */
    private View about() {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(20), Ui.dp(20), Ui.dp(20), Ui.dp(20));
        r.setBackground(Ui.plate(Ui.BAR, 28));
        ImageView i = new ImageView(this);
        i.setImageResource(R.drawable.logo_mark);
        r.addView(i, Ui.lp(Ui.dp(64), Ui.dp(64), 0, 0, 16, 0));
        LinearLayout c = Ui.col(this);
        TextView t = Ui.text(this, "SmartSur", 22, Ui.TEXT, true);
        t.setTypeface(Ui.BOLD);
        c.addView(t);
        c.addView(Ui.text(this, L.n(Library.all.size(), "song", "টি গান") + L.s(" on this phone", " এই ফোনে"), 14, Ui.SUB, false), Ui.lp(-1, -2, 0, 4, 0, 0));
        r.addView(c, Ui.grow());
        r.setLayoutParams(Ui.lp(-1, -2, 0, 8, 0, 0));
        return r;
    }

    private int mark = 0;   // পরের সারির চিহ্ন

    private LinearLayout section(LinearLayout v, String name) {
        TextView h = Ui.text(this, name, 20, Ui.TEXT, true);
        h.setTypeface(Ui.BOLD);
        v.addView(h, Ui.lp(-1, -2, 4, 30, 0, 12));
        LinearLayout c = Ui.col(this);
        v.addView(c);
        return c;
    }

    /** প্রতিটি সারি আলাদা পাত; দলের প্রথম ও শেষটার বাইরের কোনা বড়। */
    private static void corners(LinearLayout c) {
        int n = c.getChildCount();
        for (int i = 0; i < n; i++) {
            float t = Ui.dp(i == 0 ? 26 : 8), b = Ui.dp(i == n - 1 ? 26 : 8);
            float[] radii = {t, t, t, t, b, b, b, b};
            android.graphics.drawable.GradientDrawable plain = Ui.round(Ui.BAR, 0);
            plain.setCornerRadii(radii);
            android.graphics.drawable.Drawable g = Ui.glassy ? new Glass.Plate(Glass.FILL, radii) : plain;
            View v = c.getChildAt(i);
            v.setBackground(v.isClickable() ? Ui.ripple(g, 8) : g);
        }
    }

    private void setting(LinearLayout c, String name, String sub, View end, Runnable act) {
        LinearLayout r = Ui.row(this);
        r.setPadding(Ui.dp(14), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        r.setMinimumHeight(Ui.dp(68));
        int kind = mark;
        ImageView badge = kind == 0 ? null : Ui.badge(this, kind, false);
        if (badge != null) r.addView(badge, Ui.lp(Ui.dp(44), Ui.dp(44), 0, 0, 14, 0));
        mark = 0;
        LinearLayout t = Ui.col(this);
        t.addView(Ui.text(this, name, 16, Ui.TEXT, true));
        if (sub != null) t.addView(Ui.text(this, sub, 13, Ui.SUB, false), Ui.lp(-1, -2, 0, 4, 12, 0));
        r.addView(t, Ui.grow());
        if (end != null) r.addView(end);
        if (act != null) r.setOnClickListener(v -> {
            if (badge != null) Anim.play(badge, kind);
            act.run();
        });
        c.addView(r, Ui.lp(-1, -2, 0, c.getChildCount() == 0 ? 0 : 3, 0, 0));
        corners(c);
    }

    private void check(LinearLayout c, String name, String sub, String key, boolean def, Runnable after) {
        android.widget.Switch s = Dialogs.toggle(this, Store.flag(this, key, def), v -> {
            Store.setFlag(this, key, v == 1);
            after.run();
        });
        s.setContentDescription(name);
        setting(c, name, sub, s, s::toggle);
    }

    // ---------- চালানো ----------

    Track current() { return service == null ? null : service.current(); }

    boolean isCurrent(Track t) {
        if (t.online()) return video.isCurrent(t);
        Track c = current();
        return c != null && c.key().equals(t.key());
    }

    /** তালিকার একটা গানে চাপ (প্লেলিস্ট নয়): অনলাইন গানের পরে YouTube Music-এর সাজেশন চলে। */
    void playSong(List<Track> l, int i) {
        if (i >= 0 && i < l.size() && l.get(i).online()) play(l, i, false, true);
        else playFrom(l, i, false);
    }

    void playFrom(List<Track> l, int i, boolean shuffled) {
        play(l, i, shuffled, false);
    }

    private void play(List<Track> l, int i, boolean shuffled, boolean mix) {
        if (l.isEmpty()) return;
        Track t = l.get(i);
        List<Track> same = new ArrayList<>();
        for (Track x : l) if (x.sameKind(t)) same.add(x);
        int at = same.indexOf(t);
        if (t.online()) {
            video.open(same, at, mix);
        } else {
            whenService(() -> service.setQueue(same, at, shuffled));
        }
    }

    private void playShuffled(List<Track> l) {
        if (l.isEmpty()) return;
        List<Track> c = new ArrayList<>(l);
        Collections.shuffle(c, new Random());
        for (int i = 0; i < c.size(); i++) {
            if (!c.get(i).online() && !c.get(i).radio()) {
                // ফোনের গান থাকলে সেগুলো এলোমেলো বাজে, আর শুরুর ক্রম মনে থাকে
                playFrom(l, l.indexOf(c.get(i)), true);
                return;
            }
        }
        playFrom(c, 0, false);
    }

    boolean videoActive() { return video.active(); }

    void videoSkip(int sec) { video.skipBy(sec); }

    void queueVideo(Track t, boolean next) {
        video.add(t, next);
        toast(next ? L.s("Will play after this video", "এই ভিডিওর পরে চলবে") : L.s("Added to queue", "queue-তে যোগ হয়েছে"));
    }

    void miniChanged() { miniLine.invalidate(); }

    void trackMenu(Track t, String playlist) { Dialogs.track(this, t, playlist); }

    void toggleFav(Track t) {
        if (!Store.isFav(this, t.key()) && !Backup.account(this)) {
            needAccount(() -> toggleFav(t));
            return;
        }
        Store.remember(this, t);
        Store.toggleFav(this, t.key()); if (service != null) service.refresh();
        refreshPlayer();
        refreshPage();
    }

    void refreshPlayer() {
        Track t = current();
        if (video.active() && service != null && service.isPlaying()) {
            video.close();   // ফোনের গান চালু হলে ভিডিও সরে যায়
            return;
        }
        boolean v = video.active();
        Track m = v ? video.current() : t;
        if (v || service != null && service.isPlaying()) miniHidden = false;
        mini.setVisibility(m == null || miniHidden ? View.GONE : View.VISIBLE);
        miniClose.setContentDescription(v ? L.s("Close video", "ভিডিও বন্ধ করুন") : L.s("Stop song", "গান বন্ধ করুন"));
        if (m != null) {
            Art.into(miniArt, m, m.online() ? 320 : 160);
            String key = m.key();
            if (!key.equals(miniOf)) {
                miniOf = key;
                Art.load(this, m, 320, b -> {
                    if (!key.equals(miniOf)) return;
                    mini.setBackground(miniPlate(Ui.mix(Ui.BAR, Ui.toneOf(b), .6f)));
                    backdrop.art(b);
                });
            }
            miniTitle.setText(m.title);
            miniSub.setText(!v && service.live() ? (service.loading() ? L.s("Connecting…", "সংযোগ হচ্ছে…") : L.s("Live radio", "লাইভ রেডিও")) : m.artist);
            boolean on = v ? video.playing() : service.isPlaying();
            Ui.tint(miniPlay, on ? R.drawable.ic_pause : R.drawable.ic_play, Ui.TEXT);
            miniLine.invalidate();
        }
        if (t != null) {
            nowPlaying.refresh();
            nowPlaying.tick();
        }
        top().player.run();
    }

    private void restoreQueue() {
        if (true) return;
        restored = true;
        List<String> keys = Store.strings(this, "queue");
        int i = (int) Store.num(this, "queue_i", -1);
        if (i < 0 || i >= keys.size() || Library.find(this, keys.get(i)) == null) return;
        List<Track> l = Library.resolve(this, keys);
        service.restore(l, l.indexOf(Library.find(this, keys.get(i))), (int) Store.num(this, "queue_p", 0));
    }

    void openUrl(Uri u) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, u));
        } catch (ActivityNotFoundException e) {
            toast(L.s("No app found to open this", "খোলার মতো অ্যাপ পাওয়া যায়নি"));
        }
    }

    private View undoBar;

    /** নিচে ছোট বার: কী হলো, আর এক চাপে আগের অবস্থা। ৫ সেকেন্ড পরে নিজে সরে যায়। */
    void undo(String what, Runnable back) {
        if (undoBar != null) root.removeView(undoBar);
        LinearLayout bar = Ui.row(this);
        bar.setBackground(Ui.round(Ui.TEXT, 20));
        bar.setPadding(Ui.dp(16), 0, Ui.dp(4), 0);
        bar.setElevation(Ui.dp(12));
        bar.setClickable(true);
        bar.addView(Ui.text(this, what, 14, Ui.BG, false), Ui.grow());
        TextView b = Ui.text(this, L.s("Undo", "ফেরান"), 14, Ui.light ? 0xFF8CEBB5 : 0xFF0B5F31, true);
        b.setGravity(Gravity.CENTER);
        b.setMinWidth(Ui.dp(72));
        b.setBackground(Ui.ripple(null, 16));
        b.setOnClickListener(v -> { root.removeView(bar); back.run(); });
        bar.addView(b, Ui.lp(-2, Ui.dp(52)));
        FrameLayout.LayoutParams p = Ui.frame(-1, -2, Gravity.BOTTOM);
        p.setMargins(Ui.dp(12), 0, Ui.dp(12), Ui.dp(96));
        root.addView(bar, p);
        undoBar = bar;
        bar.postDelayed(() -> root.removeView(bar), 5000);
    }

    void toast(String s) {
        if (toast != null) toast.cancel();
        toast = Toast.makeText(this, s, Toast.LENGTH_SHORT);
        toast.show();
    }

    // ---------- অনুমতি ও স্ক্যান ----------

    private static String audioPerm() {
        return Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasAudio() { return checkSelfPermission(audioPerm()) == PackageManager.PERMISSION_GRANTED; }

    /** অ্যাপের নোটিফিকেশন আর গান চালানোর ভাগটা, দুটোই খোলা কি না। */
    private boolean notes() {
        android.app.NotificationManager m = getSystemService(android.app.NotificationManager.class);
        if (!m.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT < 26) return true;
        android.app.NotificationChannel ch = m.getNotificationChannel(PlayerService.CHANNEL);
        return ch == null || ch.getImportance() != android.app.NotificationManager.IMPORTANCE_NONE;
    }

    private void openNotes() {
        Intent i = Build.VERSION.SDK_INT >= 26
                ? new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                : new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getPackageName(), null));
        startActivity(i);
    }

    private static String[] perms() {
        return Build.VERSION.SDK_INT >= 33
                ? new String[]{audioPerm(), Manifest.permission.POST_NOTIFICATIONS} : new String[]{audioPerm()};
    }

    /** দুবার না বললে Android আর জিজ্ঞেস করে না, তখন সেটিংস খুলতে হয়। */
    private void askAudio() {
        if (shouldShowRequestPermissionRationale(audioPerm()) || !Store.flag(this, "asked", false)) {
            requestPermissions(perms(), REQ);
        } else {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        super.onRequestPermissionsResult(code, p, r);
        if (r.length > 0) Store.setFlag(this, "asked", true);
        scan();
    }

    private void scan() {
        if (!hasAudio()) {
            handler.postDelayed(() -> Backup.auto(this), 6000);
            return;
        }
        Context app = getApplicationContext();
        new Thread(() -> {
            int[] hidden = {0};
            List<Track> l = Library.scan(app, hidden);
            handler.post(() -> {
                boolean same = loaded && Library.same(l) && Library.hidden == hidden[0];
                handler.postDelayed(() -> Backup.auto(this), 6000);
                if (same) return;   // কিছু না বদলালে পাতা নতুন করে আঁকার দরকার নেই
                Library.apply(l, hidden[0]);
                Backup.relink(this);
                loaded = true;
                restoreQueue();
                refreshPage();
            });
        }).start();
    }

    @Override
    protected void onStart() {
        super.onStart();
        visible = true;
        Updater.listener = this::updateChanged;
        scan();
        long seen = Store.num(this, "seen_code", 0);
        if (seen != BuildConfig.VERSION_CODE) {
            Store.setNum(this, "seen_code", BuildConfig.VERSION_CODE);
            if (seen > 0) toast("SmartSur " + BuildConfig.VERSION_NAME + L.s(" installed", " বসেছে"));
        }
        Updater.autoCheck(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (Accounts.switched) {   // অন্য অ্যাকাউন্ট বা sign out: আগেরজনের কোনো পাতা থাকবে না
            Accounts.switched = false;
            video.close();
            kept.clear();
            past.clear();
            openRoot(stack.isEmpty() ? HOME : top().root);
            restoreQueue();
            refreshPlayer();
        }
        if (Backup.changed && afterSignIn == null) {   // ব্যাকআপ ফেরানো হয়েছে: থিম, ভাষা ও তালিকা নতুন করে
            Backup.changed = false;
            reopen = stack.isEmpty() ? HOME : top().root;
            recreate();
            return;
        }
        video.resume();
        if (afterSignIn != null) {
            Runnable r = afterSignIn;
            afterSignIn = null;
            if (Backup.account(this)) r.run();
        }
        if (!stack.isEmpty() && top().root == ACCOUNT) refreshPage();
        if (installOnReturn) {
            installOnReturn = false;
            if (Updater.allowed(this)) Updater.install(this);
        } else if (Updater.confirm != null) {
            updateChanged();
        }
    }

    @Override
    protected void onStop() {
        visible = false;
        handler.postDelayed(this::installQuietly, 3000);
        Backup.flush(this);
        super.onStop();
    }

    @Override
    protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (android.os.Build.VERSION.SDK_INT >= 26 && video.active() && video.playing() && !video.audioOnly()) {
            android.app.PictureInPictureParams params = new android.app.PictureInPictureParams.Builder()
                    .setAspectRatio(new android.util.Rational(16, 9))
                    .build();
            enterPictureInPictureMode(params);
        }
    }

    @Override
    public void onPictureInPictureModeChanged(boolean isInPip, android.content.res.Configuration newConfig) {
        super.onPictureInPictureModeChanged(isInPip, newConfig);
        video.setPip(isInPip);
    }

    @Override
    protected void onPause() {
        boolean inPip = android.os.Build.VERSION.SDK_INT >= 24 && isInPictureInPictureMode();
        if (!inPip && !video.audioOnly()) {
            video.hide();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        Updater.listener = null;
        video.destroy();
        if (service != null) service.setListener(null);
        unbindService(conn);
        super.onDestroy();
    }
}
