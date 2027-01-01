package com.sobuj.smartsur;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class YTMusicClient {

    private static final String SEARCH_URL = "https://music.youtube.com/youtubei/v1/search";
    private static final String SONGS_FILTER_PARAM = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D";

    public static class Track {
        public final String videoId;
        public final String title;
        public final String artist;
        public final String thumbnailUrl;

        public Track(String videoId, String title, String artist, String thumbnailUrl) {
            this.videoId = videoId;
            this.title = title;
            this.artist = artist;
            this.thumbnailUrl = thumbnailUrl;
        }
    }

    public static List<Track> searchSongs(String query) throws Exception {
        List<Track> results = new ArrayList<>();

        JSONObject client = new JSONObject()
                .put("clientName", "WEB_REMIX")
                .put("clientVersion", "1.20241127.01.00")
                .put("hl", "en")
                .put("gl", "BD");

        JSONObject context = new JSONObject().put("client", client);

        JSONObject payload = new JSONObject()
                .put("context", context)
                .put("query", query)
                .put("params", SONGS_FILTER_PARAM);

        URL url = new URL(SEARCH_URL);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
        conn.setRequestProperty("Origin", "https://music.youtube.com");
        conn.setRequestProperty("Referer", "https://music.youtube.com/");
        conn.setDoOutput(true);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(10000);

        try (OutputStream os = conn.getOutputStream()) {
            byte[] input = payload.toString().getBytes(StandardCharsets.UTF_8);
            os.write(input, 0, input.length);
        }

        int code = conn.getResponseCode();
        if (code != HttpURLConnection.HTTP_OK) {
            throw new RuntimeException("YouTube Music API returned HTTP " + code);
        }

        StringBuilder response = new StringBuilder();
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                response.append(line);
            }
        } finally {
            conn.disconnect();
        }

        JSONObject root = new JSONObject(response.toString());
        parseTracks(root, results);
        return results;
    }

    private static void parseTracks(JSONObject root, List<Track> results) {
        try {
            JSONArray tabs = root.getJSONObject("contents")
                    .getJSONObject("tabbedSearchResultsRenderer")
                    .getJSONArray("tabs");

            JSONArray sections = tabs.getJSONObject(0)
                    .getJSONObject("tabRenderer")
                    .getJSONObject("content")
                    .getJSONObject("sectionListRenderer")
                    .getJSONArray("contents");

            for (int i = 0; i < sections.length(); i++) {
                JSONObject section = sections.getJSONObject(i);
                if (!section.has("musicShelfRenderer")) continue;

                JSONArray items = section.getJSONObject("musicShelfRenderer")
                        .getJSONArray("contents");

                for (int j = 0; j < items.length(); j++) {
                    JSONObject item = items.getJSONObject(j)
                            .optJSONObject("musicResponsiveListItemRenderer");
                    if (item == null) continue;

                    String videoId = "";
                    JSONObject playlistItemData = item.optJSONObject("playlistItemData");
                    if (playlistItemData != null) {
                        videoId = playlistItemData.optString("videoId", "");
                    }
                    if (videoId.isEmpty()) continue;

                    JSONArray flexColumns = item.optJSONArray("flexColumns");
                    String title = "Unknown Title";
                    String artist = "Unknown Artist";

                    if (flexColumns != null && flexColumns.length() > 0) {
                        title = extractText(flexColumns.getJSONObject(0));
                    }
                    if (flexColumns != null && flexColumns.length() > 1) {
                        artist = extractText(flexColumns.getJSONObject(1));
                    }

                    String thumbnailUrl = "";
                    JSONObject thumbObj = item.optJSONObject("thumbnail");
                    if (thumbObj != null) {
                        JSONArray thumbs = thumbObj.getJSONObject("musicThumbnailRenderer")
                                .getJSONObject("thumbnail")
                                .getJSONArray("thumbnails");
                        if (thumbs.length() > 0) {
                            thumbnailUrl = thumbs.getJSONObject(thumbs.length() - 1)
                                    .optString("url", "");
                        }
                    }

                    results.add(new Track(videoId, title, artist, thumbnailUrl));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static String extractText(JSONObject flexColumn) {
        try {
            JSONArray runs = flexColumn
                    .getJSONObject("musicResponsiveListItemFlexColumnRenderer")
                    .getJSONObject("text")
                    .getJSONArray("runs");
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < runs.length(); i++) {
                sb.append(runs.getJSONObject(i).optString("text", ""));
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    public static List<Track> getPopularSongs(String region) throws Exception {
        String[] queries;
        if ("BD".equalsIgnoreCase(region)) {
            queries = new String[]{
                "Top Songs Bangladesh 2026",
                "Bangla Trending Songs 2026",
                "Coke Studio Bangla",
                "Bangla Romantic Songs",
                "Bangla Band Songs",
                "Bangla Folk Songs",
                "New Bangla Song 2026",
                "Habib Wahid Hits",
                "Tahsan Songs",
                "James Nagar Baul Hits",
                "Artcell Warfaze Hits",
                "Minar Rahman Songs",
                "Bangla LoFi Songs",
                "Bangla Movie Songs 2026",
                "Kolkata Bangla Hits 2026"
            };
        } else if ("IN".equalsIgnoreCase(region)) {
            queries = new String[]{
                "Top Songs India 2026",
                "Hindi Trending Songs 2026",
                "Latest Bollywood Hits",
                "Arijit Singh Hits",
                "Hindi Romantic Songs",
                "Punjabi Top Songs 2026",
                "Indian Indie Hits",
                "Atif Aslam Hits",
                "Shreya Ghoshal Songs",
                "Hindi LoFi Songs",
                "AP Dhillon Diljit Hits",
                "90s Bollywood Evergreen",
                "Hindi Party Songs 2026",
                "Darshan Raval Jubin Nautiyal",
                "Tamil Telugu Top Hits 2026"
            };
        } else if ("PK".equalsIgnoreCase(region)) {
            queries = new String[]{
                "Top Songs Pakistan 2026",
                "Pakistani Trending Songs 2026",
                "Coke Studio Pakistan",
                "Atif Aslam Hits",
                "Rahat Fateh Ali Khan Hits",
                "Ali Zafar Hits",
                "Pakistani Drama OST Hits",
                "Asim Azhar Young Stunners",
                "Kaifi Khalil Songs",
                "Shae Gill Pasoori Hits",
                "Nusrat Fateh Ali Khan Qawwali",
                "Punjabi Pakistan Hits 2026",
                "Urdu Romantic Songs",
                "Pakistani Indie Acoustic",
                "New Pakistani Song 2026"
            };
        } else {
            queries = new String[]{
                "Top Hits 2026",
                "Global Top Songs 2026",
                "Trending Music 2026",
                "Pop Hits 2026",
                "English Romantic Songs",
                "Hip Hop Hits 2026",
                "Billboard Hot 100",
                "The Weeknd Hits",
                "Ed Sheeran Taylor Swift Hits",
                "Justin Bieber Dua Lipa Hits",
                "Chill Pop Vibes",
                "EDM Dance Hits 2026",
                "R&B Soul Hits 2026",
                "Rock Classics Hits",
                "K-Pop Top Hits 2026"
            };
        }

        java.util.concurrent.ExecutorService pool = java.util.concurrent.Executors.newFixedThreadPool(6);
        List<java.util.concurrent.Future<List<Track>>> futures = new java.util.ArrayList<>();
        for (String q : queries) {
            futures.add(pool.submit(() -> {
                try {
                    return searchSongs(q);
                } catch (Exception e) {
                    return new java.util.ArrayList<Track>();
                }
            }));
        }

        List<Track> combined = new java.util.ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (java.util.concurrent.Future<List<Track>> f : futures) {
            try {
                List<Track> list = f.get();
                if (list != null) {
                    for (Track t : list) {
                        if (t.videoId != null && seen.add(t.videoId)) {
                            combined.add(t);
                        }
                    }
                }
            } catch (Exception ignored) {}
        }
        pool.shutdown();
        return combined;
    }

    public static List<String> getSearchSuggestions(String query) {
        List<String> suggestions = new java.util.ArrayList<>();
        if (query == null || query.trim().isEmpty()) return suggestions;
        try {
            java.net.URL url = new java.net.URL("https://music.youtube.com/youtubei/v1/music/get_search_suggestions");
            java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            conn.setConnectTimeout(4000);
            conn.setReadTimeout(4000);
            conn.setDoOutput(true);

            JSONObject client = new JSONObject();
            client.put("clientName", "WEB_REMIX");
            client.put("clientVersion", "1.20240101.01.00");
            JSONObject context = new JSONObject();
            context.put("client", client);
            JSONObject body = new JSONObject();
            body.put("context", context);
            body.put("input", query.trim());

            try (java.io.OutputStream os = conn.getOutputStream()) {
                os.write(body.toString().getBytes("UTF-8"));
            }

            if (conn.getResponseCode() == 200) {
                java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream(), "UTF-8"));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();

                JSONObject root = new JSONObject(sb.toString());
                org.json.JSONArray contents = root.optJSONArray("contents");
                if (contents != null) {
                    for (int i = 0; i < contents.length(); i++) {
                        JSONObject section = contents.optJSONObject(i).optJSONObject("searchSuggestionsSectionRenderer");
                        if (section == null) continue;
                        org.json.JSONArray items = section.optJSONArray("contents");
                        if (items == null) continue;
                        for (int j = 0; j < items.length(); j++) {
                            JSONObject srr = items.optJSONObject(j).optJSONObject("searchSuggestionRenderer");
                            if (srr == null) continue;
                            JSONObject nav = srr.optJSONObject("navigationEndpoint");
                            if (nav != null && nav.has("searchEndpoint")) {
                                String qText = nav.getJSONObject("searchEndpoint").optString("query", "");
                                if (!qText.isEmpty() && !suggestions.contains(qText)) {
                                    suggestions.add(qText);
                                }
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return suggestions;
    }

    public static List<Track> getRelatedSongs(String videoId) {
        List<Track> results = new ArrayList<>();
        try {
            java.net.URL url = new java.net.URL("https://music.youtube.com/youtubei/v1/next");
            java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("User-Agent", "Mozilla/5.0");
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(10000);
            conn.setDoOutput(true);

            String body = "{\"context\":{\"client\":{\"clientName\":\"WEB_REMIX\",\"clientVersion\":\"1.20240101.01.00\"}},\"playlistId\":\"RDAMVM" + videoId + "\",\"videoId\":\"" + videoId + "\"}";
            try (java.io.OutputStream os = conn.getOutputStream()) {
                os.write(body.getBytes("UTF-8"));
            }

            java.io.BufferedReader br = new java.io.BufferedReader(new java.io.InputStreamReader(conn.getInputStream(), "UTF-8"));
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = br.readLine()) != null) sb.append(line);
            br.close();

            JSONObject root = new JSONObject(sb.toString());
            org.json.JSONArray contents = root.optJSONObject("contents")
                    .optJSONObject("singleColumnMusicWatchNextResultsRenderer")
                    .optJSONObject("tabbedRenderer")
                    .optJSONObject("watchNextTabbedResultsRenderer")
                    .optJSONArray("tabs")
                    .optJSONObject(0)
                    .optJSONObject("tabRenderer")
                    .optJSONObject("content")
                    .optJSONObject("musicQueueRenderer")
                    .optJSONObject("content")
                    .optJSONObject("playlistPanelRenderer")
                    .optJSONArray("contents");

            if (contents != null) {
                for (int i = 0; i < contents.length(); i++) {
                    JSONObject item = contents.optJSONObject(i);
                    if (item == null) continue;
                    JSONObject r = item.optJSONObject("playlistPanelVideoRenderer");
                    if (r == null) continue;
                    String vid = r.optString("videoId", "");
                    if (vid.isEmpty() || vid.equals(videoId)) continue;
                    String title = "";
                    org.json.JSONObject tObj = r.optJSONObject("title");
                    if (tObj != null && tObj.optJSONArray("runs") != null && tObj.optJSONArray("runs").length() > 0) {
                        title = tObj.optJSONArray("runs").optJSONObject(0).optString("text", "");
                    }
                    String artist = "";
                    org.json.JSONObject aObj = r.optJSONObject("longBylineText");
                    if (aObj != null && aObj.optJSONArray("runs") != null && aObj.optJSONArray("runs").length() > 0) {
                        artist = aObj.optJSONArray("runs").optJSONObject(0).optString("text", "");
                    }
                    String thumb = "";
                    org.json.JSONObject thObj = r.optJSONObject("thumbnail");
                    if (thObj != null && thObj.optJSONArray("thumbnails") != null && thObj.optJSONArray("thumbnails").length() > 0) {
                        org.json.JSONArray arr = thObj.optJSONArray("thumbnails");
                        thumb = arr.optJSONObject(arr.length() - 1).optString("url", "");
                    }
                    if (!title.isEmpty()) results.add(new Track(vid, title, artist, thumb));
                }
            }
        } catch (Exception ignored) {}
        return results;
    }

    public static String getStreamUrl(String videoId) {
        if (videoId == null || videoId.isEmpty()) return null;
        String[][] clients = new String[][]{
            {"ANDROID_VR", "1.60.19", "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"},
            {"ANDROID", "19.09.37", "com.google.android.youtube/19.09.37 (Linux; U; Android 11) gzip"},
            {"IOS", "19.09.3", "com.google.ios.youtube/19.09.3 (iPhone16,2; U; CPU iOS 17_5_1 like Mac OS X)"}
        };
        for (String[] c : clients) {
            try {
                java.net.URL url = new java.net.URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false");
                java.net.HttpURLConnection conn = (java.net.HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(10000);
                conn.setReadTimeout(10000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("User-Agent", c[2]);

                org.json.JSONObject client = new org.json.JSONObject();
                client.put("clientName", c[0]);
                client.put("clientVersion", c[1]);
                client.put("hl", "en");
                client.put("gl", "US");

                org.json.JSONObject context = new org.json.JSONObject();
                context.put("client", client);

                org.json.JSONObject body = new org.json.JSONObject();
                body.put("context", context);
                body.put("videoId", videoId);
                body.put("contentCheckOk", true);
                body.put("racyCheckOk", true);

                try (java.io.OutputStream os = conn.getOutputStream()) {
                    os.write(body.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
                }

                if (conn.getResponseCode() != 200) continue;

                java.io.BufferedReader br = new java.io.BufferedReader(
                    new java.io.InputStreamReader(conn.getInputStream(), java.nio.charset.StandardCharsets.UTF_8));
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
                br.close();

                org.json.JSONObject root = new org.json.JSONObject(sb.toString());
                org.json.JSONObject sd = root.optJSONObject("streamingData");
                if (sd == null) continue;

                org.json.JSONArray adaptive = sd.optJSONArray("adaptiveFormats");
                String bestUrl = null;
                int bestBitrate = -1;
                if (adaptive != null) {
                    for (int i = 0; i < adaptive.length(); i++) {
                        org.json.JSONObject f = adaptive.optJSONObject(i);
                        if (f == null) continue;
                        String mime = f.optString("mimeType", "");
                        String u = f.optString("url", "");
                        if (mime.startsWith("audio/") && !u.isEmpty()) {
                            int brate = f.optInt("bitrate", 0);
                            if (mime.contains("mp4a")) brate += 50000;
                            if (brate > bestBitrate) {
                                bestBitrate = brate;
                                bestUrl = u;
                            }
                        }
                    }
                }
                if (bestUrl != null) return bestUrl;

                org.json.JSONArray formats = sd.optJSONArray("formats");
                if (formats != null) {
                    for (int i = 0; i < formats.length(); i++) {
                        org.json.JSONObject f = formats.optJSONObject(i);
                        if (f == null) continue;
                        String u = f.optString("url", "");
                        if (!u.isEmpty()) return u;
                    }
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }
}
