package com.sobuj.smartsur;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** খোলা ইন্টারনেট রেডিও। তালিকা আসে radio-browser.info থেকে (সবার জন্য উন্মুক্ত)। */
final class Radio {

    private static final String[] HOSTS = {"de1", "de2", "fi1", "at1", "nl1"};
    private static final String AGENT = "SmartSur/" + BuildConfig.VERSION_NAME;
    private static final Map<String, YouTube.Page> cache = new HashMap<>();
    private static String host = "";

    private Radio() { }

    /** filter যেমন "countrycode=BD" বা "language=hindi"। শুধু চালু ও নিরাপদ (https) স্টেশন। */
    /** টেনে রিফ্রেশ করলে জমানো তালিকা ফেলে আবার আনা। */
    static void forget(String filter) {
        synchronized (cache) {
            cache.remove(L.bn + filter);
        }
    }

    static YouTube.Page stations(String filter) throws Exception {
        synchronized (cache) {
            YouTube.Page hit = cache.get(L.bn + filter);
            if (hit != null) return hit;
        }
        JSONArray a = new JSONArray(get("/json/stations/search?" + filter
                + "&hidebroken=true&is_https=true&order=clickcount&reverse=true&limit=80"));
        YouTube.Page p = new YouTube.Page();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            String url = o.optString("url_resolved"), name = o.optString("name").trim();
            if (!url.startsWith("https://") || name.isEmpty() || !seen.add(name.toLowerCase())) continue;
            String pic = o.optString("favicon");
            int kb = o.optInt("bitrate");
            p.tracks.add(Track.radio(o.optString("stationuuid"), name, country(o.optString("countrycode")),
                    url, pic.startsWith("https://") ? pic : "", kb > 0 ? kb + " kbps" : ""));
        }
        synchronized (cache) {
            cache.put(L.bn + filter, p);
        }
        return p;
    }

    private static String country(String code) {
        return code.length() == 2 ? new Locale("", code).getDisplayCountry(new Locale(L.bn ? "bn" : "en")) : "";
    }

    /** তালিকা চালানো স্বেচ্ছাসেবকদের অনুরোধ: কোন স্টেশন শোনা হলো সেটার গণনা। */
    static void clicked(Track t) {
        new Thread(() -> {
            try {
                get("/json/url/" + t.key().substring(6));
            } catch (Exception e) {
                // গণনা না হলেও গান চলে
            }
        }).start();
    }

    private static String get(String path) throws Exception {
        if (!host.isEmpty()) {
            try {
                return fetch(host, path);
            } catch (IOException e) {
                host = "";
            }
        }
        IOException last = null;
        for (String h : HOSTS) {
            try {
                String r = fetch(h, path);
                host = h;
                return r;
            } catch (IOException e) {
                last = e;
            }
        }
        throw last;
    }

    private static String fetch(String h, String path) throws IOException {
        HttpURLConnection c = (HttpURLConnection)
                new URL("https://" + h + ".api.radio-browser.info" + path).openConnection();
        c.setConnectTimeout(6000);
        c.setReadTimeout(12000);
        c.setRequestProperty("User-Agent", AGENT);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            return o.toString("UTF-8");
        } finally {
            c.disconnect();
        }
    }
}
