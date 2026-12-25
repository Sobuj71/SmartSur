package com.sobuj.smartsur;

import android.net.Uri;

/** ফোনে থাকা একটি গানের তথ্য। */
final class Track {
    final String title;
    final String artist;
    final Uri uri;

    Track(String title, String artist, Uri uri) {
        this.title = title;
        this.artist = artist;
        this.uri = uri;
    }
}
