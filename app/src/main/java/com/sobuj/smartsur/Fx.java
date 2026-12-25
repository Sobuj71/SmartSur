package com.sobuj.smartsur;

import android.content.Context;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.Virtualizer;

/** ইকুয়ালাইজার, bass ও চারপাশের শব্দ। ফোনে না থাকলে চুপচাপ বাদ যায়। */
@SuppressWarnings("deprecation")
final class Fx {
    private final Context c;
    Equalizer eq;
    private BassBoost bass;
    private Virtualizer virt;

    Fx(Context c, int session) {
        this.c = c;
        try { eq = new Equalizer(0, session); } catch (RuntimeException e) { eq = null; }
        try { bass = new BassBoost(0, session); } catch (RuntimeException e) { bass = null; }
        try { virt = new Virtualizer(0, session); } catch (RuntimeException e) { virt = null; }
        apply();
    }

    boolean on() { return Store.flag(c, "eq_on", false); }

    int level(int band) { return (int) Store.num(c, "eq_" + band, 0); }

    void apply() {
        boolean on = on();
        try {
            if (eq != null) {
                eq.setEnabled(on);
                for (short b = 0; on && b < eq.getNumberOfBands(); b++) {
                    eq.setBandLevel(b, (short) level(b));
                }
            }
            if (bass != null) {
                bass.setEnabled(on);
                if (on) bass.setStrength((short) Store.num(c, "bass", 0));
            }
            if (virt != null) {
                virt.setEnabled(on);
                if (on) virt.setStrength((short) Store.num(c, "virt", 0));
            }
        } catch (RuntimeException e) {
            // অন্য অ্যাপ নিয়ন্ত্রণ নিলে এখানে ব্যর্থ হতে পারে; গান চলতে থাকে
        }
    }

    void release() {
        if (eq != null) eq.release();
        if (bass != null) bass.release();
        if (virt != null) virt.release();
    }
}
