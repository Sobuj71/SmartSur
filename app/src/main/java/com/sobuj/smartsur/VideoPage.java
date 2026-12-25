package com.sobuj.smartsur;

import android.annotation.SuppressLint;
import android.content.pm.ActivityInfo;
import android.view.View;
import android.view.WindowManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** YouTube-এর অফিসিয়াল embedded player দিয়ে অ্যাপের ভেতরেই ভিডিও। */
final class VideoPage {

    final LinearLayout view;
    private final MainActivity a;
    private final FrameLayout stage;
    private final TextView title, sub, note;
    private final ImageView heart;
    private final Lists.Tracks adapter;
    private final ListView list;
    private final List<Track> queue = new ArrayList<>();
    private final Chrome chrome = new Chrome();
    private WebView web;
    private View full;
    private WebChromeClient.CustomViewCallback fullDone;
    private int index = -1;
    private boolean open = false;

    VideoPage(MainActivity a) {
        this.a = a;
        view = Ui.col(a);
        view.setBackgroundColor(Ui.BG);
        view.setClickable(true);
        view.setVisibility(View.GONE);
        LinearLayout bar = Ui.row(a);
        bar.setPadding(Ui.dp(4), Ui.dp(4), Ui.dp(4), Ui.dp(4));
        bar.addView(Ui.icon(a, R.drawable.ic_down, Ui.TEXT, "ভিডিও বন্ধ", v -> close()), sq());
        bar.addView(new View(a), Ui.grow());
        bar.addView(Ui.icon(a, R.drawable.ic_open, Ui.TEXT, "YouTube-এ খুলুন", v -> a.openUrl(current().uri)), sq());
        bar.addView(Ui.icon(a, R.drawable.ic_more, Ui.TEXT, "আরও", v -> a.trackMenu(current(), null)), sq());
        view.addView(bar);
        stage = new FrameLayout(a);
        stage.setBackgroundColor(0xFF000000);
        int w = Math.min(a.getResources().getDisplayMetrics().widthPixels,
                a.getResources().getDisplayMetrics().heightPixels);
        view.addView(stage, Ui.lp(-1, w * 9 / 16));
        note = Ui.text(a, "", 14, Ui.ON_ACCENT, true);
        note.setBackgroundColor(Ui.ACCENT);
        note.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        note.setOnClickListener(v -> a.openUrl(current().uri));
        note.setVisibility(View.GONE);
        view.addView(note);

        title = Ui.text(a, "", 18, Ui.TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        view.addView(title, Ui.lp(-1, -2, 16, 14, 16, 0));
        sub = Ui.oneLine(Ui.text(a, "", 13, Ui.SUB, false));
        view.addView(sub, Ui.lp(-1, -2, 16, 4, 16, 0));
        LinearLayout act = Ui.row(a);
        act.setPadding(Ui.dp(6), Ui.dp(4), Ui.dp(6), Ui.dp(4));
        act.addView(Ui.icon(a, R.drawable.ic_prev, Ui.TEXT, "আগেরটা", v -> go(index - 1)), cell());
        act.addView(Ui.icon(a, R.drawable.ic_next, Ui.TEXT, "পরেরটা", v -> go(index + 1)), cell());
        heart = Ui.icon(a, R.drawable.ic_heart_off, Ui.TEXT, "পছন্দ", v -> a.toggleFav(current()));
        act.addView(heart, cell());
        act.addView(Ui.icon(a, R.drawable.ic_playlist_add, Ui.TEXT, "প্লেলিস্টে যোগ", v -> Dialogs.addTo(a, current())), cell());
        view.addView(act);
        view.addView(Ui.line(a));
        view.addView(Ui.text(a, "এরপর", 16, Ui.TEXT, true), Ui.lp(-1, -2, 16, 12, 16, 4));
        adapter = new Lists.Tracks(a, null);
        list = Lists.list(a);
        list.setAdapter(adapter);
        view.addView(list, new LinearLayout.LayoutParams(-1, 0, 1f));
    }

    private static LinearLayout.LayoutParams sq() { return Ui.lp(Ui.dp(48), Ui.dp(48)); }
    private static LinearLayout.LayoutParams cell() { return new LinearLayout.LayoutParams(0, Ui.dp(50), 1f); }

    boolean isOpen() { return open; }
    boolean isCurrent(Track t) { return open && index >= 0 && t.key().equals(current().key()); }
    private Track current() { return queue.get(index); }

    void open(List<Track> l, int i) {
        List<Track> copy = new ArrayList<>(l);
        queue.clear();
        queue.addAll(copy);
        adapter.set(queue);
        if (a.service != null && a.service.isPlaying()) a.service.pause();
        if (!open) {
            open = true;
            view.setVisibility(View.VISIBLE);
            view.setTranslationY(a.root.getHeight());
            view.animate().translationY(0).setDuration(220).start();
        }
        go(i);
        list.setSelection(i);
    }

    private void go(int i) {
        if (i < 0 || i >= queue.size()) return;
        index = i;
        Track t = current();
        title.setText(t.title);
        sub.setText(t.stats.isEmpty() ? t.artist : t.artist + " · " + t.stats);
        note.setVisibility(View.GONE);
        Store.remember(a, t);
        Store.addRecent(a, t.key());
        refresh();
        load(t.videoId);
    }

    void refresh() {
        if (index < 0) return;
        boolean f = Store.isFav(a, current().key());
        Ui.tint(heart, f ? R.drawable.ic_heart : R.drawable.ic_heart_off, f ? Ui.ACCENT : Ui.TEXT);
        adapter.notifyDataSetChanged();
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    private void load(String id) {
        if (!id.matches("[A-Za-z0-9_-]{5,20}")) return;
        if (web == null) {
            try {
                web = new WebView(a);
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
        }
        // YouTube-এর শর্ত: embed করা অ্যাপ নিজের পরিচয় (origin) জানায়
        String origin = "https://" + a.getPackageName();
        String html = "<!doctype html><html><head><meta name='viewport' content='width=device-width,initial-scale=1'>"
                + "<meta name='referrer' content='strict-origin-when-cross-origin'>"
                + "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p{width:100%;height:100%}</style>"
                + "</head><body><div id='p'></div><script>"
                + "function onYouTubeIframeAPIReady(){window.pl=new YT.Player('p',{width:'100%',height:'100%',videoId:'" + id
                + "',playerVars:{autoplay:1,playsinline:1,rel:0,fs:1,origin:'" + origin + "'},events:{"
                + "onReady:function(e){App.ready();e.target.playVideo()},"
                + "onStateChange:function(e){if(e.data===0)App.ended()},"
                + "onError:function(e){App.error(e.data)}}})}"
                + "</script><script src='https://www.youtube.com/iframe_api' onerror='App.error(-1)'></script></body></html>";
        web.loadDataWithBaseURL(origin + "/", html, "text/html", "utf-8", null);
    }

    private void problem() {
        note.setText("এই ভিডিও এখানে চলছে না। YouTube অ্যাপে খুলতে এখানে চাপুন।");
        note.setVisibility(View.VISIBLE);
    }

    private final class Bridge {
        @JavascriptInterface public void ready() { a.runOnUiThread(() -> note.setVisibility(View.GONE)); }
        @JavascriptInterface public void ended() { a.runOnUiThread(() -> { if (open) go(index + 1); }); }
        @JavascriptInterface public void error(int code) { a.runOnUiThread(VideoPage.this::problem); }
    }

    private final class Chrome extends WebChromeClient {
        @Override public void onShowCustomView(View v, CustomViewCallback cb) {
            full = v;
            fullDone = cb;
            v.setBackgroundColor(0xFF000000);
            a.root.addView(v, Ui.fill());
            a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            a.root.setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
            a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE);
        }

        @Override public void onHideCustomView() {
            if (full == null) return;
            a.root.removeView(full);
            full = null;
            a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            a.root.setSystemUiVisibility(0);
            a.setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        }
    }

    boolean back() {
        if (full != null) {
            WebChromeClient.CustomViewCallback cb = fullDone;
            chrome.onHideCustomView();
            cb.onCustomViewHidden();
            return true;
        }
        if (open) {
            close();
            return true;
        }
        return false;
    }

    void close() {
        open = false;
        destroy();
        view.animate().translationY(a.root.getHeight()).setDuration(200)
                .withEndAction(() -> { if (!open) view.setVisibility(View.GONE); }).start();
        a.refreshPage();
    }

    /** অ্যাপ আড়ালে গেলে ভিডিও থামে (YouTube-এর নিয়ম)। */
    void pause() {
        if (web != null) {
            web.evaluateJavascript("window.pl&&pl.pauseVideo&&pl.pauseVideo()", null);
            web.onPause();
        }
    }

    void resume() { if (web != null) web.onResume(); }

    void destroy() {
        if (web != null) {
            stage.removeView(web);
            web.destroy();
            web = null;
        }
    }
}
