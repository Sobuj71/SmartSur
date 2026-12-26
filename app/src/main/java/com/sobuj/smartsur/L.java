package com.sobuj.smartsur;

import android.content.Context;

/** অ্যাপের ভাষা: ডিফল্ট English, সেটিংস থেকে বাংলা। */
final class L {

    static volatile boolean bn = false;

    private L() { }

    static void init(Context c) { bn = Store.num(c, "lang", 0) == 1; }

    static void set(Context c, boolean bangla) {
        Store.setNum(c, "lang", bangla ? 1 : 0);
        bn = bangla;
    }

    static String s(String en, String bangla) { return bn ? bangla : en; }

    /** সংখ্যাসহ: "5 songs" বা "৫টি গান"। */
    static String n(long n, String en, String bangla) {
        return bn ? Ui.bn(n) + bangla : n + " " + en + (n == 1 ? "" : "s");
    }

    /** জমা রাখা ছোট লেখা এখনকার ভাষার সাথে মেলে কি না। */
    static boolean fits(String t) {
        for (int i = 0; i < t.length(); i++) {
            if (t.charAt(i) >= '\u0980' && t.charAt(i) <= '\u09ff') return bn;
        }
        return !bn || !(t.contains(" views") || t.contains(" ago"));
    }
}
