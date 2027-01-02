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
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.SystemClock;
import android.os.IBinder;
import android.os.Looper;

import androidx.media3.common.C;
import androidx.media3.common.ForwardingPlayer;
import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.PlaybackParameters;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.extractor.DefaultExtractorsFactory;
import androidx.media3.session.CommandButton;
import androidx.media3.session.SessionCommand;
import androidx.media3.session.SessionCommands;
import androidx.media3.session.SessionResult;

import com.google.common.util.concurrent.Futures;
import com.google.common.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** ব্যাকগ্রাউন্ডে গান চালানো, queue, sleep timer, speed ও নোটিফিকেশন। ফোনের গান ও রেডিও চলে Google-এর Media3-এ। */
@androidx.annotation.OptIn(markerClass = UnstableApi.class)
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
    private ExoPlayer player;
    private androidx.media3.session.MediaSession local;   // ফোনের গান ও রেডিওর নিয়ন্ত্রণ
    private ListenableFuture<androidx.media3.session.MediaController> noteControl;
    private boolean loaded = false;   // চলতি গানটা player-এ বসানো আছে
    private String tagOf = "";   // session-এ কোন নাম-ছবি বসানো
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
            if (isPlaying() && fadeStep < 16) {
                fadeStep++;
                float v = 1f - fadeStep / 17f;
                player.setVolume(v);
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
            player.setVolume(1f);
            if (pausedByFocus) resume();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            player.setVolume(0.3f);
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
        live = this;
        super.onCreate();
        Backup.watch(this);
        L.init(this);
        audio = getSystemService(AudioManager.class);
        sessionId = audio.generateAudioSessionId();
        fx = new Fx(this, sessionId);
        repeat = (int) Store.num(this, "repeat", REPEAT_OFF);
        channel();
        engine();
        session = new MediaSession(this, "SmartSurVideo");   // ভিডিওর নিয়ন্ত্রণ আগের মতোই, ফোনের গান থেকে আলাদা
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { if (extActive && !extPlaying && extToggle != null) extToggle.run(); }
            @Override public void onPause() { if (extActive && extPlaying && extToggle != null) extToggle.run(); }
            @Override public void onStop() { if (extActive && extClose != null) extClose.run(); }
            @Override public void onSkipToNext() { if (extActive && extNext != null) extNext.run(); }
            @Override public void onSkipToPrevious() { if (extActive && extPrev != null) extPrev.run(); }
        });
        registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY));
    }

    /** Media3-এর player ও session বানানো। */
    private void engine() {
        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory().setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(12000).setReadTimeoutMs(15000);
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(new DefaultDataSource.Factory(this, http),
                        new DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)))
                .setAudioAttributes(new androidx.media3.common.AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), false)   // অন্য শব্দে থামা নিচের নিজের নিয়মে, সেটিংসের সুইচ মেনে
                .build();
        player.setAudioSessionId(sessionId);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int st) {
                if (!loaded) return;
                if (st == Player.STATE_READY && !prepared) {
                    prepared = true;
                    handler.removeCallbacks(tooSlow);
                    if (!live()) failures = 0;
                    changed();
                } else if (st == Player.STATE_ENDED) {
                    int at = index;
                    handler.post(() -> { if (loaded && index == at && player.getPlaybackState() == Player.STATE_ENDED) ended(); });
                }
            }
            @Override public void onIsPlayingChanged(boolean on) {
                if (loaded) changed();   // যে কারণেই বদলাক, নোটিফিকেশন সঙ্গে সঙ্গে মেলে
            }
            @Override public void onPlayerError(PlaybackException e) {
                if (BuildConfig.DEBUG) android.util.Log.i("SmartSurErr", e.getErrorCodeName() + " " + e.getCause());
                Track t = current();
                handler.post(() -> { if (loaded && t != null && t == current() && player.getPlayerError() != null) { if (live() && prepared) ended(); else failed(t); } });
            }
        });
        ForwardingPlayer own = new ForwardingPlayer(player) {
            // লক স্ক্রিন, হেডফোন বা ঘড়ির বোতাম সব এই service-এর নিজের নিয়মে চলে
            @Override public void play() { if (current() != null) resume(); }
            @Override public void pause() { PlayerService.this.pause(); }
            @Override public void setPlayWhenReady(boolean on) { if (on) play(); else pause(); }
            @Override public void prepare() { }
            @Override public void stop() { close(); }
            @Override public void seekToDefaultPosition() { }
            @Override public void seekTo(long ms) { PlayerService.this.seekTo((int) ms); }
            @Override public void seekTo(int i, long ms) { PlayerService.this.seekTo((int) ms); }
            @Override public void seekToNext() { PlayerService.this.next(); }
            @Override public void seekToNextMediaItem() { PlayerService.this.next(); }
            @Override public void seekToPrevious() { prev(); }
            @Override public void seekToPreviousMediaItem() { prev(); }
            @Override public boolean hasNextMediaItem() { return true; }
            @Override public boolean hasPreviousMediaItem() { return true; }
            @Override public Player.Commands getAvailableCommands() {
                return super.getAvailableCommands().buildUpon().add(COMMAND_SEEK_TO_NEXT).add(COMMAND_SEEK_TO_PREVIOUS)
                        .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM).add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM).build();
            }
            @Override public boolean isCommandAvailable(int c) { return getAvailableCommands().contains(c); }
        };
        SessionCommand like = new SessionCommand(LIKE, android.os.Bundle.EMPTY), shut = new SessionCommand(CLOSE, android.os.Bundle.EMPTY);
        PendingIntent open = PendingIntent.getActivity(this, 0,
                new Intent(this, MainActivity.class).setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("player", true),
                PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        local = new androidx.media3.session.MediaSession.Builder(this, own).setId("SmartSur").setSessionActivity(open)
                .setCallback(new androidx.media3.session.MediaSession.Callback() {
                    @Override public androidx.media3.session.MediaSession.ConnectionResult onConnect(androidx.media3.session.MediaSession m,
                            androidx.media3.session.MediaSession.ControllerInfo who) {
                        SessionCommands all = androidx.media3.session.MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                                .add(like).add(shut).build();
                        return new androidx.media3.session.MediaSession.ConnectionResult.AcceptedResultBuilder(m).setAvailableSessionCommands(all).build();
                    }
                    @Override public ListenableFuture<SessionResult> onCustomCommand(androidx.media3.session.MediaSession m,
                            androidx.media3.session.MediaSession.ControllerInfo who, SessionCommand c, android.os.Bundle x) {
                        if (CLOSE.equals(c.customAction)) {
                            close();
                        } else if (LIKE.equals(c.customAction) && current() != null && !Store.isFav(PlayerService.this, current().key())
                                && !Backup.account(PlayerService.this)) {
                            android.widget.Toast.makeText(PlayerService.this, L.s("Open SmartSur and sign in to like songs",
                                    "like দিতে SmartSur খুলে অ্যাকাউন্টে sign in করুন"), android.widget.Toast.LENGTH_LONG).show();
                        } else if (LIKE.equals(c.customAction) && current() != null) {
                            Store.remember(PlayerService.this, current());
                            Store.toggleFav(PlayerService.this, current().key());
                            publish();
                            if (listener != null) listener.onChanged();
                        }
                        return Futures.immediateFuture(new SessionResult(SessionResult.RESULT_SUCCESS));
                    }
                }).build();
        // Media3 বাড়তি বোতাম (পছন্দ, বন্ধ) লক স্ক্রিনে দেয় শুধু নোটিফিকেশনের নিয়ন্ত্রক যুক্ত থাকলে
        android.os.Bundle hint = new android.os.Bundle();
        hint.putBoolean("androidx.media3.session.MediaNotificationManager", true);
        noteControl = new androidx.media3.session.MediaController.Builder(this, local.getToken()).setConnectionHints(hint).buildAsync();
        noteControl.addListener(() -> { if (current() != null && loaded) label(current()); }, handler::post);
    }

    /** গানের নাম, শিল্পী ও ছবি session-এ বসানো; বদল না হলে কিছু করে না। */
    private MediaItem item(Track t) {
        androidx.media3.common.MediaMetadata.Builder m = new androidx.media3.common.MediaMetadata.Builder()
                .setTitle(t.title).setArtist(t.artist).setAlbumTitle(t.album);
        if (art != null && t.key().equals(artKey)) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
            art.compress(Bitmap.CompressFormat.JPEG, 88, o);
            m.setArtworkData(o.toByteArray(), androidx.media3.common.MediaMetadata.PICTURE_TYPE_FRONT_COVER);
        }
        return new MediaItem.Builder().setMediaId(t.key()).setUri(t.uri).setMediaMetadata(m.build()).build();
    }

    private void label(Track t) {
        String k = t.key() + "|" + t.title + "|" + (art == null ? 0 : art.hashCode());
        if (loaded && !k.equals(tagOf) && player.getMediaItemCount() == 1) {
            tagOf = k;
            player.replaceMediaItem(0, item(t));
        }
        boolean fav = Store.isFav(this, t.key());
        List<CommandButton> l = new ArrayList<>();
        l.add(new CommandButton.Builder().setSessionCommand(new SessionCommand(LIKE, android.os.Bundle.EMPTY))
                .setDisplayName(fav ? L.s("Unlike", "পছন্দ থেকে সরান") : L.s("Like", "পছন্দ")).setIconResId(fav ? R.drawable.ic_heart : R.drawable.ic_heart_off).setEnabled(true).build());
        l.add(new CommandButton.Builder().setSessionCommand(new SessionCommand(CLOSE, android.os.Bundle.EMPTY))
                .setDisplayName(L.s("Close player", "বন্ধ করুন")).setIconResId(R.drawable.ic_close).setEnabled(true).build());
        local.setCustomLayout(l);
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
        session.setActive(false);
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
        art = t.key().equals(artKey) ? art : null;
        tagOf = t.key() + "|" + t.title + "|" + (art == null ? 0 : art.hashCode());
        loaded = true;
        player.setWakeMode(t.radio() ? C.WAKE_MODE_NETWORK : C.WAKE_MODE_LOCAL);
        if (t.radio()) player.setMediaItem(item(t));   // সরাসরি সম্প্রচার এখনকার জায়গা থেকেই
        else player.setMediaItem(item(t), Math.max(0, startAt));
        startAt = 0;
        applySpeed();
        player.prepare();
        player.play();
        if (t.radio()) {
            Store.remember(this, t);
            Radio.clicked(t);
            handler.postDelayed(tooSlow, 25000);
        }
        Store.addRecent(this, t.key());
        changed();
    }

    /** রেডিও সাড়া না দিলে অনন্তকাল অপেক্ষা না করা। */
    private final Runnable tooSlow = () -> {
        Track t = current();
        if (t != null && t.radio() && !prepared && wantPlay) failed(t);
    };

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
        } else {
            player.pause();
        }
        changed();
    }

    public void resume() {
        if (!loaded) {
            failures = 0;
            if (index >= 0) play(index);
            return;
        }
        ownControls();
        wantPlay = true;
        pausedByFocus = false;
        requestFocus();
        player.play();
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
        if (loaded) player.seekTo(Math.max(0, getDuration() > 0 ? Math.min(ms, getDuration()) : ms));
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
        player.setPlaybackParameters(live() ? PlaybackParameters.DEFAULT
                : new PlaybackParameters(speed(), Store.num(this, "pitch", 100) / 100f));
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
        if (fadeStep > 0) player.setVolume(1f);
        fadeStep = 0;
        sleepAt = 0;
        sleepAtEnd = false;
    }

    public long sleepAt() { return sleepAt; }
    public boolean sleepAtEnd() { return sleepAtEnd; }

    // ---------- অবস্থা ----------

    public boolean isPlaying() { return loaded && player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_IDLE && player.getPlaybackState() != Player.STATE_ENDED; }
    public int getPosition() { return loaded ? (int) player.getCurrentPosition() : startAt; }

    public int getDuration() {
        if (live()) return 0;
        if (loaded && player.getDuration() != C.TIME_UNSET) return (int) player.getDuration();
        return current() == null ? 0 : (int) current().duration;
    }

    public Track current() { return index >= 0 && index < queue.size() ? queue.get(index) : null; }
    public boolean live() { return current() != null && current().radio(); }
    public boolean loading() { return loaded && wantPlay && player.getPlaybackState() == Player.STATE_BUFFERING; }
    public boolean isShuffle() { return unshuffled != null; }
    public int getRepeat() { return repeat; }
    public Fx fx() { return fx; }

    private void release() {
        prepared = false;
        handler.removeCallbacks(tooSlow);
        loaded = false;
        player.pause();
        player.stop();   // নাম ও ছবি session-এ থেকে যায়, তাই থামা রেডিও লক স্ক্রিন থেকে মোছে না
    }

    /** সব বন্ধ করে নোটিফিকেশন সরানো। */
    public void close() {
        saveState();
        startAt = getPosition();
        wantPlay = false;
        handler.removeCallbacks(settle);
        release();
        clearSleep();
        player.clearMediaItems();
        tagOf = "";
        stopForeground(true);
        getSystemService(NotificationManager.class).cancel(NOTIF_ID);
        foreground = false;
        stopSelf();
        if (listener != null) listener.onChanged();
    }

    private static PlayerService live;

    /** অ্যাকাউন্ট বদলের আগে: আগেরজনের queue রেখে দিয়ে player খালি করা। */
    static void forgetQueue() {
        PlayerService s = live;
        if (s == null || s.queue.isEmpty()) return;
        s.saveState();
        s.queue.clear();
        s.index = -1;
        s.close();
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
        label(t);
        if (!loaded && !foreground) return;   // এখনো কিছু বাজেনি: নোটিফিকেশন লাগবে না
        handler.removeCallbacks(settle);
        handler.postDelayed(settle, 1200);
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
        long acts = (playing ? PlaybackState.ACTION_PAUSE : PlaybackState.ACTION_PLAY)
                | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS
                | PlaybackState.ACTION_STOP;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(acts)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED,
                        0L, playing ? 1f : 0f,
                        SystemClock.elapsedRealtime())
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
                        : action(R.drawable.ic_play, L.s("Play", "চালান"), ACTION_TOGGLE, 5))
                .addAction(action(R.drawable.ic_next, L.s("Next", "পরের"), ACTION_NEXT, 3))
                .addAction(action(R.drawable.ic_close, L.s("Close", "বন্ধ"), ACTION_CLOSE, 4))
                .setStyle(new Notification.MediaStyle()
                        .setMediaSession(extActive ? session.getSessionToken() : (MediaSession.Token) local.getSessionCompatToken().getToken())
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
        if (live == this) live = null;
        release();
        fx.release();
        unregisterReceiver(noisy);
        handler.removeCallbacksAndMessages(null);
        session.release();
        androidx.media3.session.MediaController.releaseFuture(noteControl);
        local.release();
        player.release();
        super.onDestroy();
    }
}
