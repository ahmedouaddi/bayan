package com.ahmed.bayan;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.os.Build;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * The in-app updater, the same shape as the one in Basira: read a small manifest
 * from the release, compare version codes, download the APK, check its SHA-256,
 * then hand it to Android's own installer.
 */
public final class Updater {

    /** Served from the newest release of the public repository. */
    public static final String MANIFEST_URL =
            "https://github.com/ahmedouaddi/bayan/releases/latest/download/update.json";

    private static final int CONNECT_TIMEOUT_MS = 15000;
    private static final int READ_TIMEOUT_MS = 30000;

    /** What the manifest says about the newest release. */
    public static final class Info {
        public int versionCode;
        public String versionName = "";
        public String changelog = "";
        public String apkUrl = "";
        public String sha256 = "";
        public long size = 0;
    }

    public interface CheckCallback {
        void onChecked(Info info, String error);
    }

    public interface ProgressCallback {
        void onProgress(int percent, String phase);
    }

    public interface InstallCallback {
        void onInstalled(boolean started, String error);
    }

    private Updater() {}

    public static int installedVersionCode(Context context) {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return info.versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    public static String installedVersionName(Context context) {
        try {
            PackageInfo info = context.getPackageManager()
                    .getPackageInfo(context.getPackageName(), 0);
            return info.versionName == null ? "" : info.versionName;
        } catch (Throwable t) {
            return "";
        }
    }

    /** Reads the manifest on a background thread and hands the result to the callback. */
    public static void check(final Context context, final CheckCallback callback) {
        Thread thread = new Thread(new Runnable() {
            @Override public void run() {
                Info info = null;
                String error = null;
                HttpURLConnection connection = null;
                try {
                    connection = (HttpURLConnection) new URL(MANIFEST_URL).openConnection();
                    connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
                    connection.setReadTimeout(READ_TIMEOUT_MS);
                    connection.setInstanceFollowRedirects(true);
                    connection.setRequestProperty("Accept", "application/json");
                    int code = connection.getResponseCode();
                    if (code != HttpURLConnection.HTTP_OK) {
                        error = "HTTP " + code;
                    } else {
                        String body = readAll(connection.getInputStream());
                        info = parse(body);
                    }
                } catch (Throwable t) {
                    error = t.getClass().getSimpleName();
                } finally {
                    if (connection != null) connection.disconnect();
                }
                if (callback != null) callback.onChecked(info, error);
            }
        }, "bayan-update-check");
        thread.setDaemon(true);
        thread.start();
    }

    private static Info parse(String body) throws Exception {
        JSONObject json = new JSONObject(body);
        Info info = new Info();
        info.versionCode = json.optInt("versionCode", 0);
        info.versionName = json.optString("versionName", "");
        info.changelog = json.optString("changelog", "");
        JSONObject apk = json.optJSONObject("apk");
        if (apk != null) {
            info.apkUrl = apk.optString("url", "");
            info.sha256 = apk.optString("sha256", "");
            info.size = apk.optLong("size", 0);
        }
        if (info.versionCode <= 0 || info.apkUrl.length() == 0) {
            throw new IOException("manifest");
        }
        return info;
    }

    /** Downloads, verifies and hands the APK to the system installer. */
    public static void downloadAndInstall(final Context context, final Info info,
                                          final ProgressCallback progress,
                                          final InstallCallback callback) {
        final Context app = context.getApplicationContext();
        Thread thread = new Thread(new Runnable() {
            @Override public void run() {
                File file = new File(app.getCacheDir(), "bayan-update.apk");
                try {
                    if (progress != null) progress.onProgress(0, "download");
                    download(info, file, progress);
                    if (progress != null) progress.onProgress(100, "verify");
                    String actual = sha256(file);
                    if (info.sha256.length() > 0 && !info.sha256.equalsIgnoreCase(actual)) {
                        file.delete();
                        if (callback != null) callback.onInstalled(false, "checksum");
                        return;
                    }
                    install(app, file, callback);
                } catch (Throwable t) {
                    if (callback != null) callback.onInstalled(false, t.getClass().getSimpleName());
                }
            }
        }, "bayan-update-download");
        thread.setDaemon(true);
        thread.start();
    }

    private static void download(Info info, File target, ProgressCallback progress) throws IOException {
        HttpURLConnection connection = null;
        InputStream in = null;
        OutputStream out = null;
        try {
            connection = (HttpURLConnection) new URL(info.apkUrl).openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(true);
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);
            long total = connection.getContentLength();
            if (total <= 0) total = info.size;
            in = new BufferedInputStream(connection.getInputStream(), 16384);
            out = new FileOutputStream(target);
            byte[] buffer = new byte[16384];
            long done = 0;
            int read;
            int lastPercent = -1;
            while ((read = in.read(buffer)) > 0) {
                out.write(buffer, 0, read);
                done += read;
                if (total > 0 && progress != null) {
                    int percent = (int) (done * 100 / total);
                    if (percent != lastPercent) {
                        lastPercent = percent;
                        progress.onProgress(percent, "download");
                    }
                }
            }
            out.flush();
        } finally {
            if (out != null) try { out.close(); } catch (Throwable ignored) {}
            if (in != null) try { in.close(); } catch (Throwable ignored) {}
            if (connection != null) connection.disconnect();
        }
    }

