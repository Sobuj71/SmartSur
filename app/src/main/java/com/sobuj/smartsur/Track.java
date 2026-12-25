package com.sobuj.smartsur;

import android.net.Uri;

/** ফোনে থাকা একটি গানের তথ্য। */
final class Track {
    final String title;
    final String artist;
    final Uri uri;
    final long albumId;

    Track(String title, String artist, Uri uri, long albumId) {
        this.title = title;
        this.artist = artist;
        this.uri = uri;
        this.albumId = albumId;
    }

    /** পছন্দ, প্লেলিস্ট ও হিস্টরিতে গান চেনার চাবি। */
    String key() {
        return uri.toString();
    }
}
