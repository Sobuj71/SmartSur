package com.sobuj.smartsur;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** ব্যাকগ্রাউন্ডে গান চালানো, queue, sleep timer, speed ও নোটিফিকেশন। */
public class PlayerService extends Service {

    static final String CHANNEL = "playback2";   // আগেরটা "নীরব" ছিল; অনেক ফোন নীরব নোটিফিকেশন লক স্ক্রিনে দেখায় না
    static final int NOTIF_ID = 1;
    static final String ACTION_PREV = "com.sobuj.smartsur.PREV";
    static final String ACTION_TOGGLE = "com.sobuj.smartsur.TOGGLE";
    static final String ACTION_NEXT = "com.sobuj.smartsur.NEXT";
    static final String ACTION_CLOSE = "com.sobuj.smartsur.CLOSE";
    private static final String LIKE = "like", CLOSE = "close";   // লক স্ক্রিন ও প্যানেলের বাড়তি বোতাম
    static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;

    public interface Listener {
        void onChanged();
        void onError(String message);
        void onSleep();
    }

    public class LocalBinder extends Binder {
        public PlayerService service() { return PlayerService.this; }
    }

    private final IBinder binder = new LocalBinder();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Track> queue = new ArrayList<>();
    private List<Track> unshuffled = null;   // shuffle বন্ধ করলে আগের ক্রম ফেরাতে
    private MediaPlayer player;
    private android.net.wifi.WifiManager.WifiLock wifiLock;
    private boolean prepared = false, wantPlay = false, foreground = false;
    private boolean pausedByFocus = false;
    private MediaSession session;
    private AudioManager audio;
    private AudioFocusRequest focusReq;
    private Listener listener;
    private Fx fx;
    private int sessionId;
    private int index = -1, startAt = 0, failures = 0;
    private int repeat = REPEAT_OFF;
    private Bitmap art;
    private String artKey = "";
    private long sleepAt = 0;
    private boolean sleepAtEnd = false;
    private boolean extActive = false, extPlaying = false;
    private Track extTrack = null;
    private Runnable extPrev, extToggle, extNext, extClose;
    private int fadeStep = 0;
    private final Runnable sleeper = new Runnable() {
        @Override public void run() {
            if (player != null && isPlaying() && fadeStep < 16) {
                fadeStep++;
                float v = 1f - fadeStep / 17f;
                player.setVolume(v, v);
                handler.postDelayed(this, 500);
                return;
            }
            pause();
            clearSleep();   // আওয়াজ আগের মাত্রায় ফেরে
            if (listener != null) { listener.onSleep(); listener.onChanged(); }
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        if (!Store.flag(this, "focus", true)) {
            return;
        }
        if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (player != null) player.setVolume(1f, 1f);
            if (pausedByFocus) resume();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (player != null) player.setVolume(0.3f, 0.3f);
        } else if (isPlaying()) {
            pause();
            pausedByFocus = change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT;
        }
    };

