package com.sobuj.smartsur;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.text.Html;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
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
    private static final long HOUR = 60 * 60 * 1000L;

    /** YouTube-এর একটি পাবলিক প্লেলিস্ট। */
    static final class Playlist {
        final String id, title, channel, thumb;
        final int count;
        final boolean mine;   // নিজের account দিয়ে খুলতে হয়

        Playlist(String id, String title, String channel, String thumb, int count) {
            this(id, title, channel, thumb, count, false);
        }

        Playlist(String id, String title, String channel, String thumb, int count, boolean mine) {
            this.mine = mine;
            this.id = id;
            this.title = title;
            this.channel = channel;
            this.thumb = thumb;
            this.count = count;
        }

        String url() { return "https://www.youtube.com/playlist?list=" + id; }

        String json() {
            try {
                return new JSONObject().put("id", id).put("t", title).put("c", channel)
                        .put("i", thumb).put("n", count).put("m", mine).toString();
            } catch (org.json.JSONException e) {
                return "{}";
            }
        }

        static Playlist from(String j) {
            try {
                JSONObject o = new JSONObject(j);
                return new Playlist(o.getString("id"), o.optString("t"), o.optString("c"),
                        o.optString("i"), o.optInt("n"), o.optBoolean("m"));
            } catch (org.json.JSONException e) {
                return null;
            }
        }
    }

    private YouTube() { }

    static Page popular(Context c, String region, String token) throws Exception {
        if (token == null || token.isEmpty()) {
            try {
                List<YTMusicClient.Track> ytTracks = YTMusicClient.getPopularSongs(region);
                if (ytTracks != null && !ytTracks.isEmpty()) {
                    Page p = new Page();
                    for (YTMusicClient.Track t : ytTracks) {
                        p.tracks.add(new Track(t.videoId, t.title, t.artist, t.thumbnailUrl, 0, "YouTube Music"));
                    }
                    return p;
                }
            } catch (Exception ignored) {
                // Fallback to YouTube Data API below
            }
        }
        JSONObject j = cached(c, API + "videos?part=snippet,contentDetails,statistics&chart=mostPopular"
                + "&videoCategoryId=10&maxResults=25&regionCode=" + region + page(token), 3 * HOUR);
        Page p = parse(j);
        p.next = j.optString("nextPageToken", "");
        return p;
    }

    /** খোঁজা: YouTube-এর নিজের সার্চ, তার দেওয়া ক্রমে। একই খোঁজা তিন দিন ফোনে জমা থাকে (প্রতিটায় ১০০ unit লাগে)। */
    static Page search(Context c, String q, String token) throws Exception {
        String t = token == null ? "" : token, words = q.trim().replaceAll("\\s+", " ").toLowerCase(java.util.Locale.ROOT);
        String url = API + "search?part=id&type=video&videoEmbeddable=true&maxResults=50&regionCode=" + region(c) + "&q="
                + URLEncoder.encode(words, "UTF-8") + page(t);
        try {
            return videos(c, cached(c, url, 72 * HOUR), "id");
        } catch (ApiError e) {
            if (!t.isEmpty()) throw e;
            // আজকের সীমা শেষ বা key নেই: পুরোনো জমা ফল, নাহলে আগের বিকল্প পথ
            JSONObject old = stored(c, url, 25 * 24 * HOUR);
            if (old != null) return videos(c, old, "id");
            Page p = new Page();
            try {
                List<YTMusicClient.Track> l = YTMusicClient.searchSongs(q);
                for (int i = 0; l != null && i < l.size(); i++) {
                    YTMusicClient.Track x = l.get(i);
                    p.tracks.add(new Track(x.videoId, x.title, x.artist, x.thumbnailUrl, 0, "YouTube Music"));
                }
            } catch (Exception ignored) {
                // নিচে আসল কারণটাই জানানো হয়
            }
            if (p.tracks.isEmpty()) throw e;
            return p;
        }
    }

    /** যে দেশের ফল আসবে: SIM বা নেটওয়ার্কের দেশ, না জানলে বাংলাদেশ। */
    private static String region(Context c) {
        android.telephony.TelephonyManager m = (android.telephony.TelephonyManager) c.getSystemService(Context.TELEPHONY_SERVICE);
        String r = m == null ? "" : m.getNetworkCountryIso();
        if ((r == null || r.isEmpty()) && m != null) r = m.getSimCountryIso();
        return r != null && r.matches("[A-Za-z]{2}") ? r.toUpperCase(java.util.Locale.ROOT) : "BD";
    }

    static Page playlist(Context c, Playlist p, String token) throws Exception {
        String url = API + "playlistItems?part=contentDetails&maxResults=50&playlistId="
                + URLEncoder.encode(p.id, "UTF-8") + page(token);
        return videos(c, p.mine ? own(c, url) : cached(c, url, 12 * HOUR), "contentDetails");
    }

    // ---------- sign in করা account ----------

    /** নিজের account-এর তথ্য; ফোনে জমা রাখা হয় না। */
    private static JSONObject own(Context c, String url) throws Exception {
        try {
            return get(c, url, Account.token(c));
        } catch (Unauthorized e) {
            Account.expire(c);
            return get(c, url, Account.token(c));
        }
    }

    /** নাম ও ছবি। account-এ YouTube channel না থাকলে নাম খালি থাকে। */
    static void loadProfile(Context c) throws Exception {
        JSONArray it = own(c, API + "channels?part=snippet&mine=true").optJSONArray("items");
        if (it != null && it.length() > 0) {
            JSONObject sn = it.getJSONObject(0).getJSONObject("snippet");
            Store.setStr(c, "yt_name", plain(sn.optString("title")));
            Store.setStr(c, "yt_pic", thumb(sn));
        }
    }

    static List<Playlist> myPlaylists(Context c) throws Exception {
        List<Playlist> out = new ArrayList<>();
        JSONArray it = own(c, API + "playlists?part=snippet,contentDetails&mine=true&maxResults=50").optJSONArray("items");
        for (int i = 0; it != null && i < it.length(); i++) {
            JSONObject o = it.getJSONObject(i), sn = o.getJSONObject("snippet");
            out.add(new Playlist(o.getString("id"), plain(sn.optString("title")), L.s("My playlists", "আমার প্লেলিস্ট"), thumb(sn),
                    o.getJSONObject("contentDetails").optInt("itemCount"), true));
        }
        return out;
    }

    /** subscribe করা channel; প্রতিটির সব ভিডিও "UU…" নামের প্লেলিস্টে থাকে। */
    static List<Playlist> subscriptions(Context c) throws Exception {
        List<Playlist> out = new ArrayList<>();
        JSONArray it = own(c, API + "subscriptions?part=snippet&mine=true&order=relevance&maxResults=50").optJSONArray("items");
        for (int i = 0; it != null && i < it.length(); i++) {
            JSONObject sn = it.getJSONObject(i).getJSONObject("snippet");
            String id = sn.getJSONObject("resourceId").optString("channelId");
            if (id.startsWith("UC")) {
                out.add(new Playlist("UU" + id.substring(2), plain(sn.optString("title")), L.s("New videos", "নতুন ভিডিও"), thumb(sn), 0));
            }
        }
        return out;
    }

    /** search খরচে বেশি (১০০ unit), তাই ফল এক দিন ফোনে রাখা হয়। */
    static List<Playlist> playlists(Context c, String q) throws Exception {
        JSONObject found = cached(c, API + "search?part=id&type=playlist&maxResults=12&q="
                + URLEncoder.encode(q, "UTF-8"), 24 * HOUR);
        List<String> ids = ids(found, "id", "playlistId");
        List<Playlist> out = new ArrayList<>();
        if (ids.isEmpty()) {
            return out;
        }
        JSONArray items = cached(c, API + "playlists?part=snippet,contentDetails&maxResults=12&id="
                + String.join(",", ids), 24 * HOUR).optJSONArray("items");
        Map<String, Playlist> by = new HashMap<>();
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i), sn = it.getJSONObject("snippet");
            int n = it.getJSONObject("contentDetails").optInt("itemCount");
            if (n > 1) {
                by.put(it.getString("id"), new Playlist(it.getString("id"), plain(sn.optString("title")),
                        plain(sn.optString("channelTitle")), thumb(sn), n));
            }
        }
        for (String id : ids) {
            if (by.containsKey(id)) {
                out.add(by.get(id));
            }
        }
        return out;
    }

    static final class Info {
        long likes = -1, comments = -1;   // লুকানো বা বন্ধ থাকলে -1
        String channelId = "";
    }

    static final class Comment {
        String author = "", text = "", pic = "";
        int likes;
    }

    static Info info(Context c, String videoId) throws Exception {
        JSONArray it = cached(c, API + "videos?part=snippet,statistics&id=" + URLEncoder.encode(videoId, "UTF-8"), 12 * HOUR).optJSONArray("items");
        Info i = new Info();
        if (it == null || it.length() == 0) return i;
        JSONObject st = it.getJSONObject(0).optJSONObject("statistics");
        i.channelId = it.getJSONObject(0).getJSONObject("snippet").optString("channelId");
        if (st != null) {
            i.likes = st.optLong("likeCount", -1);
            i.comments = st.optLong("commentCount", -1);
        }
        return i;
    }

    static List<Comment> comments(Context c, String videoId) throws Exception {
        List<Comment> out = new ArrayList<>();
        JSONArray it;
        try {
            it = cached(c, API + "commentThreads?part=snippet&order=relevance&textFormat=plainText&maxResults=25&videoId="
                    + URLEncoder.encode(videoId, "UTF-8"), HOUR).optJSONArray("items");
        } catch (ApiError e) {
            if (String.valueOf(e.getMessage()).contains("commentsDisabled")) throw new ApiError(L.s("Comments are turned off for this video", "এই ভিডিওতে কমেন্ট বন্ধ"));
            throw e;
        }
        for (int i = 0; it != null && i < it.length(); i++) {
            JSONObject s = it.getJSONObject(i).getJSONObject("snippet").getJSONObject("topLevelComment").getJSONObject("snippet");
            Comment m = new Comment();
            m.author = s.optString("authorDisplayName");
            m.text = s.optString("textDisplay");
            m.pic = s.optString("authorProfileImageUrl");
            m.likes = s.optInt("likeCount");
            out.add(m);
        }
        return out;
    }

    private static String page(String token) {
        return token.isEmpty() ? "" : "&pageToken=" + token;
    }

    private static List<String> ids(JSONObject json, String part, String name) throws Exception {
        List<String> out = new ArrayList<>();
        JSONArray items = json.optJSONArray("items");
        for (int i = 0; items != null && i < items.length(); i++) {
            JSONObject o = items.getJSONObject(i).optJSONObject(part);
            if (o != null && o.has(name)) {
                out.add(o.getString(name));
            }
        }
        return out;
    }

    /** id-র তালিকা থেকে সময়, ভিউসহ পুরো তথ্য। */
    private static Page videos(Context c, JSONObject list, String part) throws Exception {
        List<String> ids = ids(list, part, "videoId");
        Page p = ids.isEmpty() ? new Page() : parse(cached(c,
                API + "videos?part=snippet,contentDetails,statistics&id=" + String.join(",", ids), 12 * HOUR));
        p.tracks.sort((x, y) -> ids.indexOf(x.videoId) - ids.indexOf(y.videoId));   // YouTube-এর দেওয়া ক্রমই থাকে
        p.next = list.optString("nextPageToken", "");
        return p;
    }

    /** ফোনের cache ফোল্ডারে উত্তর রাখা, যাতে দৈনিক সীমা কম খরচ হয়। */
    private static File box(Context c, String url) throws Exception {
        StringBuilder n = new StringBuilder("yt_");
        for (byte b : MessageDigest.getInstance("SHA-1").digest(url.getBytes("UTF-8"))) {
            n.append(String.format("%02x", b));
        }
        return new File(c.getCacheDir(), n.toString());
    }

    /** ফোনে জমা উত্তর; না থাকলে বা বেশি পুরোনো হলে null। */
    private static JSONObject stored(Context c, String url, long ttl) throws Exception {
        File f = box(c, url);
        if (!f.exists() || System.currentTimeMillis() - f.lastModified() >= ttl) return null;
        try (InputStream in = new FileInputStream(f)) {
            return new JSONObject(read(in));
        } catch (Exception e) {
            f.delete();
            return null;
        }
    }

    /** মেয়াদ পেরোনো জমা উত্তর মুছে ফেলা, যাতে জায়গা না জমে (YouTube-এর নিয়মেও ৩০ দিনের বেশি রাখা যায় না)। */
    static void tidy(Context c) {
        File[] l = c.getCacheDir().listFiles((d, n) -> n.startsWith("yt_"));
        long old = System.currentTimeMillis() - 26 * 24 * HOUR;
        for (int i = 0; l != null && i < l.length; i++) if (l[i].lastModified() < old) l[i].delete();
    }

    private static JSONObject cached(Context c, String url, long ttl) throws Exception {
        JSONObject had = stored(c, url, ttl);
        if (had != null) return had;
        File f = box(c, url);
        JSONObject j = get(c, url);
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(j.toString().getBytes("UTF-8"));
        } catch (IOException e) {
            f.delete();
        }
        return j;
    }

    private static String thumb(JSONObject sn) {
        JSONObject th = sn.optJSONObject("thumbnails");
        JSONObject m = th == null ? null : th.optJSONObject("medium");
        return m == null ? "" : m.optString("url");
    }

    private static final class Unauthorized extends IOException { }

    private static JSONObject get(Context c, String url) throws Exception { return get(c, url, null); }

    /** token থাকলে নিজের account দিয়ে, নাহলে API key দিয়ে। */
    private static JSONObject get(Context c, String url, String token) throws Exception {
        String key = BuildConfig.YOUTUBE_API_KEY;
        if (token == null && key.isEmpty()) {
            throw new ApiError(L.s("This build has no YouTube API key", "এই build-এ YouTube API key নেই"));
        }
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(10000);
        h.setReadTimeout(15000);
        if (token != null) {
            h.setRequestProperty("Authorization", "Bearer " + token);
        } else {
            h.setRequestProperty("X-Goog-Api-Key", key);
            // key Android অ্যাপে সীমাবদ্ধ থাকলে Google এই দুটো দেখে অ্যাপ চেনে
            h.setRequestProperty("X-Android-Package", c.getPackageName());
            h.setRequestProperty("X-Android-Cert", certSha1(c));
        }
        try {
            int code = h.getResponseCode();
            String body = read(code == 200 ? h.getInputStream() : h.getErrorStream());
            if (code == 200) {
                return new JSONObject(body);
            }
            if (token != null && code == 401) {
                throw new Unauthorized();
            }
            if (token != null && code == 404) {
                return new JSONObject();
            }
            if (token != null && code == 403 && !body.contains("quotaExceeded")) {
                throw new ApiError(L.s("YouTube didn't share this account's data (", "YouTube এই account-এর তথ্য দেয়নি (") + reason(body, code) + ")");
            }
            if (body.contains("quotaExceeded") || body.contains("rateLimitExceeded")) {
                throw new ApiError(L.s("Today's YouTube search limit is used up. It resets tomorrow.", "আজকের YouTube খোঁজার সীমা শেষ। কাল আবার চালু হবে।"));
            }
            if (body.contains("API_KEY_ANDROID_APP_BLOCKED") || body.contains("API_KEY_INVALID")
                    || body.contains("accessNotConfigured") || body.contains("SERVICE_DISABLED")
                    || code == 403) {
                throw new ApiError(L.s("YouTube isn't accepting this API key (", "YouTube এই API key গ্রহণ করছে না (") + reason(body, code) + ")");
            }
            throw new ApiError(L.s("YouTube didn't respond (", "YouTube সাড়া দেয়নি (") + reason(body, code) + ")");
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
            if (i.signatures == null || i.signatures.length == 0) return "";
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
            JSONObject cd = it.optJSONObject("contentDetails");
            JSONObject st = it.optJSONObject("statistics");
            String stats = "";
            if (st != null && st.has("viewCount")) {
                stats = Ui.count(st.optLong("viewCount")) + L.s(" views", " ভিউ");
            }
            String ago = ago(sn.optString("publishedAt"));
            if (!ago.isEmpty()) {
                stats += (stats.isEmpty() ? "" : " · ") + ago;
            }
            p.tracks.add(new Track(it.optString("id"), plain(sn.optString("title")),
                    plain(sn.optString("channelTitle")).replace(" - Topic", ""),
                    thumb(sn),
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
        if (d < 1) return L.s("today", "আজ");
        if (d < 30) return L.n(d, "day", " দিন") + L.s(" ago", " আগে");
        if (d < 365) return L.n(d / 30, "month", " মাস") + L.s(" ago", " আগে");
        return L.n(d / 365, "year", " বছর") + L.s(" ago", " আগে");
    }
}
