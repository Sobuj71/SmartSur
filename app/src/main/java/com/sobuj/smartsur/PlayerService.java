package com.sobuj.smartsur;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Build;
import android.os.IBinder;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * গান বাজানোর ব্যাকগ্রাউন্ড সার্ভিস। অ্যাপ বন্ধ থাকলেও গান চলে,
 * নোটিফিকেশন ও হেডসেট বোতাম দিয়ে নিয়ন্ত্রণ করা যায়।
 */
public class PlayerService extends Service {

    static final String CHANNEL = "playback";
    static final int NOTIF_ID = 1;
    static final String ACTION_PREV = "com.sobuj.smartsur.PREV";
    static final String ACTION_TOGGLE = "com.sobuj.smartsur.TOGGLE";
    static final String ACTION_NEXT = "com.sobuj.smartsur.NEXT";
    static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;

    /** UI-কে জানানোর জন্য। */
    public interface Listener {
        void onChanged();
    }

    public class LocalBinder extends Binder {
        public PlayerService service() {
            return PlayerService.this;
        }
    }

    private final IBinder binder = new LocalBinder();
    private final List<Track> queue = new ArrayList<>();
    private final Random random = new Random();
    private MediaPlayer player;
    private MediaSession session;
    private Listener listener;
    private int index = -1;
    private boolean shuffle = false;
    private int repeat = REPEAT_OFF;

    @Override
    public void onCreate() {
        super.onCreate();
        createChannel();
        session = new MediaSession(this, "SmartSur");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { resume(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { next(); }
            @Override public void onSkipToPrevious() { prev(); }
            @Override public void onSeekTo(long pos) { seekTo((int) pos); }
        });
        session.setActive(true);
        startForegroundCompat(buildNotification());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            switch (intent.getAction()) {
                case ACTION_PREV: prev(); break;
                case ACTION_TOGGLE: toggle(); break;
                case ACTION_NEXT: next(); break;
                default: break;
            }
        }
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return binder;
    }

    public void setListener(Listener l) {
        this.listener = l;
    }

    // ---------- চালানো ও নিয়ন্ত্রণ ----------

    /** পুরো তালিকা নিয়ে একটি গান থেকে শুরু। */
    public void setQueue(List<Track> list, int start) {
        queue.clear();
        queue.addAll(list);
        play(start);
    }

    public void play(int i) {
        if (i < 0 || i >= queue.size()) {
            return;
        }
        releasePlayer();
        Track t = queue.get(i);
        try {
            player = new MediaPlayer();
            player.setDataSource(this, t.uri);
            player.prepare();
            player.setOnCompletionListener(mp -> onEnded());
            player.start();
            index = i;
            Store.addRecent(this, t.key());
        } catch (Exception e) {
            releasePlayer();
        }
        changed();
    }

    public void toggle() {
        if (isPlaying()) {
            pause();
        } else {
            resume();
        }
    }

    public void pause() {
        if (player != null && player.isPlaying()) {
            player.pause();
        }
        changed();
    }

    public void resume() {
        if (player == null) {
            if (!queue.isEmpty()) {
                play(index >= 0 ? index : 0);
            }
            return;
        }
        player.start();
        changed();
    }

    public void next() {
        if (queue.isEmpty()) {
            return;
        }
        if (shuffle && queue.size() > 1) {
            int pick;
            do {
                pick = random.nextInt(queue.size());
            } while (pick == index);
            play(pick);
        } else if (index + 1 < queue.size()) {
            play(index + 1);
        } else if (repeat == REPEAT_ALL) {
            play(0);
        } else {
            releasePlayer();
            changed();
        }
    }

    public void prev() {
        if (queue.isEmpty()) {
            return;
        }
        // তিন সেকেন্ডের বেশি চললে শুরু থেকে, নাহলে আগের গান
        if (player != null && player.getCurrentPosition() > 3000) {
            player.seekTo(0);
            changed();
        } else if (index > 0) {
            play(index - 1);
        } else if (player != null) {
            player.seekTo(0);
            changed();
        }
    }

    public void seekTo(int ms) {
        if (player != null) {
            player.seekTo(ms);
        }
        changed();
    }

    public void toggleShuffle() {
        shuffle = !shuffle;
        changed();
    }

    public void cycleRepeat() {
        repeat = (repeat + 1) % 3;
        changed();
    }

    private void onEnded() {
        if (repeat == REPEAT_ONE && index >= 0) {
            play(index);
        } else {
            next();
        }
    }

    // ---------- অবস্থা ----------

    public boolean isPlaying() {
        return player != null && player.isPlaying();
    }

    public int getPosition() {
        return player == null ? 0 : player.getCurrentPosition();
    }

    public int getDuration() {
        return player == null ? 0 : player.getDuration();
    }

    public Track current() {
        return index >= 0 && index < queue.size() ? queue.get(index) : null;
    }

    public boolean isShuffle() {
        return shuffle;
    }

    public int getRepeat() {
        return repeat;
    }

    private void releasePlayer() {
        if (player != null) {
            player.release();
            player = null;
        }
    }

    /** অবস্থা বদলালে সেশন, নোটিফিকেশন ও UI একসাথে হালনাগাদ। */
    private void changed() {
        Track t = current();
        if (t != null) {
            session.setMetadata(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, getDuration())
                    .build());
        }
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO)
                .setState(isPlaying() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        getPosition(), 1f)
                .build());
        getSystemService(NotificationManager.class).notify(NOTIF_ID, buildNotification());
        if (listener != null) {
            listener.onChanged();
        }
    }

    // ---------- নোটিফিকেশন ----------

    private void createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, "গান চালানো", NotificationManager.IMPORTANCE_LOW);
            getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }

    private void startForegroundCompat(Notification n) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        } else {
            startForeground(NOTIF_ID, n);
        }
    }

    private Notification buildNotification() {
        Track t = current();
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL)
                : new Notification.Builder(this);
        b.setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle(t == null ? "SmartSur" : t.title)
                .setContentText(t == null ? "" : t.artist)
                .setContentIntent(openAppIntent())
                .setOngoing(isPlaying())
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(action(android.R.drawable.ic_media_previous, "আগের", ACTION_PREV, 1))
                .addAction(isPlaying()
                        ? action(android.R.drawable.ic_media_pause, "থামান", ACTION_TOGGLE, 2)
                        : action(android.R.drawable.ic_media_play, "চালান", ACTION_TOGGLE, 2))
                .addAction(action(android.R.drawable.ic_media_next, "পরের", ACTION_NEXT, 3))
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2));
        return b.build();
    }

    private Notification.Action action(int icon, String title, String act, int req) {
        Intent i = new Intent(this, PlayerService.class).setAction(act);
        PendingIntent pi = PendingIntent.getService(this, req, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(
                Icon.createWithResource(this, icon), title, pi).build();
    }

    private PendingIntent openAppIntent() {
        Intent i = new Intent(this, MainActivity.class)
                .setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(this, 0, i,
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    @Override
    public void onDestroy() {
        releasePlayer();
        session.setActive(false);
        session.release();
        super.onDestroy();
    }
}
