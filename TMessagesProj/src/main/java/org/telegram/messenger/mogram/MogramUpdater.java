// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.app.Activity;
import android.content.pm.PackageInfo;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

/**
 * Checks GitHub releases for TUHS-lab/mogram-android and installs APK via FileProvider.
 */
public final class MogramUpdater {
    private static final String RELEASES_API = "https://api.github.com/repos/TUHS-lab/mogram-android/releases/latest";

    private MogramUpdater() {
    }

    public static void check(BaseFragment fragment) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, LocaleController.getString(R.string.MogUpdateChecking)).show();
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                HttpURLConnection conn = (HttpURLConnection) new URL(RELEASES_API).openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(15_000);
                conn.setReadTimeout(15_000);
                conn.setRequestProperty("Accept", "application/vnd.github+json");
                conn.setRequestProperty("User-Agent", "Mogram-Android");
                int code = conn.getResponseCode();
                if (code != 200) {
                    conn.disconnect();
                    AndroidUtilities.runOnUIThread(() -> showInfo(fragment, LocaleController.getString(R.string.MogUpdateNoReleases)));
                    return;
                }
                byte[] bytes;
                try (InputStream in = conn.getInputStream()) {
                    bytes = readLimited(in, 256 * 1024);
                } finally {
                    conn.disconnect();
                }
                JSONObject obj = new JSONObject(new String(bytes, StandardCharsets.UTF_8));
                String tag = obj.optString("tag_name", "").trim();
                String notes = obj.optString("body", "").trim();
                String apkUrl = "";
                String apkName = "mogram-update.apk";
                JSONArray assets = obj.optJSONArray("assets");
                if (assets != null) {
                    for (int i = 0; i < assets.length(); i++) {
                        JSONObject a = assets.getJSONObject(i);
                        String name = a.optString("name", "");
                        if (name.endsWith(".apk")) {
                            apkUrl = a.optString("browser_download_url", "");
                            apkName = name;
                            break;
                        }
                    }
                }
                String currentVersion = currentVersionName();
                if (TextUtils.isEmpty(tag) || tag.equals(currentVersion) || ("v" + currentVersion).equals(tag) || tag.equals("v" + currentVersion)) {
                    AndroidUtilities.runOnUIThread(() -> showInfo(fragment, LocaleController.formatString(R.string.MogUpdateUpToDate, currentVersion)));
                    return;
                }
                final String finalApkUrl = apkUrl;
                final String finalApkName = apkName;
                AndroidUtilities.runOnUIThread(() -> promptInstall(fragment, tag, notes, finalApkUrl, finalApkName));
            } catch (Throwable e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> showInfo(fragment, LocaleController.getString(R.string.MogUpdateCheckFailed)));
            }
        });
    }

    private static String currentVersionName() {
        try {
            PackageInfo pi = ApplicationLoader.applicationContext.getPackageManager()
                .getPackageInfo(ApplicationLoader.applicationContext.getPackageName(), 0);
            return pi.versionName != null ? pi.versionName : "1.0";
        } catch (Throwable e) {
            return "1.0";
        }
    }

    private static void showInfo(BaseFragment fragment, String msg) {
        if (fragment.getParentActivity() == null) {
            return;
        }
        BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, msg).show();
    }

    private static void promptInstall(BaseFragment fragment, String tag, String notes, String apkUrl, String apkName) {
        Activity act = fragment.getParentActivity();
        if (act == null) {
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(act, fragment.getResourceProvider());
        b.setTitle(LocaleController.formatString(R.string.MogUpdateAvailable, tag));
        b.setMessage(TextUtils.isEmpty(notes) ? tag : notes);
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        if (!TextUtils.isEmpty(apkUrl)) {
            b.setPositiveButton(LocaleController.getString(R.string.MogUpdateDownload), (d, w) -> startDownload(fragment, apkUrl, apkName));
        }
        b.show();
    }

    private static void startDownload(BaseFragment fragment, String apkUrl, String apkName) {
        Activity act = fragment.getParentActivity();
        if (act == null) {
            return;
        }
        BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, LocaleController.getString(R.string.MogUpdateDownloading)).show();
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                File dir = new File(act.getCacheDir(), "updates");
                if (!dir.exists()) {
                    dir.mkdirs();
                }
                File outFile = new File(dir, apkName.replaceAll("[^A-Za-z0-9._-]", "_"));
                HttpURLConnection conn = (HttpURLConnection) new URL(apkUrl).openConnection();
                conn.setInstanceFollowRedirects(true);
                conn.setConnectTimeout(20_000);
                conn.setReadTimeout(60_000);
                conn.setRequestProperty("User-Agent", "Mogram-Android");
                try (InputStream in = new BufferedInputStream(conn.getInputStream());
                     FileOutputStream fos = new FileOutputStream(outFile)) {
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        fos.write(buf, 0, n);
                    }
                } finally {
                    conn.disconnect();
                }
                AndroidUtilities.runOnUIThread(() -> {
                    Activity cur = fragment.getParentActivity();
                    if (cur != null) {
                        AndroidUtilities.openForView(outFile, apkName, "application/vnd.android.package-archive", cur, fragment.getResourceProvider(), false);
                    }
                });
            } catch (Throwable e) {
                FileLog.e(e);
                AndroidUtilities.runOnUIThread(() -> showInfo(fragment, LocaleController.getString(R.string.MogUpdateCheckFailed)));
            }
        });
    }

    private static byte[] readLimited(InputStream in, int max) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int n;
        while ((n = in.read(buf)) >= 0) {
            total += n;
            if (total > max) {
                break;
            }
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }
}
