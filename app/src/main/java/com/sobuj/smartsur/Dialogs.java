package com.sobuj.smartsur;

import android.content.Intent;
import android.media.audiofx.Equalizer;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Sleep timer, গতি, ইকুয়ালাইজার ও মেনু। */
final class Dialogs {

    private Dialogs() { }

    static void sleep(MainActivity a) {
        PlayerService s = a.service;
        if (s == null) return;
        LinearLayout c = Ui.col(a);
        TextView big = Ui.text(a, "", 34, Ui.TEXT, true);
        TextView at = Ui.text(a, "", 14, Ui.SUB, false);
        big.setGravity(Gravity.CENTER);
        at.setGravity(Gravity.CENTER);
        c.addView(big, Ui.lp(-1, -2));
        c.addView(at, Ui.lp(-1, -2, 0, 2, 0, 16));
        int left = s.sleepAt() > 0 ? (int) Math.max(1, (s.sleepAt() - System.currentTimeMillis() + 59999) / 60000) : 30;
        int[] min = {Math.min(120, left)};
        boolean[] end = {s.sleepAtEnd()};
        int[] opts = {15, 30, 45, 60, 90};
        List<TextView> chips = new ArrayList<>();
        SeekBar[] bar = new SeekBar[1];
        Runnable show = () -> {
            big.setText(end[0] ? L.s("End of track", "এই গান শেষে") : L.n(min[0], "minute", " মিনিট"));
            at.setText(end[0] ? L.s("Stops when this track ends", "এই গান শেষ হলে থামবে") : L.s("Stops at ", "থামবে ") + Ui.bn(new SimpleDateFormat("h:mm", Locale.US)
                    .format(new Date(System.currentTimeMillis() + min[0] * 60000L))) + L.s("", " টায়"));
            for (int i = 0; i < chips.size(); i++) {
                boolean on = i < opts.length ? !end[0] && opts[i] == min[0] : end[0];
                chips.get(i).setBackground(Ui.ripple(on ? Ui.round(Ui.TEXT, 18) : Ui.round(Ui.SURFACE, 18), 18));
                chips.get(i).setTextColor(on ? Ui.BG : Ui.TEXT);
            }
        };
        bar[0] = Ui.slider(a, 119, min[0] - 1, v -> { min[0] = v + 1; end[0] = false; show.run(); });
        c.addView(bar[0], Ui.lp(-1, -2, 0, 0, 0, 12));
        LinearLayout r = null;
        for (int i = 0; i <= opts.length; i++) {
            if (i % 3 == 0) {
                r = Ui.row(a);
                c.addView(r, Ui.lp(-1, -2, 0, 0, 0, 8));
            }
            int k = i;
            TextView p = Ui.pill(a, i < opts.length ? L.s(opts[i] + " min", Ui.bn(opts[i]) + " মিনিট") : L.s("End of track", "গান শেষে"), false, v -> {
                end[0] = k == opts.length;
                if (!end[0]) {
                    min[0] = opts[k];
                    bar[0].setProgress(min[0] - 1);
                }
                show.run();
            });
            chips.add(p);
            LinearLayout.LayoutParams g = Ui.grow();
            g.setMargins(Ui.dp(4), 0, Ui.dp(4), 0);
            r.addView(p, g);
        }
        show.run();
        boolean active = s.sleepAt() > 0 || s.sleepAtEnd();
        new Ui.Sheet(a, "Sleep timer", active ? L.s("Currently on", "এখন চালু আছে") : null).view(c)
                .buttons(active ? L.s("Turn off timer", "টাইমার বন্ধ") : L.s("Cancel", "বাতিল"), () -> { s.clearSleep(); a.refreshPlayer(); }, L.s("Start", "শুরু"), () -> {
                    if (end[0]) s.setSleepAtEnd(); else s.setSleep(min[0]);
                    a.refreshPlayer();
                    a.toast(end[0] ? L.s("Will stop at the end of this track", "এই গান শেষে থামবে") : L.s("Will stop in " + min[0] + " min", Ui.bn(min[0]) + " মিনিট পরে থামবে"));
                }).show();
    }

