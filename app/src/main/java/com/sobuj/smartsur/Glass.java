package com.sobuj.smartsur;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;

/**
 * "কাঁচ" চেহারা: গানের ছবি থেকে একবার বানানো ঝাপসা পটভূমি, আর তার ওপর স্বচ্ছ পাত, কিনারায় আলো।
 * চলন্ত কোনো blur নেই, তাই scroll হালকা থাকে আর Android 7 থেকে সব ফোনে একই রকম দেখায়।
 */
final class Glass {

    private static final int W = 48, H = 96;
    private static Bitmap current;   // শেষ গানের ঝাপসা ছবি; গান না থাকলে নিজেদের রঙ

    private Glass() { }

    static Bitmap current() {
        if (current == null) current = own();
        return current;
    }

    /** ছবির মাঝখানটা ছোট করে ঝাপসা করা; খুব উজ্জ্বল অংশ চেপে রাখা, যাতে সাদা লেখা পড়া যায়। */
    static Bitmap soft(Bitmap cover) {
        int cw = Math.max(1, Math.min(cover.getWidth(), cover.getHeight() * W / H));
        Bitmap cut = Bitmap.createBitmap(cover, (cover.getWidth() - cw) / 2, 0, cw, cover.getHeight());
        Bitmap s = Bitmap.createScaledBitmap(cut, W, H, true);
        int[] px = new int[W * H], tmp = new int[W * H];
        s.getPixels(px, 0, W, 0, 0, W, H);
        for (int i = 0; i < 3; i++) {
            blur(px, tmp, W, H, 1, W, 7);
            blur(tmp, px, H, W, W, 1, 7);
        }
        float[] hsv = new float[3];
        for (int i = 0; i < px.length; i++) {
            Color.colorToHSV(px[i], hsv);
            hsv[1] = Math.min(.85f, hsv[1] * 1.25f);
            hsv[2] = Math.min(.58f, hsv[2] * .85f + .04f) * .75f;
            px[i] = Color.HSVToColor(hsv);
        }
        current = Bitmap.createBitmap(px, W, H, Bitmap.Config.ARGB_8888);
        return current;
    }

    /** এক দিক বরাবর গড় (box blur)। lines সারি, প্রতিটায় n ঘর; step ঘরের ফাঁক, next সারির ফাঁক। */
    private static void blur(int[] from, int[] to, int n, int lines, int step, int next, int r) {
        for (int y = 0; y < lines; y++) {
            int start = y * next;
            for (int x = 0; x < n; x++) {
                int red = 0, green = 0, blue = 0, count = 0;
                for (int k = Math.max(0, x - r); k <= Math.min(n - 1, x + r); k++) {
                    int c = from[start + k * step];
                    red += Color.red(c); green += Color.green(c); blue += Color.blue(c); count++;
                }
                to[start + x * step] = Color.rgb(red / count, green / count, blue / count);
            }
        }
    }

    /** গান না চললে: নিজেদের বানানো নীল-সবুজ-মেরুন আভা। */
    private static Bitmap own() {
        Bitmap b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        c.drawColor(0xFF0B1418);
        blob(c, 4, 30, 44, 0xFF0E7C7B);
        blob(c, 48, 14, 36, 0xFF6B4630);
        blob(c, 42, 82, 46, 0xFF6E1E3A);
        blob(c, 0, 72, 32, 0xFF123F66);
        c.drawColor(0x40000000);
        return b;
    }

    private static void blob(Canvas c, float x, float y, float r, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        p.setShader(new RadialGradient(x, y, r, color, color & 0xFFFFFF, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, p);
    }

    /** পুরো পর্দার পটভূমি; নতুন ছবি এলে ধীরে বদলায়। */
    static final class Sky {
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Runnable redraw;
        private Bitmap old, now = current();
        private float mix = 1;
        private ValueAnimator anim;

        Sky(Runnable redraw) { this.redraw = redraw; }

        void show(Bitmap soft) {
            if (soft == now) return;
            if (anim != null) anim.cancel();
            old = now;
            now = soft;
            anim = ValueAnimator.ofFloat(0, 1);
            anim.setDuration(420);
            anim.addUpdateListener(v -> { mix = (float) v.getAnimatedValue(); redraw.run(); });
            anim.start();
        }

        /** status bar-এর সাথে মেলাতে ওপরের রঙ। */
        int top() { return now.getPixel(W / 2, 1); }

        void draw(Canvas c, Rect to) {
            paint.setAlpha(255);
            if (mix < 1 && old != null) c.drawBitmap(old, null, to, paint);
            paint.setAlpha(mix < 1 && old != null ? (int) (255 * mix) : 255);
            c.drawBitmap(now, null, to, paint);
        }
    }

    /** স্বচ্ছ কাঁচের পাত: হালকা ভরাট, ওপর-বাঁয়ে উজ্জ্বল আর নিচ-ডানে মৃদু কিনারা। */
    static final class Plate extends Drawable {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
        private final Path path = new Path();
        private final RectF box = new RectF();
        private final float[] radii;
        private final boolean even;   // চার কোনা সমান হলে GPU সরাসরি আঁকতে পারে, scroll হালকা থাকে
        private final int color;
        private int alpha = 255;

        /** radii: Path.addRoundRect-এর আটটা মান, px-এ। color: ভরাটের রঙ (স্বচ্ছতাসহ)। */
        Plate(int color, float[] radii) {
            this.color = color;
            this.radii = radii;
            boolean same = true;
            for (float r : radii) same &= r == radii[0];
            even = same;
            fill.setColor(color);
            rim.setStyle(Paint.Style.STROKE);
            rim.setStrokeWidth(Ui.dp(1.2f));
        }

        @Override protected void onBoundsChange(Rect r) {
            float half = rim.getStrokeWidth() / 2;
            box.set(r.left + half, r.top + half, r.right - half, r.bottom - half);
            path.reset();
            path.addRoundRect(box, radii, Path.Direction.CW);
            rim.setShader(new LinearGradient(box.left, box.top, box.left + box.width() * .35f, box.bottom,
                    new int[]{0x8CFFFFFF, 0x1AFFFFFF, 0x47FFFFFF}, new float[]{0, .55f, 1}, Shader.TileMode.CLAMP));
        }

        @Override public void draw(Canvas c) {
            fill.setAlpha(Color.alpha(color) * alpha / 255);
            rim.setAlpha(alpha);
            if (even) {
                c.drawRoundRect(box, radii[0], radii[0], fill);
                c.drawRoundRect(box, radii[0], radii[0], rim);
            } else {
                c.drawPath(path, fill);
                c.drawPath(path, rim);
            }
        }

        @Override public void getOutline(Outline o) { o.setRoundRect(getBounds(), radii[0]); }
        @Override public void setAlpha(int a) { if (a != alpha) { alpha = a; invalidateSelf(); } }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }

    static final int FILL = 0x1FFFFFFF, FILL_ON = 0x3DFFFFFF;

    static Plate plate(int color, float dpRadius) {
        float r = Ui.dp(dpRadius);
        return new Plate(color, new float[]{r, r, r, r, r, r, r, r});
    }

    /** শুধু ওপরের দুই কোনা গোল (নিচ থেকে ওঠা প্যানেল)। */
    static Plate sheet(int color, float dpRadius) {
        float r = Ui.dp(dpRadius);
        return new Plate(color, new float[]{r, r, r, r, 0, 0, 0, 0});
    }
}
