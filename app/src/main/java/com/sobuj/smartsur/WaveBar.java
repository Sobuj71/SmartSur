package com.sobuj.smartsur;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.ColorDrawable;
import android.os.SystemClock;
import android.widget.SeekBar;

/** SmartSur-এর চেনা চিহ্ন: বাজা অংশটা সুরের ঢেউ, বাকিটা সোজা দাগ। থামলে ঢেউ শান্ত হয়ে যায়। */
final class WaveBar extends SeekBar {

    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private boolean moving = false;
    private float swell = 0;   // 0 সোজা, 1 পুরো ঢেউ
    private long last = 0;
    private float phase = 0;
    private final boolean still;   // ফোনে অ্যানিমেশন বন্ধ করা

    WaveBar(Context c) {
        super(c);
        still = android.provider.Settings.Global.getFloat(c.getContentResolver(),
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0;
        setProgressDrawable(new ColorDrawable(0));
        setThumb(new ColorDrawable(0));
        setBackground(null);
        setPadding(Ui.dp(24), 0, Ui.dp(24), 0);
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    void moving(boolean on) {
        if (moving == on) return;
        moving = on;
        last = 0;
        invalidate();
    }

    @Override protected synchronized void onMeasure(int w, int h) {
        setMeasuredDimension(MeasureSpec.getSize(w), Ui.dp(48));
    }

    @Override protected synchronized void onDraw(Canvas c) {
        long t = SystemClock.uptimeMillis();
        float dt = last == 0 ? 0 : Math.min(64, t - last);
        last = t;
        float goal = moving ? 1 : 0;
        if (still) swell = goal;
        else {
            swell += Math.max(-dt / 260f, Math.min(dt / 260f, goal - swell));
            if (moving) phase += dt * .0032f;
        }
        float l = getPaddingLeft(), r = getWidth() - getPaddingRight(), y = getHeight() / 2f;
        float x = l + (r - l) * getProgress() / Math.max(1f, getMax());
        float gap = Ui.dp(8), thick = Ui.dp(4), amp = Ui.dp(4) * swell, len = Ui.dp(28);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(thick);
        if (x + gap < r) {
            p.setColor(Ui.alpha(Ui.TEXT, 56));
            c.drawLine(x + gap, y, r, y, p);
        }
        p.setColor(Ui.ACCENT);
        float end = x - gap;
        if (end > l) {
            path.rewind();
            float step = Ui.dp(2);
            for (float at = l; at < end + step; at += step) {
                float q = Math.min(at, end);
                float py = y + amp * (float) Math.sin((q - l) / len * 2 * Math.PI - phase);
                if (at == l) path.moveTo(q, py); else path.lineTo(q, py);
            }
            c.drawPath(path, p);
        }
        p.setStyle(Paint.Style.FILL);
        float hw = Ui.dp(2.5f), hh = Ui.dp(isPressed() ? 14 : 11);
        c.drawRoundRect(x - hw, y - hh, x + hw, y + hh, hw, hw, p);
        if (!still && isShown() && (moving || swell > 0)) postInvalidateDelayed(24);
    }
}
