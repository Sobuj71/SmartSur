package com.sobuj.smartsur;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * SmartSur: ফোনের গান দেখানো, খোঁজা, বাজানো, পছন্দ, প্লেলিস্ট, সাম্প্রতিক তালিকা
 * এবং YouTube-এ খোঁজা (চালানো হয় YouTube-এর নিজের অ্যাপে)।
 */
public class MainActivity extends Activity {

    private static final int REQ_PERMS = 1;
    private static final int TAB_ALL = 0, TAB_FAV = 1, TAB_PLAY = 2, TAB_RECENT = 3, TAB_ONLINE = 4;

    // রঙের থিম: গাঢ় পটভূমি, কমলা অ্যাকসেন্ট
    // লোগোর রঙ: সায়ান → বেগুনি, গাঢ় নীল পটভূমি
    private static final int BG = Color.parseColor("#111427");
    private static final int SURFACE = Color.parseColor("#1B2040");
    private static final int TEXT = Color.parseColor("#F2F5FF");
    private static final int SUB = Color.parseColor("#9AA3C7");
    private static final int ACCENT = Color.parseColor("#22D3EE");
    private static final int ACCENT2 = Color.parseColor("#7C4DDB");
    private static final Uri ART_BASE = Uri.parse("content://media/external/audio/albumart");

    /** তালিকার একটি সারি: গান, প্লেলিস্ট বা YouTube ফলাফল। */
    private static final class Row {
        final String title, sub, playlist, videoId, thumb;
        final long albumId;
        final Track track;

        /** ফোনের গান বা প্লেলিস্ট সারি। */
        Row(String title, String sub, long albumId, Track track, String playlist) {
            this.title = title;
            this.sub = sub;
            this.albumId = albumId;
            this.track = track;
            this.playlist = playlist;
            this.videoId = null;
            this.thumb = null;
        }

        /** YouTube ফলাফলের সারি। */
        Row(String title, String sub, String videoId, String thumb) {
            this.title = title;
            this.sub = sub;
            this.albumId = 0;
            this.track = null;
            this.playlist = null;
            this.videoId = videoId;
            this.thumb = thumb;
        }
    }

    private final List<Track> tracks = new ArrayList<>();         // ফোনের সব গান
    private final Map<String, Track> byKey = new HashMap<>();     // key -> গান
    private final List<Row> rows = new ArrayList<>();             // এখন দেখানো সারি
    private final List<Row> onlineRows = new ArrayList<>();       // শেষ YouTube খোঁজার ফল
    private final Handler handler = new Handler(Looper.getMainLooper());

    private PlayerService service;
    private RowAdapter adapter;
    private int tab = TAB_ALL;
    private String openPlaylist = null;
    private String query = "";