    static void speed(MainActivity a) {
        LinearLayout c = Ui.col(a);
        Runnable apply = () -> { if (a.service != null) a.service.applySpeed(); a.refreshPlayer(); };
        SeekBar sp = slider(a, c, L.s("Speed", "গতি"), "speed", apply);
        SeekBar pi = slider(a, c, L.s("Pitch", "পিচ (সুরের উচ্চতা)"), "pitch", apply);
        LinearLayout r = Ui.row(a);
        for (int v : new int[]{75, 100, 125, 150}) {
            LinearLayout.LayoutParams g = Ui.grow();
            g.setMargins(Ui.dp(4), 0, Ui.dp(4), 0);
            r.addView(Ui.pill(a, Ui.times(v / 100f), false, x -> set(sp, v)), g);
        }
        c.addView(r, Ui.lp(-1, -2, 0, 8, 0, 12));
        c.addView(Ui.pill(a, L.s("Reset to normal", "স্বাভাবিকে ফেরান"), false, v -> { set(sp, 100); set(pi, 100); }), Ui.lp(-1, -2, 4, 0, 4, 8));
        new Ui.Sheet(a, L.s("Speed & pitch", "গতি ও পিচ"), null).view(c).show();
    }

    private static void set(SeekBar b, int v) { b.setProgress((v - 50) / 5); }

