package com.sobuj.smartsur;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** রঙ, মাপ ও বারবার লাগা UI অংশ। */
final class Ui {

    static int BG, BAR, SURFACE, TEXT, SUB, LINE, ACCENT, ON_ACCENT, HEART, CONTAINER;
    static boolean light;
    private static float density = 1;

    static String[] themes() { return new String[]{L.s("Dark", "গাঢ়"), L.s("Pure black", "পুরো কালো"), L.s("Light", "হালকা")}; }
    static String[] accentNames() { return new String[]{L.s("Cyan", "সায়ান"), L.s("Blue", "নীল"), L.s("Violet", "বেগুনি"), L.s("Magenta", "ম্যাজেন্টা"), L.s("Orange", "কমলা"), L.s("Green", "সবুজ")}; }
    static final int[] ACCENTS = {0xFF22D3EE, 0xFF5B9BFF, 0xFFA07BF5, 0xFFD85BEB, 0xFFF08A3C, 0xFF1ED760};
    private static final int[] ACCENTS_LIGHT =
            {0xFF0E7490, 0xFF2563EB, 0xFF6D3FD0, 0xFFA21CAF, 0xFFB45309, 0xFF15803D};

    interface Pick { void at(int i); }

    private Ui() { }

    static void init(Context c) {
        L.init(c);
        density = c.getResources().getDisplayMetrics().density;
        int theme = (int) Store.num(c, "theme", 0);
        int a = (int) Store.num(c, "accent", 5);
        light = theme == 2;
        ACCENT = light ? ACCENTS_LIGHT[a] : ACCENTS[a];
        ON_ACCENT = light ? Color.WHITE : 0xFF0B0E1E;
        if (theme == 0) {
            // পৃষ্ঠতলে মূল রঙের সামান্য আভা (Material 3 tonal surface)
            BG = mix(0xFF0A0A0A, ACCENT, .025f); BAR = mix(0xFF171718, ACCENT, .05f); SURFACE = mix(0xFF232325, ACCENT, .07f);
            TEXT = 0xFFFFFFFF; SUB = 0xFFAEB4B0; LINE = SURFACE;
        } else if (theme == 1) {
            BG = 0xFF000000; BAR = 0xFF121212; SURFACE = 0xFF1C1C1E;
            TEXT = 0xFFF5F5F5; SUB = 0xFFA0A0A6; LINE = 0xFF2A2A2D;
        } else {
            BG = 0xFFFFFFFF; BAR = mix(0xFFF6F6F7, ACCENT, .04f); SURFACE = mix(0xFFECECEF, ACCENT, .07f);
            TEXT = 0xFF0F0F0F; SUB = 0xFF606060; LINE = 0xFFE5E5E5;
        }
        HEART = TEXT;
        CONTAINER = mix(BAR, ACCENT, light ? .2f : .26f);
    }

    static int dp(float v) { return Math.round(v * density); }

    static int alpha(int color, int a) { return (color & 0xFFFFFF) | (a << 24); }

    // ---------- লেখা ও সংখ্যা ----------

