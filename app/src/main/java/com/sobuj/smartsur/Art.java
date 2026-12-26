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
import java.util.concurrent.Executors;

/** প্রতিটি গানের নিজের ছবি আনা। ছবি না থাকলে গানভেদে আলাদা রঙের প্রতীক। */
final class Art {

    interface Done { void got(Bitmap b); }

    private static final ExecutorService pool = Executors.newFixedThreadPool(4);
    private static final Handler ui = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> cache =
            new LruCache<String, Bitmap>((int) (Runtime.getRuntime().maxMemory() / 6)) {
                @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
            };
    private static final int[][] COLORS = {
            {0xFF22D3EE, 0xFF3B6FD8}, {0xFF3B82F6, 0xFF7C4DDB}, {0xFF7C4DDB, 0xFFC02FD8},
            {0xFF14B8A6, 0xFF2563EB}, {0xFF6366F1, 0xFFDB2777}, {0xFF0EA5E9, 0xFF6D28D9}};

    private Art() { }

    static void into(ImageView v, Track t, int px) {
        String k = t.key() + "@" + px;
        v.setTag(k);
        Bitmap hit = cache.get(k);
        v.setImageBitmap(hit);
        if (hit == null) {
            load(v.getContext(), t, px, b -> {
                if (k.equals(v.getTag())) {
                    v.setImageBitmap(b);
                }
            });
        }
    }

    static void load(Context c, Track t, int px, Done done) {
        String k = t.key() + "@" + px;
        Bitmap hit = cache.get(k);
        if (hit != null) {
            done.got(hit);
            return;
        }
        Context app = c.getApplicationContext();
        pool.execute(() -> {
            Bitmap b = null;
            boolean retry = false;
            try {
                b = t.radio() ? (t.thumb.isEmpty() ? null : plate(fetch(t.thumb))) : t.online() ? fetch(t.thumb) : embedded(app, t, px);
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

    private static Bitmap fetch(String url) throws Exception {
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
            return decode(o.toByteArray(), 512);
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
