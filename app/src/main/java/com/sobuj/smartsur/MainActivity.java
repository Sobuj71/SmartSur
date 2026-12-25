package com.sobuj.smartsur;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.ContentUris;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * SmartSur: ফোনের গান দেখানো, খোঁজা ও বাজানো।
 * বাজানো PlayerService-এ থাকে, তাই অ্যাপ বন্ধ থাকলেও গান চলে।
 */
public class MainActivity extends Activity {

    private static final int REQ_PERMS = 1;

    private final List<Track> tracks = new ArrayList<>();   // ফোনের সব গান
    private final List<Integer> shown = new ArrayList<>();  // খোঁজার পর দেখানো গানের সূচক
    private final List<String> labels = new ArrayList<>();  // তালিকার লেখা
    private final Handler handler = new Handler(Looper.getMainLooper());

    private PlayerService service;
    private ArrayAdapter<String> adapter;

    private TextView statusText;
    private TextView nowTitle;
    private TextView timeText;
    private SeekBar seek;
    private Button playBtn, shuffleBtn, repeatBtn;

    private final ServiceConnection conn = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder binder) {
            service = ((PlayerService.LocalBinder) binder).service();
            service.setListener(() -> refreshUi());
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
        root.setBackgroundColor(Color.parseColor("#FAFAFA"));
        root.setPadding(32, 48, 32, 32);

        TextView title = new TextView(this);
        title.setText("SmartSur");
        title.setTextSize(26);
        title.setTextColor(Color.parseColor("#1F1B2E"));

        statusText = new TextView(this);
        statusText.setTextSize(14);
        statusText.setTextColor(Color.parseColor("#6B6480"));

        EditText search = new EditText(this);
        search.setHint("গান খুঁজুন");
        search.setSingleLine(true);
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { applyFilter(s.toString()); }
        });

        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels);
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> playAt(shown.get(position)));

        nowTitle = new TextView(this);
        nowTitle.setText("কোনো গান চলছে না");
        nowTitle.setTextSize(15);
        nowTitle.setTextColor(Color.parseColor("#1F1B2E"));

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
        timeText.setTextColor(Color.parseColor("#6B6480"));

        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);
        shuffleBtn = ctrl("⇄", v -> { if (service != null) service.toggleShuffle(); });
        controls.addView(shuffleBtn);
        controls.addView(ctrl("⏮", v -> { if (service != null) service.prev(); }));
        playBtn = ctrl("▶", v -> { if (service != null) service.toggle(); });
        controls.addView(playBtn);
        controls.addView(ctrl("⏭", v -> { if (service != null) service.next(); }));
        repeatBtn = ctrl("↻", v -> { if (service != null) service.cycleRepeat(); });
        controls.addView(repeatBtn);

        root.addView(title);
        root.addView(statusText);
        root.addView(search);
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(nowTitle);
        root.addView(seek);
        root.addView(timeText);
        root.addView(controls);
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

        if (hasAudioPermission()) {
            loadTracks();
        } else {
            requestPermissions(permissionsToAsk(), REQ_PERMS);
        }
    }

    private Button ctrl(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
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
        String[] proj = {
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST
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
                    tracks.add(new Track(title, artist, ContentUris.withAppendedId(base, id)));
                }
            }
        }
        applyFilter("");
        statusText.setText(tracks.isEmpty()
                ? "ফোনে কোনো গান পাওয়া যায়নি"
                : tracks.size() + "টি গান");
    }

    /** খোঁজার লেখা অনুযায়ী তালিকা সাজানো। */
    private void applyFilter(String query) {
        String q = query.trim().toLowerCase(Locale.ROOT);
        shown.clear();
        labels.clear();
        for (int i = 0; i < tracks.size(); i++) {
            Track t = tracks.get(i);
            if (q.isEmpty()
                    || t.title.toLowerCase(Locale.ROOT).contains(q)
                    || t.artist.toLowerCase(Locale.ROOT).contains(q)) {
                shown.add(i);
                labels.add(t.title + " — " + t.artist);
            }
        }
        adapter.notifyDataSetChanged();
    }

    private void playAt(int index) {
        if (service == null) {
            statusText.setText("প্লেয়ার এখনো প্রস্তুত হয়নি, একটু পরে চেষ্টা করুন");
            return;
        }
        service.setQueue(tracks, index);
    }

    /** সার্ভিসের অবস্থা অনুযায়ী বোতাম ও নাম আপডেট। */
    private void refreshUi() {
        if (service == null) {
            return;
        }
        Track t = service.current();
        nowTitle.setText(t == null ? "কোনো গান চলছে না" : t.title);
        playBtn.setText(service.isPlaying() ? "⏸" : "▶");
        shuffleBtn.setAlpha(service.isShuffle() ? 1f : 0.4f);
        int rep = service.getRepeat();
        repeatBtn.setAlpha(rep == PlayerService.REPEAT_OFF ? 0.4f : 1f);
        repeatBtn.setText(rep == PlayerService.REPEAT_ONE ? "↻1" : "↻");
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
