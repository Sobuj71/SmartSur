package com.sobuj.smartsur;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.PlayerView;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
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

    private static final int BAR = 56, MINI_W = 240, MINI_H = 200;   // YouTube-এর ন্যূনতম মাপ ২০০×২০০

    final LinearLayout view;
    final FrameLayout stage;   // ভিডিওর জায়গা; পাতার উপরে ভাসে, তাই ছোট-বড় করলে ভিডিও থামে না
    private final MainActivity a;
    private final TextView title, sub, note, now, total, count, audioBtn;
    private final ImageView heart, play, repeat, shuffle, art, artBg;
    private final FrameLayout audioHero;
    private final WaveView wave;
    private final SeekBar seek;
    private final Lists.QueueList list;
    private final List<Track> queue = new ArrayList<>();
    private List<Track> unshuffled;
    private final Chrome chrome = new Chrome();
    private WebView web;
    private ExoPlayer exo;
    private PlayerView playerView;
    private final android.os.Handler exoHandler = new android.os.Handler(android.os.Looper.getMainLooper());
    private View full;
    private WebChromeClient.CustomViewCallback fullDone;
    private int index = -1, loop = PlayerService.REPEAT_OFF;
    private boolean active = false, big = false, ready = false, playing = false, dragging = false;
    private boolean hidden = false, audioOnly = false, inPip = false, userPaused = false;
    private float pos = 0, dur = 0;
    private String asked = "", shownArt = "";

    VideoPage(MainActivity a) {
        this.a = a;
        view = Ui.col(a);
        view.setBackgroundColor(Ui.BG);
        view.setClickable(true);
        view.setVisibility(View.GONE);

        // Top Bar (YMusic style: minimize on left; heart, sleep, Audio-only pill, more on right)
        LinearLayout bar = Ui.row(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        bar.addView(Ui.icon(a, R.drawable.ic_down, Ui.TEXT, L.s("Minimize video", "ছোট করুন"), v -> minimize()), sq(44));
        bar.addView(new View(a), Ui.gap());

        heart = Ui.icon(a, R.drawable.ic_heart_off, Ui.TEXT, L.s("Favorite video", "ভিডিও পছন্দ"), v -> a.toggleFav(current()));
        bar.addView(heart, sq(42));
        bar.addView(Ui.icon(a, R.drawable.ic_sleep, Ui.TEXT, L.s("Video sleep timer", "ভিডিওর sleep timer"), v -> Dialogs.sleep(a)), sq(42));

        audioBtn = Ui.text(a, "Audio-only", 12, Ui.TEXT, true);
        audioBtn.setGravity(Gravity.CENTER);
        audioBtn.setPadding(Ui.dp(12), Ui.dp(4), Ui.dp(12), Ui.dp(4));
        audioBtn.setBackground(Ui.ripple(Ui.stroke(Ui.SUB, 16), 16));
        audioBtn.setOnClickListener(v -> setAudioOnly(!audioOnly));
        bar.addView(audioBtn, Ui.lp(-2, Ui.dp(30), 6, 0, 6, 0));
        audioOnly = Store.flag(a, "audio_only", false);

        bar.addView(Ui.icon(a, R.drawable.ic_more, Ui.TEXT, L.s("Video menu", "ভিডিওর মেনু"), v -> a.trackMenu(current(), null)), sq(42));
        view.addView(bar, Ui.lp(-1, Ui.dp(BAR)));

        // Hero slot: video stage sits on top in Video mode; audioHero shows in Audio-only mode
        int vh = videoHeight();
        FrameLayout heroSlot = new FrameLayout(a);
        audioHero = new FrameLayout(a);
        artBg = new ImageView(a);
        artBg.setScaleType(ImageView.ScaleType.CENTER_CROP);
        audioHero.addView(artBg, Ui.fill());
        View shade = new View(a);
        shade.setBackgroundColor(Ui.alpha(Ui.BG, 0x88));
        audioHero.addView(shade, Ui.fill());

        LinearLayout heroRow = Ui.row(a);
        heroRow.setGravity(Gravity.CENTER_VERTICAL);
        heroRow.setPadding(Ui.dp(18), Ui.dp(14), Ui.dp(18), Ui.dp(14));
        int artSize = Math.min(Ui.dp(124), vh - Ui.dp(28));
        art = new ImageView(a);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        Ui.clip(art, 12);
        art.setElevation(Ui.dp(8));
        heroRow.addView(art, Ui.lp(artSize, artSize, 0, 0, 16, 0));
        wave = new WaveView(a);
        heroRow.addView(wave, new LinearLayout.LayoutParams(0, Ui.dp(84), 1f));
        audioHero.addView(heroRow, Ui.fill());
        audioHero.setVisibility(View.GONE);
        heroSlot.addView(audioHero, Ui.fill());
        view.addView(heroSlot, Ui.lp(-1, vh));

        note = Ui.text(a, L.s("This video can't play here. Tap to open it in the YouTube app.", "এই ভিডিও এখানে চলছে না। YouTube অ্যাপে খুলতে এখানে চাপুন।"), 14, Ui.ON_ACCENT, true);
        note.setBackgroundColor(Ui.ACCENT);
        note.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        note.setOnClickListener(v -> a.openUrl(current().uri));
        note.setVisibility(View.GONE);
        view.addView(note);

        // Centered Title & Channel (YMusic clean look)
        LinearLayout names = Ui.col(a);
        names.setGravity(Gravity.CENTER_HORIZONTAL);
        names.setPadding(Ui.dp(24), Ui.dp(16), Ui.dp(24), Ui.dp(6));
        title = Ui.oneLine(Ui.text(a, "", 19, Ui.TEXT, true));
        title.setGravity(Gravity.CENTER);
        title.setEllipsize(android.text.TextUtils.TruncateAt.MARQUEE);
        title.setMarqueeRepeatLimit(-1);
        title.setSelected(true);
        sub = Ui.oneLine(Ui.text(a, "", 13, Ui.SUB, false));
        sub.setGravity(Gravity.CENTER);
        names.addView(title, Ui.lp(-1, -2));
        names.addView(sub, Ui.lp(-1, -2, 0, 4, 0, 0));
        view.addView(names);

        // Seekbar & Time labels
        seek = new SeekBar(a);
        Ui.style(seek);
        seek.setPadding(Ui.dp(20), Ui.dp(10), Ui.dp(20), Ui.dp(4));
        view.addView(seek, Ui.lp(-1, -2));
        LinearLayout times = Ui.row(a);
        times.setPadding(Ui.dp(20), 0, Ui.dp(20), 0);
        now = Ui.text(a, "0:00", 12, Ui.SUB, false);
        total = Ui.text(a, "0:00", 12, Ui.SUB, false);
        times.addView(now, Ui.grow());
        times.addView(total);
        view.addView(times);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { if (user) now.setText(Ui.time(v * 1000L)); }
            @Override public void onStartTrackingTouch(SeekBar b) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar b) { dragging = false; seekTo(b.getProgress()); }
        });

        // Playback Controls (YMusic large white play/pause circle)
        LinearLayout ctl = Ui.row(a);
        ctl.setGravity(Gravity.CENTER);
        ctl.setPadding(Ui.dp(12), Ui.dp(6), Ui.dp(12), Ui.dp(12));
        ctl.addView(Ui.icon(a, R.drawable.ic_rewind, Ui.TEXT, L.s("Video back 10 seconds", "ভিডিও ১০ সেকেন্ড পেছনে"), v -> seekTo(pos - 10)), cell());
        ctl.addView(Ui.icon(a, R.drawable.ic_prev, Ui.TEXT, L.s("Previous video", "আগের ভিডিও"), v -> { if (pos > 3) seekTo(0); else go(index - 1); }), cell());
        play = Ui.icon(a, R.drawable.ic_play, 0xFF1A1A1A, L.s("Play or pause video", "ভিডিও চালান বা থামান"), v -> toggle());
        play.setBackground(Ui.ripple(Ui.round(0xFFF2F2F2, 34), 34));
        play.setPadding(Ui.dp(18), Ui.dp(18), Ui.dp(18), Ui.dp(18));
        play.setScaleType(ImageView.ScaleType.FIT_CENTER);
        ctl.addView(play, Ui.lp(Ui.dp(68), Ui.dp(68), 8, 0, 8, 0));
        ctl.addView(Ui.icon(a, R.drawable.ic_next, Ui.TEXT, L.s("Next video", "পরের ভিডিও"), v -> next()), cell());
        ctl.addView(Ui.icon(a, R.drawable.ic_forward, Ui.TEXT, L.s("Video forward 10 seconds", "ভিডিও ১০ সেকেন্ড সামনে"), v -> seekTo(pos + 10)), cell());
        view.addView(ctl);
        view.addView(Ui.line(a));

        // Queue Header
        LinearLayout up = Ui.row(a);
        up.setGravity(Gravity.CENTER_VERTICAL);
        up.setPadding(Ui.dp(20), 0, Ui.dp(8), 0);
        up.addView(Ui.text(a, L.s("Up next", "এরপর"), 15, Ui.TEXT, true));
        count = Ui.text(a, "", 13, Ui.SUB, false);
        up.addView(count, Ui.lp(-2, -2, 10, 0, 0, 0));
        up.addView(new View(a), Ui.gap());
        repeat = Ui.icon(a, R.drawable.ic_repeat, Ui.SUB, L.s("Repeat video", "ভিডিও বারবার"), v -> { loop = (loop + 1) % 3; refresh(); });
        shuffle = Ui.icon(a, R.drawable.ic_shuffle, Ui.SUB, L.s("Shuffle videos", "ভিডিও এলোমেলো"), v -> toggleShuffle());
        up.addView(repeat, sq(46));
        up.addView(shuffle, sq(46));
        view.addView(up);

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
        view.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));

        stage = new FrameLayout(a);
        stage.setBackgroundColor(0xFF000000);
        stage.setVisibility(View.GONE);
        setAudioOnly(audioOnly);
    }

    private void setAudioOnly(boolean on) {
        audioOnly = on;
        Store.setFlag(a, "audio_only", on);
        audioBtn.setTextColor(on ? 0xFF1A1A1A : Ui.TEXT);
        audioBtn.setBackground(Ui.ripple(on ? Ui.round(0xFFF2F2F2, 16) : Ui.stroke(Ui.SUB, 16), 16));
        applyStageVisibility();
    }

    private void applyStageVisibility() {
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

    private int videoHeight() {
        android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
        return Math.min(m.widthPixels, m.heightPixels) * 9 / 16;
    }

    boolean active() { return active; }
    boolean playing() { return playing; }
    boolean audioOnly() { return audioOnly; }
    boolean isCurrent(Track t) { Track c = current(); return active && c != null && t.key().equals(c.key()); }
    Track current() { return (index >= 0 && index < queue.size()) ? queue.get(index) : null; }
    float progress() { return dur > 0 ? pos / dur : 0; }

    // ---------- queue ----------

    void open(List<Track> l, int i) {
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
            Art.load(a, t, 512, b -> {
                if (!shownArt.equals(t.key())) return;
                art.setImageBitmap(b);
                Bitmap soft = Art.blur(b);
                artBg.setImageBitmap(soft);
            });
        }
        note.setVisibility(View.GONE);
        pos = 0;
        dur = t.duration / 1000f;
        Store.remember(a, t);
        Store.addRecent(a, t.key());
        load(t.videoId);
        showTime();
        refresh();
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
            v.setTranslationY(a.root.getHeight());
            v.animate().translationY(0).setDuration(230).start();
        }
        refresh();
    }

    void minimize() {
        if (!big) return;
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
        a.refreshPlayer();
    }

    private void slideAway() {
        view.animate().translationY(a.root.getHeight()).setDuration(200)
                .withEndAction(() -> { if (!big) view.setVisibility(View.GONE); }).start();
    }

    void close() {
        if (!active) return;
        active = false;
        playing = false;
        if (big) slideAway();
        big = false;
        applyStageVisibility();
        destroy();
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
        Ui.tint(heart, f ? R.drawable.ic_heart : R.drawable.ic_heart_off, f ? Ui.ACCENT : Ui.TEXT);
        Ui.tint(play, playing ? R.drawable.ic_pause : R.drawable.ic_play, 0xFF1A1A1A);
        wave.setPlaying(big && audioOnly && playing);
        Ui.tint(repeat, loop == PlayerService.REPEAT_ONE ? R.drawable.ic_repeat_one : R.drawable.ic_repeat,
                loop == PlayerService.REPEAT_OFF ? Ui.SUB : Ui.ACCENT);
        Ui.tint(shuffle, R.drawable.ic_shuffle, unshuffled != null ? Ui.ACCENT : Ui.SUB);
        count.setText(Ui.bn((index + 1) + " / " + queue.size()));
        list.changed();
        a.refreshPlayer();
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
    }

    private void seekTo(float s) {
        pos = Math.max(0, dur > 0 ? Math.min(s, dur) : s);
        if (exo != null) { exo.seekTo((long)(pos * 1000)); } else { js(String.format(Locale.US, "pl.seekTo(%.1f,true)", pos)); }
        showTime();
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void load(String id) {
        if (!id.matches("[A-Za-z0-9_-]{5,20}")) return;
        asked = id;
        note.setVisibility(View.GONE);
        if (web != null) {
            web.setVisibility(View.GONE);
            try { web.onPause(); } catch (Exception ignored) {}
        }
        if (playerView == null) {
            playerView = new PlayerView(a);
            playerView.setUseController(false);
            playerView.setBackgroundColor(0xFF000000);
            stage.addView(playerView, 0, new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        playerView.setVisibility(View.VISIBLE);
        if (exo == null) {
            exo = new ExoPlayer.Builder(a).build();
            playerView.setPlayer(exo);
            exo.addListener(new Player.Listener() {
                @Override public void onPlaybackStateChanged(int s) {
                    if (s == Player.STATE_READY) {
                        ready = true;
                        playing = exo.isPlaying();
                        pos = exo.getCurrentPosition() / 1000.0f;
                        dur = Math.max(0f, exo.getDuration() / 1000.0f);
                        showTime();
                    } else if (s == Player.STATE_ENDED) {
                        playing = false;
                    }
                }
                @Override public void onIsPlayingChanged(boolean isPlaying) {
                    playing = isPlaying;
                }
                @Override public void onPlayerError(PlaybackException error) {
                    problem();
                }
            });
            exoHandler.postDelayed(new Runnable() {
                @Override public void run() {
                    if (exo != null && playing) {
                        pos = exo.getCurrentPosition() / 1000.0f;
                        dur = Math.max(0f, exo.getDuration() / 1000.0f);
                        showTime();
                    }
                    exoHandler.postDelayed(this, 1000);
                }
            }, 1000);
        }
        new Thread(() -> {
            try {
                StreamExtractor.Result res = StreamExtractor.extract(id);
                if (!id.equals(asked)) return;
                String stream = res.videoUrl != null ? res.videoUrl : (res.hlsUrl != null ? res.hlsUrl : res.audioUrl);
                if (stream == null || stream.isEmpty()) {
                    a.runOnUiThread(this::problem);
                    return;
                }
                a.runOnUiThread(() -> {
                    if (!id.equals(asked) || exo == null) return;
                    exo.setMediaItem(MediaItem.fromUri(stream));
                    exo.prepare();
                    exo.play();
                });
            } catch (Exception e) {
                a.runOnUiThread(this::problem);
            }
        }).start();
        if (true) return;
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
                + "<style>iframe{pointer-events:none !important;}html,body{margin:0;height:100%;background:#000;overflow:hidden}#p{width:100%;height:100%}</style>"
                + "</head><body><div id='p'></div><script>"
                + "Object.defineProperty(document,'hidden',{get:function(){return false;}});Object.defineProperty(document,'visibilityState',{get:function(){return 'visible';}});document.addEventListener('visibilitychange',function(e){e.stopImmediatePropagation();},true);function onYouTubeIframeAPIReady(){window.pl=new YT.Player('p',{width:'100%',height:'100%',videoId:'" + id
                + "',playerVars:{controls:0,modestbranding:1,showinfo:0,rel:0,fs:0,iv_load_policy:3,disablekb:1,autoplay:1,playsinline:1,origin:'" + origin + "'},events:{"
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
                boolean p = s == 1 || s == 3;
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
        this.inPip = inPip;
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
}
