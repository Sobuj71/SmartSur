package com.sobuj.smartsur;


import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** আগে পছন্দে রাখা রেডিও স্টেশন চালালে radio-browser.info-কে গণনাটা জানানো। */
final class Radio {

    private static final String[] HOSTS = {"de1", "de2", "fi1", "at1", "nl1"};
    private static final String AGENT = "SmartSur/" + BuildConfig.VERSION_NAME;
    private static String host = "";

    private Radio() { }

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
