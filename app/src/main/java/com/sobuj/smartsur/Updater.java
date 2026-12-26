package com.sobuj.smartsur;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

import javax.crypto.Cipher;
import javax.crypto.CipherInputStream;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * অ্যাপের নিজের আপডেট: GitHub release থেকে নামায়, Android-এর installer দিয়ে বসায়।
 * অন্য কারও বানানো APK বসতে পারে না, কারণ Android একই সাইনিং key ছাড়া আপডেট নেয় না।
 */
final class Updater {

    interface Ui { void onUpdate(); }

    static final int IDLE = 0, CHECKING = 1, LATEST = 2, DOWNLOADING = 3, READY = 4, FAILED = 5, INSTALLING = 6;
    private static final String BASE = "https://github.com/Sobuj71/SmartSur/releases/";
    private static final long EVERY = 6 * 60 * 60 * 1000L;
    private static final Handler ui = new Handler(Looper.getMainLooper());

    static int state = IDLE;
    static String version = "", notes = "", error = "";
    static int progress = 0;
    static String sizeText = "";
    static Intent confirm;          // Android ব্যবহারকারীর সম্মতি চাইলে
    static Ui listener;
    private static File apk;

    private Updater() { }

    static boolean supported() { return !BuildConfig.UPDATE_KEY.isEmpty(); }
    static boolean auto(Context c) { return supported() && Store.flag(c, "auto_update", true); }

    private static void set(int s) {
        ui.post(() -> {
            state = s;
            if (listener != null) listener.onUpdate();
        });
    }

    /** অ্যাপ খুললে; ৬ ঘণ্টায় একবারের বেশি নয়। */
    static void autoCheck(Context c) {
        if (auto(c) && System.currentTimeMillis() - Store.num(c, "update_at", 0) > EVERY) check(c);
    }

    static void check(Context c) {
        if (!supported() || state == CHECKING || state == DOWNLOADING || state == INSTALLING) return;
        Context app = c.getApplicationContext();
        state = CHECKING;
        if (listener != null) listener.onUpdate();
        new Thread(() -> {
            try {
                JSONObject j = new JSONObject(new String(bytes(BASE + "latest/download/update.json"), "UTF-8"));
                Store.setNum(app, "update_at", System.currentTimeMillis());
                if (j.getLong("code") <= BuildConfig.VERSION_CODE) {
                    set(LATEST);
                    return;
                }
                version = j.getString("version");
                notes = L.bn && j.has("notes_bn") ? j.optString("notes_bn") : j.optString("notes");
                set(DOWNLOADING);
                File f = new File(app.getCacheDir(), "update.apk");
                if (!j.getString("sha256").equals(sha(f))) {
                    download(BASE + "download/v" + version + "/SmartSur.bin", f, j.getString("iv"));
                    if (!j.getString("sha256").equals(sha(f))) throw new IOException(L.s("The file didn't download correctly", "ফাইল ঠিকমতো নামেনি"));
                }
                PackageInfo p = app.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
                if (p == null || !app.getPackageName().equals(p.packageName)) throw new IOException(L.s("This file isn't SmartSur", "ফাইলটা SmartSur নয়"));
                apk = f;
                set(READY);
            } catch (Exception e) {
                error = e instanceof java.net.UnknownHostException || e instanceof java.net.SocketTimeoutException
                        ? L.s("No internet connection", "ইন্টারনেট সংযোগ নেই") : L.s("Couldn't get the update", "আপডেট আনা যায়নি");
                set(FAILED);
            }
        }).start();
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(12000);
        h.setReadTimeout(20000);
        h.setUseCaches(false);
        return h;
    }

