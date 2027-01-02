package com.sobuj.smartsur;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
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
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.CheckBox;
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
    private static final int LOGIN = 0, SIGNUP = 1, RESET = 2;
    private int mode = LOGIN;
    private EditText emailInput, passInput, codeInput;
    private TextView formTitle, formNote, formSwap, formForgot;
    private Button formGo;
    private Button btnOff, btnDaily, btnWeekly, btnMonthly;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        L.init(this);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.BG);
        getWindow().setStatusBarColor(Ui.BG);
        getWindow().setNavigationBarColor(Ui.BG);
        scroll.setFillViewport(true);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(24), dp(20), dp(28));
        scroll.addView(root);

        // Header
        ImageView back = Ui.flat(this, R.drawable.ic_back, L.s("Back", "ফিরে যান"), v -> finish());
        back.setBackground(Ui.ripple(Ui.round(Ui.alpha(Ui.TEXT, 22), 22), 22));
        root.addView(back, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView title = text(L.s("Account", "অ্যাকাউন্ট"), 30, Ui.TEXT, true);
        title.setTypeface(Ui.BOLD);
        title.setPadding(0, dp(16), 0, dp(4));
        root.addView(title);

        statusText = text(L.s("Likes, playlists, your taste, history, lyrics and settings", "like, প্লেলিস্ট, বাছাই, হিস্টরি, গানের কথা ও সেটিংস"), 13, Ui.SUB, false);
        statusText.setPadding(0, dp(4), 0, dp(16));
        root.addView(statusText);

        // Login Card (shown when signed out)
        loginCard = card();
        formTitle = text("", 17, Ui.TEXT, true);
        loginCard.addView(formTitle);
        formNote = text("", 13, Ui.SUB, false);
        formNote.setPadding(0, dp(8), 0, 0);
        loginCard.addView(formNote);
        emailInput = input(L.s("Email address", "ইমেইল"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        codeInput = input(L.s("Recovery code", "উদ্ধার কোড"), InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        passInput = password("");
        if (android.os.Build.VERSION.SDK_INT >= 26) {   // ফোনের password manager যেন মনে রাখতে ও বসাতে পারে
            emailInput.setAutofillHints(android.view.View.AUTOFILL_HINT_EMAIL_ADDRESS);
            passInput.setAutofillHints(android.view.View.AUTOFILL_HINT_PASSWORD);
        }
        loginCard.addView(emailInput);
        loginCard.addView(codeInput);
        loginCard.addView(passInput);
        loginCard.addView(eye(passInput));
        formGo = primaryButton("");
        formGo.setOnClickListener(v -> submit());
        loginCard.addView(formGo);
        formSwap = link();
        formForgot = link();
        formSwap.setOnClickListener(v -> form(mode == LOGIN ? SIGNUP : LOGIN));
        formForgot.setOnClickListener(v -> form(RESET));
        loginCard.addView(formSwap);
        loginCard.addView(formForgot);
        form(LOGIN);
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
        avatarBg.setColor(Ui.SURFACE);
        avatarBg.setStroke(dp(1), Ui.alpha(Ui.TEXT, 60));
        avatarView.setBackground(avatarBg);
        avatarView.setClipToOutline(true);
        LinearLayout.LayoutParams avLp = new LinearLayout.LayoutParams(dp(64), dp(64));
        avLp.rightMargin = dp(14);
        avatarView.setLayoutParams(avLp);
        avatarView.setOnClickListener(v -> pickAvatar());
        profileRow.addView(avatarView);

        LinearLayout infoCol = new LinearLayout(this);
        infoCol.setOrientation(LinearLayout.VERTICAL);
        emailText = text(L.s("Not signed in", "লগইন করা নেই"), 15, Ui.TEXT, true);
        TextView tapHint = text(L.s("Tap circle to upload profile picture", "ছবি দিতে গোল ঘরে চাপুন"), 12, Ui.SUB, false);
        infoCol.addView(emailText);
        infoCol.addView(tapHint);
        profileRow.addView(infoCol);

        accountCard.addView(profileRow);

        lastBackupText = text(L.s("Last backup: Never", "শেষ ব্যাকআপ: এখনো হয়নি"), 13, Ui.SUB, false);
        lastBackupText.setPadding(0, dp(16), 0, dp(12));
        accountCard.addView(lastBackupText);

        // Backup & Restore buttons
        Button btnBackup = primaryButton(L.s("Backup Now", "এখনই ব্যাকআপ"));
        btnBackup.setOnClickListener(v -> doBackup());
        accountCard.addView(btnBackup);

        Button btnRestore = secondaryButton(L.s("Restore Data", "ব্যাকআপ থেকে ফেরান"));
        btnRestore.setOnClickListener(v -> doRestore());
        accountCard.addView(btnRestore);

        Button btnPass = secondaryButton(L.s("Change password", "পাসওয়ার্ড বদলান"));
        btnPass.setOnClickListener(v -> changePassword(false));
        accountCard.addView(btnPass);
        Button btnCode = secondaryButton(L.s("New recovery code", "নতুন উদ্ধার কোড"));
        btnCode.setOnClickListener(v -> new AlertDialog.Builder(this, Ui.light ? R.style.Dialog_SmartSur_Light : R.style.Dialog_SmartSur)
                .setTitle(L.s("Get a new recovery code?", "নতুন উদ্ধার কোড নেবেন?"))
                .setMessage(L.s("Your old code will stop working.", "আগের কোডটা আর কাজ করবে না।"))
                .setNegativeButton(L.s("Cancel", "বাতিল"), null)
                .setPositiveButton(L.s("Get code", "কোড নিন"), (d, w) -> freshCode(null)).show());
        accountCard.addView(btnCode);

        // Schedule section
        TextView schedLabel = text(L.s("Auto-backup (when you open the app)", "অটো-ব্যাকআপ (অ্যাপ খুললে)"), 14, Ui.TEXT, true);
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
        btnLogout.setTextColor(0xFFF08A7D);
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

    // ---------- লগইন, নতুন অ্যাকাউন্ট, পাসওয়ার্ড ভুলে গেলে ----------

    private void form(int m) {
        mode = m;
        passInput.setText("");   // আগের পাতার পাসওয়ার্ড যেন নতুনটার সাথে না মেশে
        codeInput.setVisibility(m == RESET ? View.VISIBLE : View.GONE);
        formTitle.setText(m == LOGIN ? L.s("Sign in", "লগইন") : m == SIGNUP ? L.s("Create account", "নতুন অ্যাকাউন্ট") : L.s("Forgot password", "পাসওয়ার্ড ভুলে গেছি"));
        formNote.setText(m == LOGIN ? L.s("Had a PIN before? Type it as the password once.", "আগে PIN ছিল? পাসওয়ার্ডের ঘরে সেটাই একবার দিন।")
                : m == SIGNUP ? L.s("Password: at least 8 characters.", "পাসওয়ার্ড অন্তত ৮ অক্ষরের দিন।")
                : L.s("Type the recovery code you saved, then choose a new password.", "লিখে রাখা উদ্ধার কোডটা দিন, তারপর নতুন পাসওয়ার্ড দিন।"));
        passInput.setHint(m == RESET ? L.s("New password", "নতুন পাসওয়ার্ড") : L.s("Password", "পাসওয়ার্ড"));
        formGo.setText(m == LOGIN ? L.s("Sign in now", "লগইন করুন") : m == SIGNUP ? L.s("Create my account", "অ্যাকাউন্ট খুলুন") : L.s("Set new password", "নতুন পাসওয়ার্ড বসান"));
        formSwap.setText(m == LOGIN ? L.s("New here? Create an account", "নতুন? অ্যাকাউন্ট খুলুন") : L.s("Back to sign in", "লগইনে ফিরে যান"));
        formForgot.setText(L.s("Forgot password?", "পাসওয়ার্ড ভুলে গেছেন?"));
        formForgot.setVisibility(m == RESET ? View.GONE : View.VISIBLE);
    }

    private void submit() {
        int m = mode;
        String em = emailInput.getText().toString().trim(), pw = passInput.getText().toString(), code = codeInput.getText().toString().trim();
        if (em.isEmpty() || pw.length() < 4 || m == RESET && code.isEmpty()) {
            toast(L.s("Fill in every box", "সব ঘর পূরণ করুন"));
            return;
        }
        if (m != LOGIN && pw.length() < 8) {
            toast(L.s("Use at least 8 characters", "অন্তত ৮ অক্ষর দিন"));
            return;
        }
        setStatus(L.s("Connecting...", "সংযোগ হচ্ছে…"));
        formGo.setEnabled(false);
        new Thread(() -> {
            JSONObject got = null;
            try {
                got = BackupClient.enter(this, m == LOGIN ? "login" : m == SIGNUP ? "signup" : "reset", em, pw, code);
            } catch (Exception e) {
                offline();
            }
            JSONObject res = got;
            runOnUiThread(() -> {
                formGo.setEnabled(true);
                if (res == null || isFinishing()) return;
                if (!res.has("token")) {
                    toast(problem(res));
                    setStatus(problem(res));
                    return;
                }
                if (android.os.Build.VERSION.SDK_INT >= 26) {   // "পাসওয়ার্ড মনে রাখবেন?" যেন আসে
                    android.view.autofill.AutofillManager af = getSystemService(android.view.autofill.AutofillManager.class);
                    if (af != null) af.commit();
                }
                passInput.setText("");
                codeInput.setText("");
                form(LOGIN);
                InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                im.hideSoftInputFromWindow(loginCard.getWindowToken(), 0);
                refreshUi();
                sync(true);   // লগইনের পরই অ্যাকাউন্টের সাথে মেলানো, তারপর ফোনেরগুলো জমা
                Runnable then = res.optBoolean("weak") ? () -> changePassword(true) : null;
                if (res.has("recovery")) showCode(res.optString("recovery"), then);
                else if (!res.optBoolean("has_recovery")) freshCode(then);
                else if (then != null) then.run();
            });
        }).start();
    }

    private void freshCode(Runnable then) {
        new Thread(() -> {
            try {
                JSONObject r = BackupClient.recovery(this);
                runOnUiThread(() -> {
                    if (r.has("recovery")) {
                        showCode(r.optString("recovery"), then);
                    } else {
                        toast(problem(r));
                        refreshUi();
                    }
                });
            } catch (Exception e) {
                offline();
            }
        }).start();
    }

    /** কোডটা শুধু এখনই দেখা যায়; ফোনে জমা রাখা হয় না। */
    private void showCode(String code, Runnable then) {
        if (isFinishing()) return;
        TextView t = text(code, 21, Ui.TEXT, true);
        t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        t.setGravity(Gravity.CENTER);
        t.setTextIsSelectable(true);
        t.setPadding(dp(16), dp(24), dp(16), dp(12));
        AlertDialog d = new AlertDialog.Builder(this, Ui.light ? R.style.Dialog_SmartSur_Light : R.style.Dialog_SmartSur)
                .setTitle(L.s("Save your recovery code", "উদ্ধার কোডটা লিখে রাখুন"))
                .setMessage(L.s("If you forget your password, only this code can set a new one. It is shown once. Write it down somewhere safe and don't share it.",
                        "পাসওয়ার্ড ভুলে গেলে শুধু এই কোড দিয়েই নতুন পাসওয়ার্ড বসানো যাবে। কোডটা একবারই দেখানো হয়। নিরাপদ জায়গায় লিখে রাখুন, কাউকে দেবেন না।"))
                .setView(t).setCancelable(false)
                .setNeutralButton(L.s("Copy", "কপি"), null)
                .setPositiveButton(L.s("I saved it", "লিখে রেখেছি"), (x, w) -> { if (then != null) then.run(); }).create();
        d.show();
        d.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {   // কপির পরও খোলা থাকে
            ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
            ClipData c = ClipData.newPlainText("SmartSur", code);
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                android.os.PersistableBundle hide = new android.os.PersistableBundle();
                hide.putBoolean("android.content.extra.IS_SENSITIVE", true);
                c.getDescription().setExtras(hide);
            }
            cm.setPrimaryClip(c);
            toast(L.s("Copied", "কপি হয়েছে"));
        });
    }

    private void changePassword(boolean fromPin) {
        if (isFinishing()) return;
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), 0, dp(20), 0);
        EditText one = password(L.s("New password", "নতুন পাসওয়ার্ড")), two = password(L.s("Same password again", "আবার একই পাসওয়ার্ড"));
        box.addView(one);
        box.addView(two);
        box.addView(eye(one, two));
        AlertDialog d = new AlertDialog.Builder(this, Ui.light ? R.style.Dialog_SmartSur_Light : R.style.Dialog_SmartSur)
                .setTitle(fromPin ? L.s("Replace your PIN with a password", "PIN-এর বদলে পাসওয়ার্ড দিন") : L.s("Change password", "পাসওয়ার্ড বদলান"))
                .setMessage(L.s("At least 8 characters. Other phones will be signed out.", "অন্তত ৮ অক্ষর। অন্য ফোনে লগইন করা থাকলে সেখান থেকে বের হয়ে যাবে।"))
                .setView(box)
                .setNegativeButton(fromPin ? L.s("Later", "পরে") : L.s("Cancel", "বাতিল"), null)
                .setPositiveButton(L.s("Save password", "রাখুন"), null).create();
        d.setCanceledOnTouchOutside(false);   // ভুল ছোঁয়ায় লেখা যেন না হারায়
        d.show();
        Button save = d.getButton(AlertDialog.BUTTON_POSITIVE);
        save.setOnClickListener(v -> {
            String p = one.getText().toString();
            if (p.length() < 8) {
                toast(L.s("Use at least 8 characters", "অন্তত ৮ অক্ষর দিন"));
                return;
            }
            if (!p.equals(two.getText().toString())) {
                toast(L.s("The two passwords don't match", "দুই ঘরের পাসওয়ার্ড মেলেনি"));
                return;
            }
            save.setEnabled(false);
            new Thread(() -> {
                try {
                    JSONObject r = BackupClient.changePassword(this, p);
                    runOnUiThread(() -> {
                        boolean ok = r.optBoolean("ok");
                        String msg = ok ? L.s("Password changed", "পাসওয়ার্ড বদলেছে") : problem(r);
                        toast(msg);
                        setStatus(msg);
                        refreshUi();
                        if (ok || r.optInt("status") == 401) d.dismiss(); else save.setEnabled(true);
                    });
                } catch (Exception e) {
                    offline();
                    runOnUiThread(() -> save.setEnabled(true));
                }
            }).start();
        });
    }

    private EditText password(String hint) {
        EditText e = input(hint, InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        e.setTypeface(Ui.REG);
        return e;
    }

    private CheckBox eye(EditText... boxes) {
        CheckBox c = new CheckBox(this);
        c.setText(L.s("Show password", "পাসওয়ার্ড দেখান"));
        c.setTextColor(Ui.SUB);
        c.setButtonTintList(android.content.res.ColorStateList.valueOf(Ui.TEXT));
        c.setOnCheckedChangeListener((v, on) -> {
            for (EditText e : boxes) {
                e.setTransformationMethod(on ? null : android.text.method.PasswordTransformationMethod.getInstance());
                e.setSelection(e.getText().length());
            }
        });
        return c;
    }

    private TextView link() {
        TextView t = text("", 14, Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(8), dp(16), dp(8), dp(8));
        return t;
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
        String c = r.optString("code");
        if (c.equals("locked")) return L.s("Too many tries. Wait 15 minutes.", "অনেকবার ভুল হয়েছে। ১৫ মিনিট পরে চেষ্টা করুন।");
        if (c.equals("short_password")) return L.s("Use at least 8 characters", "অন্তত ৮ অক্ষর দিন");
        if (c.equals("wrong_password")) return L.s("Wrong email or password", "ইমেইল বা পাসওয়ার্ড ভুল");
        if (c.equals("wrong_code")) return L.s("Wrong email or recovery code", "ইমেইল বা উদ্ধার কোড ভুল");
        if (c.equals("exists")) return L.s("This email already has an account. Sign in instead.", "এই ইমেইলে অ্যাকাউন্ট আছে, লগইন করুন।");
        if (c.equals("bad_input")) return L.s("Enter a valid email", "ঠিক ইমেইল দিন");
        if (r.has("db_connected")) return L.s("The backup server needs its new code first", "আগে server-এ নতুন কোড বসাতে হবে");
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
                avatarView.setImageTintList(android.content.res.ColorStateList.valueOf(Ui.SUB));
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
            bg.setCornerRadius(dp(28));
            boolean sel = keys[i].equals(active);
            bg.setColor(sel ? Ui.TEXT : Ui.SURFACE);
            all[i].setBackground(bg);
            all[i].setTextColor(sel ? Ui.BG : Ui.TEXT);
        }
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(18), dp(18), dp(18), dp(18));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(28));
        bg.setColor(Ui.BAR);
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
        e.setHintTextColor(Ui.SUB);
        e.setTextColor(Ui.TEXT);
        e.setInputType(type);
        e.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(18));
        bg.setColor(Ui.SURFACE);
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
        b.setTextColor(Ui.BG);
        b.setTextSize(16);
        b.setTypeface(Ui.SEMI);
        b.setMinHeight(dp(52));
        b.setStateListAnimator(null);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(28));
        bg.setColor(Ui.TEXT);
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
        b.setTextColor(Ui.TEXT);
        b.setTextSize(15);
        b.setTypeface(Ui.SEMI);
        b.setMinHeight(dp(50));
        b.setStateListAnimator(null);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(28));
        bg.setColor(Ui.SURFACE);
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
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
        lp.rightMargin = dp(6);
        b.setLayoutParams(lp);
        return b;
    }

    private TextView text(String s, int sp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(Ui.size(sp));
        t.setTextColor(color);
        t.setTypeface(bold ? Ui.SEMI : Ui.REG);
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
