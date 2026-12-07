package com.tftoverlay.app;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks the GitHub repository's latest release and installs a newer APK.
 * Releases are tagged "v1.N" and carry versionCode 100 + N (see app/build.gradle).
 */
final class Updater {

    static final String ACTION_INSTALL_STATUS = "com.tftoverlay.app.INSTALL_STATUS";

    static final class Release {
        final int versionCode;
        final String versionName;
        final String apkUrl;

        Release(int versionCode, String versionName, String apkUrl) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.apkUrl = apkUrl;
        }
    }

    interface Callback<T> {
        void done(T result, String error);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Updater() {}

    static boolean enabled() {
        return !BuildConfig.UPDATE_REPO.isEmpty();
    }

    /** Looks up the latest release; returns null when there is nothing newer. */
    static void check(Callback<Release> cb) {
        new Thread(() -> {
            try {
                HttpURLConnection c = open("https://api.github.com/repos/"
                        + BuildConfig.UPDATE_REPO + "/releases/latest");
                JSONObject rel = new JSONObject(readAll(c.getInputStream()));
                String tag = rel.getString("tag_name");
                Matcher m = Pattern.compile("^v1\\.(\\d+)$").matcher(tag);
                if (!m.find()) {
                    post(cb, null, null);
                    return;
                }
                int code = 100 + Integer.parseInt(m.group(1));
                String apk = null;
                JSONArray assets = rel.getJSONArray("assets");
                for (int i = 0; i < assets.length(); i++) {
                    JSONObject a = assets.getJSONObject(i);
                    if (a.getString("name").endsWith(".apk")) {
                        apk = a.getString("browser_download_url");
                        break;
                    }
                }
                if (apk == null || code <= BuildConfig.VERSION_CODE) {
                    post(cb, null, null);
                } else {
                    post(cb, new Release(code, tag.substring(1), apk), null);
                }
            } catch (Exception e) {
                post(cb, null, e.getMessage());
            }
        }).start();
    }

    /** True if Android lets this app install packages; otherwise opens the setting for it. */
    static boolean ensureInstallAllowed(Activity a) {
        if (a.getPackageManager().canRequestPackageInstalls()) return true;
        a.startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:" + a.getPackageName())));
        return false;
    }

    /** Downloads the APK straight into an install session; Android then asks the user to confirm. */
    static void install(Activity a, Release r, Callback<Void> cb) {
        new Thread(() -> {
            PackageInstaller pi = a.getPackageManager().getPackageInstaller();
            int sessionId = -1;
            try {
                PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                        PackageInstaller.SessionParams.MODE_FULL_INSTALL);
                params.setAppPackageName(a.getPackageName());
                if (Build.VERSION.SDK_INT >= 31) {
                    // Once this app has installed itself, Android lets later updates go
                    // through without its "update this app?" screen.
                    params.setRequireUserAction(
                            PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
                }
                sessionId = pi.createSession(params);
                try (PackageInstaller.Session s = pi.openSession(sessionId)) {
                    HttpURLConnection c = open(r.apkUrl);
                    long len = c.getContentLengthLong();
                    try (InputStream in = c.getInputStream();
                         OutputStream out = s.openWrite("app.apk", 0, len)) {
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        s.fsync(out);
                    }
                    Intent status = new Intent(a, MainActivity.class)
                            .setAction(ACTION_INSTALL_STATUS)
                            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    int flags = PendingIntent.FLAG_UPDATE_CURRENT
                            | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
                    s.commit(PendingIntent.getActivity(a, 3, status, flags).getIntentSender());
                }
                post(cb, null, null);
            } catch (Exception e) {
                if (sessionId != -1) {
                    try { pi.abandonSession(sessionId); } catch (Exception ignored) { }
                }
                post(cb, null, e.getMessage());
            }
        }).start();
    }

    private static HttpURLConnection open(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        // Headers must be set before getResponseCode() connects.
        c.setRequestProperty("User-Agent", "tft-overlay-updater");
        c.setRequestProperty("Accept", "application/vnd.github+json, application/octet-stream");
        if (c.getResponseCode() / 100 != 2) {
            throw new Exception("HTTP " + c.getResponseCode());
        }
        return c;
    }

    private static String readAll(InputStream in) throws Exception {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
        return bo.toString("UTF-8");
    }

    private static <T> void post(Callback<T> cb, T result, String error) {
        MAIN.post(() -> cb.done(result, error));
    }
}
