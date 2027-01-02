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

    /** শিল্পী খোঁজা: প্রতিটায় {নাম, ছবির ঠিকানা, পাতার id}। */
    static List<String[]> searchArtists(String query) throws Exception {
        JSONObject client = new JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.20241127.01.00").put("hl", "en").put("gl", "BD");
        JSONObject payload = new JSONObject().put("context", new JSONObject().put("client", client))
                .put("query", query).put("params", "EgWKAQIgAWoKEAkQBRAKEAMQBA%3D%3D");
        HttpURLConnection conn = (HttpURLConnection) new URL(SEARCH_URL).openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
        conn.setRequestProperty("Origin", "https://music.youtube.com");
        conn.setDoOutput(true);
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }
        List<String[]> out = new ArrayList<>();
        if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) return out;
        StringBuilder b = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) b.append(line);
        } finally {
            conn.disconnect();
        }
        JSONArray sections = new JSONObject(b.toString()).getJSONObject("contents").getJSONObject("tabbedSearchResultsRenderer")
                .getJSONArray("tabs").getJSONObject(0).getJSONObject("tabRenderer").getJSONObject("content")
                .getJSONObject("sectionListRenderer").getJSONArray("contents");
        for (int i = 0; i < sections.length(); i++) {
            JSONObject shelf = sections.getJSONObject(i).optJSONObject("musicShelfRenderer");
            JSONArray items = shelf == null ? null : shelf.optJSONArray("contents");
            for (int j = 0; items != null && j < items.length(); j++) {
                JSONObject item = items.getJSONObject(j).optJSONObject("musicResponsiveListItemRenderer");
                if (item == null || item.optJSONArray("flexColumns") == null) continue;
                String name = extractText(item.getJSONArray("flexColumns").getJSONObject(0));
                JSONObject t = item.optJSONObject("thumbnail");
                String pic = "";
                if (t != null && t.optJSONObject("musicThumbnailRenderer") != null) {
                    JSONArray l = t.getJSONObject("musicThumbnailRenderer").getJSONObject("thumbnail").getJSONArray("thumbnails");
                    if (l.length() > 0) pic = l.getJSONObject(l.length() - 1).optString("url", "");
                }
                JSONObject nav = item.optJSONObject("navigationEndpoint");
                nav = nav == null ? null : nav.optJSONObject("browseEndpoint");
                if (!name.isEmpty()) out.add(new String[]{name, pic, nav == null ? "" : nav.optString("browseId")});
            }
        }
        return out;
    }

    /** "Fans might also like"-এর শিল্পীরা, প্রতিটায় {নাম, ছবির ঠিকানা}: আগে শিল্পীকে খুঁজে তাঁর পাতা আনা। */
    static List<String[]> relatedArtists(String name) throws Exception {
        List<String[]> found = searchArtists(name);
        List<String[]> out = new ArrayList<>();
        if (found.isEmpty() || found.get(0)[2].isEmpty()) return out;
        JSONObject client = new JSONObject().put("clientName", "WEB_REMIX").put("clientVersion", "1.20241127.01.00").put("hl", "en").put("gl", "BD");
        JSONObject payload = new JSONObject().put("context", new JSONObject().put("client", client)).put("browseId", found.get(0)[2]);
        HttpURLConnection conn = (HttpURLConnection) new URL("https://music.youtube.com/youtubei/v1/browse").openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json");
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36");
        conn.setRequestProperty("Origin", "https://music.youtube.com");
        conn.setDoOutput(true);
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(8000);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
        }
        if (conn.getResponseCode() != HttpURLConnection.HTTP_OK) return out;
        StringBuilder b = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) b.append(line);
        } finally {
            conn.disconnect();
        }
        artistCards(new JSONObject(b.toString()), out);
        return out;
    }

    /** পাতার ভেতরে যত শিল্পীর কার্ড আছে (ভাষা বা সাজানো বদলালেও চলে)। */
    private static void artistCards(Object node, List<String[]> out) {
        if (node instanceof JSONArray) {
            JSONArray a = (JSONArray) node;
            for (int i = 0; i < a.length(); i++) artistCards(a.opt(i), out);
            return;
        }
        if (!(node instanceof JSONObject)) return;
        JSONObject o = (JSONObject) node;
        JSONObject card = o.optJSONObject("musicTwoRowItemRenderer");
        if (card == null) {
            for (java.util.Iterator<String> i = o.keys(); i.hasNext(); ) artistCards(o.opt(i.next()), out);
            return;
        }
        if (!String.valueOf(card.optJSONObject("navigationEndpoint")).contains("MUSIC_PAGE_TYPE_ARTIST")) return;
        JSONObject title = card.optJSONObject("title");
        JSONArray runs = title == null ? null : title.optJSONArray("runs");
        String name = runs == null || runs.length() == 0 ? "" : runs.optJSONObject(0).optString("text");
        JSONObject t = card.optJSONObject("thumbnailRenderer");
        t = t == null ? null : t.optJSONObject("musicThumbnailRenderer");
        t = t == null ? null : t.optJSONObject("thumbnail");
        JSONArray l = t == null ? null : t.optJSONArray("thumbnails");
        String pic = l == null || l.length() == 0 ? "" : l.optJSONObject(l.length() - 1).optString("url");
        if (!name.isEmpty()) out.add(new String[]{name, pic});
    }

    /** শিল্পীর ছবির ঠিকানা; না পেলে খালি। */
    static String artistPhoto(String name) throws Exception {
        List<String[]> l = searchArtists(name);
        return l.isEmpty() ? "" : l.get(0)[1];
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
}
