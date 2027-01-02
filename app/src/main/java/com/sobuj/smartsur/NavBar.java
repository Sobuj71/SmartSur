package com.sobuj.smartsur;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;

/**
 * নিচের বার: বাছা পাতার ওপর একটা কাঁচের গোলক। আঙুল চেপে টানলে গোলক বড় হয়ে সাথে সাথে চলে,
 * নিচের আইকন ফুলে ভরাট হয়; যেখানে ছাড়া হয় সেই পাতা খোলে।
 */
final class NavBar extends LinearLayout {

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private float x = -1;        // গোলকের মাঝখান
    private float big = 0;       // ০ বসে আছে, ১ চেপে ধরা
    private float stretch = 0;   // দ্রুত টানলে লম্বাটে
    private int selected = 0, over = -1;
    private int[] on, off;
    private ValueAnimator slide, grow;

    NavBar(Context c) {
        super(c);
        setGravity(android.view.Gravity.CENTER_VERTICAL);
        setWillNotDraw(false);
        setClipChildren(false);
        rim.setStyle(Paint.Style.STROKE);
    }

    /** children বসানোর পরে ডাকা হয়। on/off: প্রতিটা ঘরের ভরাট ও ফাঁপা আইকন। */
    void show(int index, int[] on, int[] off) {
        this.on = on;
        this.off = off;
        boolean moved = index != selected && index >= 0 && selected >= 0;
        if (selected < 0 && index >= 0) x = -1;
        selected = index;
        over = -1;
        if (moved && x >= 0) {
            slideTo(center(index));
            ImageView i = iconAt(index);
            if (i != null) Anim.pop(i);
        }
        invalidate();
    }

    private float cell() { return (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) Math.max(1, getChildCount()); }
    private float center(int i) { return getPaddingLeft() + cell() * (i + .5f); }
    private int at(float px) { return Math.max(0, Math.min(getChildCount() - 1, (int) ((px - getPaddingLeft()) / cell()))); }

    private ImageView iconAt(int i) {
        View c = getChildAt(i);
        return c instanceof LinearLayout ? (ImageView) ((LinearLayout) c).getChildAt(0) : null;
    }

    private void slideTo(float to) {
        if (slide != null) slide.cancel();
        float from = x;
        slide = ValueAnimator.ofFloat(0, 1);
        slide.setDuration(380);
        slide.setInterpolator(new OvershootInterpolator(1.4f));
        slide.addUpdateListener(v -> {
            float k = (float) v.getAnimatedValue();
            x = from + (to - from) * k;
            stretch = Math.max(0, 1 - Math.abs(2 * v.getAnimatedFraction() - 1)) * Math.min(Ui.dp(26), Math.abs(to - from) * .2f);
            invalidate();
        });
        slide.start();
    }

    private void growTo(float to) {
        if (grow != null) grow.cancel();
        grow = ValueAnimator.ofFloat(big, to);
        grow.setDuration(220);
        grow.addUpdateListener(v -> { big = (float) v.getAnimatedValue(); invalidate(); });
        grow.start();
    }

    /** গোলকের নিচের ঘরটা ভরাট ও বড়, বাকিরা আগের মতো। */
    private void hover(int i) {
        if (i == over) return;
        over = i;
        for (int k = 0; k < getChildCount(); k++) {
            ImageView icon = iconAt(k);
            if (icon == null) continue;
            boolean lit = k == (i < 0 ? selected : i);
            Ui.tint(icon, lit ? on[k] : off[k], lit ? Ui.TEXT : Ui.SUB);
            ((android.widget.TextView) ((LinearLayout) getChildAt(k)).getChildAt(1)).setTextColor(lit ? Ui.TEXT : Ui.SUB);
            float s = i >= 0 && k == i ? 1.3f : 1;
            icon.animate().scaleX(s).scaleY(s).setDuration(180).setInterpolator(new OvershootInterpolator(2)).start();
        }
        if (i >= 0) performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK);
    }

    @Override public boolean onInterceptTouchEvent(MotionEvent e) { return true; }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (getChildCount() == 0) return false;
        float px = Math.max(center(0), Math.min(center(getChildCount() - 1), e.getX()));
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                getParent().requestDisallowInterceptTouchEvent(true);
                if (x < 0 || selected < 0 && big == 0) x = selected < 0 ? px : center(selected);
                growTo(1);
                slideTo(px);
                hover(at(px));
                break;
            case MotionEvent.ACTION_MOVE:
                if (slide != null) slide.cancel();
                stretch = stretch * .6f + Math.min(Ui.dp(28), Math.abs(px - x) * 1.2f) * .4f;
                x = px;
                hover(at(px));
                invalidate();
                break;
            case MotionEvent.ACTION_UP: {
                int i = at(px);
                growTo(0);
                hover(-1);
                slideTo(center(i));
                View c = getChildAt(i);
                if (c != null) c.performClick();
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                growTo(0);
                hover(-1);
                if (selected >= 0) slideTo(center(selected));
                break;
        }
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        if (getChildCount() == 0 || selected < 0 && big == 0) return;
        if (x < 0) x = center(Math.max(0, selected));
        float half = cell() / 2 + Ui.dp(8) * big + stretch / 2;
        float h = (getHeight() - getPaddingTop() - getPaddingBottom()) / 2f + Ui.dp(10) * big - stretch * .08f;
        float y = getHeight() / 2f;
        box.set(x - half, y - h, x + half, y + h);
        fill.setColor(Ui.alpha(Ui.TEXT, (int) ((Ui.light ? 20 : 38) - 14 * big)));
        c.drawRoundRect(box, h, h, fill);
        rim.setStrokeWidth(Ui.dp(1.2f));
        rim.setShader(null);
        rim.setColor(Ui.alpha(Ui.TEXT, (int) (40 + 70 * big)));
        c.drawRoundRect(box, h, h, rim);
        if (big > 0) {   // চেপে ধরলে কিনারায় রঙধনু আভা, কাঁচের প্রতিসরণের মতো
            rim.setStrokeWidth(Ui.dp(2));
            rim.setShader(new SweepGradient(box.centerX(), box.centerY(), new int[]{0x0000E5FF, 0xAA00E5FF, 0x00FFFFFF,
                    0xAAFF4FD8, 0x00FFD34F, 0xAAFFD34F, 0x0000E5FF}, null));
            rim.setAlpha((int) (255 * big));
            c.drawRoundRect(box, h, h, rim);
            rim.setAlpha(255);
        }
    }
}
