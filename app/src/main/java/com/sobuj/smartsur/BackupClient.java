package com.sobuj.smartsur;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

public class BackupClient {
    public static final String BASE_URL = BuildConfig.BACKUP_URL;
    private static final String PREFS = "smartsur_cloud_prefs";

    public static String getToken(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("token", null);
    }

    public static String getEmail(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("email", null);
    }

    public static String getSchedule(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("schedule", "weekly");
    }

    public static String getAvatarBase64(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("avatar_base64", null);
    }

    public static Bitmap decodeAvatar(String b64) {
        if (b64 == null || b64.isEmpty()) return null;
        try {
            String clean = b64.contains(",") ? b64.substring(b64.indexOf(",") + 1) : b64;
            byte[] bytes = Base64.decode(clean, Base64.DEFAULT);
            return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
        } catch (Exception e) {
            return null;
        }
    }

    public static void saveSession(Context ctx, JSONObject res) {
        SharedPreferences.Editor ed = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        if (res.has("token")) ed.putString("token", res.optString("token"));
        if (res.has("email")) ed.putString("email", res.optString("email"));
        if (!res.isNull("display_name")) ed.putString("display_name", res.optString("display_name"));
        if (!res.isNull("avatar_base64")) ed.putString("avatar_base64", res.optString("avatar_base64"));
        if (!res.isNull("schedule")) ed.putString("schedule", res.optString("schedule", "weekly"));
        ed.apply();
    }

    /** লগইনের পর একবার ক্লাউড থেকে মেলানো হয়েছে কি না। না হলে খালি ফোনের তথ্য ক্লাউডের ওপর বসতে পারে। */
    static boolean synced(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("synced", false);
    }

    static void setSynced(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("synced", true).apply();
    }

    /** server token না মানলে: ইমেইল মনে রেখে শুধু লগইনটা বাতিল। */
    private static void check(Context ctx, JSONObject res) {
        SharedPreferences.Editor ed = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit();
        if (res.optInt("status") == 401) ed.remove("token").remove("synced").apply();
        else if (res.optBoolean("ok") && !res.optString("token").isEmpty()) ed.putString("token", res.optString("token")).apply();
    }

    public static void clearSession(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    /** how: login, signup বা reset। code শুধু reset-এ লাগে। */
    static JSONObject enter(Context ctx, String how, String email, String password, String code) throws Exception {
        JSONObject body = new JSONObject().put("email", email).put("password", password);
        if (how.equals("reset")) body.put("code", code);
        JSONObject res = request("POST", "/auth/" + how, body.toString(), null);
        if (res.has("token")) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();   // আগের অ্যাকাউন্টের ছবি বা সময় যেন না থাকে
            saveSession(ctx, res);
        }
        return res;
    }

    /** এই ফোনে লগইন থাকে, বাকি সব জায়গায় বাতিল হয়। */
    static JSONObject changePassword(Context ctx, String password) throws Exception {
        JSONObject res = request("POST", "/account/password", new JSONObject().put("password", password).toString(), getToken(ctx));
        check(ctx, res);
        return res;
    }

    static JSONObject recovery(Context ctx) throws Exception {
        JSONObject res = request("POST", "/account/recovery", "{}", getToken(ctx));
        check(ctx, res);
        return res;
    }

    // 3. Save Backup JSON
    public static JSONObject uploadBackup(Context ctx, String dataJson) throws Exception {
        JSONObject res = request("POST", "/sync/backup", dataJson, getToken(ctx));
        check(ctx, res);
        if (res.optBoolean("ok", false)) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putLong("last_backup_at", res.optLong("updated_at", System.currentTimeMillis()))
                    .putInt("last_backup_size", res.optInt("size_bytes", 0))
                    .apply();
        }
        return res;
    }

    // 4. Restore Backup JSON
    public static JSONObject restoreBackup(Context ctx) throws Exception {
        JSONObject res = request("GET", "/sync/restore", null, getToken(ctx));
        check(ctx, res);
        if (res.optBoolean("ok", false) && res.has("updated_at") && !res.isNull("updated_at")) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putLong("last_backup_at", res.optLong("updated_at", 0))
                    .putInt("last_backup_size", res.optInt("size_bytes", 0))
                    .apply();
        }
        return res;
    }

    // 5. Upload Profile Picture (256x256 JPEG -> Base64)
    public static JSONObject uploadAvatar(Context ctx, String displayName, Bitmap bitmap) throws Exception {
        JSONObject body = new JSONObject();
        if (displayName != null) body.put("display_name", displayName);
        if (bitmap != null) {
            int side = Math.min(bitmap.getWidth(), bitmap.getHeight());   // মাঝখান থেকে চৌকো, যাতে মুখ চ্যাপ্টা না হয়
            Bitmap scaled = Bitmap.createScaledBitmap(Bitmap.createBitmap(bitmap,
                    (bitmap.getWidth() - side) / 2, (bitmap.getHeight() - side) / 2, side, side), 256, 256, true);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 70, baos);
            String b64 = "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
            body.put("avatar_base64", b64);
        }
        JSONObject res = request("POST", "/profile/avatar", body.toString(), getToken(ctx));
        check(ctx, res);
        if (res.optBoolean("ok") && body.has("avatar_base64")) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("avatar_base64", body.getString("avatar_base64")).apply();
        }
        return res;
    }

    // 6. Update Auto-Backup Schedule ("off", "daily", "weekly", "monthly")
    public static JSONObject updateSchedule(Context ctx, String schedule) throws Exception {
        JSONObject body = new JSONObject().put("schedule", schedule);
        JSONObject res = request("POST", "/sync/schedule", body.toString(), getToken(ctx));
        check(ctx, res);
        if (res.optBoolean("ok", false)) {
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString("schedule", schedule)
                    .apply();
        }
        return res;
    }

    // Helper: Check if Auto-Backup is due based on schedule
    public static boolean isBackupDue(Context ctx) {
        String schedule = getSchedule(ctx);
        if ("off".equals(schedule) || getToken(ctx) == null || !synced(ctx)) return false;
        long last = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("last_backup_at", 0);
        long now = System.currentTimeMillis();
        long day = 86_400_000L;
        if ("daily".equals(schedule)) return (now - last) >= day;
        if ("weekly".equals(schedule)) return (now - last) >= (7 * day);
        if ("monthly".equals(schedule)) return (now - last) >= (30 * day);
        return false;
    }

    private static JSONObject request(String method, String path, String body, String token) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(BASE_URL + path).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(15000);
        conn.setRequestProperty("Content-Type", "application/json");
        if (token != null) {
            conn.setRequestProperty("Authorization", "Bearer " + token);
        }
        if (body != null) {
            conn.setDoOutput(true);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes(StandardCharsets.UTF_8));
            }
        }
        int code = conn.getResponseCode();
        InputStream is = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
        String text = "";
        if (is != null) {
            try (Scanner s = new Scanner(is, "UTF-8").useDelimiter("\\A")) {
                text = s.hasNext() ? s.next() : "";
            }
        }
        conn.disconnect();
        if (text.isEmpty()) return new JSONObject().put("status", code);
        try {
            return new JSONObject(text).put("status", code);
        } catch (Exception e) {
            return new JSONObject().put("ok", false).put("status", code).put("error", text.trim());
        }
    }
}
