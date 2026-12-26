package com.sobuj.smartsur;

import android.net.Uri;

/** একটি গান: ফোনের ফাইল অথবা YouTube ভিডিও। */
final class Track {
    final String title, artist, album, folder;
    final Uri uri;
    final long albumId, duration, added;
    final String videoId, thumb, stats;
    private final String station;   // রেডিও হলে তার id

    /** ফোনের গান। */
    Track(String title, String artist, String album, String folder, Uri uri,
          long albumId, long duration, long added) {
        this.title = title;
        this.artist = artist;
        this.album = album;
        this.folder = folder;
        this.uri = uri;
        this.albumId = albumId;
        this.duration = duration;
        this.added = added;
        this.station = null;
        this.videoId = null;
        this.thumb = null;
        this.stats = "";
    }

    /** YouTube ভিডিও। */
    Track(String videoId, String title, String channel, String thumb, long duration, String stats) {
        this.title = title;
        this.artist = channel;
        this.album = "";
        this.folder = "";
        this.uri = Uri.parse("https://www.youtube.com/watch?v=" + videoId);
        this.albumId = 0;
        this.duration = duration;
        this.added = 0;
        this.station = null;
        this.videoId = videoId;
        this.thumb = thumb;
        this.stats = stats;
    }

    private Track(String station, String title, String country, Uri uri, String thumb, String stats) {
        this.title = title;
        this.artist = country;
        this.album = "";
        this.folder = "";
        this.uri = uri;
        this.albumId = 0;
        this.duration = 0;
        this.added = 0;
        this.videoId = null;
        this.station = station;
        this.thumb = thumb;
        this.stats = stats;
    }

    /** ইন্টারনেট রেডিও স্টেশন। */
    static Track radio(String id, String name, String country, String url, String thumb, String stats) {
        return new Track(id, name, country, Uri.parse(url), thumb, stats);
    }

    boolean radio() {
        return station != null;
    }

    boolean sameKind(Track t) {
        return online() == t.online() && radio() == t.radio();
    }

    /** তালিকার ছোট লেখা: সময় বা লাইভ, সাথে শিল্পী। */
    String line() {
        if (radio()) {
            return L.s("Live", "লাইভ") + (artist.isEmpty() ? "" : " · " + artist) + (stats.isEmpty() ? "" : " · " + stats);
        }
        return Ui.time(duration) + " · " + artist;
    }

    boolean online() {
        return videoId != null;
    }

    /** পছন্দ, প্লেলিস্ট ও হিস্টরিতে গান চেনার চাবি। */
    String key() {
        return radio() ? "radio:" + station : online() ? "yt:" + videoId : uri.toString();
    }
}