    /** True when the user has allowed Bayan to install packages. */
    public static boolean canInstall(Context context) {
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                return context.getPackageManager().canRequestPackageInstalls();
            }
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    private static void install(Context context, File file, InstallCallback callback) {
        try {
            PackageInstaller installer = context.getPackageManager().getPackageInstaller();
            PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(
                    PackageInstaller.SessionParams.MODE_FULL_INSTALL);
            params.setAppPackageName(context.getPackageName());
            int sessionId = installer.createSession(params);
            PackageInstaller.Session session = installer.openSession(sessionId);
            try {
                OutputStream out = session.openWrite("base.apk", 0, file.length());
                FileInputStream in = new FileInputStream(file);
                try {
                    byte[] buffer = new byte[16384];
                    int read;
                    while ((read = in.read(buffer)) > 0) {
                        out.write(buffer, 0, read);
                    }
                    out.flush();
                    session.fsync(out);
                } finally {
                    try { in.close(); } catch (Throwable ignored) {}
                    try { out.close(); } catch (Throwable ignored) {}
                }
                Intent result = new Intent(context, InstallResultReceiver.class);
                result.putExtra(InstallResultReceiver.EXTRA_SESSION, sessionId);
                int flags = PendingIntent.FLAG_UPDATE_CURRENT;
                if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
                PendingIntent pending = PendingIntent.getBroadcast(
                        context, sessionId, result, flags);
                session.commit(pending.getIntentSender());
            } finally {
                try { session.close(); } catch (Throwable ignored) {}
            }
            if (callback != null) callback.onInstalled(true, null);
        } catch (Throwable t) {
            if (callback != null) callback.onInstalled(false, t.getClass().getSimpleName());
        }
    }

    private static String readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int read;
        try {
            while ((read = in.read(buffer)) > 0) out.write(buffer, 0, read);
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
        return new String(out.toByteArray(), "UTF-8");
    }

    public static String sha256(File file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        FileInputStream in = new FileInputStream(file);
        try {
            byte[] buffer = new byte[16384];
            int read;
            while ((read = in.read(buffer)) > 0) digest.update(buffer, 0, read);
        } finally {
            try { in.close(); } catch (Throwable ignored) {}
        }
        byte[] bytes = digest.digest();
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            String hex = Integer.toHexString(b & 0xFF);
            if (hex.length() == 1) sb.append('0');
            sb.append(hex);
        }
        return sb.toString();
    }
}