    private static byte[] bytes(String url) throws IOException {
        HttpURLConnection h = open(url);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            copy(in, o);
            return o.toByteArray();
        } finally {
            h.disconnect();
        }
    }

    /** ফাইলটা এনক্রিপ্ট করা থাকে, যাতে release পাতা থেকে কেউ অ্যাপের key বের করতে না পারে। */
    private static void download(String url, File f, String iv) throws Exception {
        Cipher k = Cipher.getInstance("AES/CBC/PKCS5Padding");
        k.init(Cipher.DECRYPT_MODE, new SecretKeySpec(hex(BuildConfig.UPDATE_KEY), "AES"), new IvParameterSpec(hex(iv)));
        HttpURLConnection h = open(url);
        long total = h.getContentLengthLong();
        progress = 0;
        sizeText = "";
        try (InputStream in = new CipherInputStream(h.getInputStream(), k); OutputStream o = new FileOutputStream(f)) {
            byte[] b = new byte[32768];
            int n;
            long done = 0, lastUi = 0;
            while ((n = in.read(b)) > 0) {
                o.write(b, 0, n);
                done += n;
                long now = System.currentTimeMillis();
                if (now - lastUi > 250 || (total > 0 && done >= total)) {
                    lastUi = now;
                    int p = total > 0 ? (int) Math.min(100, (done * 100L) / total) : -1;
                    progress = p;
                    sizeText = total > 0
                            ? String.format(java.util.Locale.US, "%.1f / %.1f MB", done / 1048576f, total / 1048576f)
                            : String.format(java.util.Locale.US, "%.1f MB", done / 1048576f);
                    ui.post(() -> { if (listener != null) listener.onUpdate(); });
                }
            }
        } finally {
            h.disconnect();
        }
    }

    private static void copy(InputStream in, OutputStream o) throws IOException {
        byte[] b = new byte[32768];
        int n;
        while ((n = in.read(b)) > 0) o.write(b, 0, n);
    }

    private static byte[] hex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return b;
    }

    private static String sha(File f) throws Exception {
        if (!f.exists()) return "";
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (InputStream in = new FileInputStream(f)) {
            byte[] b = new byte[32768];
            int n;
            while ((n = in.read(b)) > 0) d.update(b, 0, n);
        }
        StringBuilder s = new StringBuilder();
        for (byte b : d.digest()) s.append(String.format("%02x", b));
        return s.toString();
    }

    // ---------- বসানো ----------

    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT < 26 || c.getPackageManager().canRequestPackageInstalls();
    }

    static Intent allowScreen(Context c) {
        return new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + c.getPackageName()));
    }

    /** Android 12+ এ SmartSur নিজে একবার বসালে পরেরগুলো না জিজ্ঞেস করেই বসে। */
    static boolean silent(Context c) {
        if (Build.VERSION.SDK_INT < 31 || !allowed(c)) return false;
        try {
            return c.getPackageName().equals(c.getPackageManager()
                    .getInstallSourceInfo(c.getPackageName()).getInstallingPackageName());
        } catch (Exception e) {
            return false;
        }
    }

    static void install(Context c) {
        if (state != READY || apk == null) return;
        Context app = c.getApplicationContext();
        state = INSTALLING;
        if (listener != null) listener.onUpdate();
        new Thread(() -> {
            PackageInstaller pi = app.getPackageManager().getPackageInstaller();
            int id = -1;
            try {
                PackageInstaller.SessionParams p =
                        new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                p.setAppPackageName(app.getPackageName());
                p.setSize(apk.length());
                if (Build.VERSION.SDK_INT >= 31) {
                    p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                }
                id = pi.createSession(p);
                try (PackageInstaller.Session s = pi.openSession(id)) {
                    try (InputStream in = new FileInputStream(apk); OutputStream o = s.openWrite("base", 0, apk.length())) {
                        copy(in, o);
                        s.fsync(o);
                    }
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getBroadcast(app, id,
                            new Intent(app, Result.class), flags).getIntentSender());
                }
            } catch (Exception e) {
                if (id >= 0) {
                    try { pi.abandonSession(id); } catch (RuntimeException x) { /* আগেই শেষ */ }
                }
                error = L.s("Couldn't install the update", "আপডেট বসানো যায়নি");
                set(FAILED);
            }
        }).start();
    }

    /** Android-এর installer-এর উত্তর। */
    public static final class Result extends BroadcastReceiver {
        @Override
        @SuppressWarnings("deprecation")
        public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
                state = READY;
            } else if (s == PackageInstaller.STATUS_FAILURE_ABORTED) {
                state = READY;   // ব্যবহারকারী "না" বলেছেন
            } else if (s != PackageInstaller.STATUS_SUCCESS) {
                state = FAILED;
                error = s == PackageInstaller.STATUS_FAILURE_CONFLICT || s == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE
                        ? L.s("This update can't install over the current version", "এই আপডেট আগেরটার ওপর বসছে না") : s == PackageInstaller.STATUS_FAILURE_STORAGE
                        ? L.s("Not enough space on the phone", "ফোনে জায়গা কম") : L.s("Couldn't install the update (", "আপডেট বসানো যায়নি (") + s + ")";
            }
            if (listener != null) listener.onUpdate();
        }
    }
}
