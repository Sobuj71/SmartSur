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
    static boolean light, glassy;
    private static float density = 1;

    static String[] themes() { return new String[]{L.s("Dark", "গাঢ়"), L.s("Pure black", "পুরো কালো"), L.s("Light", "হালকা")}; }
    static String[] accentNames() { return new String[]{L.s("Cyan", "সায়ান"), L.s("Blue", "নীল"), L.s("Violet", "বেগুনি"), L.s("Rose", "গোলাপি"), L.s("Orange", "কমলা"), L.s("Green", "সবুজ")}; }
    static final int[] ACCENTS = {0xFF6FD3DC, 0xFF8FB4FF, 0xFFBBA4F7, 0xFFF09BC4, 0xFFF5B071, 0xFF62E39A};
    private static final int[] ACCENTS_LIGHT =
            {0xFF0B6A78, 0xFF2456C4, 0xFF6240B8, 0xFFA02A6C, 0xFF9A4A0C, 0xFF11693A};

    interface Pick { void at(int i); }

    private Ui() { }

    static Typeface REG, SEMI, BOLD;   // Anek Bangla: বাংলা ও ইংরেজি একই ধাঁচে

    private static Typeface face(Context c, String n) {
        try {
            return Typeface.createFromAsset(c.getAssets(), "fonts/" + n + ".ttf");
        } catch (RuntimeException e) {
            return n.equals("regular") ? Typeface.DEFAULT : Typeface.DEFAULT_BOLD;
        }
    }

    static void init(Context c) {
        L.init(c);
        density = c.getResources().getDisplayMetrics().density;
        int theme = (int) Store.num(c, "theme", 0);
        int a = (int) Store.num(c, "accent", 5);
        glassy = Store.num(c, "style", 0) == 1;
        if (glassy) theme = 0;   // কাঁচ চেহারা সবসময় গাঢ়
        light = theme == 2;
        ACCENT = light ? ACCENTS_LIGHT[a] : ACCENTS[a];
        ON_ACCENT = light ? Color.WHITE : 0xFF0F1712;
        if (theme == 0) {
            BG = 0xFF060607; BAR = 0xFF161618; SURFACE = 0xFF232326;
            TEXT = 0xFFFFFFFF; SUB = 0xFF9E9EA6;
        } else if (theme == 1) {
            BG = 0xFF000000; BAR = 0xFF121214; SURFACE = 0xFF1F1F22;
            TEXT = 0xFFFFFFFF; SUB = 0xFF9A9AA2;
        } else {
            BG = 0xFFFFFFFF; BAR = 0xFFF2F2F4; SURFACE = 0xFFE7E7EB;
            TEXT = 0xFF101012; SUB = 0xFF66666E;
        }
        if (glassy) {   // মেশানোর হিসাব ও ডায়ালগের জন্য নিরেট রঙই থাকে; পাতগুলো plate() থেকে আসে
            BG = 0xFF0B0E12; BAR = 0xFF1C2127; SURFACE = 0xFF2A3038; SUB = 0xFFC3C8D0;
        }
        LINE = SURFACE;
        HEART = light ? 0xFFD92D50 : 0xFFFF4D6D;
        CONTAINER = mix(BAR, ACCENT, .14f);
        // ইংরেজিতে ফোনের নিজের sans, বাংলায় Anek Bangla
        if (!L.bn) {
            REG = Typeface.create("sans-serif", Typeface.NORMAL);
            SEMI = Typeface.create("sans-serif-medium", Typeface.NORMAL);
            BOLD = Typeface.create("sans-serif", Typeface.BOLD);
        } else {
            REG = face(c, "regular");
            SEMI = face(c, "semibold");
            BOLD = face(c, "bold");
        }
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
        return sp >= 28 || sp < 9 ? sp : sp >= 19 ? 23 : sp >= 15 ? 17 : sp >= 13 ? 15 : 13;
    }

    static TextView text(Context c, CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size(sp));
        t.setTextColor(color);
        t.setTypeface(bold ? SEMI : REG);
        t.setIncludeFontPadding(false);
        t.setLineSpacing(0, 1f);
        if (size(sp) >= 20 && !L.bn) t.setLetterSpacing(-.018f);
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

    /** সাধারণ চেহারায় নিরেট পাত, কাঁচ চেহারায় স্বচ্ছ পাত। */
    static Drawable plate(int color, float radius) {
        return glassy ? Glass.plate(Glass.FILL, radius) : round(color, radius);
    }

    /** হালকা ভরাট পাত; on হলে একটু উজ্জ্বল। */
    static Drawable glass(float radius, boolean on) {
        if (glassy) return Glass.plate(on ? Glass.FILL_ON : Glass.FILL, radius);
        return round(alpha(TEXT, on ? 44 : light ? 16 : 26), radius);
    }

    /** নিচ থেকে ওঠা প্যানেলের পটভূমি। */
    static Drawable sheet() {
        if (glassy) return Glass.sheet(0xF2182028, 36);
        GradientDrawable g = new GradientDrawable();
        g.setColor(BAR);
        float r = dp(36);
        g.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return g;
    }

    /** তালিকার সারি: সাদামাটা, শুধু চলতি গানেরটা হালকা উজ্জ্বল। */
    static void card(View v, boolean on) {
        v.setBackground(on ? row(true) : ripple(null, 0));
    }

    /** চলতি গানের সারি: পাশে ফাঁকা রেখে গোল কোনার পাত। */
    static Drawable row(boolean soft) {
        return ripple(new android.graphics.drawable.InsetDrawable(plate(soft ? CONTAINER : alpha(TEXT, 46), 22), dp(8), dp(2), dp(8), dp(2)) {
            @Override public boolean getPadding(android.graphics.Rect r) {   // নাহলে সারির নিজের ফাঁকা জায়গা মুছে যায়
                r.setEmpty();
                return false;
            }
        }, 0);
    }

    static ImageView circle(Context c, int res, String label, View.OnClickListener l) {
        ImageView v = icon(c, res, TEXT, label, l);
        v.setBackground(ripple(null, 24));
        v.setPadding(dp(12), dp(12), dp(12), dp(12));
        return v;
    }

    static ImageView capsule(Context c, int res, String label, View.OnClickListener l) {
        ImageView v = icon(c, res, TEXT, label, l);
        v.setBackground(ripple(plate(SURFACE, 18), 18));
        v.setPadding(dp(12), dp(12), dp(12), dp(12));
        return v;
    }

    /** বড় ভরাট গোল বোতাম: গাঢ় থিমে সাদা, হালকায় কালো। */
    static ImageView playDisc(Context c, String label, View.OnClickListener l) {
        ImageView v = icon(c, R.drawable.ic_play, BG, label, l);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(alpha(BG, 50)), round(TEXT, 44), null));
        v.setPadding(dp(18), dp(18), dp(18), dp(18));
        press(v);
        return v;
    }

    /** ছবি ও লেখাসহ ছোট বোতাম; লেখা null হলে শুধু ছবি। ছবি প্রথম সন্তান, লেখা দ্বিতীয়। */
    static LinearLayout chip(Context c, int res, String s, String label, View.OnClickListener l) {
        LinearLayout r = row(c);
        r.setGravity(Gravity.CENTER);
        r.setPadding(dp(16), 0, dp(16), 0);
        r.setBackground(ripple(plate(alpha(TEXT, light ? 16 : 26), 24), 24));
        if (res != 0) {
            ImageView i = icon(c, res, TEXT, null, null);
            i.setPadding(0, 0, 0, 0);
            r.addView(i, lp(dp(20), dp(20)));
        }
        if (s != null) r.addView(text(c, s, 14, TEXT, true), lp(-2, -2, res == 0 ? 0 : 8, 0, 0, 0));
        r.setContentDescription(label);
        r.setOnClickListener(x -> {
            if (res != 0) Anim.play(r.getChildAt(0), res);
            l.onClick(x);
        });
        press(r);
        LinearLayout.LayoutParams p = lp(-2, dp(48));
        p.setMarginEnd(dp(8));
        r.setLayoutParams(p);
        return r;
    }

    /** সরু গোল কিনারার দাগ, ছোট মাথা। */
    static void slim(SeekBar s) {
        GradientDrawable dot = round(ACCENT, 3);
        dot.setSize(dp(5), dp(22));
        LayerDrawable d = new LayerDrawable(new Drawable[]{round(alpha(TEXT, 52), 2),
                new android.graphics.drawable.ClipDrawable(round(ACCENT, 2), Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL)});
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
        TextView t = oneLine(text(c, "", 28, TEXT, true));
        t.setTypeface(BOLD);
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

        private final Glass.Sky sky;

        Tint(Runnable changed) {
            this.changed = changed;
            sky = glassy ? new Glass.Sky(() -> { invalidateSelf(); }) : null;
        }

        /** কাঁচ চেহারায় গানের ছবিই পটভূমি। */
        void art(android.graphics.Bitmap b) {
            if (sky == null) return;
            sky.show(Glass.soft(b));
            top = sky.top();
            changed.run();
        }

        void go(int color) {
            if (sky != null) return;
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
            if (sky != null) {
                sky.draw(c, getBounds());
                // status bar-এর রঙ থেকে ধীরে ছবিতে মেলা, যাতে জোড়া দাগ না থাকে
                p.setShader(new android.graphics.LinearGradient(0, 0, 0, dp(72), top, top & 0xFFFFFF, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, getBounds().width(), dp(72), p);
                return;
            }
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
        s.addState(new int[]{android.R.attr.state_pressed}, squeeze(.95f, 90));
        s.addState(new int[]{}, squeeze(1f, 180));
        v.setStateListAnimator(s);
    }

    private static android.animation.Animator squeeze(float to, int ms) {
        android.animation.ObjectAnimator a = android.animation.ObjectAnimator.ofPropertyValuesHolder((Object) null,
                android.animation.PropertyValuesHolder.ofFloat("scaleX", to), android.animation.PropertyValuesHolder.ofFloat("scaleY", to));
        a.setDuration(ms);
        return a;
    }

    /** পুরো পর্দার পটভূমি: ওপরে চলতি পাতার ছবির রঙের আভা, নিচে মিলিয়ে যায়। */
    static final class Backdrop extends Drawable {
        private final Paint p = new Paint(Paint.DITHER_FLAG);
        private int glow = 0;
        private android.animation.ValueAnimator anim;

        private final Glass.Sky sky = glassy ? new Glass.Sky(this::invalidateSelf) : null;

        Backdrop() { }

        void art(android.graphics.Bitmap b) {
            if (sky != null) sky.show(Glass.soft(b));
        }

        /** 0 হলে সাদামাটা। */
        void glow(int color) {
            if (sky != null) return;
            int to = color == 0 ? BG : color;
            int from = glow == 0 ? BG : glow;
            if (anim != null) anim.cancel();
            anim = android.animation.ValueAnimator.ofArgb(from, to);
            anim.setDuration(360);
            anim.addUpdateListener(v -> { glow = (int) v.getAnimatedValue(); invalidateSelf(); });
            anim.start();
        }

        @Override public void draw(Canvas c) {
            if (sky != null) { sky.draw(c, getBounds()); return; }
            c.drawColor(BG);
            if (glow == 0 || glow == BG) return;
            float h = getBounds().height() * .5f;
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, h, new int[]{glow, mix(glow, BG, .55f), BG},
                    new float[]{0, .45f, 1}, Shader.TileMode.CLAMP));
            c.drawRect(0, 0, getBounds().width(), h, p);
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
            v.setTag(res);
            v.setOnClickListener(x -> {
                Anim.play(x, x.getTag() instanceof Integer ? (int) x.getTag() : res);
                l.onClick(x);
            });
        } else {
            v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }
        return v;
    }

    static void tint(ImageView v, int res, int color) {
        // চালান থেকে থামান, ফাঁপা থেকে ভরাট: চিহ্ন বদলালে একবার লাফায়
        if (v.getTag() instanceof Integer && (int) v.getTag() != res && v.isShown()
                && (res == R.drawable.ic_play || res == R.drawable.ic_pause || res == R.drawable.ic_heart)) Anim.pop(v);
        v.setTag(res);
        v.setImageResource(res);
        v.setImageTintList(ColorStateList.valueOf(color));
    }

    static TextView pill(Context c, String s, boolean on, View.OnClickListener l) {
        TextView t = text(c, s, 14, on ? BG : TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(20), dp(8), dp(20), dp(8));
        t.setMinHeight(dp(48));
        t.setBackground(ripple(on ? round(TEXT, 28) : plate(alpha(TEXT, light ? 16 : 28), 28), 28));
        t.setOnClickListener(l);
        return t;
    }

    static ImageView flat(Context c, int icon, String label, View.OnClickListener l) {
        ImageView v = icon(c, icon, TEXT, label, l);
        v.setPadding(dp(12), dp(12), dp(12), dp(12));
        return v;
    }

    /** player-এর নিচের সারি: বাঁয়ে একটা, মাঝে জোড়া বোতামের পাত, ডানে একটা। */
    static LinearLayout dock(Context c, View left, View capA, View capB, View right) {
        LinearLayout d = row(c);
        d.setPadding(dp(20), 0, dp(20), 0);
        d.addView(left, lp(dp(52), dp(52)));
        d.addView(new View(c), gap());
        LinearLayout cap = row(c);
        cap.setBackground(plate(alpha(TEXT, light ? 16 : 26), 28));
        cap.addView(capA, lp(dp(72), dp(52)));
        View line = new View(c);
        line.setBackgroundColor(alpha(TEXT, 40));
        cap.addView(line, lp(Math.max(1, dp(1)), dp(22)));
        cap.addView(capB, lp(dp(72), dp(52)));
        d.addView(cap);
        d.addView(new View(c), gap());
        d.addView(right, lp(dp(52), dp(52)));
        return d;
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
        row.setPadding(dp(4), dp(4), dp(4), dp(4));
        sc.setClipToPadding(false);
        sc.setPadding(dp(16), dp(8), dp(16), dp(12));
        List<TextView> cells = new ArrayList<>();
        Pick mark = i -> {
            for (int k = 0; k < cells.size(); k++) {
                boolean on = k == i;
                TextView t = cells.get(k);
                t.setTextColor(on ? BG : SUB);
                t.setBackground(ripple(on ? round(TEXT, 24) : plate(alpha(TEXT, light ? 14 : 22), 24), 24));
                t.setSelected(on);
            }
            View cell = cells.get(i);
            sc.post(() -> sc.smoothScrollTo(cell.getLeft() - dp(60), 0));
        };
        for (int i = 0; i < names.length; i++) {
            int at = i;
            TextView t = pill(c, names[i], false, v -> { mark.at(at); pick.at(at); });
            t.setSingleLine(true);
            t.setPadding(dp(16), 0, dp(16), 0);
            cells.add(t);
            row.addView(t, lp(-2, dp(40), 0, 0, 8, 0));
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
                        box(k, 16 + i * 172, 4, 160, 160, 24);
                        box(k, 16 + i * 172, 176, 130, 12, 6);
                        box(k, 16 + i * 172, 196, 80, 10, 5);
                    } else {
                        box(k, 16, 8 + i * 72, 56, 56, 16);
                        box(k, 88, 20 + i * 72, 190, 12, 6);
                        box(k, 88, 42 + i * 72, 120, 10, 5);
                    }
                }
            }
        };
        v.setLayoutParams(lp(-1, dp(cards ? 216 : 72 * n)));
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
        i.setPadding(dp(28), dp(28), dp(28), dp(28));
        i.setImageTintList(ColorStateList.valueOf(TEXT));
        i.setBackground(round(alpha(TEXT, light ? 14 : 20), 48));
        b.addView(i, lp(dp(96), dp(96)));
        TextView t = text(c, title, 22, TEXT, true);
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

    /** ছোট গোল-কোনা পাতে চিহ্ন: মেনু ও সেটিংসে একই রকম। */
    static ImageView badge(Context c, int icon, boolean on) {
        ImageView v = icon(c, icon, on ? BG : TEXT, null, null);
        v.setBackground(on ? round(TEXT, 22) : plate(alpha(TEXT, light ? 14 : 18), 22));
        v.setPadding(dp(11), dp(11), dp(11), dp(11));
        return v;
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
            TextView t = text(a, title, 22, TEXT, true);
            t.setTypeface(BOLD);
            t.setMaxLines(2);
            t.setEllipsize(TextUtils.TruncateAt.END);
            box.addView(t, lp(-1, -2, 24, 4, 24, 0));
            if (sub != null && !sub.isEmpty()) {
                box.addView(oneLine(text(a, sub, 13, SUB, false)), lp(-1, -2, 24, 4, 24, 0));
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
            r.setPadding(dp(20), dp(8), dp(24), dp(8));
            r.setMinimumHeight(dp(60));
            ImageView mark = badge(a, icon, on);
            r.addView(mark, lp(dp(44), dp(44), 0, 0, 16, 0));
            mark.postDelayed(() -> Anim.play(mark, icon), 120 + 70L * list.getChildCount());
            r.addView(oneLine(text(a, label, 16, on ? ACCENT : TEXT, true)), grow());
            if (value != null) r.addView(text(a, value, 14, SUB, false));
            r.setOnClickListener(v -> { d.dismiss(); act.run(); });
            list.addView(r, lp(-1, -2));
            return this;
        }

        Sheet view(View v) {
            list.addView(v, lp(-1, -2, 24, 0, 24, 8));
            return this;
        }

        Sheet buttons(String no, Runnable onNo, String yes, Runnable onYes) {
            LinearLayout r = row(a);
            TextView n = pill(a, no, false, v -> { d.dismiss(); if (onNo != null) onNo.run(); });
            TextView y = pill(a, yes, true, v -> { d.dismiss(); onYes.run(); });
            for (TextView b : new TextView[]{n, y}) {
                b.setTextSize(16);
                b.setMinHeight(dp(56));
            }
            r.addView(n, grow());
            LinearLayout.LayoutParams yp = grow();
            yp.setMarginStart(dp(8));
            r.addView(y, yp);
            r.setPadding(0, dp(12), 0, dp(4));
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
