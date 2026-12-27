package com.sobuj.smartsur;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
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
    public static final String BASE_URL = "https://smartsur-backup-api.sksobuj7171.workers.dev";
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

    public static void saveSession(Context ctx, String token, String email) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("token", token)
                .putString("email", email)
                .apply();
    }

    public static void clearSession(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    // 1. Google Login
    public static JSONObject loginWithGoogle(Context ctx, String idToken) throws Exception {
        JSONObject body = new JSONObject().put("id_token", idToken);
        JSONObject res = request("POST", "/auth/google", body.toString(), null);
        if (res.has("token")) {
            saveSession(ctx, res.getString("token"), res.getString("email"));
        }
        return res;
    }

    // 2. Email + PIN Login / Auto-Register
    public static JSONObject loginWithPin(Context ctx, String email, String pin) throws Exception {
        JSONObject body = new JSONObject().put("email", email).put("pin", pin);
        JSONObject res = request("POST", "/auth/pin", body.toString(), null);
        if (res.has("token")) {
            saveSession(ctx, res.getString("token"), res.getString("email"));
        }
        return res;
    }

    // 3. Save Backup JSON
    public static JSONObject uploadBackup(Context ctx, String dataJson) throws Exception {
        JSONObject res = request("POST", "/sync/backup", dataJson, getToken(ctx));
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
        return request("GET", "/sync/restore", null, getToken(ctx));
    }

    // 5. Upload Profile Picture (256x256 JPEG -> Base64)
    public static JSONObject uploadAvatar(Context ctx, String displayName, Bitmap bitmap) throws Exception {
        JSONObject body = new JSONObject();
        if (displayName != null) body.put("display_name", displayName);
        if (bitmap != null) {
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 256, 256, true);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 70, baos);
            String b64 = "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
            body.put("avatar_base64", b64);
        }
        return request("POST", "/profile/avatar", body.toString(), getToken(ctx));
    }

    // 6. Update Auto-Backup Schedule ("off", "daily", "weekly", "monthly")
    public static JSONObject updateSchedule(Context ctx, String schedule) throws Exception {
        JSONObject body = new JSONObject().put("schedule", schedule);
        JSONObject res = request("POST", "/sync/schedule", body.toString(), getToken(ctx));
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
        if ("off".equals(schedule) || getToken(ctx) == null) return false;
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
            return new JSONObject(text);
        } catch (Exception e) {
            return new JSONObject().put("ok", false).put("status", code).put("error", text.trim());
        }
    }
}
