package com.sobuj.smartsur;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.text.Html;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * YouTube Data API v3: জনপ্রিয় গান ও খোঁজা। শুধু তথ্য আনে;
 * ভিডিও চলে YouTube-এর অফিসিয়াল embedded player-এ।
 */
final class YouTube {

    static final class Page {
        final List<Track> tracks = new ArrayList<>();
        String next = "";
    }

    /** ব্যবহারকারীকে দেখানোর মতো বার্তাসহ ত্রুটি। */
    static final class ApiError extends IOException {
        ApiError(String m) { super(m); }
    }

    private static final String API = "https://www.googleapis.com/youtube/v3/";
    private static final long CACHE_MS = 60 * 60 * 1000L;
    private static final Map<String, Page> cache = new HashMap<>();
    private static final Map<String, Long> cachedAt = new HashMap<>();

    private YouTube() { }

    static Page popular(Context c, String region, String token) throws Exception {
        String url = API + "videos?part=snippet,contentDetails,statistics&chart=mostPopular"
                + "&videoCategoryId=10&maxResults=25&regionCode=" + region + page(token);
        return cached(c, url, false);
    }

    static Page search(Context c, String q, String token) throws Exception {
        String url = API + "search?part=id&type=video&videoEmbeddable=true&maxResults=20&q="
                + URLEncoder.encode(q, "UTF-8") + page(token);
        return cached(c, url, true);
    }

    private static String page(String token) {
        return token.isEmpty() ? "" : "&pageToken=" + token;
    }

    private static Page cached(Context c, String url, boolean isSearch) throws Exception {
        synchronized (cache) {
            Long at = cachedAt.get(url);
            if (at != null && System.currentTimeMillis() - at < CACHE_MS) {
                return cache.get(url);
            }
        }
        JSONObject json = get(c, url);
        String next = json.optString("nextPageToken", "");
        if (isSearch) {
            StringBuilder ids = new StringBuilder();
            JSONArray items = json.optJSONArray("items");
            for (int i = 0; items != null && i < items.length(); i++) {
                JSONObject id = items.getJSONObject(i).optJSONObject("id");
                if (id != null && id.has("videoId")) {
                    ids.append(ids.length() == 0 ? "" : ",").append(id.getString("videoId"));
                }
            }
            json = ids.length() == 0 ? new JSONObject()
                    : get(c, API + "videos?part=snippet,contentDetails,statistics&id=" + ids);
        }
        Page p = parse(json);
        p.next = next;
        synchronized (cache) {
            cache.put(url, p);
            cachedAt.put(url, System.currentTimeMillis());
        }
        return p;
    }

    private static JSONObject get(Context c, String url) throws Exception {
        String key = BuildConfig.YOUTUBE_API_KEY;
        if (key.isEmpty()) {
            throw new ApiError("এই build-এ YouTube API key নেই");
        }
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(15000);
        h.setRequestProperty("X-Goog-Api-Key", key);
        // key Android অ্যাপে সীমাবদ্ধ থাকলে Google এই দুটো দেখে অ্যাপ চেনে
        h.setRequestProperty("X-Android-Package", c.getPackageName());
        h.setRequestProperty("X-Android-Cert", certSha1(c));
        try {
            int code = h.getResponseCode();
            String body = read(code == 200 ? h.getInputStream() : h.getErrorStream());
            if (code == 200) {
                return new JSONObject(body);
            }
            if (body.contains("quotaExceeded") || body.contains("rateLimitExceeded")) {
                throw new ApiError("আজকের YouTube খোঁজার সীমা শেষ। কাল আবার চালু হবে।");
            }
            if (body.contains("API_KEY_ANDROID_APP_BLOCKED") || body.contains("API_KEY_INVALID")
                    || body.contains("accessNotConfigured") || body.contains("SERVICE_DISABLED")
                    || code == 403) {
                throw new ApiError("YouTube এই API key গ্রহণ করছে না (" + reason(body, code) + ")");
            }
            throw new ApiError("YouTube সাড়া দেয়নি (" + reason(body, code) + ")");
        } finally {
            h.disconnect();
        }
    }

    private static String reason(String body, int code) {
        Matcher m = Pattern.compile("\"reason\"\\s*:\\s*\"([A-Za-z_]+)\"").matcher(body);
        String r = "" + code;
        while (m.find()) {
            r = m.group(1);
        }
        return r;
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) {
            return "";
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        byte[] b = new byte[8192];
        int n;
        while ((n = in.read(b)) > 0) {
            o.write(b, 0, n);
        }
        return o.toString("UTF-8");
    }

    @SuppressWarnings("deprecation")
    static String certSha1(Context c) {
        try {
            PackageInfo i = c.getPackageManager()
                    .getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES);
            StringBuilder s = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-1").digest(i.signatures[0].toByteArray())) {
                s.append(String.format("%02X", b));
            }
            return s.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static Page parse(JSONObject json) {
        Page p = new Page();
        JSONArray items = json.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            JSONObject sn = it.optJSONObject("snippet");
            if (sn == null) {
                continue;
            }
            JSONObject th = sn.optJSONObject("thumbnails");
            JSONObject med = th == null ? null : th.optJSONObject("medium");
            JSONObject cd = it.optJSONObject("contentDetails");
            JSONObject st = it.optJSONObject("statistics");
            String stats = "";
            if (st != null && st.has("viewCount")) {
                stats = Ui.count(st.optLong("viewCount")) + " ভিউ";
            }
            String ago = ago(sn.optString("publishedAt"));
            if (!ago.isEmpty()) {
                stats += (stats.isEmpty() ? "" : " · ") + ago;
            }
            p.tracks.add(new Track(it.optString("id"), plain(sn.optString("title")),
                    plain(sn.optString("channelTitle")).replace(" - Topic", ""),
                    med == null ? "" : med.optString("url"),
                    millis(cd == null ? "" : cd.optString("duration")), stats));
        }
        return p;
    }

    private static String plain(String s) {
        return s.indexOf('&') < 0 ? s : Html.fromHtml(s, Html.FROM_HTML_MODE_LEGACY).toString();
    }

    /** ISO সময় (PT1H2M3S) থেকে মিলিসেকেন্ড। */
    static long millis(String iso) {
        Matcher m = Pattern.compile("P(?:(\\d+)D)?T?(?:(\\d+)H)?(?:(\\d+)M)?(?:(\\d+)S)?").matcher(iso);
        if (!m.matches()) {
            return 0;
        }
        long[] f = {86400, 3600, 60, 1};
        long s = 0;
        for (int i = 0; i < 4; i++) {
            s += m.group(i + 1) == null ? 0 : Long.parseLong(m.group(i + 1)) * f[i];
        }
        return s * 1000;
    }

    private static String ago(String iso) {
        long then;
        try {
            java.text.SimpleDateFormat f =
                    new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US);
            f.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
            then = f.parse(iso).getTime();
        } catch (Exception e) {
            return "";
        }
        long d = (System.currentTimeMillis() - then) / 86400000L;
        if (d < 1) return "আজ";
        if (d < 30) return Ui.bn(d) + " দিন আগে";
        if (d < 365) return Ui.bn(d / 30) + " মাস আগে";
        return Ui.bn(d / 365) + " বছর আগে";
    }
}