    private static SeekBar slider(MainActivity a, LinearLayout c, String name, String key, Runnable apply) {
        LinearLayout h = Ui.row(a);
        h.addView(Ui.text(a, name, 15, Ui.TEXT, false), Ui.grow());
        int cur = (int) Store.num(a, key, 100);
        TextView val = Ui.text(a, Ui.times(cur / 100f), 15, Ui.ACCENT, true);
        h.addView(val);
        c.addView(h, Ui.lp(-1, -2, 4, 8, 4, 4));
        SeekBar s = Ui.slider(a, 30, (cur - 50) / 5, v -> { });
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) {
                int p = 50 + v * 5;
                val.setText(Ui.times(p / 100f));
                Store.setNum(a, key, p);
                apply.run();
            }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        c.addView(s, Ui.lp(-1, -2, 0, 0, 0, 12));
        return s;
    }

    static void equalizer(MainActivity a) {
        if (a.service == null) return;
        Fx fx = a.service.fx();
        Equalizer eq = fx.eq;
        if (eq == null) {
            a.toast(L.s("This phone has no equalizer", "এই ফোনে ইকুয়ালাইজার নেই"));
            return;
        }
        LinearLayout c = Ui.col(a);
        LinearLayout top = Ui.row(a);
        top.addView(Ui.text(a, L.s("On", "চালু"), 16, Ui.TEXT, false), Ui.grow());
        Switch sw = toggle(a, fx.on(), v -> { Store.setFlag(a, "eq_on", v == 1); fx.apply(); });
        sw.setContentDescription(L.s("Equalizer on", "ইকুয়ালাইজার চালু"));
        top.addView(sw);
        c.addView(top, Ui.lp(-1, Ui.dp(48)));
        short lo = eq.getBandLevelRange()[0], hi = eq.getBandLevelRange()[1];
        int n = eq.getNumberOfBands();
        SeekBar[] bars = new SeekBar[n];

        android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout presets = Ui.row(a);
        String[] names = {L.s("Flat", "সমান"), "Bass", L.s("Vocal", "কণ্ঠ"), "Pop", "Rock", L.s("Soft", "নরম")};
        // নিচু থেকে উঁচু সুর, -1 থেকে 1
        float[][] shape = {{0, 0, 0, 0, 0}, {.6f, .4f, 0, 0, .1f}, {-.2f, .1f, .5f, .4f, 0},
                {-.1f, .2f, .4f, .2f, -.1f}, {.45f, .2f, -.1f, .25f, .45f}, {.2f, .1f, 0, -.2f, -.35f}};
        for (int p = 0; p < names.length; p++) {
            float[] f = shape[p];
            presets.addView(Ui.pill(a, names[p], false, v -> {
                for (int b = 0; b < n; b++) {
                    int lvl = Math.round(f[Math.round(b * 4f / Math.max(1, n - 1))] * hi);
                    Store.setNum(a, "eq_" + b, lvl);
                    bars[b].setProgress(lvl - lo);
                }
                sw.setChecked(true);
                fx.apply();
            }), Ui.lp(-2, -2, 0, 0, 8, 0));
        }
        hs.addView(presets);
        c.addView(hs, Ui.lp(-1, -2, 0, 4, 0, 16));
        for (int b = 0; b < n; b++) {
            int band = b, hz = eq.getCenterFreq((short) b) / 1000;
            bars[b] = band(a, c, hz >= 1000 ? hz / 1000 + " kHz" : hz + " Hz", hi - lo, fx.level(b) - lo,
                    v -> { Store.setNum(a, "eq_" + band, v + lo); fx.apply(); });
        }
        band(a, c, "Bass", 1000, (int) Store.num(a, "bass", 0), v -> { Store.setNum(a, "bass", v); fx.apply(); });
        band(a, c, "3D", 1000, (int) Store.num(a, "virt", 0), v -> { Store.setNum(a, "virt", v); fx.apply(); });
        new Ui.Sheet(a, L.s("Equalizer", "ইকুয়ালাইজার"), null).view(c).show();
    }

    private static SeekBar band(MainActivity a, LinearLayout c, String name, int max, int val, Ui.Pick p) {
        LinearLayout r = Ui.row(a);
        r.addView(Ui.text(a, name, 13, Ui.SUB, false), Ui.lp(Ui.dp(58), -2));
        SeekBar s = Ui.slider(a, max, val, p);
        s.setContentDescription(name);
        r.addView(s, Ui.grow());
        c.addView(r, Ui.lp(-1, Ui.dp(44)));
        return s;
    }

    static Switch toggle(MainActivity a, boolean on, Ui.Pick p) {
        Switch s = new Switch(a);
        s.setChecked(on);
        int[][] st = {{android.R.attr.state_checked}, {}};
        s.setThumbTintList(new android.content.res.ColorStateList(st, new int[]{Ui.ACCENT, Ui.SUB}));
        s.setTrackTintList(new android.content.res.ColorStateList(st,
                new int[]{Ui.alpha(Ui.ACCENT, 140), Ui.alpha(Ui.SUB, 110)}));
        s.setOnCheckedChangeListener((b, v) -> p.at(v ? 1 : 0));
        return s;
    }

    /** Now Playing-এর মেনু। */
    static void player(MainActivity a) {
        Track t = a.current();
        if (t == null) return;
        Ui.Sheet s = new Ui.Sheet(a, t.title, t.artist);
        s.item(R.drawable.ic_playlist_add, L.s("Add to playlist", "প্লেলিস্টে যোগ"), null, false, () -> addTo(a, t));
        s.item(R.drawable.ic_playlist, L.s("Save queue as playlist", "queue প্লেলিস্ট হিসেবে রাখুন"), null, false, () -> saveQueue(a));
        if (!t.radio()) {
            s.item(R.drawable.ic_speed, L.s("Speed & pitch", "গতি ও পিচ"), Ui.times(a.service.speed()), false, () -> speed(a));
        }
        s.item(R.drawable.ic_eq, L.s("Equalizer", "ইকুয়ালাইজার"), a.service.fx().on() ? L.s("On", "চালু") : L.s("Off", "বন্ধ"), false, () -> equalizer(a));
        s.item(R.drawable.ic_sleep, "Sleep timer", null, false, () -> sleep(a));
        if (!t.radio()) {
            s.item(R.drawable.ic_trending, L.s("Find on YouTube", "YouTube-এ এই গান"), null, false, () -> a.openSearch(t.title, 1));
            s.item(R.drawable.ic_album, L.s("Go to album", "অ্যালবামে যান"), null, false, () -> a.openGroup(0, t.album));
            s.item(R.drawable.ic_person, L.s("Go to artist", "শিল্পীতে যান"), null, false, () -> a.openGroup(1, t.artist));
        }
        s.item(R.drawable.ic_share, L.s("Share", "শেয়ার"), null, false, () -> share(a, t));
        if (!t.radio()) {
            s.item(R.drawable.ic_back10, L.s("Back 10 seconds", "১০ সেকেন্ড পেছনে"), null, false, () -> { if (a.service != null) a.service.skip(-10000); });
            s.item(R.drawable.ic_fwd10, L.s("Forward 10 seconds", "১০ সেকেন্ড সামনে"), null, false, () -> { if (a.service != null) a.service.skip(10000); });
        }
        s.item(R.drawable.ic_cast, L.s("Cast", "টিভিতে দেখান"), null, false, () -> system(a, android.provider.Settings.ACTION_CAST_SETTINGS));
        s.item(R.drawable.ic_headphones, L.s("Bluetooth & headphones", "Bluetooth ও headphone"), null, false, () -> system(a, android.provider.Settings.ACTION_BLUETOOTH_SETTINGS));
        s.show();
    }

    static void system(MainActivity a, String action) {
        try {
            a.startActivity(new Intent(action));
        } catch (android.content.ActivityNotFoundException | SecurityException e) {
            a.toast(L.s("This phone doesn't have that screen", "এই ফোনে এই সুবিধা নেই"));
        }
    }

    static void track(MainActivity a, Track t, String playlist) {
        boolean fav = Store.isFav(a, t.key());
        Ui.Sheet s = new Ui.Sheet(a, t.title, t.artist);
        if (t.online() && a.videoActive()) {
            s.item(R.drawable.ic_next, L.s("Play next", "এর পরেই চালান"), null, false, () -> a.queueVideo(t, true));
            s.item(R.drawable.ic_playlist, L.s("Add to queue", "queue-র শেষে যোগ"), null, false, () -> a.queueVideo(t, false));
        } else if (!t.online() && !t.radio()) {
            s.item(R.drawable.ic_next, L.s("Play next", "এর পরেই বাজান"), null, false, () -> {
                if (a.service != null) a.service.playNext(t);
                a.toast(L.s("Will play after this track", "এই গানের পরে বাজবে"));
            });
            s.item(R.drawable.ic_radio, L.s("Start mix", "মিক্স চালু করুন"), null, false, () -> a.startMix(t));
            s.item(R.drawable.ic_playlist, L.s("Add to queue", "queue-র শেষে যোগ"), null, false, () -> {
                if (a.service != null) a.service.enqueue(t);
                a.toast(L.s("Added to queue", "queue-তে যোগ হয়েছে"));
            });
        }
        s.item(fav ? R.drawable.ic_heart : R.drawable.ic_heart_off,
                fav ? L.s("Remove from favorites", "পছন্দ থেকে সরান") : L.s("Add to favorites", "পছন্দে যোগ"), null, fav, () -> a.toggleFav(t));
        s.item(R.drawable.ic_playlist_add, L.s("Add to playlist", "প্লেলিস্টে যোগ"), null, false, () -> addTo(a, t));
        boolean pin = Store.strings(a, "pins").contains(t.key());
        s.item(R.drawable.ic_pin, pin ? L.s("Unpin from speed dial", "স্পিড ডায়াল থেকে সরান") : L.s("Pin to speed dial", "স্পিড ডায়ালে রাখুন"), null, pin, () -> {
            List<String> l = Store.strings(a, "pins");
            l.remove(t.key());
            if (!pin) {
                Store.remember(a, t);
                l.add(0, t.key());
            }
            Store.setStrings(a, "pins", l);
            a.toast(pin ? L.s("Removed from speed dial", "স্পিড ডায়াল থেকে সরানো হয়েছে") : L.s("Pinned to Home", "হোমের স্পিড ডায়ালে রাখা হয়েছে"));
            a.refreshPage();
        });
        if (t.online() && a.videoActive() && a.playingTrack() != null && a.playingTrack().key().equals(t.key())) {
            s.item(R.drawable.ic_sleep, "Sleep timer", null, false, () -> sleep(a));
            s.item(R.drawable.ic_back10, L.s("Back 10 seconds", "১০ সেকেন্ড পেছনে"), null, false, () -> a.videoSkip(-10));
            s.item(R.drawable.ic_fwd10, L.s("Forward 10 seconds", "১০ সেকেন্ড সামনে"), null, false, () -> a.videoSkip(10));
            s.item(R.drawable.ic_cast, L.s("Cast", "টিভিতে দেখান"), null, false, () -> system(a, android.provider.Settings.ACTION_CAST_SETTINGS));
        }
        if (playlist != null) {
            s.item(R.drawable.ic_delete, L.s("Remove from this playlist", "এই প্লেলিস্ট থেকে সরান"), null, false, () -> {
                List<String> before = Store.playlistKeys(a, playlist);
                Store.removeFromPlaylist(a, playlist, t.key());
                a.refreshPage();
                a.undo(L.s("Removed from playlist", "প্লেলিস্ট থেকে সরানো হয়েছে"), () -> {
                    Store.setPlaylistKeys(a, playlist, before);
                    a.refreshPage();
                });
            });
        }
        if (t.online()) {
            s.item(R.drawable.ic_open, L.s("Open in YouTube app", "YouTube অ্যাপে খুলুন"), null, false, () -> a.openUrl(t.uri));
            s.item(R.drawable.ic_note, L.s("Open in YouTube Music", "YouTube Music-এ খুলুন"), null, false, () -> a.openYtMusic(t));
        } else if (!t.radio()) {
            s.item(R.drawable.ic_trending, L.s("Search on YouTube", "YouTube-এ খুঁজুন"), null, false, () -> a.openSearch(t.title, 1));
            s.item(R.drawable.ic_album, L.s("Go to album", "অ্যালবামে যান"), null, false, () -> a.openGroup(0, t.album));
            s.item(R.drawable.ic_person, L.s("Go to artist", "শিল্পীতে যান"), null, false, () -> a.openGroup(1, t.artist));
        }
        s.item(R.drawable.ic_share, L.s("Share", "শেয়ার"), null, false, () -> share(a, t));
        s.show();
    }

    static void share(MainActivity a, Track t) {
        Intent i = new Intent(Intent.ACTION_SEND);
        if (t.online() || t.radio()) {
            i.setType("text/plain").putExtra(Intent.EXTRA_TEXT, t.title + "\n" + t.uri);
        } else {
            i.setType("audio/*").putExtra(Intent.EXTRA_STREAM, t.uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        a.startActivity(Intent.createChooser(i, L.s("Share", "শেয়ার")));
    }

    static void addTo(MainActivity a, Track t) {
        if (!Backup.account(a)) {
            a.needAccount(() -> addTo(a, t));
            return;
        }
        Ui.Sheet s = new Ui.Sheet(a, L.s("Add to playlist", "প্লেলিস্টে যোগ"), t.title);
        s.item(R.drawable.ic_add, L.s("New playlist", "নতুন প্লেলিস্ট"), null, true, () -> newPlaylist(a, name -> put(a, name, t)));
        for (String name : Store.playlistNames(a)) {
            boolean has = Store.playlistKeys(a, name).contains(t.key());
            s.item(has ? R.drawable.ic_check : R.drawable.ic_playlist, name,
                    Ui.bn(Store.playlistKeys(a, name).size()), has, () -> put(a, name, t));
        }
        s.show();
    }

    private static void put(MainActivity a, String name, Track t) {
        Store.remember(a, t);
        Store.addToPlaylist(a, name, t.key());
        a.toast(L.s("Added to '" + name + "'", "'" + name + "'-এ যোগ হয়েছে"));
        a.refreshPage();
    }

    static void saveQueue(MainActivity a) {
        List<Track> q = new ArrayList<>(a.service.queue());
        newPlaylist(a, name -> {
            for (Track t : q) Store.addToPlaylist(a, name, t.key());
            a.toast(L.s("Saved as '" + name + "'", "'" + name + "' রাখা হয়েছে"));
            a.refreshPage();
        });
    }

    interface Named { void got(String name); }

    static void newPlaylist(MainActivity a, Named then) {
        if (!Backup.account(a)) {
            a.needAccount(() -> newPlaylist(a, then));
            return;
        }
        ask(a, L.s("New playlist", "নতুন প্লেলিস্ট"), "", L.s("Create", "বানান"), name -> {
            if (Store.createPlaylist(a, name)) {
                then.got(name);
                a.refreshPage();
            } else {
                a.toast(L.s("A playlist with this name already exists", "এই নামে প্লেলিস্ট আগে থেকেই আছে"));
            }
        });
    }

    static void ask(MainActivity a, String title, String value, String ok, Named then) {
        EditText e = new EditText(a);
        e.setText(value);
        e.setSelection(value.length());
        e.setHint(L.s("Enter a name", "নাম লিখুন"));
        e.setSingleLine(true);
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.SUB);
        e.setBackground(Ui.round(Ui.SURFACE, 18));
        e.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        Ui.Sheet s = new Ui.Sheet(a, title, null);
        s.view(e).buttons(L.s("Cancel", "বাতিল"), null, ok, () -> {
            String n = e.getText().toString().trim();
            if (!n.isEmpty()) then.got(n);
        });
        s.dialog().getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        s.show();
        e.requestFocus();
    }

    static void choose(MainActivity a, String title, String[] names, int cur, Ui.Pick p) {
        Ui.Sheet s = new Ui.Sheet(a, title, null);
        for (int i = 0; i < names.length; i++) {
            int k = i;
            s.item(i == cur ? R.drawable.ic_check : R.drawable.ic_note, names[i], null, i == cur, () -> p.at(k));
        }
        s.show();
    }

    static void confirm(MainActivity a, String title, String sub, String yes, Runnable act) {
        new Ui.Sheet(a, title, sub).buttons(L.s("Cancel", "বাতিল"), null, yes, act).show();
    }
}