    /** হেডফোন খুলে গেলে থামা। */
    private final BroadcastReceiver noisy = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) { pause(); }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        L.init(this);
        audio = getSystemService(AudioManager.class);
        sessionId = audio.generateAudioSessionId();
        fx = new Fx(this, sessionId);
        repeat = (int) Store.num(this, "repeat", REPEAT_OFF);
        channel();
        session = new MediaSession(this, "SmartSur");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { if (BuildConfig.DEBUG) android.util.Log.i("SmartSurCb", "play@" + android.os.SystemClock.elapsedRealtime() / 100); if (extActive && extToggle != null) extToggle.run(); else resume(); }
            @Override public void onPause() { if (BuildConfig.DEBUG) android.util.Log.i("SmartSurCb", "pause@" + android.os.SystemClock.elapsedRealtime() / 100); if (extActive && extToggle != null) extToggle.run(); else pause(); }
            @Override public void onStop() { if (extActive && extClose != null) extClose.run(); else close(); }
            @Override public void onSkipToNext() { if (BuildConfig.DEBUG) android.util.Log.i("SmartSurCb", "next@" + android.os.SystemClock.elapsedRealtime() / 100); if (extActive && extNext != null) extNext.run(); else next(); }
            @Override public void onSkipToPrevious() { if (extActive && extPrev != null) extPrev.run(); else prev(); }
            @Override public void onSeekTo(long pos) { seekTo((int) pos); }
            @Override public void onCustomAction(String a, android.os.Bundle x) {
                if (extActive) return;
                if (CLOSE.equals(a)) {
                    close();
                } else if (LIKE.equals(a) && current() != null) {
                    Store.remember(PlayerService.this, current());
                    Store.toggleFav(PlayerService.this, current().key());
                    publish();
                    if (listener != null) listener.onChanged();
                }
            }
        });
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }

    private void channel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL, L.s("Playback", "গান চালানো"), NotificationManager.IMPORTANCE_DEFAULT);
            ch.setSound(null, null);   // আওয়াজ বা কাঁপুনি নয়, শুধু দেখা যাবে
            ch.enableVibration(false);
            ch.setShowBadge(false);
            ch.setLockscreenVisibility(Notification.VISIBILITY_PUBLIC);
            NotificationManager m = getSystemService(NotificationManager.class);
            m.createNotificationChannel(ch);
            m.deleteNotificationChannel("playback");
        }
    }

    /** ভাষা বদলালে নোটিফিকেশনের লেখাও বদলানো। */
    void languageChanged() {
        channel();
        if (!extActive) publish();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String a = intent == null ? null : intent.getAction();
        if (ACTION_PREV.equals(a)) { if (extActive && extPrev != null) extPrev.run(); else prev(); }
        else if (ACTION_TOGGLE.equals(a)) { if (extActive && extToggle != null) extToggle.run(); else toggle(); }
        else if (ACTION_NEXT.equals(a)) { if (extActive && extNext != null) extNext.run(); else next(); }
        else if (ACTION_CLOSE.equals(a)) { if (extActive && extClose != null) extClose.run(); else close(); }
        return START_NOT_STICKY;
    }

    @Override public IBinder onBind(Intent intent) { return binder; }

    @Override
    public void onTaskRemoved(Intent root) {
        if (!isPlaying() && !(extActive && extPlaying)) close();
    }

    public void setListener(Listener l) { listener = l; }

    // ---------- queue ----------

    public void setQueue(List<Track> list, int start, boolean shuffled) {
        queue.clear();
        queue.addAll(list);
        unshuffled = null;
        index = start;
        if (shuffled) {
            unshuffled = new ArrayList<>(queue);
            Collections.shuffle(queue);
            index = 0;
        }
        failures = 0;
        play(index);
    }

    /** আগেরবারের queue ফেরানো, না বাজিয়ে। */
    public void restore(List<Track> list, int i, int pos) {
        if (!queue.isEmpty() || list.isEmpty() || i < 0 || i >= list.size()) return;
        queue.addAll(list);
        index = i;
        startAt = pos;
        changed();
    }

    public List<Track> queue() { return queue; }
    public int index() { return index; }

    public void playNext(Track t) { insert(t, index + 1); }
    public void enqueue(Track t) { insert(t, queue.size()); }

    private void insert(Track t, int at) {
        if (queue.isEmpty()) {
            setQueue(Collections.singletonList(t), 0, false);
            return;
        }
        queue.add(at, t);
        if (unshuffled != null) unshuffled.add(t);
        changed();
    }

    public void move(int from, int to) {
        Track cur = current();
        queue.add(to, queue.remove(from));
        index = queue.indexOf(cur);
        if (listener != null) listener.onChanged();
    }

    public void removeAt(int i) {
        if (i == index || i < 0 || i >= queue.size()) return;
        Track t = queue.remove(i);
        if (unshuffled != null) unshuffled.remove(t);
        if (i < index) index--;
        changed();
    }

    /** সরানো গান আগের জায়গায় ফেরানো। */
    public void putBack(Track t, int at) {
        at = Math.max(0, Math.min(at, queue.size()));
        if (!queue.isEmpty() && at <= index) index++;
        insert(t, at);
    }

    // ---------- চালানো ----------

    /** ফোনের গান বা রেডিও শুরু হলে নোটিফিকেশন ও তার বোতাম এরই; বন্ধ ভিডিওর অবস্থা যেন না থেকে যায়। */
    private void ownControls() {
        if (!extActive) return;
        extActive = false;
        extPlaying = false;
        extTrack = null;
        art = null;
        artKey = "";
    }

    /** Android খুব ঘন ঘন বদল ফেলে দেয়, তাই থিতু হলে শেষ অবস্থাটা আরেকবার জানানো। */
    private final Runnable settle = () -> {
        Track t = current();
        if (t != null && foreground && !extActive) getSystemService(NotificationManager.class).notify(NOTIF_ID, notification(t));
    };

    public void play(int i) {
        if (i < 0 || i >= queue.size()) return;
        release();
        ownControls();
        index = i;
        wantPlay = true;
        pausedByFocus = false;
        Track t = queue.get(i);
        requestFocus();
        try {
            MediaPlayer p = new MediaPlayer();
            player = p;
            p.setAudioAttributes(attrs());
            p.setAudioSessionId(sessionId);
            p.setWakeMode(this, android.os.PowerManager.PARTIAL_WAKE_LOCK);
            p.setDataSource(this, t.uri);
            p.setOnPreparedListener(mp -> {
                if (mp != player) return;
                prepared = true;
                handler.removeCallbacks(tooSlow);
                if (!t.radio()) failures = 0;
                if (startAt > 0) mp.seekTo(startAt);
                startAt = 0;
                if (wantPlay) startNow();
                changed();
            });
            p.setOnCompletionListener(mp -> { if (mp == player) ended(); });
            p.setOnErrorListener((mp, w, x) -> { if (mp == player) failed(t); return true; });
            p.prepareAsync();
            if (t.radio()) {
                Store.remember(this, t);
                Radio.clicked(t);
                wifi(true);
                handler.postDelayed(tooSlow, 25000);
            } else {
                wifi(false);
            }
            Store.addRecent(this, t.key());
            changed();
        } catch (Exception e) {
            failed(t);
        }
    }

    /** রেডিও সাড়া না দিলে অনন্তকাল অপেক্ষা না করা। */
    private final Runnable tooSlow = () -> {
        Track t = current();
        if (t != null && t.radio() && !prepared && wantPlay) failed(t);
    };

    /** পর্দা বন্ধ থাকলেও রেডিওর জন্য Wi-Fi জাগিয়ে রাখা। */
    @SuppressWarnings("deprecation")
    private void wifi(boolean on) {
        if (wifiLock == null && on) {
            android.net.wifi.WifiManager m = (android.net.wifi.WifiManager)
                    getApplicationContext().getSystemService(WIFI_SERVICE);
            if (m == null) return;
            wifiLock = m.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "SmartSur:radio");
            wifiLock.setReferenceCounted(false);
        }
        if (wifiLock == null) return;
        if (on) wifiLock.acquire();
        else if (wifiLock.isHeld()) wifiLock.release();
    }

    private void failed(Track t) {
        release();
        startAt = 0;
        if (listener != null) {
            listener.onError(t.radio() ? L.s("This station is off air, try another", "এই স্টেশন এখন বন্ধ, অন্যটা চালান") : L.s("Couldn't play: ", "চালানো গেল না: ") + t.title);
        }
        // পরপর ভাঙা ফাইলে আটকে না থাকতে কয়েকটার পর থামা
        if (!t.radio() && ++failures < 4 && index + 1 < queue.size()) {
            play(index + 1);
        } else {
            wantPlay = false;
            changed();
        }
    }

    private void startNow() {
        player.start();
        applySpeed();
    }

    private static AudioAttributes attrs() {
        return new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
    }

    @SuppressWarnings("deprecation")
    private void requestFocus() {
        if (!Store.flag(this, "focus", true)) return;
        if (Build.VERSION.SDK_INT >= 26) {
            if (focusReq == null) {
                focusReq = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                        .setAudioAttributes(attrs()).setOnAudioFocusChangeListener(focus).build();
            }
            audio.requestAudioFocus(focusReq);
        } else {
            audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        }
    }

    public void toggle() { if (isPlaying()) pause(); else resume(); }

    public void pause() {
        wantPlay = false;
        pausedByFocus = false;
        if (live()) {
            // সরাসরি সম্প্রচার জমিয়ে রাখা যায় না; আবার চালালে এখনকারটাই বাজে
            release();
        } else if (prepared && player.isPlaying()) {
            player.pause();
        }
        changed();
    }

    public void resume() {
        if (player == null) {
            failures = 0;
            if (index >= 0) play(index);
            return;
        }
        ownControls();
        wantPlay = true;
        pausedByFocus = false;
        requestFocus();
        if (prepared) startNow();
        changed();
    }

    public void next() {
        failures = 0;
        if (index + 1 < queue.size()) play(index + 1);
        else if ((repeat == REPEAT_ALL || live()) && !queue.isEmpty()) play(0);
        else if (more()) play(index + 1);
        else { seekTo(0); pause(); }
    }

    /** তালিকা শেষ: ফোনের কাছাকাছি গান পেছনে জোড়া। যোগ করার কিছু না থাকলে false। */
    private boolean more() {
        Track t = current();
        if (t == null || live() || !Store.flag(this, "autoplay", true)) return false;
        java.util.Set<String> in = new java.util.HashSet<>();
        for (Track q : queue) in.add(q.key());
        int n = 0;
        for (Track x : Library.near(t)) {
            if (n == 10) break;
            if (!in.add(x.key())) continue;
            queue.add(x);
            if (unshuffled != null) unshuffled.add(x);
            n++;
        }
        return n > 0;
    }

    public void prev() {
        failures = 0;
        // তিন সেকেন্ডের বেশি চললে শুরু থেকে, নাহলে আগের গান
        if (live()) play(index > 0 ? index - 1 : queue.size() - 1);
        else if (getPosition() > 3000 || index <= 0) seekTo(0);
        else play(index - 1);
    }

    private void ended() {
        if (live()) {
            // সংযোগ কেটে গেছে: আবার ধরা, বারবার হলে থামা
            if (getPosition() > 60000) failures = 0;
            if (++failures < 4) play(index);
            else failed(current());
        } else if (sleepAtEnd) {
            clearSleep();
            seekTo(0);
            pause();
        } else if (repeat == REPEAT_ONE) {
            play(index);
        } else {
            next();
        }
    }

    public void seekTo(int ms) {
        if (live()) return;
        if (prepared) player.seekTo(Math.max(0, Math.min(ms, getDuration())));
        else startAt = ms;
        changed();
    }

    public void skip(int ms) { seekTo(getPosition() + ms); }

    public void toggleShuffle() {
        Track cur = current();
        if (unshuffled == null) {
            unshuffled = new ArrayList<>(queue);
            queue.remove(cur);
            Collections.shuffle(queue);
            if (cur != null) queue.add(0, cur);
        } else {
            queue.clear();
            queue.addAll(unshuffled);
            unshuffled = null;
        }
        index = cur == null ? -1 : queue.indexOf(cur);
        changed();
    }

    public void cycleRepeat() {
        repeat = (repeat + 1) % 3;
        Store.setNum(this, "repeat", repeat);
        changed();
    }

    /** গতি ও সুরের উচ্চতা। থামা অবস্থায় বসালে নিজে থেকে বেজে ওঠে, তাই শুধু চলার সময়। */
    public void applySpeed() {
        if (!prepared || !player.isPlaying() || live()) return;
        try {
            player.setPlaybackParams(new PlaybackParams()
                    .setSpeed(speed()).setPitch(Store.num(this, "pitch", 100) / 100f));
        } catch (RuntimeException e) {
            // কিছু ফাইল গতি বদল সমর্থন করে না
        }
    }

    float speed() { return Store.num(this, "speed", 100) / 100f; }

    // ---------- sleep timer ----------

    public void setSleep(int minutes) {
        clearSleep();
        sleepAt = System.currentTimeMillis() + minutes * 60000L;
        handler.postDelayed(sleeper, minutes * 60000L);
    }

    public void setSleepAtEnd() {
        clearSleep();
        sleepAtEnd = true;
    }

    public void clearSleep() {
        handler.removeCallbacks(sleeper);
        if (fadeStep > 0 && player != null) player.setVolume(1f, 1f);
        fadeStep = 0;
        sleepAt = 0;
        sleepAtEnd = false;
    }

    public long sleepAt() { return sleepAt; }
    public boolean sleepAtEnd() { return sleepAtEnd; }

    // ---------- অবস্থা ----------

    public boolean isPlaying() { return player != null && (prepared ? player.isPlaying() : wantPlay); }
    public int getPosition() { return prepared ? player.getCurrentPosition() : startAt; }

    public int getDuration() {
        if (live()) return 0;
        if (prepared) return player.getDuration();
        return current() == null ? 0 : (int) current().duration;
    }

    public Track current() { return index >= 0 && index < queue.size() ? queue.get(index) : null; }
    public boolean live() { return current() != null && current().radio(); }
    public boolean loading() { return player != null && !prepared && wantPlay; }
    public boolean isShuffle() { return unshuffled != null; }
    public int getRepeat() { return repeat; }
    public Fx fx() { return fx; }

    private void release() {
        prepared = false;
        handler.removeCallbacks(tooSlow);
        if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        if (player != null) {
            player.release();
            player = null;
        }
    }

    /** সব বন্ধ করে নোটিফিকেশন সরানো। */
    public void close() {
        saveState();
        startAt = getPosition();
        wantPlay = false;
        handler.removeCallbacks(settle);
        release();
        clearSleep();
        session.setActive(false);
        stopForeground(true);
        getSystemService(NotificationManager.class).cancel(NOTIF_ID);
        foreground = false;
        stopSelf();
        if (listener != null) listener.onChanged();
    }

    private void saveState() {
        if (queue.isEmpty() || index < 0) return;
        List<String> keys = new ArrayList<>();
        int from = Math.max(0, index - 100);
        for (int i = from; i < Math.min(queue.size(), from + 400); i++) {
            keys.add(queue.get(i).key());
        }
        Store.setStrings(this, "queue", keys);
        Store.setNum(this, "queue_i", index - from);
        Store.setNum(this, "queue_p", getPosition());
    }

    private void changed() {
        Track t = current();
        if (t != null && !t.key().equals(artKey)) {
            artKey = t.key();
            art = null;
            Art.load(this, t, 512, b -> {
                if (current() == t) {
                    art = b;
                    publish();
                }
            });
        }
        publish();
        saveState();
        if (listener != null) listener.onChanged();
    }

    private void publish() {
        Track t = current();
        if (t == null) return;
        MediaMetadata.Builder m = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, t.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, live() ? -1 : getDuration());
        if (art != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(m.build());
        boolean fav = Store.isFav(this, t.key());
        session.setPlaybackState(new PlaybackState.Builder()
                .addCustomAction(LIKE, fav ? L.s("Unlike", "পছন্দ থেকে সরান") : L.s("Like", "পছন্দ"), fav ? R.drawable.ic_heart : R.drawable.ic_heart_off)
                .addCustomAction(CLOSE, L.s("Close player", "বন্ধ করুন"), R.drawable.ic_close)
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT
                        | PlaybackState.ACTION_SKIP_TO_PREVIOUS | (live() ? 0 : PlaybackState.ACTION_SEEK_TO)
                        | PlaybackState.ACTION_STOP)
                .setState(loading() ? PlaybackState.STATE_BUFFERING : isPlaying() ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        live() ? PlaybackState.PLAYBACK_POSITION_UNKNOWN : getPosition(), live() ? 1f : speed())
                .build());
        if (player == null && !foreground) return;   // এখনো কিছু বাজেনি: নোটিফিকেশন লাগবে না
        handler.removeCallbacks(settle);
        handler.postDelayed(settle, 1200);
        session.setActive(true);
        Notification n = notification(t);
        if (!foreground) {
            try {
                Intent self = new Intent(this, PlayerService.class);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(self);
                else startService(self);
                if (Build.VERSION.SDK_INT >= 29) {
                    startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                } else {
                    startForeground(NOTIF_ID, n);
                }
                foreground = true;
            } catch (IllegalStateException e) {
                // ব্যাকগ্রাউন্ড থেকে service তুলতে দেওয়া হয়নি; নিয়ন্ত্রণটা অন্তত থাক
                getSystemService(NotificationManager.class).notify(NOTIF_ID, n);
            }
        } else {
            getSystemService(NotificationManager.class).notify(NOTIF_ID, n);
        }
    }


    void bindExternal(Runnable prev, Runnable toggle, Runnable next, Runnable close) {
        extPrev = prev;
        extToggle = toggle;
        extNext = next;
        extClose = close;
    }

    void updateExternal(Track t, boolean playing, Bitmap bmp) {
        extActive = true;
        extTrack = t;
        extPlaying = playing;
        if (bmp != null) art = bmp;
        MediaMetadata.Builder mm = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, t.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist);
        if (art != null) mm.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art);
        session.setMetadata(mm.build());
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                        | PlaybackState.ACTION_STOP)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, 0, 1f)
                .build());
        session.setActive(true);
        Notification n = notification(t);
        if (!foreground) {
            try {
                Intent self = new Intent(this, PlayerService.class);
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(self);
                else startService(self);
                if (Build.VERSION.SDK_INT >= 29) {
                    startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
                } else {
                    startForeground(NOTIF_ID, n);
                }
                foreground = true;
            } catch (IllegalStateException e) {
                getSystemService(NotificationManager.class).notify(NOTIF_ID, n);
            }
        } else {
            getSystemService(NotificationManager.class).notify(NOTIF_ID, n);
        }
    }

    void clearExternal() {
        if (!extActive) return;
        extActive = false;
        extPlaying = false;
        extTrack = null;
        if (foreground && !isPlaying()) {
            stopForeground(true);
            foreground = false;
        }
        // ভিডিওর ছবি ও নাম যেন ফোনের গানের নিয়ন্ত্রণে থেকে না যায়
        art = null;
        artKey = "";
        session.setActive(false);
        if (current() != null) changed();
    }

    /** অ্যাপের ভেতর থেকে পছন্দ বদলালে নোটিফিকেশনের বোতামও বদলানো। */
    void refresh() { if (!extActive) publish(); }

    private Notification notification(Track t) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26
                ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                        .putExtra("player", true),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.setSmallIcon(R.drawable.ic_stat)
                .setLargeIcon(art)
                .setColor(Ui.ACCENTS[5])
                .setContentTitle(t.title)
                .setContentText(t.artist)
                .setContentIntent(open)
                .setOngoing(extActive ? extPlaying : isPlaying())
                .setShowWhen(false)
                .setOnlyAlertOnce(true)
                .setCategory(Notification.CATEGORY_TRANSPORT)
                .setDeleteIntent(PendingIntent.getService(this, 4, new Intent(this, PlayerService.class).setAction(ACTION_CLOSE),
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT))
                .setVisibility(Notification.VISIBILITY_PUBLIC)
                .addAction(action(R.drawable.ic_prev, L.s("Previous", "আগের"), ACTION_PREV, 1))
                .addAction((extActive ? extPlaying : isPlaying()) ? action(R.drawable.ic_pause, L.s("Pause", "থামান"), ACTION_TOGGLE, 2)
                        : action(R.drawable.ic_play, L.s("Play", "চালান"), ACTION_TOGGLE, 2))
                .addAction(action(R.drawable.ic_next, L.s("Next", "পরের"), ACTION_NEXT, 3))
                .addAction(action(R.drawable.ic_close, L.s("Close", "বন্ধ"), ACTION_CLOSE, 4))
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(session.getSessionToken())
                        .setShowActionsInCompactView(0, 1, 2))
                .build();
    }

    private Notification.Action action(int icon, String title, String act, int req) {
        PendingIntent pi = PendingIntent.getService(this, req,
                new Intent(this, PlayerService.class).setAction(act),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        return new Notification.Action.Builder(Icon.createWithResource(this, icon), title, pi).build();
    }

    @Override
    public void onDestroy() {
        release();
        fx.release();
        unregisterReceiver(noisy);
        handler.removeCallbacksAndMessages(null);
        session.release();
        super.onDestroy();
    }
}
