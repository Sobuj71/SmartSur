package com.sobuj.smartsur;

import android.view.View;
import android.view.animation.CycleInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;

/** আইকনের ছোট নড়াচড়া: চিহ্ন যা বোঝায় সেভাবেই নড়ে। */
final class Anim {

    private Anim() { }

    static void play(View v, int icon) {
        v.animate().cancel();
        v.setTranslationX(0);
        v.setTranslationY(0);
        v.setRotation(0);
        if (icon == R.drawable.ic_next || icon == R.drawable.ic_forward || icon == R.drawable.ic_open) nudge(v, Ui.dp(7), 0);
        else if (icon == R.drawable.ic_prev || icon == R.drawable.ic_rewind || icon == R.drawable.ic_back) nudge(v, -Ui.dp(7), 0);
        else if (icon == R.drawable.ic_down) nudge(v, 0, Ui.dp(6));
        else if (icon == R.drawable.ic_shuffle || icon == R.drawable.ic_repeat || icon == R.drawable.ic_repeat_one
                || icon == R.drawable.ic_tune || icon == R.drawable.ic_history || icon == R.drawable.ic_album) {
            v.animate().rotation(360).setDuration(420).setInterpolator(new DecelerateInterpolator(1.6f))
                    .withEndAction(() -> v.setRotation(0)).start();
        } else if (icon == R.drawable.ic_search || icon == R.drawable.ic_sleep || icon == R.drawable.ic_more
                || icon == R.drawable.ic_cast || icon == R.drawable.ic_edit || icon == R.drawable.ic_delete) {
            v.animate().rotation(18).setDuration(420).setInterpolator(new CycleInterpolator(2))
                    .withEndAction(() -> v.setRotation(0)).start();
        } else {
            pop(v);
        }
    }

    /** ছোট হয়ে লাফিয়ে আগের মাপে। চাপ ছাড়ার নড়া শেষ হওয়ার পরে শুরু, নাহলে দুটো টানাটানি করে। */
    static void pop(View v) {
        v.postDelayed(() -> {
            v.setScaleX(.6f);
            v.setScaleY(.6f);
            v.animate().scaleX(1).scaleY(1).setDuration(340).setInterpolator(new OvershootInterpolator(3.5f)).start();
        }, 60);
    }

    private static void nudge(View v, float x, float y) {
        v.animate().translationX(x).translationY(y).setDuration(110).withEndAction(() ->
                v.animate().translationX(0).translationY(0).setDuration(260).setInterpolator(new OvershootInterpolator(3)).start()).start();
    }
}
