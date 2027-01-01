package com.sobuj.smartsur;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;

/** প্রতিটি গানের নিজের ছবি আনা। ছবি না থাকলে গানভেদে আলাদা রঙের প্রতীক। */
final class Art {

    interface Done { void got(Bitmap b); }

    /** শেষে চাওয়া ছবি আগে: দ্রুত সরালে পর্দায় যা আছে সেটাই আগে আসে। */
    private static final ExecutorService pool = new java.util.concurrent.ThreadPoolExecutor(4, 4, 30, java.util.concurrent.TimeUnit.SECONDS,
            new java.util.concurrent.LinkedBlockingDeque<Runnable>() {
                @Override public boolean offer(Runnable r) { return offerFirst(r); }
            }, r -> new Thread(() -> {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                r.run();
            }));
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> cache =
            new LruCache<String, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 6)) {
                @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
            };
    private static final int[][] COLORS = {
            {0xFF3F8F6B, 0xFF1F3D36}, {0xFFC2703D, 0xFF5A2B22}, {0xFF4F74A8, 0xFF222E4A},
            {0xFFB0913B, 0xFF4B3A1A}, {0xFFA34E63, 0xFF40202F}, {0xFF6E7F45, 0xFF2B3420}};

    private Art() { }

    static void into(ImageView v, Track t, int px) {
        String k = t.key() + "@" + px;
        v.setTag(k);
        Bitmap hit = cache.get(k);
        v.animate().cancel();
        v.setAlpha(1f);
        v.setImageBitmap(hit);
        if (hit == null) {
            load(v.getContext(), t, px, () -> k.equals(v.getTag()), b -> {
                if (k.equals(v.getTag())) {
                    v.setImageBitmap(b);
                    v.setAlpha(0f);
                    v.animate().alpha(1f).setDuration(160).start();
                }
            });
        }
    }

    private interface Wanted { boolean still(); }

    static void load(Context c, Track t, int px, Done done) { load(c, t, px, () -> true, done); }

    // ---------- ফোনে জমা রাখা ছবি, যাতে প্রতিবার আবার নামাতে বা ফাইল থেকে বের করতে না হয় ----------

    private static final long DISK_MAX = 60L << 20;

    private static java.io.File file(Context c, Track t, int px) throws Exception {
        java.io.File d = new java.io.File(c.getCacheDir(), "art");
        d.mkdirs();
        StringBuilder n = new StringBuilder();
        for (byte b : java.security.MessageDigest.getInstance("SHA-1")
                .digest((t.key() + "@" + px + "@" + t.added + "@" + t.thumb + "@hd").getBytes("UTF-8"))) n.append(String.format("%02x", b));
        return new java.io.File(d, n.toString());
    }

    private static void keep(java.io.File f, Bitmap b) {
        java.io.File tmp = new java.io.File(f.getPath() + "." + Thread.currentThread().getId());
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) {
            if (b != null) b.compress(Bitmap.CompressFormat.JPEG, 88, o);   // ছবি না থাকলে খালি ফাইল, মানে আর খুঁজতে হবে না
        } catch (java.io.IOException e) {
            tmp.delete();
            return;
        }
        if (!tmp.renameTo(f)) tmp.delete();
    }

    /** জায়গা বেশি হয়ে গেলে পুরোনোগুলো মোছা; অ্যাপ খোলার পর একবার। */
    static void trim(Context c) {
        java.io.File[] l = new java.io.File(c.getCacheDir(), "art").listFiles();
        if (l == null) return;
        long all = 0;
        for (java.io.File f : l) all += f.length();
        if (all < DISK_MAX) return;
        java.util.Map<java.io.File, Long> age = new java.util.HashMap<>();
        for (java.io.File f : l) age.put(f, f.lastModified());
        java.util.Arrays.sort(l, (x, y) -> Long.compare(age.get(x), age.get(y)));
        for (java.io.File f : l) {
            if (all < DISK_MAX * 2 / 3) return;
            all -= f.length();
            f.delete();
        }
    }

    private static void load(Context c, Track t, int px, Wanted wanted, Done done) {
        String k = t.key() + "@" + px;
        Bitmap hit = cache.get(k);
        if (hit != null) {
            done.got(hit);
            return;
        }
        Context app = c.getApplicationContext();
        pool.execute(() -> {
            if (!wanted.still()) return;
            Bitmap b = null;
            java.io.File f = null;
            boolean known = false;
            boolean retry = false;
            try {
                f = file(app, t, px);
                known = f.exists();
                if (known && f.length() > 0) {
                    b = BitmapFactory.decodeFile(f.getPath());
                    known = b != null;
                }
                if (!known) {
                    b = t.radio() ? (t.thumb.isEmpty() ? null : plate(fetch(t.thumb, px))) : t.online() ? sharp(t.thumb, px) : embedded(app, t, px);
                    if (b != null || !t.online() && !t.radio()) keep(f, b);
                }
            } catch (Exception | OutOfMemoryError e) {
                retry = t.online();   // নেটওয়ার্ক ফিরলে আবার চেষ্টা হবে
            }
            if (b == null) {
                b = placeholder(app, t, Math.min(px, 256));
            }
            if (!retry) {
                cache.put(k, b);
            }
            Bitmap out = b;
            ui.post(() -> done.got(out));
        });
    }

    /** স্টেশনের স্বচ্ছ বা লম্বাটে লোগো চৌকো পটভূমিতে বসানো। */
    private static Bitmap plate(Bitmap b) {
        if (b == null) return null;
        int s = 320;
        Bitmap out = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.drawColor(b.hasAlpha() ? 0xFFE9ECF6 : 0xFF20264A);
        float k = Math.min(s / (float) b.getWidth(), s / (float) b.getHeight());
        float w = b.getWidth() * k, h = b.getHeight() * k;
        c.drawBitmap(b, null, new android.graphics.RectF((s - w) / 2, (s - h) / 2, (s + w) / 2, (s + h) / 2),
                new Paint(Paint.FILTER_BITMAP_FLAG));
        return out;
    }

    private static Bitmap embedded(Context c, Track t, int px) throws Exception {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(c, t.uri);
            byte[] d = r.getEmbeddedPicture();
            return d == null ? null : decode(d, px);
        } finally {
            r.release();
        }
    }

    private static Bitmap decode(byte[] d, int px) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(d, 0, d.length, o);
        o.inSampleSize = 1;
        while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= px) {
            o.inSampleSize *= 2;
        }
        o.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(d, 0, d.length, o);
    }

    /** বড় জায়গায় বড় ছবি: ছোট thumbnail টেনে বড় করলে ঝাপসা দেখায়। বড়টা না থাকলে আগেরটা। */
    private static Bitmap sharp(String url, int px) throws Exception {
        int q = url.indexOf("/vi/");
        if (url.contains("ytimg.com/") && q > 0) {
            int slash = url.indexOf('/', q + 4);
            if (slash > 0 && px > 200) {
                String dir = "https://i.ytimg.com/vi/" + url.substring(q + 4, slash) + "/";
                String[] names = px > 640 ? new String[]{"maxresdefault", "hq720", "sddefault", "hqdefault"}
                        : new String[]{"sddefault", "hqdefault"};
                for (String n : names) {
                    try {
                        Bitmap b = fetch(dir + n + ".jpg", px);
                        if (b != null) return wide(b);
                    } catch (java.io.FileNotFoundException e) {
                        // এই মাপটা এই ভিডিওর নেই
                    }
                }
            }
        } else if (url.contains("googleusercontent.com/") || url.contains("ggpht.com/")) {
            String big = url.replaceFirst("=w\\d+-h\\d+", "=w" + px + "-h" + px).replaceFirst("=s\\d+", "=s" + px);
            return fetch(big, px);
        }
        Bitmap b = fetch(url, px);
        return b != null && url.contains("ytimg.com/") ? wide(b) : b;
    }

    /** 4:3 thumbnail-এর ওপর-নিচের কালো পটি বাদ। */
    private static Bitmap wide(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        if (Math.abs(w * 3 - h * 4) > 4) return b;
        int nh = w * 9 / 16;
        return Bitmap.createBitmap(b, 0, (h - nh) / 2, w, nh);
    }

    private static Bitmap fetch(String url, int px) throws Exception {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(8000);
        h.setReadTimeout(8000);
        try (InputStream in = h.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) {
                o.write(b, 0, n);
            }
            return decode(o.toByteArray(), px);
        } finally {
            h.disconnect();
        }
    }

    private static Bitmap placeholder(Context c, Track t, int px) {
        int[] col = COLORS[Math.floorMod(t.title.hashCode(), COLORS.length)];
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888);
        Canvas cv = new Canvas(b);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, px, px, col[0], col[1], Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, px, px, p);
        Drawable d = c.getDrawable(t.radio() ? R.drawable.ic_radio : R.drawable.ic_note).mutate();
        d.setAlpha(215);
        d.setBounds(px / 4, px / 4, px * 3 / 4, px * 3 / 4);
        d.draw(cv);
        return b;
    }

    /** ছবির পেছনের আভা: ঝাপসা রঙ, কিনারায় মিলিয়ে যায়। */
    static Bitmap glow(Bitmap b) {
        Bitmap o = blur(b).copy(Bitmap.Config.ARGB_8888, true);
        o.setHasAlpha(true);
        float c = o.getWidth() / 2f;
        Paint p = new Paint();
        p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN));
        p.setShader(new android.graphics.RadialGradient(c, c, c, new int[]{0xD0000000, 0xB0000000, 0},
                new float[]{0, .6f, 1}, Shader.TileMode.CLAMP));
        new Canvas(o).drawRect(0, 0, o.getWidth(), o.getHeight(), p);
        return o;
    }

    /** ছোট করে আবার বড় করলে নরম ঝাপসা পটভূমি হয়। */
    static Bitmap blur(Bitmap b) {
        Bitmap s = Bitmap.createScaledBitmap(b, 12, 12, true);
        return Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(s, 48, 48, true), 240, 240, true);
    }
}
