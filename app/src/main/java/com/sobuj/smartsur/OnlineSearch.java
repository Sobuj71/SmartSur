package com.sobuj.smartsur;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;

/**
 * YouTube Data API v3 দিয়ে ভিডিও খোঁজা। শুধু তথ্য আনে, ভিডিও চালায় না।
 * চালানো হয় YouTube-এর নিজের অ্যাপ/ওয়েবে।
 */
final class OnlineSearch {

    static final class Item {
        final String videoId, title, channel, thumb;

        Item(String videoId, String title, String channel, String thumb) {
            this.videoId = videoId;
            this.title = title;
            this.channel = channel;
            this.thumb = thumb;
        }
    }

    private OnlineSearch() { }

    /** নেটওয়ার্ক কল: মূল থ্রেডে চালানো যাবে না। */
    static List<Item> search(String q, String apiKey) throws Exception {
        String url = "https://www.googleapis.com/youtube/v3/search"
                + "?part=snippet&type=video&maxResults=20"
                + "&q=" + URLEncoder.encode(q, "UTF-8")
                + "&key=" + URLEncoder.encode(apiKey, "UTF-8");
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        try {
            int code = c.getResponseCode();
            if (code != 200) {
                throw new IOException("YouTube HTTP " + code);
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), "UTF-8"))) {
                String line;
                while ((line = r.readLine()) != null) {
                    sb.append(line);
                }
            }
            return parse(sb.toString());
        } finally {
            c.disconnect();
        }
    }

    private static List<Item> parse(String json) throws Exception {
        List<Item> out = new ArrayList<>();
        JSONArray items = new JSONObject(json).optJSONArray("items");
        if (items == null) {
            return out;
        }
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.getJSONObject(i);
            JSONObject id = it.optJSONObject("id");
            JSONObject sn = it.optJSONObject("snippet");
            if (id == null || sn == null) {
                continue;
            }
            String vid = id.optString("videoId", "");
            if (vid.isEmpty()) {
                continue;
            }
            String thumb = "";
            JSONObject th = sn.optJSONObject("thumbnails");
            if (th != null) {
                JSONObject d = th.optJSONObject("medium");
                if (d == null) {
                    d = th.optJSONObject("default");
                }
                if (d != null) {
                    thumb = d.optString("url", "");
                }
            }
            out.add(new Item(vid, unescape(sn.optString("title")),
                    unescape(sn.optString("channelTitle")), thumb));
        }
        return out;
    }

    private static String unescape(String s) {
        return s.replace("&amp;", "&").replace("&quot;", "\"")
                .replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">");
    }
}
