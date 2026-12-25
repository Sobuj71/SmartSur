package com.sobuj.smartsur;

import android.Manifest;
import android.app.Activity;
import android.content.ContentUris;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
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
import java.util.Random;

/**
 * SmartSur: ফোনের গান দেখানো, খোঁজা ও বাজানো।
 * সার্চ, সিক বার, শাফল ও রিপিট যোগ হয়েছে। YouTube বা অনলাইন সেবা এখনো যোগ হয়নি।
 */
public class MainActivity extends Activity {

    private static final int REQ_AUDIO = 1;
    private static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;

    private final List<Track> tracks = new ArrayList<>();   // ফোনের সব গান
    private final List<Integer> shown = new ArrayList<>();  // খোঁজার পর দেখানো গানের সূচক
    private final List<String> labels = new ArrayList<>();  // তালিকায় দেখানো লেখা
    private final Random random = new Random();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private ArrayAdapter<String> adapter;
    private MediaPlayer player;
    private int current = -1;
    private boolean shuffle = false;
    private int repeat = REPEAT_OFF;

    private TextView statusText;
    private TextView nowTitle;
    private TextView timeText;
    private SeekBar seek;
    private Button playBtn, shuffleBtn, repeatBtn;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (player != null) {
                int pos = player.getCurrentPosition();
                seek.setProgress(pos);
                timeText.setText(fmt(pos) + " / " + fmt(player.getDuration()));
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
        list.setOnItemClickListener((parent, view, position, id) -> play(shown.get(position)));

        nowTitle = new TextView(this);
        nowTitle.setText("কোনো গান চলছে না");
        nowTitle.setTextSize(15);
        nowTitle.setTextColor(Color.parseColor("#1F1B2E"));

        seek = new SeekBar(this);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                if (fromUser && player != null) {
                    player.seekTo(progress);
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
        shuffleBtn = ctrl("⇄", v -> toggleShuffle());
        controls.addView(shuffleBtn);
        controls.addView(ctrl("⏮", v -> prev()));
        playBtn = ctrl("▶", v -> toggle());
        controls.addView(playBtn);
        controls.addView(ctrl("⏭", v -> next()));
        repeatBtn = ctrl("↻", v -> cycleRepeat());
        controls.addView(repeatBtn);
        updateModeButtons();

        LinearLayout.LayoutParams weight = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f);

        root.addView(title);
        root.addView(statusText);
        root.addView(search);
        root.addView(list, weight);
        root.addView(nowTitle);
        root.addView(seek);
        root.addView(timeText);
        root.addView(controls);
        setContentView(root);

        handler.post(ticker);

        if (hasAudioPermission()) {
            loadTracks();
        } else {
            requestPermissions(new String[]{audioPermission()}, REQ_AUDIO);
        }
    }

    private Button ctrl(String text, android.view.View.OnClickListener l) {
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

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_AUDIO && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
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

    private void play(int index) {
        releasePlayer();
        Track t = tracks.get(index);
        try {
            player = new MediaPlayer();
            player.setDataSource(this, t.uri);
            player.prepare();
            player.setOnCompletionListener(mp -> onTrackEnded());
            seek.setMax(player.getDuration());
            seek.setProgress(0);
            player.start();
            current = index;
            nowTitle.setText(t.title);
            playBtn.setText("⏸");
        } catch (Exception e) {
            releasePlayer();
            statusText.setText("এই গানটি চালানো যাচ্ছে না");
        }
    }

    private void toggle() {
        if (player == null) {
            if (!tracks.isEmpty()) {
                play(0);
            }
            return;
        }
        if (player.isPlaying()) {
            player.pause();
            playBtn.setText("▶");
        } else {
            player.start();
            playBtn.setText("⏸");
        }
    }

    private void next() {
        if (tracks.isEmpty()) {
            return;
        }
        if (shuffle && tracks.size() > 1) {
            int pick;
            do {
                pick = random.nextInt(tracks.size());
            } while (pick == current);
            play(pick);
        } else if (current + 1 < tracks.size()) {
            play(current + 1);
        } else if (repeat == REPEAT_ALL) {
            play(0);
        } else {
            releasePlayer();
            nowTitle.setText("শেষ হয়েছে");
            playBtn.setText("▶");
            seek.setProgress(0);
        }
    }

    private void prev() {
        if (tracks.isEmpty()) {
            return;
        }
        // তিন সেকেন্ডের বেশি চললে শুরু থেকে, নাহলে আগের গান
        if (player != null && player.getCurrentPosition() > 3000) {
            player.seekTo(0);
        } else if (current > 0) {
            play(current - 1);
        } else if (current == 0 && player != null) {
            player.seekTo(0);
        }
    }

    private void onTrackEnded() {
        if (repeat == REPEAT_ONE && current >= 0) {
            play(current);
        } else {
            next();
        }
    }

    private void toggleShuffle() {
        shuffle = !shuffle;
        updateModeButtons();
    }

    private void cycleRepeat() {
        repeat = (repeat + 1) % 3;
        updateModeButtons();
    }

    private void updateModeButtons() {
        shuffleBtn.setAlpha(shuffle ? 1f : 0.4f);
        repeatBtn.setAlpha(repeat == REPEAT_OFF ? 0.4f : 1f);
        repeatBtn.setText(repeat == REPEAT_ONE ? "↻1" : "↻");
    }

    private void releasePlayer() {
        if (player != null) {
            player.release();
            player = null;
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
        releasePlayer();
        super.onDestroy();
    }
}
