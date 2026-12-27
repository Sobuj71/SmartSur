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
        TextView title = text("Cloud Backup & Account", 22, "#FFFFFF", true);
        root.addView(title);

        statusText = text("Cloudflare Workers + D1 Sync", 13, "#8FA3B0", false);
        statusText.setPadding(0, dp(4), 0, dp(18));
        root.addView(statusText);

        // Login Card (shown when signed out)
        loginCard = card();
        loginCard.addView(text("Sign in / Create Account (Email + PIN)", 15, "#FFFFFF", true));

        EditText emailInput = input("Email address", InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText pinInput = input("4+ digit PIN", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        loginCard.addView(emailInput);
        loginCard.addView(pinInput);

        Button btnPinLogin = primaryButton("Continue with Email & PIN");
        btnPinLogin.setOnClickListener(v -> {
            String em = emailInput.getText().toString().trim();
            String pin = pinInput.getText().toString().trim();
            if (em.isEmpty() || pin.length() < 4) {
                toast("Valid email ও অন্তত ৪ ডিজিটের PIN দিন");
                return;
            }
            setStatus("Connecting...");
            new Thread(() -> {
                try {
                    JSONObject res = BackupClient.loginWithPin(this, em, pin);
                    runOnUiThread(() -> {
                        if (res.has("token")) {
                            toast("Signed in successfully");
                            refreshUi();
                            doRestore(); // লগইন সফল হলেই অটো-রিস্টোর
                        } else {
                            toast(res.optString("error", "Login failed"));
                            setStatus("Login failed");
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        toast("Error: " + e.getMessage());
                        setStatus("Connection error");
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
        emailText = text("Not signed in", 15, "#FFFFFF", true);
        TextView tapHint = text("Tap circle to upload profile picture", 12, "#10B981", false);
        infoCol.addView(emailText);
        infoCol.addView(tapHint);
        profileRow.addView(infoCol);

        accountCard.addView(profileRow);

        lastBackupText = text("Last backup: Never", 13, "#9FB0BE", false);
        lastBackupText.setPadding(0, dp(16), 0, dp(10));
        accountCard.addView(lastBackupText);

        // Backup & Restore buttons
        Button btnBackup = primaryButton("Backup Now");
        btnBackup.setOnClickListener(v -> doBackup());
        accountCard.addView(btnBackup);

        Button btnRestore = secondaryButton("Restore Data");
        btnRestore.setOnClickListener(v -> doRestore());
        accountCard.addView(btnRestore);

        // Schedule section
        TextView schedLabel = text("Auto-Backup Schedule", 14, "#FFFFFF", true);
        schedLabel.setPadding(0, dp(16), 0, dp(8));
        accountCard.addView(schedLabel);

        LinearLayout schedRow = new LinearLayout(this);
        schedRow.setOrientation(LinearLayout.HORIZONTAL);
        btnOff = chip("Off", "off");
        btnDaily = chip("Daily", "daily");
        btnWeekly = chip("Weekly", "weekly");
        btnMonthly = chip("Monthly", "monthly");
        schedRow.addView(btnOff);
        schedRow.addView(btnDaily);
        schedRow.addView(btnWeekly);
        schedRow.addView(btnMonthly);
        accountCard.addView(schedRow);

        Button btnLogout = secondaryButton("Sign Out");
        btnLogout.setTextColor(Color.parseColor("#F87171"));
        btnLogout.setOnClickListener(v -> {
            BackupClient.clearSession(this);
            avatarView.setImageDrawable(null);
            toast("Signed out");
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
            setStatus("Uploading profile picture...");
            new Thread(() -> {
                try (InputStream is = getContentResolver().openInputStream(uri)) {
                    Bitmap bmp = BitmapFactory.decodeStream(is);
                    if (bmp == null) throw new Exception("Couldn't read image");
                    JSONObject r = BackupClient.uploadAvatar(this, null, bmp);
                    runOnUiThread(() -> {
                        if (r.optBoolean("ok", false)) {
                            avatarView.setImageBitmap(Bitmap.createScaledBitmap(bmp, 256, 256, true));
                            toast("Profile picture updated");
                            setStatus("Profile picture saved to Cloudflare D1");
                        } else {
                            toast(r.optString("error", "Upload failed"));
                            setStatus("Upload failed");
                        }
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        toast("Error: " + e.getMessage());
                        setStatus("Upload error");
                    });
                }
            }).start();
        }
    }

    private void doBackup() {
        setStatus("Backing up...");
        new Thread(() -> {
            try {
                String storeJson = BackupClient.exportStoreJson(this);
                JSONObject res = BackupClient.uploadBackup(this, storeJson);
                runOnUiThread(() -> {
                    if (res.optBoolean("ok", false)) {
                        toast("Backup complete");
                        refreshUi();
                        setStatus("Synced with Cloudflare D1");
                    } else {
                        toast(res.optString("error", "Backup failed"));
                        setStatus("Backup failed");
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    toast("Error: " + e.getMessage());
                    setStatus("Backup error");
                });
            }
        }).start();
    }

    private void doRestore() {
        setStatus("Restoring...");
        new Thread(() -> {
            try {
                JSONObject res = BackupClient.restoreBackup(this);
                runOnUiThread(() -> {
                    if (res.optBoolean("ok", false)) {
                        JSONObject data = res.optJSONObject("data");
                        if (data == null) {
                            toast("No backup found yet");
                            setStatus("No cloud backup yet");
                        } else {
                            int items = BackupClient.importStoreJson(this, data);
                            toast("Backup restored (" + items + " items)");
                            refreshUi();
                            setStatus("Restore successful");
                        }
                    } else {
                        toast(res.optString("error", "Restore failed"));
                        setStatus("Restore failed");
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    toast("Error: " + e.getMessage());
                    setStatus("Restore error");
                });
            }
        }).start();
    }

    private void setSchedule(String sched) {
        setStatus("Saving schedule...");
        new Thread(() -> {
            try {
                JSONObject res = BackupClient.updateSchedule(this, sched);
                runOnUiThread(() -> {
                    if (res.optBoolean("ok", false)) {
                        toast("Auto-backup: " + sched);
                        highlightSchedule(sched);
                        setStatus("Schedule updated to " + sched);
                    } else {
                        toast(res.optString("error", "Failed"));
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> toast("Error: " + e.getMessage()));
            }
        }).start();
    }

    private void refreshUi() {
        String email = BackupClient.getEmail(this);
        boolean signedIn = BackupClient.getToken(this) != null && email != null;
        loginCard.setVisibility(signedIn ? View.GONE : View.VISIBLE);
        accountCard.setVisibility(signedIn ? View.VISIBLE : View.GONE);
        if (signedIn) {
            emailText.setText(email);
            Bitmap av = BackupClient.decodeAvatar(BackupClient.getAvatarBase64(this));
            if (av != null) avatarView.setImageBitmap(av);

            long last = getSharedPreferences("smartsur_cloud_prefs", MODE_PRIVATE).getLong("last_backup_at", 0);
            int size = getSharedPreferences("smartsur_cloud_prefs", MODE_PRIVATE).getInt("last_backup_size", 0);
            if (last > 0) {
                String dt = new SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(new Date(last));
                lastBackupText.setText("Last backup: " + dt + " (" + size + " B)");
            } else {
                lastBackupText.setText("Last backup: Never");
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
