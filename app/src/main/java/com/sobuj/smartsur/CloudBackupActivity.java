package com.sobuj.smartsur;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class CloudBackupActivity extends Activity {

    private static final int REQ_PICK_IMAGE = 101;
    private ImageView avatarView;
    private TextView statusText, emailText, lastBackupText;
    private LinearLayout loginCard, accountCard;
    private EditText emailInput;
    private Button btnOff, btnDaily, btnWeekly, btnMonthly;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.parseColor("#0B0F14"));
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(28));
        scroll.addView(root);

        // Header
        TextView title = text(L.s("Cloud Backup & Account", "ক্লাউড ব্যাকআপ ও অ্যাকাউন্ট"), 22, "#FFFFFF", true);
        root.addView(title);

        statusText = text(L.s("Favorites, playlists, history, lyrics and settings", "পছন্দ, প্লেলিস্ট, হিস্টরি, গানের কথা ও সেটিংস"), 13, "#8FA3B0", false);
        statusText.setPadding(0, dp(4), 0, dp(18));
        root.addView(statusText);

        // Login Card (shown when signed out)
        loginCard = card();
        loginCard.addView(text(L.s("Sign in / Create Account (Email + PIN)", "লগইন বা নতুন অ্যাকাউন্ট (ইমেইল + PIN)"), 15, "#FFFFFF", true));

        emailInput = input(L.s("Email address", "ইমেইল"), InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText pinInput = input(L.s("PIN (new: 6+ digits)", "PIN (নতুন হলে ৬+ সংখ্যা)"), InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        loginCard.addView(emailInput);
        loginCard.addView(pinInput);

        Button btnPinLogin = primaryButton(L.s("Continue with Email & PIN", "এগিয়ে যান"));
        btnPinLogin.setOnClickListener(v -> {
            String em = emailInput.getText().toString().trim();
            String pin = pinInput.getText().toString().trim();
            if (em.isEmpty() || pin.length() < 4) {
                toast(L.s("Enter your email and PIN", "ইমেইল ও PIN দিন"));
                return;
            }
            setStatus(L.s("Connecting...", "সংযোগ হচ্ছে…"));
            new Thread(() -> {
                try {
                    JSONObject res = BackupClient.loginWithPin(this, em, pin);
                    runOnUiThread(() -> {
                        if (res.has("token")) {
                            toast(L.s("Signed in successfully", "লগইন হয়েছে"));
                            refreshUi();
                            pinInput.setText("");
                            android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                            im.hideSoftInputFromWindow(scroll.getWindowToken(), 0);
                            sync(false);   // লগইনের পরই ক্লাউডের সাথে মেলানো
                        } else {
                            toast(problem(res));
                            setStatus(L.s("Login failed", "লগইন হয়নি"));
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        toast(L.s("Check your internet connection and try again.", "ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।"));
                        setStatus(L.s("Connection error", "সংযোগ হয়নি"));
                    });
                }
            }).start();
        });
        loginCard.addView(btnPinLogin);
        root.addView(loginCard);

        // Account Card (shown when signed in)
        accountCard = card();
        LinearLayout profileRow = new LinearLayout(this);
        profileRow.setOrientation(LinearLayout.HORIZONTAL);
        profileRow.setGravity(Gravity.CENTER_VERTICAL);
        avatarView = new ImageView(this);
        avatarView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        GradientDrawable avatarBg = new GradientDrawable();
        avatarBg.setShape(GradientDrawable.OVAL);
        avatarBg.setColor(Color.parseColor("#1B2632"));
        avatarBg.setStroke(dp(2), Color.parseColor("#10B981"));
        avatarView.setBackground(avatarBg);
        avatarView.setClipToOutline(true);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        avLp.rightMargin = dp(14);
        avatarView.setLayoutParams(avLp);
        avatarView.setOnClickListener(v -> pickAvatar());
        profileRow.addView(avatarView);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        emailText = text(L.s("Not signed in", "লগইন করা নেই"), 15, "#FFFFFF", true);
        TextView tapHint = text(L.s("Tap circle to upload profile picture", "ছবি দিতে গোল ঘরে চাপুন"), 12, "#10B981", false);
        infoCol.addView(emailText);
        infoCol.addView(tapHint);
        profileRow.addView(infoCol);

        accountCard.addView(profileRow);

        lastBackupText = text(L.s("Last backup: Never", "শেষ ব্যাকআপ: এখনো হয়নি"), 13, "#9FB0BE", false);
        lastBackupText.setPadding(0, dp(16), 0, dp(10));
        accountCard.addView(lastBackupText);

        // Backup & Restore buttons
        Button btnBackup = primaryButton(L.s("Backup Now", "এখনই ব্যাকআপ"));
        btnBackup.setOnClickListener(v -> doBackup());
        accountCard.addView(btnBackup);

        Button btnRestore = secondaryButton(L.s("Restore Data", "ব্যাকআপ থেকে ফেরান"));
        btnRestore.setOnClickListener(v -> doRestore());
        accountCard.addView(btnRestore);

        // Schedule section
        TextView schedLabel = text(L.s("Auto-backup (when you open the app)", "অটো-ব্যাকআপ (অ্যাপ খুললে)"), 14, "#FFFFFF", true);
        schedLabel.setPadding(0, dp(16), 0, dp(8));
        accountCard.addView(schedLabel);

        LinearLayout schedRow = new LinearLayout(this);
        schedRow.setOrientation(LinearLayout.HORIZONTAL);
        btnOff = chip(L.s("Off", "বন্ধ"), "off");
        btnDaily = chip(L.s("Daily", "রোজ"), "daily");
        btnWeekly = chip(L.s("Weekly", "সপ্তাহে"), "weekly");
        btnMonthly = chip(L.s("Monthly", "মাসে"), "monthly");
        schedRow.addView(btnOff);
        schedRow.addView(btnDaily);
        schedRow.addView(btnWeekly);
        schedRow.addView(btnMonthly);
        accountCard.addView(schedRow);

        Button btnLogout = secondaryButton(L.s("Sign Out", "লগআউট"));
        btnLogout.setTextColor(Color.parseColor("#F87171"));
        btnLogout.setOnClickListener(v -> {
            BackupClient.clearSession(this);
            avatarView.setImageDrawable(null);
            toast(L.s("Signed out", "লগআউট হয়েছে"));
            refreshUi();
        });
        LinearLayout.LayoutParams loLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        loLp.topMargin = dp(14);
        btnLogout.setLayoutParams(loLp);
        accountCard.addView(btnLogout);

        root.addView(accountCard);
        setContentView(scroll);
        refreshUi();
    }

    private void pickAvatar() {
        Intent i = new Intent(Intent.ACTION_PICK);
        i.setType("image/*");
        startActivityForResult(i, REQ_PICK_IMAGE);
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_PICK_IMAGE && res == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            setStatus(L.s("Uploading profile picture...", "ছবি পাঠানো হচ্ছে…"));
            new Thread(() -> {
                try {
                    BitmapFactory.Options o = new BitmapFactory.Options();
                    o.inJustDecodeBounds = true;
                    try (InputStream is = getContentResolver().openInputStream(uri)) { BitmapFactory.decodeStream(is, null, o); }
                    o.inJustDecodeBounds = false;
                    o.inSampleSize = Math.max(1, Integer.highestOneBit(Math.max(1, Math.min(o.outWidth, o.outHeight) / 256)));   // বড় ছবি পুরোটা মেমোরিতে না আনা
                    Bitmap bmp;
                    try (InputStream is = getContentResolver().openInputStream(uri)) { bmp = BitmapFactory.decodeStream(is, null, o); }
                    if (bmp == null) throw new Exception("Couldn't read image");
                    JSONObject r = BackupClient.uploadAvatar(this, null, bmp);
                    runOnUiThread(() -> {
                        if (r.optBoolean("ok", false)) {
                            refreshUi();
                            toast(L.s("Profile picture updated", "ছবি রাখা হয়েছে"));
                            setStatus(L.s("Picture saved", "ছবি রাখা হয়েছে"));
                        } else {
                            toast(problem(r));
                            setStatus(L.s("Upload failed", "ছবি রাখা যায়নি"));
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        toast(L.s("Check your internet connection and try again.", "ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।"));
                        setStatus(L.s("Upload error", "ছবি রাখা যায়নি"));
                    });
                }
            }).start();
        }
    }

    /** আগে একবার ক্লাউডের সাথে মেলানো না থাকলে প্রথমে সেটা; নাহলে খালি ফোনের তথ্য ভালো ব্যাকআপের ওপর বসে যেত। */
    private void doBackup() {
        if (!BackupClient.synced(this)) {
            sync(true);
            return;
        }
        if (Backup.notReady(this)) {
            toast(L.s("Open Library once so your songs can be read, then try again.", "একবার লাইব্রেরি খুলুন, গানগুলো পড়া হলে আবার চেষ্টা করুন।"));
            return;
        }
        String data;
        try {
            data = Backup.export(this);
        } catch (org.json.JSONException e) {
            setStatus(L.s("Backup failed", "ব্যাকআপ হয়নি"));
            return;
        }
        setStatus(L.s("Backing up...", "ব্যাকআপ হচ্ছে…"));
        new Thread(() -> {
            try {
                JSONObject res = BackupClient.uploadBackup(this, data);
                runOnUiThread(() -> {
                    boolean ok = res.optBoolean("ok", false);
                    toast(ok ? L.s("Backup complete", "ব্যাকআপ হয়েছে") : problem(res));
                    setStatus(ok ? L.s("Backup complete", "ব্যাকআপ হয়েছে") : L.s("Backup failed", "ব্যাকআপ হয়নি"));
                    refreshUi();
                });
            } catch (Exception e) {
                offline();
            }
        }).start();
    }

    private void doRestore() { sync(false); }

    private void sync(boolean thenBackup) {
        setStatus(L.s("Restoring...", "ফেরানো হচ্ছে…"));
        new Thread(() -> {
            try {
                JSONObject res = BackupClient.restoreBackup(this);
                runOnUiThread(() -> {
                    if (!res.optBoolean("ok", false)) {
                        toast(problem(res));
                        setStatus(L.s("Restore failed", "ফেরানো যায়নি"));
                        refreshUi();
                        return;
                    }
                    JSONObject data = res.optJSONObject("data");
                    try {
                        int n = data == null ? 0 : Backup.restore(this, data);
                        BackupClient.setSynced(this);
                        String msg = data == null ? L.s("No backup found yet", "এখনো কোনো ব্যাকআপ নেই") : L.s("Restored: ", "ফিরেছে: ") + L.n(n, "item", "টি");
                        toast(msg);
                        setStatus(msg);
                        refreshUi();
                        if (thenBackup) doBackup();
                    } catch (org.json.JSONException e) {
                        setStatus(L.s("Restore failed", "ফেরানো যায়নি"));
                    }
                });
            } catch (Exception e) {
                offline();
            }
        }).start();
    }

    private void offline() {
        runOnUiThread(() -> {
            toast(L.s("Check your internet connection and try again.", "ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।"));
            setStatus(L.s("Connection error", "সংযোগ হয়নি"));
        });
    }

    private String problem(JSONObject r) {
        String c = r.optString("code"), e = r.optString("error");
        if (c.equals("locked")) return L.s("Too many tries. Wait 15 minutes.", "অনেকবার ভুল হয়েছে। ১৫ মিনিট পরে চেষ্টা করুন।");
        if (c.equals("short_pin")) return L.s("Choose a PIN of at least 6 digits", "নতুন অ্যাকাউন্টে অন্তত ৬ সংখ্যার PIN দিন");
        if (c.equals("wrong_pin") || e.equals("Wrong PIN")) return L.s("Wrong email or PIN", "ইমেইল বা PIN ভুল");
        if (r.optInt("status") == 401) return L.s("Please sign in again", "আবার লগইন করুন");
        return L.s("Something went wrong. Try again later.", "সমস্যা হয়েছে, পরে আবার চেষ্টা করুন।");
    }

    private void setSchedule(String sched) {
        setStatus(L.s("Saving schedule...", "রাখা হচ্ছে…"));
        new Thread(() -> {
            try {
                JSONObject res = BackupClient.updateSchedule(this, sched);
                runOnUiThread(() -> {
                    if (res.optBoolean("ok", false)) {
                        toast(L.s("Saved", "রাখা হয়েছে"));
                        highlightSchedule(sched);
                        setStatus(L.s("Saved", "রাখা হয়েছে"));
                    } else {
                        toast(problem(res));
                        refreshUi();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast(L.s("Check your internet connection and try again.", "ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন।")));
            }
        }).start();
    }

    private void refreshUi() {
        String email = BackupClient.getEmail(this);
        boolean signedIn = BackupClient.getToken(this) != null && email != null;
        if (!signedIn && email != null && emailInput.getText().length() == 0) {   // মেয়াদ শেষ: শুধু PIN দিলেই হবে
            emailInput.setText(email);
            setStatus(L.s("Please sign in again", "আবার লগইন করুন"));
        }
        loginCard.setVisibility(signedIn ? View.GONE : View.VISIBLE);
        accountCard.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        if (signedIn) {
            emailText.setText(email);
            Bitmap av = BackupClient.decodeAvatar(BackupClient.getAvatarBase64(this));
            avatarView.setPadding(0, 0, 0, 0);
            avatarView.setImageTintList(null);
            if (av != null) {
                avatarView.setImageBitmap(av);
            } else {
                avatarView.setPadding(dp(16), dp(16), dp(16), dp(16));
                avatarView.setImageResource(R.drawable.ic_person);
                avatarView.setImageTintList(android.content.res.ColorStateList.valueOf(Color.parseColor("#8FA3B0")));
            }

            long last = getSharedPreferences("smartsur_cloud_prefs", MODE_PRIVATE).getLong("last_backup_at", 0);
            int size = getSharedPreferences("smartsur_cloud_prefs", MODE_PRIVATE).getInt("last_backup_size", 0);
            if (last > 0) {
                String dt = new SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(new Date(last));
                lastBackupText.setText(L.s("Last backup: ", "শেষ ব্যাকআপ: ") + dt + " (" + Math.max(1, size / 1024) + " KB)");
            } else {
                lastBackupText.setText(L.s("Last backup: Never", "শেষ ব্যাকআপ: এখনো হয়নি"));
            }
            highlightSchedule(BackupClient.getSchedule(this));
        }
    }

    private void highlightSchedule(String active) {
        Button[] all = {btnOff, btnDaily, btnWeekly, btnMonthly};
        String[] keys = {"off", "daily", "weekly", "monthly"};
        for (int i = 0; i < all.length; i++) {
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(18));
            boolean sel = keys[i].equals(active);
            bg.setColor(Color.parseColor(sel ? "#10B981" : "#1B2632"));
            all[i].setBackground(bg);
            all[i].setTextColor(Color.parseColor(sel ? "#062318" : "#CBD5E1"));
        }
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(18), dp(18), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(Color.parseColor("#131B24"));
        bg.setStroke(dp(1), Color.parseColor("#1E2A36"));
        c.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(16);
        c.setLayoutParams(lp);
        return c;
    }

    private EditText input(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Color.parseColor("#6B7F8E"));
        e.setTextColor(Color.WHITE);
        e.setInputType(type);
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(Color.parseColor("#1B2632"));
        e.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        e.setLayoutParams(lp);
        return e;
    }

    private Button primaryButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor("#062318"));
        b.setTypeface(null, Typeface.BOLD);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(Color.parseColor("#10B981"));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        b.setLayoutParams(lp);
        return b;
    }

    private Button secondaryButton(String label) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(Color.parseColor("#1B2632"));
        b.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        b.setLayoutParams(lp);
        return b;
    }

    private Button chip(String label, String key) {
        Button b = new Button(this);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setOnClickListener(v -> setSchedule(key));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(36), 1f);
        lp.rightMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(String s, int sp, String hex, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(Color.parseColor(hex));
        if (bold) t.setTypeface(null, Typeface.BOLD);
        return t;
    }

    private void setStatus(String s) {
        statusText.setText(s);
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
