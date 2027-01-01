package com.sobuj.smartsur;

import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** গানের কথা: চলতি লাইন উজ্জ্বল হয়ে মাঝে থাকে, লাইনে চাপলে গান সেখানে যায়; সময় না থাকলে নিজে মেলানো যায়। */
final class LyricView extends FrameLayout {

    static final int REQ = 41;

    private final MainActivity a;
    private final ScrollView sc;
    private final LinearLayout col, foot;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private Track track;
    private String of = "";
    private List<Lyrics.Line> lines = new ArrayList<>();
    private boolean timed = false, on = false;
    private int cur = -2;
    private long touched = 0;
    private List<Long> marks = null;   // সময় মেলানো চলছে

    private final Runnable beat = new Runnable() {
        @Override public void run() {
            if (!on) return;
            follow();
            ui.postDelayed(this, 150);
        }
    };

    LyricView(MainActivity a) {
        super(a);
        this.a = a;
        LinearLayout box = Ui.col(a);
        sc = new ScrollView(a) {
            @Override public boolean onInterceptTouchEvent(MotionEvent e) {
                touched = System.currentTimeMillis();
                return super.onInterceptTouchEvent(e);
            }
            @android.annotation.SuppressLint("ClickableViewAccessibility")
            @Override public boolean onTouchEvent(MotionEvent e) {
                touched = System.currentTimeMillis();
                return super.onTouchEvent(e);
            }
        };
        sc.setVerticalScrollBarEnabled(false);
        sc.setVerticalFadingEdgeEnabled(true);
        sc.setFadingEdgeLength(Ui.dp(48));
        col = Ui.col(a);
        sc.addView(col);
        box.addView(sc, new LinearLayout.LayoutParams(-1, 0, 1f));
        foot = Ui.row(a);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(Ui.dp(12), Ui.dp(8), Ui.dp(12), Ui.dp(16));
        box.addView(foot);
        addView(box, Ui.fill());
    }

    /** পর্দায় দেখা যাচ্ছে কি না; না হলে কোনো কাজ চলে না। */
    void shown(boolean now) {
        if (on == now) return;
        on = now;
        ui.removeCallbacks(beat);
        if (on) beat.run();
    }

    /** পর্দা বন্ধ বা অ্যাপ আড়ালে থাকলে থামে। */
    @Override protected void onWindowVisibilityChanged(int v) {
        super.onWindowVisibilityChanged(v);
        ui.removeCallbacks(beat);
        if (on && v == VISIBLE) beat.run();
    }

