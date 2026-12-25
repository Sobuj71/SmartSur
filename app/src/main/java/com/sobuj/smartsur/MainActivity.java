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
import android.provider.MediaStore;
import android.view.Gravity;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * SmartSur প্রথম সংস্করণ: ফোনের গান দেখানো ও বাজানো।
 * YouTube বা অনলাইন সেবা এখনো যোগ করা হয়নি।
 */
public class MainActivity extends Activity {

    private static final int REQ_AUDIO = 1;

    private final List<Track> tracks = new ArrayList<>();
    private final List<String> labels = new ArrayList<>();
    private ArrayAdapter<String> adapter;
    private MediaPlayer player;
    private int current = -1;

    private TextView statusText;
    private TextView nowTitle;
    private Button playBtn;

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

        adapter = new ArrayAdapter<>(this, android.R.layout.simple_list_item_1, labels);
        ListView list = new ListView(this);
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> play(position));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        nowTitle = new TextView(this);
        nowTitle.setText("কোনো গান চলছে না");
        nowTitle.setTextSize(15);
        nowTitle.setTextColor(Color.parseColor("#1F1B2E"));
        playBtn = new Button(this);
        playBtn.setText("▶");
        playBtn.setOnClickListener(v -> toggle());
        bar.addView(nowTitle, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(playBtn);

        root.addView(title);
        root.addView(statusText);
        root.addView(list, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        root.addView(bar);
        setContentView(root);

        if (hasAudioPermission()) {
            loadTracks();
        } else {
            requestPermissions(new String[]{audioPermission()}, REQ_AUDIO);
        }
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
        labels.clear();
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
                    Uri uri = ContentUris.withAppendedId(base, id);
                    tracks.add(new Track(title, artist, uri));
                    labels.add(title + " — " + artist);
                }
            }
        }
        adapter.notifyDataSetChanged();
        statusText.setText(tracks.isEmpty()
                ? "ফোনে কোনো গান পাওয়া যায়নি"
                : tracks.size() + "টি গান");
    }

    private void play(int position) {
        releasePlayer();
        Track t = tracks.get(position);
        try {
            player = new MediaPlayer();
            player.setDataSource(this, t.uri);
            player.prepare();
            player.setOnCompletionListener(mp -> next());
            player.start();
            current = position;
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
        if (current + 1 < tracks.size()) {
            play(current + 1);
        } else {
            releasePlayer();
            nowTitle.setText("শেষ হয়েছে");
            playBtn.setText("▶");
        }
    }

    private void releasePlayer() {
        if (player != null) {
            player.release();
            player = null;
        }
    }

    @Override
    protected void onDestroy() {
        releasePlayer();
        super.onDestroy();
    }
}
