package com.sobuj.smartsur;

import android.content.Context;
import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;

/** অ্যাকাউন্ট পাতা: কে sign in করা, কী কী জমা আছে, আর ফোনের গানে যাওয়ার পথ। */
final class AccountPage {

    private AccountPage() { }

    static View view(MainActivity a) {
        ScrollView sc = new ScrollView(a);
        sc.setVerticalScrollBarEnabled(false);
        LinearLayout v = Ui.col(a);
        v.setPadding(0, Ui.dp(4), 0, Ui.dp(20));
        sc.addView(v);

        String email = BackupClient.getEmail(a);
        boolean in = Backup.account(a) && email != null;

        LinearLayout card = Ui.col(a);
        card.setBackground(Ui.round(Ui.BAR, 28));
        card.setPadding(Ui.dp(20), Ui.dp(20), Ui.dp(20), Ui.dp(20));
        LinearLayout h = Ui.row(a);
        ImageView face = Ui.icon(a, R.drawable.ic_person, Ui.TEXT, null, null);
        face.setBackground(Ui.round(Ui.alpha(Ui.TEXT, 22), 32));
        Ui.clip(face, 32);
        Bitmap pic = in ? BackupClient.decodeAvatar(BackupClient.getAvatarBase64(a)) : null;
        if (pic != null) {
            face.setPadding(0, 0, 0, 0);
            face.setImageTintList(null);
            face.setScaleType(ImageView.ScaleType.CENTER_CROP);
            face.setImageBitmap(pic);
        }
        h.addView(face, Ui.lp(Ui.dp(64), Ui.dp(64), 0, 0, 16, 0));
        LinearLayout c = Ui.col(a);
        if (in) {
            c.addView(Ui.oneLine(Ui.text(a, email, 17, Ui.TEXT, true)));
            long last = a.getSharedPreferences("smartsur_cloud_prefs", Context.MODE_PRIVATE).getLong("last_backup_at", 0);
            String saved = Store.flag(a, "unsaved", false) ? L.s("Saving your latest changes…", "নতুন বদল জমা হওয়া বাকি…")
                    : last > 0 ? L.s("Saved ", "জমা হয়েছে ") + new SimpleDateFormat("d MMM, h:mm a", java.util.Locale.getDefault()).format(new Date(last))
                    : L.s("Signed in", "Sign in করা আছে");
            c.addView(Ui.text(a, saved, 13, Ui.SUB, false), Ui.lp(-1, -2, 0, 4, 0, 0));
        } else {
            c.addView(Ui.text(a, email == null ? L.s("Not signed in", "Sign in করা নেই") : L.s("Please sign in again", "আবার sign in করুন"), 19, Ui.TEXT, true));
            c.addView(Ui.text(a, L.s("Sign in to like songs and keep your playlists safe, even on a new phone.",
                    "like দিতে আর প্লেলিস্ট জমা রাখতে sign in করুন; ফোন বদলালেও ফিরবে।"), 13, Ui.SUB, false), Ui.lp(-1, -2, 0, 4, 0, 0));
        }
        h.addView(c, Ui.grow());
        card.addView(h);
        TextView b = Ui.pill(a, in ? L.s("Manage account", "অ্যাকাউন্ট সামলান") : L.s("Sign in or create account", "Sign in বা নতুন অ্যাকাউন্ট"), !in, x -> a.openAccount());
        b.setTextSize(15);
        b.setPadding(0, Ui.dp(13), 0, Ui.dp(13));
        card.addView(b, Ui.lp(-1, -2, 0, 16, 0, 0));
        v.addView(card, Ui.lp(-1, -2, 16, 0, 16, 8));

        TextView who = Ui.text(a, L.s("Your artists", "আপনার শিল্পী"), 20, Ui.TEXT, true);
        who.setTypeface(Ui.BOLD);
        v.addView(who, Ui.lp(-1, -2, 16, 16, 16, 4));
        v.addView(Artists.mine(a), Ui.lp(-1, -2, 12, 0, 12, 0));

        TextView t = Ui.text(a, L.s("Your music", "আপনার গান"), 20, Ui.TEXT, true);
        t.setTypeface(Ui.BOLD);
        v.addView(t, Ui.lp(-1, -2, 16, 16, 16, 8));
        row(a, v, R.drawable.ic_heart, L.s("Liked songs", "like করা গান"), L.n(Store.favs(a).size(), "song", "টি গান"), MainActivity.FAV);
        int lists = Store.playlistNames(a).size() + Store.strings(a, "yt_lists").size();
        row(a, v, R.drawable.ic_playlist, L.s("Playlists", "প্লেলিস্ট"), L.n(lists, "playlist", "টি তালিকা"), MainActivity.LISTS);
        row(a, v, R.drawable.ic_history, L.s("Recently played", "সম্প্রতি শোনা"), L.n(Store.recent(a).size(), "song", "টি গান"), MainActivity.HISTORY);
        row(a, v, R.drawable.ic_library, L.s("Phone songs", "ফোনের গান"), L.s("Songs, albums, folders on this phone", "এই ফোনের গান, অ্যালবাম ও ফোল্ডার"), MainActivity.LIBRARY);
        row(a, v, R.drawable.ic_person, L.s("My YouTube", "আমার YouTube"), L.s("Your YouTube playlists (view only)", "YouTube-এর প্লেলিস্ট (শুধু দেখা)"), MainActivity.MINE);
        row(a, v, R.drawable.ic_tune, L.s("Settings", "সেটিংস"), L.s("Theme, sound, updates", "থিম, শব্দ, আপডেট"), MainActivity.SETTINGS);
        return sc;
    }

    private static void row(MainActivity a, LinearLayout v, int icon, String name, String sub, int page) {
        LinearLayout r = a.groupRow(icon, name, sub, null);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setOnClickListener(x -> a.go(page));
        v.addView(r);
    }
}
