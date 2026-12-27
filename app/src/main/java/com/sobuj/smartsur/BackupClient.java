package com.sobuj.smartsur;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Scanner;
import java.util.Set;

public class BackupClient {
    public static final String BASE_URL = "https://smartsur-backup-api.sksobuj7171.workers.dev";
    private static final String PREFS = "smartsur_cloud_prefs";
    private static final String STORE_PREF = "smartsur";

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

    public static void clearSession(Context ctx) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply();
    }

    // Export real Store data (favorites, recent, playlists, online track metadata)
    public static String exportStoreJson(Context ctx) throws Exception {
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(STORE_PREF, Context.MODE_PRIVATE);
        JSONObject out = new JSONObject();

        Set<String> favs = sp.getStringSet("fav", new HashSet<>());
        out.put("fav", new JSONArray(favs));
        out.put("recent", new JSONArray(sp.getString("recent", "[]")));
        out.put("playlists", new JSONObject(sp.getString("playlists", "{}")));

        JSONObject tracks = new JSONObject();
        Map<String, ?> all = sp.getAll();
        for (Map.Entry<String, ?> entry : all.entrySet()) {
            String k = entry.getKey();
            if ((k.startsWith("yt:") || k.startsWith("radio:")) && entry.getValue() instanceof String) {
                tracks.put(k, (String) entry.getValue());
            }
        }
        out.put("tracks", tracks);
        return out.toString();
    }

    // Import & merge cloud data into local Store
    public static int importStoreJson(Context ctx, JSONObject data) {
        if (data == null) return 0;
        SharedPreferences sp = ctx.getApplicationContext().getSharedPreferences(STORE_PREF, Context.MODE_PRIVATE);
        SharedPreferences.Editor ed = sp.edit();
        int count = 0;

        try {
            JSONArray favArr = data.optJSONArray("fav");
            if (favArr != null) {
                Set<String> merged = new HashSet<>(sp.getStringSet("fav", new HashSet<>()));
                for (int i = 0; i < favArr.length(); i++) {
                    merged.add(favArr.getString(i));
                    count++;
                }
                ed.putStringSet("fav", merged);
            }

            JSONArray recArr = data.optJSONArray("recent");
            if (recArr != null && recArr.length() > 0) {
                ed.putString("recent", recArr.toString());
            }

            JSONObject plObj = data.optJSONObject("playlists");
            if (plObj != null) {
                JSONObject localPl = new JSONObject(sp.getString("playlists", "{}"));
                Iterator<String> it = plObj.keys();
                while (it.hasNext()) {
                    String name = it.next();
                    localPl.put(name, plObj.getJSONArray(name));
                    count++;
                }
                ed.putString("playlists", localPl.toString());
            }

            JSONObject tracks = data.optJSONObject("tracks");
            if (tracks != null) {
                Iterator<String> it = tracks.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    ed.putString(k, tracks.getString(k));
                }
            }
            ed.apply();
        } catch (Exception ignored) { }
        return count;
    }

    // 1. Google Login
    public static JSONObject loginWithGoogle(Context ctx, String idToken) throws Exception {
        JSONObject body = new JSONObject().put("id_token", idToken);
        JSONObject res = request("POST", "/auth/google", body.toString(), null);
        if (res.has("token")) saveSession(ctx, res);
        return res;
    }

    // 2. Email + PIN Login / Auto-Register
    public static JSONObject loginWithPin(Context ctx, String email, String pin) throws Exception {
        JSONObject body = new JSONObject().put("email", email).put("pin", pin);
        JSONObject res = request("POST", "/auth/pin", body.toString(), null);
        if (res.has("token")) saveSession(ctx, res);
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
        JSONObject res = request("GET", "/sync/restore", null, getToken(ctx));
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
            Bitmap scaled = Bitmap.createScaledBitmap(bitmap, 256, 256, true);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            scaled.compress(Bitmap.CompressFormat.JPEG, 70, baos);
            String b64 = "data:image/jpeg;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP);
            body.put("avatar_base64", b64);
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("avatar_base64", b64).apply();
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