    static String bn(Object o) {
        if (!L.bn) return String.valueOf(o);
        StringBuilder s = new StringBuilder(String.valueOf(o));
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch >= '0' && ch <= '9') s.setCharAt(i, (char) ('০' + ch - '0'));
        }
        return s.toString();
    }

    static String count(long n) {
        if (!L.bn) {
            if (n >= 1000000000) return short1(n / 1e9) + "B";
            if (n >= 1000000) return short1(n / 1e6) + "M";
            return n >= 1000 ? short1(n / 1e3) + "K" : String.valueOf(n);
        }
        if (n >= 10000000) return bn(short1(n / 1e7)) + " কোটি";
        if (n >= 100000) return bn(short1(n / 1e5)) + " লাখ";
        if (n >= 1000) return bn(short1(n / 1e3)) + " হাজার";
        return bn(n);
    }

    private static String short1(double d) {
        long tenths = (long) (d * 10);
        return d >= 10 || tenths % 10 == 0 ? String.valueOf((long) d) : tenths / 10 + "." + tenths % 10;
    }

    static String time(long ms) {
        long s = Math.max(0, ms) / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    /** চার মাপের অক্ষর: শিরোনাম ২২, মূল ১৬, সহায়ক ১৪, ছোট ১২। বড় সংখ্যা যেমন আছে তেমন। */
    static float size(float sp) {
        return sp >= 28 || sp < 9 ? sp : sp >= 19 ? 22 : sp >= 15 ? 16 : sp >= 13 ? 14 : 12;
    }

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size(sp));
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    static TextView oneLine(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    // ---------- আকার ও বোতাম ----------

    static GradientDrawable round(int color, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(dp(radius));
        return g;
    }

    static GradientDrawable stroke(int color, float radius) {
        GradientDrawable g = round(Color.TRANSPARENT, radius);
        g.setStroke(dp(1.3f), color);
        return g;
    }

    /** হালকা ভরাট পাত; on হলে একটু উজ্জ্বল। */
    static GradientDrawable glass(float radius, boolean on) {
        return round(alpha(TEXT, on ? 44 : light ? 16 : 26), radius);
    }

    /** নিচ থেকে ওঠা প্যানেলের পটভূমি। */
    static GradientDrawable sheet() {
        GradientDrawable g = new GradientDrawable();
        g.setColor(BAR);
        float r = dp(28);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    /** তালিকার সারি: সাদামাটা, শুধু চলতি গানেরটা হালকা উজ্জ্বল। */
    static void card(View v, boolean on) {
        v.setBackground(ripple(on ? round(alpha(TEXT, 24), 0) : null, 0));
    }

    static ImageView circle(Context c, int res, String label, View.OnClickListener l) {
        ImageView v = icon(c, res, TEXT, label, l);
        v.setBackground(ripple(null, 24));
        v.setPadding(dp(12), dp(12), dp(12), dp(12));
        return v;
    }

    static ImageView capsule(Context c, int res, String label, View.OnClickListener l) {
        ImageView v = icon(c, res, TEXT, label, l);
        v.setBackground(ripple(glass(21, false), 21));
        v.setPadding(dp(12), dp(12), dp(12), dp(12));
        return v;
    }

    /** বড় ভরাট গোল বোতাম: গাঢ় থিমে সাদা, হালকায় কালো। */
    static ImageView playDisc(Context c, String label, View.OnClickListener l) {
        ImageView v = icon(c, R.drawable.ic_play, ON_ACCENT, label, l);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(alpha(ON_ACCENT, 50)), round(ACCENT, 40), null));
        v.setPadding(dp(20), dp(20), dp(20), dp(20));
        press(v);
        return v;
    }

    /** ছবি ও লেখাসহ ছোট বোতাম; লেখা null হলে শুধু ছবি। ছবি প্রথম সন্তান, লেখা দ্বিতীয়। */
    static LinearLayout chip(Context c, int res, String s, String label, View.OnClickListener l) {
        LinearLayout r = row(c);
        r.setGravity(Gravity.CENTER);
        r.setPadding(dp(16), 0, dp(16), 0);
        r.setBackground(ripple(round(alpha(TEXT, light ? 20 : 30), 20), 20));
        if (res != 0) {
            ImageView i = icon(c, res, TEXT, null, null);
            i.setPadding(0, 0, 0, 0);
            r.addView(i, lp(dp(21), dp(21)));
        }
        if (s != null) r.addView(text(c, s, 14, TEXT, true), lp(-2, -2, res == 0 ? 0 : 8, 0, 0, 0));
        r.setContentDescription(label);
        r.setOnClickListener(l);
        press(r);
        LinearLayout.LayoutParams p = lp(-2, dp(40));
        p.setMarginEnd(dp(9));
        r.setLayoutParams(p);
        return r;
    }

    /** সরু গোল কিনারার দাগ, ছোট মাথা। */
    static void slim(SeekBar s) {
        GradientDrawable dot = round(TEXT, 6);
        dot.setSize(dp(12), dp(12));
        LayerDrawable d = new LayerDrawable(new Drawable[]{round(alpha(TEXT, 52), 2),
                new android.graphics.drawable.ClipDrawable(round(TEXT, 2), Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL)});
        d.setId(0, android.R.id.background);
        d.setId(1, android.R.id.progress);
        for (int i = 0; i < 2; i++) {
            d.setLayerHeight(i, dp(4));
            d.setLayerGravity(i, Gravity.CENTER_VERTICAL | Gravity.FILL_HORIZONTAL);
        }
        s.setProgressDrawable(d);
        s.setThumb(dot);
        s.setSplitTrack(false);
        s.setPadding(dp(24), dp(12), dp(24), dp(8));
    }

    static TextView big(Context c) {
        TextView t = oneLine(text(c, "", 25, TEXT, true));
        t.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        t.setEllipsize(TextUtils.TruncateAt.MARQUEE);
        t.setMarqueeRepeatLimit(-1);
        t.setSelected(true);
        t.setHorizontalFadingEdgeEnabled(true);
        return t;
    }

    static int mix(int a, int b, float k) {
        return Color.rgb((int) (Color.red(a) * (1 - k) + Color.red(b) * k),
                (int) (Color.green(a) * (1 - k) + Color.green(b) * k), (int) (Color.blue(a) * (1 - k) + Color.blue(b) * k));
    }

    static float lerp(float a, float b, float k) { return a + (b - a) * k; }

    /** ছবির মূল রঙ, পটভূমিতে বসার মতো গাঢ় (হালকা থিমে ফিকে) করে। */
    static int toneOf(android.graphics.Bitmap b) {
        android.graphics.Bitmap s = android.graphics.Bitmap.createScaledBitmap(b, 16, 16, true);
        float[] h = new float[3];
        double r = 0, g = 0, bl = 0, all = 0;
        for (int i = 0; i < 256; i++) {
            int c = s.getPixel(i % 16, i / 16);
            Color.colorToHSV(c, h);
            double w = h[1] * h[2] + .03;
            r += Color.red(c) * w; g += Color.green(c) * w; bl += Color.blue(c) * w; all += w;
        }
        Color.RGBToHSV((int) (r / all), (int) (g / all), (int) (bl / all), h);
        if (light) {
            h[1] *= .35f;
            h[2] = .95f;
        } else {
            h[1] = Math.min(.8f, h[1] * 1.15f);
            h[2] = Math.max(.15f, Math.min(.4f, h[2] * .6f));
        }
        return Color.HSVToColor(h);
    }

    /** player-এর পটভূমি: ওপরে গানের ছবির রঙ, নিচে মূল রঙে মিলিয়ে যায়; গান বদলালে ধীরে বদলায়। */
    static final class Tint extends Drawable {
        int top = BG;
        private final Paint p = new Paint(Paint.DITHER_FLAG);
        private final Runnable changed;
        private android.animation.ValueAnimator anim;

        Tint(Runnable changed) { this.changed = changed; }

        void go(int color) {
            if (anim != null) anim.cancel();
            anim = android.animation.ValueAnimator.ofArgb(top, color);
            anim.setDuration(420);
            anim.addUpdateListener(v -> {
                top = (int) v.getAnimatedValue();
                invalidateSelf();
                changed.run();
            });
            anim.start();
        }

        int at(float k) { return mix(top, BG, Math.min(1, k / .92f)); }

        @Override public void draw(Canvas c) {
            float h = getBounds().height();
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, h * .92f, top, BG, Shader.TileMode.CLAMP));
            c.drawRect(getBounds(), p);
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    /** চাপ দিলে একটু ছোট হয়, ছাড়লে ফেরে। */
    static void press(View v) {
        android.animation.StateListAnimator s = new android.animation.StateListAnimator();
        s.addState(new int[]{android.R.attr.state_pressed}, squeeze(.9f, 90));
        s.addState(new int[]{}, squeeze(1f, 180));
        v.setStateListAnimator(s);
    }

    private static android.animation.Animator squeeze(float to, int ms) {
        android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofPropertyValuesHolder((Object) null,
                android.animation.PropertyValuesHolder.ofFloat("scaleX", to), android.animation.PropertyValuesHolder.ofFloat("scaleY", to));
        a.setDuration(ms);
        return a;
    }

    /** পুরো পর্দার পটভূমি: ওপরে হালকা রঙের আভা, নিচে মিলিয়ে যায়। যে পাতাতেই বসুক, আভা এক জায়গায় থাকে। */
    static final class Backdrop extends Drawable {
        private final View v;   // null হলে পুরো window
        private static android.graphics.Bitmap ready;
        private static String readyFor;
        private final Paint soft = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final Paint p = new Paint(Paint.DITHER_FLAG);
        private final int[] at = new int[2];

        Backdrop(View v) { this.v = v; }

        @Override public void draw(Canvas c) {
            c.drawColor(BG);
            float w = getBounds().width(), h = getBounds().height();
            c.save();
            if (v != null) {
                v.getLocationInWindow(at);
                h = v.getRootView().getHeight();
                c.translate(0, -at[1]);
            }
            if (w >= 1 && h >= 1) c.drawBitmap(picture((int) w, (int) h), null, new android.graphics.RectF(0, 0, w, h), soft);
            c.restore();
        }

        /** আভা একবারই আঁকা হয় ছোট ছবিতে; প্রতি ফ্রেমে শুধু বড় করে বসানো। */
        private android.graphics.Bitmap picture(int w, int h) {
            String k = w + "x" + h + ":" + BG + ":" + ACCENT;
            if (ready == null || !k.equals(readyFor)) {
                android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(Math.max(1, w / 6), Math.max(1, h / 6), android.graphics.Bitmap.Config.ARGB_8888);
                Canvas c = new Canvas(b);
                c.drawColor(BG);
                c.scale(b.getWidth() / (float) w, b.getHeight() / (float) h);
                p.setShader(new android.graphics.LinearGradient(0, 0, w * .25f, h * .36f, new int[]{mix(BG, ACCENT, light ? .12f : .18f), mix(BG, ACCENT, light ? .03f : .05f), BG}, null, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, w, h, p);
                ready = b;
                readyFor = k;
            }
            return ready;
        }

        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(ColorFilter f) { }
        @Override public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    static Drawable ripple(Drawable content, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(alpha(TEXT, 38)), content, round(Color.WHITE, radius));
    }

    static void clip(View v, float radius) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View w, Outline o) {
                o.setRoundRect(0, 0, w.getWidth(), w.getHeight(), dp(radius));
            }
        });
    }

    static ImageView icon(Context c, int res, int color, String label, View.OnClickListener l) {
        ImageView v = new ImageView(c);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
        v.setScaleType(ImageView.ScaleType.FIT_CENTER);
        v.setPadding(dp(12), dp(12), dp(12), dp(12));
        if (l != null) {
            v.setContentDescription(label);
            v.setBackground(ripple(null, 24));
            v.setOnClickListener(l);
        } else {
            v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        return v;
    }

    static void tint(ImageView v, int res, int color) {
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
    }

    static TextView pill(Context c, String s, boolean on, View.OnClickListener l) {
        TextView t = text(c, s, 14, on ? ON_ACCENT : TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(16), dp(8), dp(16), dp(8));
        t.setMinHeight(dp(48));
        t.setBackground(ripple(on ? round(ACCENT, 24) : glass(24, false), 24));
        t.setOnClickListener(l);
        return t;
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    static LinearLayout col(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }
    /** ফাঁকা জায়গা: উচ্চতা 1, নাহলে খালি View পুরো পর্দা নিয়ে নেয়। */
    static LinearLayout.LayoutParams gap() { return new LinearLayout.LayoutParams(0, 1, 1f); }
    static String times(float v) { return (v == (int) v ? String.valueOf((int) v) : String.valueOf(v)) + "×"; }
    static LinearLayout.LayoutParams grow() { return new LinearLayout.LayoutParams(0, -2, 1f); }

    static LinearLayout.LayoutParams lp(int w, int h, float l, float t, float r, float b) {
        LinearLayout.LayoutParams p = lp(w, h);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    static View line(Context c) {
        View v = new View(c);
        v.setBackgroundColor(LINE);
        v.setLayoutParams(lp(-1, Math.max(1, dp(0.7f))));
        return v;
    }

    static void style(SeekBar s) {
        s.setProgressTintList(ColorStateList.valueOf(ACCENT));
        s.setThumbTintList(ColorStateList.valueOf(ACCENT));
        s.setProgressBackgroundTintList(ColorStateList.valueOf(SUB));
    }

    static SeekBar slider(Context c, int max, int value, Pick p) {
        SeekBar s = new SeekBar(c);
        s.setMax(max);
        s.setProgress(value);
        style(s);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) { if (user) p.at(v); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { }
        });
        return s;
    }

    /** পাশাপাশি বাছাইয়ের বোতাম; বাছা থাকলে ভরাট। */
    static View tabs(Context c, String[] names, int selected, Pick pick) {
        HorizontalScrollView sc = new HorizontalScrollView(c);
        sc.setHorizontalScrollBarEnabled(false);
        LinearLayout row = row(c);
        row.setPadding(dp(16), dp(8), dp(8), dp(12));
        List<TextView> cells = new ArrayList<>();
        Pick mark = i -> {
            for (int k = 0; k < cells.size(); k++) {
                boolean on = k == i;
                TextView t = cells.get(k);
                t.setTextColor(TEXT);
                t.setBackground(ripple(on ? round(CONTAINER, 12) : stroke(alpha(TEXT, 46), 12), 12));
                t.setSelected(on);
            }
            View cell = cells.get(i);
            sc.post(() -> sc.smoothScrollTo(cell.getLeft() - dp(60), 0));
        };
        for (int i = 0; i < names.length; i++) {
            int at = i;
            TextView t = pill(c, names[i], false, v -> { mark.at(at); pick.at(at); });
            t.setSingleLine(true);
            cells.add(t);
            row.addView(t, lp(-2, -2, 0, 0, 8, 0));
        }
        mark.at(selected);
        sc.addView(row);
        return sc;
    }

    /** তথ্য আসার আগে সেই আকারের হালকা দপদপে খসড়া। wide: পাশাপাশি কার্ড, নাহলে সারি। */
    static View skeleton(Context c, boolean cards, int n) {
        View v = new View(c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final android.animation.ObjectAnimator beat = android.animation.ObjectAnimator.ofFloat(this, "alpha", 1f, .45f);
            { p.setColor(alpha(TEXT, light ? 22 : 26)); beat.setDuration(750); beat.setRepeatMode(android.animation.ValueAnimator.REVERSE); beat.setRepeatCount(-1); }
            @Override public boolean hasOverlappingRendering() { return false; }
            @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); beat.start(); }
            @Override protected void onDetachedFromWindow() { beat.cancel(); super.onDetachedFromWindow(); }
            private void box(Canvas k, float x, float y, float w, float h, float r) { k.drawRoundRect(dp(x), dp(y), dp(x + w), dp(y + h), dp(r), dp(r), p); }
            @Override protected void onDraw(Canvas k) {
                for (int i = 0; i < n; i++) {
                    if (cards) {
                        box(k, 16 + i * 164, 4, 152, 152, 6);
                        box(k, 16 + i * 164, 166, 130, 12, 4);
                        box(k, 16 + i * 164, 185, 80, 10, 4);
                    } else {
                        box(k, 16, 8 + i * 68, 52, 52, 4);
                        box(k, 84, 18 + i * 68, 190, 12, 4);
                        box(k, 84, 40 + i * 68, 120, 10, 4);
                    }
                }
            }
        };
        v.setLayoutParams(lp(-1, dp(cards ? 210 : 68 * n)));
        v.setContentDescription(L.s("Loading…", "আনা হচ্ছে…"));
        return v;
    }

    /** ফাঁকা পাতার বার্তা, দরকারে একটা বোতামসহ। */
    static View empty(Context c, int icon, String title, String sub, String btn, Runnable act) {
        LinearLayout b = col(c);
        b.setGravity(Gravity.CENTER);
        b.setPadding(dp(32), dp(48), dp(32), dp(48));
        ImageView i = icon(c, icon, SUB, null, null);
        i.setPadding(dp(16), dp(16), dp(16), dp(16));
        i.setBackground(glass(40, true));
        b.addView(i, lp(dp(80), dp(80)));
        TextView t = text(c, title, 18, TEXT, true);
        t.setGravity(Gravity.CENTER);
        b.addView(t, lp(-1, -2, 0, 18, 0, 0));
        TextView s = text(c, sub, 14, SUB, false);
        s.setGravity(Gravity.CENTER);
        b.addView(s, lp(-1, -2, 0, 6, 0, 18));
        if (btn != null) {
            b.addView(pill(c, btn, true, v -> act.run()), lp(-2, -2));
        }
        return b;
    }

    // ---------- নিচের শিট ও ডায়ালগ ----------

    static final class Sheet {
        private final Activity a;
        private final Dialog d;
        private final LinearLayout list;

        Sheet(Activity a, String title, String sub) {
            this.a = a;
            d = new Dialog(a);
            d.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout box = col(a);
            box.setBackground(sheet());
            box.setPadding(0, dp(12), 0, dp(12));
            View grip = new View(a);
            grip.setBackground(round(alpha(TEXT, 70), 2));
            LinearLayout.LayoutParams gp = lp(dp(32), dp(4), 0, 0, 0, 16);
            gp.gravity = Gravity.CENTER_HORIZONTAL;
            box.addView(grip, gp);
            TextView t = text(a, title, 17, TEXT, true);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            box.addView(t, lp(-1, -2, 20, 0, 20, 0));
            if (sub != null && !sub.isEmpty()) {
                box.addView(oneLine(text(a, sub, 13, SUB, false)), lp(-1, -2, 20, 3, 20, 0));
            }
            list = col(a);
            ScrollView sc = new ScrollView(a) {
                @Override protected void onMeasure(int w, int h) {
                    int max = a.getResources().getDisplayMetrics().heightPixels * 7 / 10;
                    super.onMeasure(w, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
                }
            };
            sc.addView(list);
            box.addView(sc, lp(-1, -2, 0, 12, 0, 0));
            d.setContentView(box);
            Window w = d.getWindow();
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(-1, -2);
            w.setGravity(Gravity.BOTTOM);
            w.setWindowAnimations(android.R.style.Animation_InputMethod);
            w.setNavigationBarColor(BAR);
        }

        Sheet item(int icon, String label, String value, boolean on, Runnable act) {
            LinearLayout r = row(a);
            r.setBackground(ripple(null, 0));
            r.setPadding(dp(8), 0, dp(20), 0);
            r.setMinimumHeight(dp(52));
            r.addView(icon(a, icon, on ? ACCENT : SUB, null, null), lp(dp(48), dp(48)));
            r.addView(oneLine(text(a, label, 16, on ? ACCENT : TEXT, false)), grow());
            if (value != null) r.addView(text(a, value, 14, SUB, false));
            r.setOnClickListener(v -> { d.dismiss(); act.run(); });
            list.addView(r, lp(-1, -2));
            return this;
        }

        Sheet view(View v) {
            list.addView(v, lp(-1, -2, 20, 0, 20, 8));
            return this;
        }

        Sheet buttons(String no, Runnable onNo, String yes, Runnable onYes) {
            LinearLayout r = row(a);
            r.setGravity(Gravity.END);
            TextView n = text(a, no, 16, SUB, true);
            n.setPadding(dp(16), dp(12), dp(16), dp(12));
            n.setBackground(ripple(null, 20));
            n.setOnClickListener(v -> { d.dismiss(); if (onNo != null) onNo.run(); });
            r.addView(n);
            TextView y = pill(a, yes, true, v -> { d.dismiss(); onYes.run(); });
            y.setTextSize(16);
            r.addView(y, lp(-2, -2, 8, 0, 0, 0));
            return view(r);
        }

        void show() { d.show(); }
        void dismiss() { d.dismiss(); }
        Dialog dialog() { return d; }
    }

    static FrameLayout.LayoutParams frame(int w, int h, int gravity) {
        return new FrameLayout.LayoutParams(w, h, gravity);
    }

    static ViewGroup.LayoutParams fill() { return new ViewGroup.LayoutParams(-1, -1); }
}
