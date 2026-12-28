package com.sobuj.smartsur;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.IntentSender;

import com.google.android.gms.auth.GoogleAuthUtil;
import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.ApiException;
import com.google.android.gms.common.api.CommonStatusCodes;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Tasks;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Collections;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

/**
 * YouTube account-এ sign in। Google-এর নিজের পর্দায় হয়, অ্যাপ password পায় না।
 * শুধু পড়ার অনুমতি (youtube.readonly) নেওয়া হয়, আর token শুধু মেমরিতে থাকে।
 */
final class Account {

    static final int REQ = 21;
    private static final String SCOPE = "https://www.googleapis.com/auth/youtube.readonly";
    private static String token = "";
    private static long tokenAt = 0;
    private static String sha = "";

    interface Done { void result(String error); }   // null মানে সফল

    private Account() { }

    static boolean on(Context c) { return Store.flag(c, "yt_on", false); }

    private static AuthorizationRequest request() {
        return AuthorizationRequest.builder()
                .setRequestedScopes(Collections.singletonList(new Scope(SCOPE))).build();
    }

    static void signIn(Activity a, Done done) {
        sha = YouTube.certSha1(a).replaceAll("(..)(?!$)", "$1:");
        Identity.getAuthorizationClient(a).authorize(request())
                .addOnSuccessListener(a, r -> {
                    if (!r.hasResolution()) {
                        accept(a, r, done);
                        return;
                    }
                    try {
                        a.startIntentSenderForResult(r.getPendingIntent().getIntentSender(), REQ, null, 0, 0, 0);
                    } catch (IntentSender.SendIntentException e) {
                        done.result(L.s("Couldn't open the Google screen", "Google-এর পর্দা খোলা গেল না"));
                    }
                })
                .addOnFailureListener(a, e -> done.result(why(e)));
    }

    /** Google-এর পর্দা থেকে ফেরার পর। */
    static void returned(Activity a, Intent data, Done done) {
        try {
            accept(a, Identity.getAuthorizationClient(a).getAuthorizationResultFromIntent(data), done);
        } catch (ApiException e) {
            done.result(why(e));
        }
    }

    private static void accept(Context c, AuthorizationResult r, Done done) {
        if (r.getAccessToken() == null || !r.getGrantedScopes().contains(SCOPE)) {
            done.result(L.s("YouTube access wasn't allowed", "YouTube দেখার অনুমতি দেওয়া হয়নি"));
            return;
        }
        token = r.getAccessToken();
        tokenAt = System.currentTimeMillis();
        Store.setFlag(c, "yt_on", true);
        done.result(null);
    }

    private static String why(Exception e) {
        int code = e instanceof ApiException ? ((ApiException) e).getStatusCode() : -1;
        if (code == CommonStatusCodes.CANCELED) return L.s("Sign in was cancelled", "Sign in বাতিল হয়েছে");
        if (code == CommonStatusCodes.NETWORK_ERROR) return L.s("Check your internet connection and try again", "ইন্টারনেট সংযোগ দেখে আবার চেষ্টা করুন");
        if (code == CommonStatusCodes.DEVELOPER_ERROR || code == CommonStatusCodes.INTERNAL_ERROR) {
            return L.s("Google doesn't recognise this app (code ", "Google এই অ্যাপটা চিনতে পারছে না (code ") + code + L.s("). On the Clients page in Google Cloud, check the Android client's ", ")। Google Cloud-এর Clients পাতায় Android client-এর ")
                    + L.s("package and SHA-1. If you just created it, try again in 10-15 minutes.\n\nPackage: ", "package ও SHA-1 মিলিয়ে দেখুন। সবে বানালে ১০-১৫ মিনিট পর আবার চেষ্টা করুন।\n\nPackage: ")
                    + BuildConfig.APPLICATION_ID + "\nSHA-1: " + (sha.isEmpty() ? "unknown" : sha);
        }
        return L.s("Sign in failed (code ", "Sign in হয়নি (code ") + code + ")";
    }

    /** মূল থ্রেডের বাইরে: চলতি token, দরকারে নীরবে নতুন। */
    static synchronized String token(Context c) throws Exception {
        if (!token.isEmpty() && System.currentTimeMillis() - tokenAt < 45 * 60000L) return token;
        AuthorizationResult r;
        try {
            r = Tasks.await(Identity.getAuthorizationClient(c.getApplicationContext())
                    .authorize(request()), 20, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw new YouTube.ApiError(e.getCause() instanceof Exception ? why((Exception) e.getCause()) : L.s("Sign in failed", "Sign in হয়নি"));
        }
        if (r.hasResolution() || r.getAccessToken() == null) {
            throw new YouTube.ApiError(L.s("Your sign in has expired. Sign out, then sign in again.", "Sign in-এর মেয়াদ শেষ। Sign out করে আবার sign in করুন।"));
        }
        token = r.getAccessToken();
        tokenAt = System.currentTimeMillis();
        return token;
    }

    /** Google পুরোনো token না মানলে সেটা ফেলে দেওয়া। */
    static synchronized void expire(Context c) {
        String t = token;
        token = "";
        try {
            if (!t.isEmpty()) GoogleAuthUtil.clearToken(c.getApplicationContext(), t);
        } catch (Exception e) {
            // পরের বার নতুন token চাইলেই হবে
        }
    }

    /** অ্যাপ থেকে মুছে Google-এর কাছেও অনুমতি বাতিল। */
    static void signOut(Context c) {
        Context app = c.getApplicationContext();
        Store.setFlag(app, "yt_on", false);
        Store.setStr(app, "yt_name", "");
        Store.setStr(app, "yt_pic", "");
        new Thread(() -> {
            try {
                String t = token(app);
                HttpURLConnection h = (HttpURLConnection) new URL("https://oauth2.googleapis.com/revoke").openConnection();
                h.setConnectTimeout(10000);
                h.setReadTimeout(10000);
                h.setDoOutput(true);
                try (OutputStream o = h.getOutputStream()) {
                    o.write(("token=" + URLEncoder.encode(t, "UTF-8")).getBytes("UTF-8"));
                }
                h.getResponseCode();
                h.disconnect();
            } catch (Exception e) {
                // ইন্টারনেট না থাকলেও অ্যাপ থেকে sign out হয়ে গেছে
            }
            expire(app);
        }).start();
    }
}
