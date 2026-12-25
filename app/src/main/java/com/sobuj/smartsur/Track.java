package com.sobuj.smartsur;

import android.net.Uri;

/** একটি গান: ফোনের ফাইল অথবা YouTube ভিডিও। */
final class Track {
    final String title, artist, album, folder;
    final Uri uri;
    final long albumId, duration, added;
    final String videoId, thumb, stats;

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
        this.videoId = videoId;
        this.thumb = thumb;
        this.stats = stats;
    }

    boolean online() {
        return videoId != null;
    }

    /** পছন্দ, প্লেলিস্ট ও হিস্টরিতে গান চেনার চাবি। */
    String key() {
        return online() ? "yt:" + videoId : uri.toString();
    }
}
