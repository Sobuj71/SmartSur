package com.sobuj.smartsur;

import android.annotation.SuppressLint;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

/** আঙুলের সাথে সাথে সরা: একবার দিক ঠিক হলে সেই দিকেই, ছাড়ার সময় গতি জানায়। */
abstract class Drag implements View.OnTouchListener {
    private float x, y;
    private int axis = 0;   // ০ ঠিক হয়নি, ১ পাশে, ২ ওপর-নিচে
    private boolean dead;
    private VelocityTracker speed;

    void start(boolean side) { }
    abstract void to(float d, boolean side);
    /** v: প্রতি সেকেন্ডে কত px। */
    abstract void end(float d, float v, boolean side);
    /** দুই আঙুলের কাজ; true দিলে টানা বাদ। */
    boolean extra(MotionEvent e) { return false; }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public final boolean onTouch(View w, MotionEvent e) {
        boolean more = extra(e);
        int act = e.getActionMasked();
        if (act == MotionEvent.ACTION_DOWN) {
            x = e.getRawX();
            y = e.getRawY();
            axis = 0;
            dead = false;
            if (speed != null) speed.recycle();
            speed = VelocityTracker.obtain();
        }
        if (speed == null) return true;
        // ফোন ব্যস্ত থাকলে কয়েকটা নড়া একসাথে আসে; সেগুলোও গতির হিসাবে ধরা
        for (int i = 0; act == MotionEvent.ACTION_MOVE && i < e.getHistorySize(); i++) {
            MotionEvent old = MotionEvent.obtain(e.getDownTime(), e.getHistoricalEventTime(i), act,
                    e.getHistoricalX(i) + e.getRawX() - e.getX(), e.getHistoricalY(i) + e.getRawY() - e.getY(), 0);
            speed.addMovement(old);
            old.recycle();
        }
        // view নিজেই সরে, তাই পর্দার হিসাবে গতি মাপা
        MotionEvent raw = MotionEvent.obtain(e.getDownTime(), e.getEventTime(), act == MotionEvent.ACTION_DOWN || act == MotionEvent.ACTION_UP
                ? act : MotionEvent.ACTION_MOVE, e.getRawX(), e.getRawY(), 0);
        speed.addMovement(raw);
        raw.recycle();
        float dx = e.getRawX() - x, dy = e.getRawY() - y;
        if (more && !dead) {
            if (axis != 0) end(0, 0, axis == 1);
            axis = 0;
            dead = true;
        }
        if (act == MotionEvent.ACTION_MOVE && !dead) {
            int slop = ViewConfiguration.get(w.getContext()).getScaledTouchSlop();
            if (axis == 0 && Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                axis = Math.abs(dx) > Math.abs(dy) ? 1 : 2;
                x += axis == 1 ? Math.signum(dx) * slop : 0;   // ঝাঁকুনি ছাড়া শুরু
                y += axis == 2 ? Math.signum(dy) * slop : 0;
                w.getParent().requestDisallowInterceptTouchEvent(true);
                start(axis == 1);
            }
            if (axis == 1) to(e.getRawX() - x, true);
            else if (axis == 2) to(e.getRawY() - y, false);
        } else if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
            if (!dead && axis != 0) {
                if (act == MotionEvent.ACTION_UP) to(axis == 1 ? e.getRawX() - x : e.getRawY() - y, axis == 1);   // আঙুল যেখানে ছাড়ল, সেখান পর্যন্ত
                speed.computeCurrentVelocity(1000);
                end(axis == 1 ? dx : dy, act == MotionEvent.ACTION_CANCEL ? 0 : axis == 1 ? speed.getXVelocity() : speed.getYVelocity(), axis == 1);
            } else if (!dead && act == MotionEvent.ACTION_UP) {
                w.performClick();
            }
            speed.recycle();
            speed = null;
        }
        return true;
    }
}