    private TextView statusText;
    private TextView nowTitle;
    private TextView timeText;
    private ImageView nowArt;
    private SeekBar seek;
    private Button playBtn, shuffleBtn, repeatBtn, heartBtn, backBtn, newListBtn, onlineBtn;
    private Button[] tabBtns;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((PlayerService.LocalBinder) binder).service();
            service.setListener(() -> onPlayerChanged());
            refreshUi();
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            service = null;
        }
    };

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (service != null) {
                int dur = service.getDuration();
                if (dur > 0 && seek.getMax() != dur) {
                    seek.setMax(dur);
                }
                int pos = service.getPosition();
                seek.setProgress(pos);
                timeText.setText(fmt(pos) + " / " + fmt(dur));
            }
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        root.setPadding(dp(16), dp(36), dp(16), dp(12));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.logo_mark);
        logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
        header.addView(logo, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = new TextView(this);
        title.setText("SmartSur");
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(TEXT);
        title.setPadding(dp(10), 0, 0, 0);
        header.addView(title);

        statusText = new TextView(this);
        statusText.setTextSize(13);
        statusText.setTextColor(SUB);
        statusText.setPadding(0, dp(2), 0, dp(12));

        EditText search = new EditText(this);
        search.setHint("গান খুঁজুন");
        search.setHintTextColor(SUB);
        search.setTextColor(TEXT);
        search.setTextSize(15);
        search.setSingleLine(true);
        GradientDrawable searchBg = new GradientDrawable();
        searchBg.setColor(SURFACE);
        searchBg.setCornerRadius(dp(24));
        search.setBackground(searchBg);
        search.setPadding(dp(16), dp(10), dp(16), dp(10));
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) {
                query = s.toString();
                rebuildRows();
            }
        });

        // ট্যাব: সব, পছন্দ, প্লেলিস্ট, সাম্প্রতিক, অনলাইন
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        String[] tabNames = {"সব", "পছন্দ", "প্লেলিস্ট", "সাম্প্রতিক", "অনলাইন"};
        tabBtns = new Button[tabNames.length];
        for (int i = 0; i < tabNames.length; i++) {
            final int t = i;
            tabBtns[i] = flatBtn(tabNames[i], v -> setTab(t));
            tabBtns[i].setTextSize(13);
            tabRow.addView(tabBtns[i], new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }

        // ট্যাব-ভিত্তিক বোতাম
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        backBtn = flatBtn("← ফিরে যান", v -> { openPlaylist = null; rebuildRows(); });
        newListBtn = flatBtn("+ নতুন প্লেলিস্ট", v -> askNewPlaylist());
        onlineBtn = flatBtn("YouTube-এ খুঁজুন", v -> searchOnline());
        newListBtn.setTextColor(ACCENT);
        onlineBtn.setTextColor(ACCENT);
        actRow.addView(backBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actRow.addView(newListBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        actRow.addView(onlineBtn, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        adapter = new RowAdapter();
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((AdapterView<?> parent, View view, int position, long id) -> onRowClick(position));
        list.setOnItemLongClickListener((AdapterView<?> parent, View view, int position, long id) -> onRowLongClick(position));

        // নিচের প্লেয়ার
        LinearLayout nowRow = new LinearLayout(this);
        nowRow.setOrientation(LinearLayout.HORIZONTAL);
        nowRow.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable nowBg = new GradientDrawable();
        nowBg.setColor(SURFACE);
        nowBg.setCornerRadius(dp(16));
        nowRow.setBackground(nowBg);
        nowRow.setPadding(dp(10), dp(10), dp(6), dp(10));
        nowArt = new ImageView(this);
        nowArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        nowArt.setImageResource(android.R.drawable.ic_media_play);
        nowRow.addView(nowArt, new LinearLayout.LayoutParams(dp(52), dp(52)));
        nowTitle = new TextView(this);
        nowTitle.setText("কোনো গান চলছে না");
        nowTitle.setTextSize(15);
        nowTitle.setSingleLine(true);
        nowTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nowTitle.setTextColor(TEXT);
        nowTitle.setPadding(dp(12), 0, dp(4), 0);
        nowRow.addView(nowTitle, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        heartBtn = flatBtn("♡", v -> toggleFavCurrent());
        heartBtn.setTextSize(22);
        nowRow.addView(heartBtn);

        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && service != null) {
                    service.seekTo(progress);
                }
            }
            @Override public void onStartTrackingTouch(SeekBar sb) { }
            @Override public void onStopTrackingTouch(SeekBar sb) { }
        });

        timeText = new TextView(this);
        timeText.setText("0:00 / 0:00");
        timeText.setTextSize(12);
        timeText.setTextColor(SUB);
        seek.setProgressTintList(ColorStateList.valueOf(ACCENT));
        seek.setThumbTintList(ColorStateList.valueOf(ACCENT));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(SURFACE));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        shuffleBtn = ctrl("⇄", v -> { if (service != null) service.toggleShuffle(); });
        controls.addView(shuffleBtn);
        controls.addView(ctrl("⏮", v -> { if (service != null) service.prev(); }));
        playBtn = ctrl("▶", v -> { if (service != null) service.toggle(); });
        GradientDrawable playBg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{ACCENT, ACCENT2});
        playBg.setShape(GradientDrawable.OVAL);
        playBtn.setBackground(playBg);
        playBtn.setTextColor(BG);
        playBtn.setTextSize(22);
        controls.addView(playBtn, new LinearLayout.LayoutParams(dp(64), dp(64)));
        controls.addView(ctrl("⏭", v -> { if (service != null) service.next(); }));
        repeatBtn = ctrl("↻", v -> { if (service != null) service.cycleRepeat(); });
        controls.addView(repeatBtn);

        root.addView(header);
        root.addView(statusText);
        root.addView(search);
        root.addView(tabRow);
        root.addView(actRow);
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout player = new LinearLayout(this);
        player.setOrientation(LinearLayout.VERTICAL);
        player.addView(nowRow);
        player.addView(seek);
        player.addView(timeText);
        player.addView(controls);
        root.addView(player);
        setContentView(root);

        // সার্ভিস চালু করে বাইন্ড করা: অ্যাপ বন্ধ হলেও সার্ভিস চলবে
        Intent svc = new Intent(this, PlayerService.class);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }
        bindService(svc, conn, BIND_AUTO_CREATE);

        handler.post(ticker);
        setTab(TAB_ALL);

        if (hasAudioPermission()) {
            loadTracks();
        } else {
            requestPermissions(permissionsToAsk(), REQ_PERMS);
        }
    }

    private int dp(int v) {
        DisplayMetrics m = getResources().getDisplayMetrics();
        return Math.round(v * m.density);
    }

    private Button ctrl(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(20);
        b.setTextColor(TEXT);
        b.setAllCaps(false);
        b.setBackground(null);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(56), dp(56)));
        return b;
    }

    /** সমতল বোতাম: কোনো বাক্স নেই, শুধু লেখা। */
    private Button flatBtn(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(12);
        b.setTextColor(SUB);
        b.setAllCaps(false);
        b.setBackground(null);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(8), dp(6), dp(8), dp(6));
        b.setOnClickListener(l);
        return b;
    }

    private String audioPermission() {
        return Build.VERSION.SDK_INT >= 33
                ? Manifest.permission.READ_MEDIA_AUDIO
                : Manifest.permission.READ_EXTERNAL_STORAGE;
    }

    private boolean hasAudioPermission() {
        return checkSelfPermission(audioPermission()) == PackageManager.PERMISSION_GRANTED;
    }

    private String[] permissionsToAsk() {
        if (Build.VERSION.SDK_INT >= 33) {
            return new String[]{audioPermission(), Manifest.permission.POST_NOTIFICATIONS};
        }
        return new String[]{audioPermission()};
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERMS && hasAudioPermission()) {
            loadTracks();
        } else {
            statusText.setText("গান দেখতে অনুমতি দিন");
        }
    }

    /** ফোনের সব গান MediaStore থেকে পড়া। */
    private void loadTracks() {
        tracks.clear();
        byKey.clear();
        String[] proj = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST,
                MediaStore.Audio.Media.ALBUM_ID
        };
        String sel = MediaStore.Audio.Media.IS_MUSIC + " != 0";
        String order = MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC";
        Uri base = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;

        try (Cursor c = getContentResolver().query(base, proj, sel, null, order)) {
            if (c != null) {
                while (c.moveToNext()) {
                    long id = c.getLong(0);
                    String title = c.getString(1);
                    String artist = c.getString(2);
                    long albumId = c.getLong(3);
                    Track t = new Track(title, artist, ContentUris.withAppendedId(base, id), albumId);
                    tracks.add(t);
                    byKey.put(t.key(), t);
                }
            }
        }
        statusText.setText(tracks.isEmpty()
                ? "ফোনে কোনো গান পাওয়া যায়নি"
                : tracks.size() + "টি গান");
        rebuildRows();
    }

    private void setTab(int t) {
        tab = t;
        openPlaylist = null;
        for (int i = 0; i < tabBtns.length; i++) {
            boolean on = i == t;
            tabBtns[i].setTextColor(on ? ACCENT : SUB);
            tabBtns[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
        rebuildRows();
    }

    private boolean matches(Track t) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        return q.isEmpty()
                || t.title.toLowerCase(Locale.ROOT).contains(q)
                || t.artist.toLowerCase(Locale.ROOT).contains(q);
    }

    /** ট্যাব ও খোঁজা অনুযায়ী সারি আবার বানানো। */
    private void rebuildRows() {
        rows.clear();
        backBtn.setVisibility(openPlaylist != null ? View.VISIBLE : View.GONE);
        newListBtn.setVisibility(tab == TAB_PLAY && openPlaylist == null ? View.VISIBLE : View.GONE);
        onlineBtn.setVisibility(tab == TAB_ONLINE ? View.VISIBLE : View.GONE);

        if (tab == TAB_ONLINE) {
            rows.addAll(onlineRows);
            if (onlineRows.isEmpty()) {
                statusText.setText("উপরের 'YouTube-এ খুঁজুন' বোতাম চাপুন");
            }
        } else if (tab == TAB_PLAY && openPlaylist == null) {
            for (String name : Store.playlistNames(this)) {
                int n = Store.playlistKeys(this, name).size();
                rows.add(new Row(name, n + " টি গান", 0, null, name));
            }
            if (rows.isEmpty()) {
                statusText.setText("এখনো কোনো প্লেলিস্ট নেই। উপরে নতুন বানান।");
            }
        } else {
            List<Track> base = new ArrayList<>();
            if (tab == TAB_ALL) {
                base.addAll(tracks);
            } else if (tab == TAB_FAV) {
                for (Track t : tracks) {
                    if (Store.isFav(this, t.key())) {
                        base.add(t);
                    }
                }
            } else if (tab == TAB_PLAY) {
                for (String k : Store.playlistKeys(this, openPlaylist)) {
                    Track t = byKey.get(k);
                    if (t != null) {
                        base.add(t);
                    }
                }
            } else {
                for (String k : Store.recent(this)) {
                    Track t = byKey.get(k);
                    if (t != null) {
                        base.add(t);
                    }
                }
            }
            for (Track t : base) {
                if (matches(t)) {
                    rows.add(new Row(t.title, t.artist, t.albumId, t, null));
                }
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void onRowClick(int position) {
        Row r = rows.get(position);
        if (r.playlist != null) {
            openPlaylist = r.playlist;
            rebuildRows();
            return;
        }
        if (r.videoId != null) {
            // YouTube-এর নিজের অ্যাপ/ওয়েবে খোলা: এখানে চালানো হয় না
            Intent i = new Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/watch?v=" + r.videoId));
            startActivity(i);
            return;
        }
        if (r.track == null || service == null) {
            return;
        }
        // এখন দেখানো গানগুলো একটা সারি হিসেবে বাজবে
        List<Track> queue = new ArrayList<>();
        int idx = 0;
        for (Row row : rows) {
            if (row.track != null) {
                if (row == r) {
                    idx = queue.size();
                }
                queue.add(row.track);
            }
        }
        service.setQueue(queue, idx);
    }

    private boolean onRowLongClick(int position) {
        Row r = rows.get(position);
        if (r.track == null) {
            return false;
        }
        Track t = r.track;
        String key = t.key();
        List<String> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();

        labels.add(Store.isFav(this, key) ? "পছন্দ থেকে সরান" : "পছন্দে যোগ করুন");
        actions.add(() -> { Store.toggleFav(this, key); refreshUi(); rebuildRows(); });

        for (String name : Store.playlistNames(this)) {
            labels.add("প্লেলিস্টে যোগ: " + name);
            actions.add(() -> {
                Store.addToPlaylist(this, name, key);
                statusText.setText("'" + name + "' প্লেলিস্টে যোগ হয়েছে");
            });
        }
        if (openPlaylist != null) {
            labels.add("এই প্লেলিস্ট থেকে সরান");
            actions.add(() -> {
                Store.removeFromPlaylist(this, openPlaylist, key);
                rebuildRows();
            });
        }

        new AlertDialog.Builder(this)
                .setTitle(t.title)
                .setItems(labels.toArray(new String[0]), (d, which) -> actions.get(which).run())
                .show();
        return true;
    }

    private void askNewPlaylist() {
        EditText input = new EditText(this);
        input.setHint("প্লেলিস্টের নাম");
        new AlertDialog.Builder(this)
                .setTitle("নতুন প্লেলিস্ট")
                .setView(input)
                .setPositiveButton("বানান", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (name.isEmpty()) {
                        return;
                    }
                    if (Store.createPlaylist(this, name)) {
                        statusText.setText("'" + name + "' বানানো হয়েছে");
                        rebuildRows();
                    } else {
                        statusText.setText("এই নামে প্লেলিস্ট আগে থেকেই আছে");
                    }
                })
                .setNegativeButton("বাতিল", null)
                .show();
    }

    /** YouTube Data API দিয়ে খোঁজা। নেটওয়ার্ক কল আলাদা থ্রেডে। */
    private void searchOnline() {
        String q = query.trim();
        if (q.isEmpty()) {
            statusText.setText("আগে উপরের ঘরে কী খুঁজবেন লিখুন");
            return;
        }
        String key = BuildConfig.YOUTUBE_API_KEY;
        if (key.isEmpty()) {
            statusText.setText("YouTube API key সেট করা নেই");
            return;
        }
        statusText.setText("YouTube-এ খোঁজা হচ্ছে...");
        new Thread(() -> {
            try {
                List<OnlineSearch.Item> items = OnlineSearch.search(q, key);
                handler.post(() -> {
                    onlineRows.clear();
                    for (OnlineSearch.Item it : items) {
                        onlineRows.add(new Row(it.title, it.channel, it.videoId, it.thumb));
                    }
                    statusText.setText(items.isEmpty() ? "কিছু পাওয়া যায়নি" : items.size() + "টি ফল");
                    if (tab == TAB_ONLINE) {
                        rebuildRows();
                    }
                });
            } catch (Exception e) {
                handler.post(() -> statusText.setText("YouTube খোঁজা যাচ্ছে না, নেটওয়ার্ক বা key দেখুন"));
            }
        }).start();
    }

    private void toggleFavCurrent() {
        if (service == null || service.current() == null) {
            return;
        }
        Store.toggleFav(this, service.current().key());
        refreshUi();
        if (tab == TAB_FAV) {
            rebuildRows();
        }
    }

    private void onPlayerChanged() {
        refreshUi();
        if (tab == TAB_RECENT) {
            rebuildRows();
        }
    }

    /** সার্ভিসের অবস্থা অনুযায়ী বোতাম, নাম ও ছবি আপডেট। */
    private void refreshUi() {
        if (service == null) {
            return;
        }
        Track t = service.current();
        nowTitle.setText(t == null ? "কোনো গান চলছে না" : t.title);
        if (t != null) {
            nowArt.setImageURI(ContentUris.withAppendedId(ART_BASE, t.albumId));
            boolean fav = Store.isFav(this, t.key());
            heartBtn.setText(fav ? "♥" : "♡");
            heartBtn.setTextColor(fav ? ACCENT : SUB);
        } else {
            nowArt.setImageResource(android.R.drawable.ic_media_play);
            heartBtn.setText("♡");
            heartBtn.setTextColor(SUB);
        }
        playBtn.setText(service.isPlaying() ? "❚❚" : "▶");
        shuffleBtn.setAlpha(service.isShuffle() ? 1f : 0.4f);
        int rep = service.getRepeat();
        repeatBtn.setAlpha(rep == PlayerService.REPEAT_OFF ? 0.4f : 1f);
        repeatBtn.setText(rep == PlayerService.REPEAT_ONE ? "↻1" : "↻");
    }

    /** ছবি নামিয়ে আনা (আলাদা থ্রেডে)। ব্যর্থ হলে null। */
    private static Bitmap loadBitmap(String u) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(u).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(8000);
            try (InputStream in = c.getInputStream()) {
                return BitmapFactory.decodeStream(in);
            } finally {
                c.disconnect();
            }
        } catch (IOException e) {
            return null;
        }
    }

    /** তালিকার সারি দেখানোর অ্যাডাপ্টার। */
    private final class RowAdapter extends BaseAdapter {
        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Row r = rows.get(position);
            LinearLayout line = new LinearLayout(MainActivity.this);
            line.setOrientation(LinearLayout.HORIZONTAL);
            line.setGravity(Gravity.CENTER_VERTICAL);
            line.setPadding(dp(4), dp(10), dp(4), dp(10));

            ImageView art = new ImageView(MainActivity.this);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            art.setBackgroundColor(SURFACE);
            if (r.thumb != null && !r.thumb.isEmpty()) {
                art.setImageResource(android.R.drawable.ic_menu_gallery);
                art.setTag(r.thumb);
                new Thread(() -> {
                    Bitmap b = loadBitmap(r.thumb);
                    if (b != null) {
                        handler.post(() -> {
                            if (r.thumb.equals(art.getTag())) {
                                art.setImageBitmap(b);
                            }
                        });
                    }
                }).start();
            } else if (r.track != null && r.albumId > 0) {
                art.setImageURI(ContentUris.withAppendedId(ART_BASE, r.albumId));
            } else {
                art.setImageResource(r.playlist != null
                        ? android.R.drawable.ic_menu_agenda
                        : android.R.drawable.ic_media_play);
            }
            line.addView(art, new LinearLayout.LayoutParams(dp(52), dp(52)));

            LinearLayout col = new LinearLayout(MainActivity.this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setPadding(dp(12), 0, 0, 0);
            TextView t1 = new TextView(MainActivity.this);
            t1.setText(r.title);
            t1.setTextSize(15);
            t1.setMaxLines(2);
            t1.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t1.setTextColor(TEXT);
            TextView t2 = new TextView(MainActivity.this);
            t2.setText(r.sub);
            t2.setTextSize(12);
            t2.setSingleLine(true);
            t2.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t2.setPadding(0, dp(3), 0, 0);
            t2.setTextColor(SUB);
            col.addView(t1);
            col.addView(t2);
            line.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            return line;
        }
    }

    private static String fmt(int ms) {
        if (ms < 0) {
            ms = 0;
        }
        int totalSec = ms / 1000;
        return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(ticker);
        if (service != null) {
            service.setListener(null);
        }
        unbindService(conn);
        // সার্ভিস বন্ধ করা হয় না, যাতে গান চলতে থাকে
        super.onDestroy();
    }
}