    void load(Track t) {
        if (of.equals(t.key())) return;
        of = t.key();
        track = t;
        marks = null;
        lines = new ArrayList<>();
        timed = false;
        note(L.s("Loading…", "আনা হচ্ছে…"));
        foot.removeAllViews();
        android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            List<Lyrics.Line> l = new ArrayList<>();
            String s = Lyrics.read(app, t);
            if (!s.isEmpty()) l = Lyrics.lines(s);
            List<Lyrics.Line> got = l;
            ui.post(() -> { if (of.equals(t.key())) set(got); });
        }).start();
    }

    private void note(String s) {
        col.removeAllViews();
        TextView t = Ui.text(a, s, 16, Ui.SUB, false);
        t.setGravity(Gravity.CENTER);
        col.addView(t, Ui.lp(-1, -2, 32, 48, 32, 24));
    }

    private void set(List<Lyrics.Line> l) {
        lines = l;
        timed = !l.isEmpty() && l.get(0).at >= 0;
        cur = -2;
        foot.removeAllViews();
        if (l.isEmpty()) {
            note(L.s("This song has no lyrics yet. Add them once and they stay with the song.", "এই গানের কথা এখনো নেই। একবার যোগ করলে গানের সাথেই থাকবে।"));
            foot.addView(Ui.pill(a, L.s("Choose a file", "ফাইল বাছুন"), false, v -> choose()), Ui.lp(-2, -2, 4, 0, 4, 0));
            foot.addView(Ui.pill(a, L.s("Paste lyrics", "লিখে বা পেস্ট করে দিন"), true, v -> write()), Ui.lp(-2, -2, 4, 0, 4, 0));
            return;
        }
        draw();
        if (!timed) foot.addView(Ui.pill(a, L.s("Sync to the song", "গানের সাথে মেলান"), true, v -> begin()), Ui.lp(-2, -2, 4, 0, 4, 0));
        foot.addView(Ui.pill(a, L.s("Edit", "বদলান"), false, v -> edit()), Ui.lp(-2, -2, 4, 0, 4, 0));
        sc.scrollTo(0, 0);
        touched = 0;
    }

    private void draw() {
        col.removeAllViews();
        col.setPadding(0, Ui.dp(16), 0, timed || marks != null ? Ui.dp(220) : Ui.dp(24));
        for (int i = 0; i < lines.size(); i++) {
            int k = i;
            String s = lines.get(i).text;
            TextView t = Ui.text(a, s.isEmpty() ? timed ? "♪" : "" : s, timed || marks != null ? 23 : 19, timed || marks != null ? Ui.alpha(Ui.TEXT, 110) : Ui.TEXT, true);
            if (timed || marks != null) {
                t.setTextSize(27);
                t.setTypeface(Ui.BOLD);
            }
            t.setPadding(Ui.dp(24), Ui.dp(s.isEmpty() && !timed ? 2 : 8), Ui.dp(24), Ui.dp(s.isEmpty() && !timed ? 2 : 8));
            t.setLineSpacing(Ui.dp(3), 1f);
            if (timed && marks == null) t.setOnClickListener(v -> {
                if (a.service == null) return;
                a.service.seekTo((int) lines.get(k).at);
                touched = 0;
                follow();
            });
            col.addView(t, Ui.lp(-1, -2));
        }
    }

    private void follow() {
        if (!timed || marks != null || a.service == null) return;
        light(Lyrics.now(lines, a.service.getPosition() + 120));
    }

    /** k নম্বর লাইন উজ্জ্বল করে পর্দার ওপরের তৃতীয়াংশে আনা; আঙুলে সরালে ৩ সেকেন্ড অপেক্ষা। */
    private void light(int k) {
        boolean free = System.currentTimeMillis() - touched > 3000;
        if (k != cur) {
            if (cur >= 0 && cur < col.getChildCount()) color(cur, 110);
            if (k >= 0 && k < col.getChildCount()) color(k, 255);
            cur = k;
        } else if (touched == 0 || !free) {
            return;
        }
        if (!free) return;
        touched = 0;
        if (k < 0) sc.smoothScrollTo(0, 0);
        else if (k < col.getChildCount()) sc.smoothScrollTo(0, Math.max(0, col.getChildAt(k).getTop() - sc.getHeight() / 3));
    }

    private void color(int k, int alpha) {
        TextView t = (TextView) col.getChildAt(k);
        t.setSelected(alpha == 255);
        t.setTextColor(Ui.alpha(Ui.TEXT, alpha));
    }

    // ---------- যোগ করা ও মেলানো ----------

    private void edit() {
        Ui.Sheet s = new Ui.Sheet(a, L.s("Lyrics", "গানের কথা"), track.title);
        s.item(R.drawable.ic_speed, L.s("Sync to the song", "গানের সাথে মেলান"), null, false, this::begin);
        s.item(R.drawable.ic_edit, L.s("Edit the words", "লেখা বদলান"), null, false, this::write);
        s.item(R.drawable.ic_folder, L.s("Choose a file (.lrc or .txt)", "ফাইল বাছুন (.lrc বা .txt)"), null, false, this::choose);
        s.item(R.drawable.ic_delete, L.s("Remove my changes", "আমার বদল মুছুন"), null, false, () -> keep(track, ""));
        s.show();
    }

    private void choose() {
        chosenFor = track;
        try {
            a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQ);
        } catch (ActivityNotFoundException e) {
            a.toast(L.s("This phone has no file picker", "এই ফোনে ফাইল বাছার অ্যাপ নেই"));
        }
    }

    private Track chosenFor;

    void file(Uri u) {
        Track t = chosenFor;
        if (t == null) return;
        android.content.Context app = a.getApplicationContext();
        new Thread(() -> {
            String s = "";
            try {
                java.io.InputStream in = app.getContentResolver().openInputStream(u);
                if (in != null) s = Lyrics.all(in);
            } catch (IOException | RuntimeException e) {
                // নিচে খালি হিসেবেই জানানো হয়
            }
            String got = s;
            ui.post(() -> {
                if (got.isEmpty() || got.indexOf('\u0000') >= 0 || got.indexOf('\uFFFD') >= 0) a.toast(L.s("Couldn't read lyrics from that file", "এই ফাইল থেকে গানের কথা পড়া যায়নি"));
                else keep(t, got);
            });
        }).start();
    }

    private void write() {
        Track t = track;
        EditText e = new EditText(a);
        StringBuilder b = new StringBuilder();
        for (Lyrics.Line l : lines) b.append(l.at >= 0 ? Lyrics.stamp(l.at) : "").append(l.text).append('\n');
        String was = b.toString().trim();
        e.setText(was);
        e.setHint(L.s("One line per row", "প্রতি লাইন আলাদা সারিতে"));
        e.setTextColor(Ui.TEXT);
        e.setHintTextColor(Ui.SUB);
        e.setTextSize(16);
        e.setGravity(Gravity.TOP);
        e.setMinLines(6);
        e.setMaxLines(10);
        e.setBackground(Ui.glass(10, false));
        e.setPadding(Ui.dp(16), Ui.dp(12), Ui.dp(16), Ui.dp(12));
        Ui.Sheet s = new Ui.Sheet(a, L.s("Lyrics", "গানের কথা"), t.title);
        s.view(e).buttons(L.s("Cancel", "বাতিল"), null, L.s("Save", "রাখুন"), () -> {
            String n = e.getText().toString().trim();
            if (!n.isEmpty() && !n.equals(was)) keep(t, n);
        });
        s.dialog().getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        s.show();
    }

    private void keep(Track t, String s) {
        try {
            Lyrics.save(a, t.key(), s);
        } catch (IOException e) {
            a.toast(L.s("Couldn't save the lyrics", "গানের কথা রাখা যায়নি"));
            return;
        }
        if (track == null || !track.key().equals(t.key())) return;
        of = "";
        load(t);
    }

    /** গান শুরু থেকে চলে; প্রতিটা লাইন শুরু হতেই একবার চাপ। */
    private void begin() {
        if (a.service == null) return;
        List<Lyrics.Line> l = new ArrayList<>();
        for (Lyrics.Line x : lines) if (!x.text.isEmpty()) l.add(new Lyrics.Line(-1, x.text));
        if (l.isEmpty()) return;
        lines = l;
        timed = false;
        marks = new ArrayList<>();
        cur = -2;
        draw();
        a.service.seekTo(0);
        if (!a.service.isPlaying()) a.service.toggle();
        foot.removeAllViews();
        foot.addView(Ui.pill(a, L.s("Cancel", "বাতিল"), false, v -> { of = ""; load(track); }), Ui.lp(-2, -2, 4, 0, 4, 0));
        foot.addView(Ui.pill(a, L.s("Undo", "এক ধাপ পেছনে"), false, v -> {
            if (marks.isEmpty()) return;
            long back = marks.remove(marks.size() - 1);
            a.service.seekTo((int) Math.max(0, back - 3000));
            step();
        }), Ui.lp(-2, -2, 4, 0, 4, 0));
        TextView tap = Ui.pill(a, L.s("Line starts now", "লাইন শুরু হলো"), true, v -> {
            long at = a.service.getPosition();
            if (!marks.isEmpty() && at <= marks.get(marks.size() - 1)) return;
            marks.add(at);
            if (marks.size() < lines.size()) {
                step();
                return;
            }
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < marks.size(); i++) b.append(Lyrics.stamp(marks.get(i))).append(lines.get(i).text).append('\n');
            marks = null;
            a.toast(L.s("Lyrics synced", "গানের কথা মিলে গেছে"));
            keep(track, b.toString());
        });
        tap.setPadding(Ui.dp(16), Ui.dp(16), Ui.dp(16), Ui.dp(16));
        foot.addView(tap, Ui.lp(-2, -2, 4, 0, 4, 0));
        step();
    }

    private void step() {
        touched = 0;
        light(marks.size());
    }
}
