package app.mogram;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.LaunchActivity;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MogramUpdates {
    private static final String REPO = "TUHS-lab/mogram-android";
    private static final String RELEASES = "https://github.com/" + REPO + "/releases";
    private static final Pattern VERSION = Pattern.compile("(\\d{1,5})\\.(\\d{1,5})\\.(\\d{1,5})-mogram\\.(\\d{1,5})");
    private final SharedPreferences preferences;
    private boolean checking;
    private String pendingVersion;
    private Uri pendingDownload;

    MogramUpdates(Context context) {
        preferences = context.getSharedPreferences("mogram_updates", Context.MODE_PRIVATE);
    }

    void onResume() {
        if (BuildConfig.DEBUG || checking) return;
        if (pendingVersion != null) {
            showPending();
            return;
        }
        long now = System.currentTimeMillis();
        long next = preferences.getLong("check_after", 0);
        if (next > now && next - now <= TimeUnit.DAYS.toMillis(1)) return;
        checking = true;
        new Thread(() -> {
            JSONObject release = fetchLatest();
            AndroidUtilities.runOnUIThread(() -> applyLatest(release));
        }, "mogram-update-check").start();
    }

    private void applyLatest(JSONObject release) {
        checking = false;
        long interval = release == null ? TimeUnit.HOURS.toMillis(1) : TimeUnit.DAYS.toMillis(1);
        preferences.edit().putLong("check_after", System.currentTimeMillis() + interval).apply();
        if (release == null || release.optBoolean("draft") || release.optBoolean("prerelease")) return;
        String tag = release.optString("tag_name");
        if (!tag.startsWith("v")) return;
        String version = tag.substring(1);
        if (!isNewer(version, BuildConfig.VERSION_NAME)) return;
        JSONArray assets = release.optJSONArray("assets");
        if (assets == null) return;
        String name = choosePackage(version, assets);
        if (name == null) return;
        pendingVersion = version;
        pendingDownload = Uri.parse(RELEASES + "/download/" + tag + "/" + name);
        showPending();
    }

    private void showPending() {
        Activity activity = LaunchActivity.instance;
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || ApplicationLoader.mainInterfacePaused
                || SharedConfig.appLocked || SharedConfig.isWaitingForPasscodeEnter) return;
        Uri download = pendingDownload;
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(LocaleController.getString("MogramUpdateTitle", R.string.MogramUpdateTitle))
                .setMessage(LocaleController.formatString("MogramUpdateMessage", R.string.MogramUpdateMessage, pendingVersion))
                .setPositiveButton(LocaleController.getString("MogramUpdateDownload", R.string.MogramUpdateDownload), (d, which) -> {
                    try {
                        activity.startActivity(new Intent(Intent.ACTION_VIEW, download));
                    } catch (ActivityNotFoundException ignored) {
                    }
                })
                .setNegativeButton(LocaleController.getString("MogramUpdateLater", R.string.MogramUpdateLater), null)
                .show();
        if (dialog != null) {
            pendingVersion = null;
            pendingDownload = null;
        }
    }

    private static String choosePackage(String version, JSONArray assets) {
        String abi = Build.SUPPORTED_ABIS.length == 0 ? "" : Build.SUPPORTED_ABIS[0];
        String primary = Build.VERSION.SDK_INT < 24 || !("arm64-v8a".equals(abi) || "x86_64".equals(abi))
                ? "universal-android6plus"
                : "arm64-v8a".equals(abi) ? "arm64-v8a-android7plus" : "universal-android7plus";
        String[] choices = Build.VERSION.SDK_INT >= 24 && "arm64-v8a".equals(abi)
                ? new String[]{primary, "universal-android7plus", "universal-android6plus"}
                : new String[]{primary, "universal-android6plus"};
        for (String choice : choices) {
            String name = "Mogram-" + version + "-" + choice + ".apk";
            for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.optJSONObject(i);
                if (asset != null && name.equals(asset.optString("name"))) return name;
            }
        }
        return null;
    }

    private static boolean isNewer(String offered, String installed) {
        Matcher next = VERSION.matcher(offered), current = VERSION.matcher(installed);
        if (!next.matches() || !current.matches()) return false;
        for (int i = 1; i <= 4; i++) {
            int order = Integer.compare(Integer.parseInt(next.group(i)), Integer.parseInt(current.group(i)));
            if (order != 0) return order > 0;
        }
        return false;
    }

    private static JSONObject fetchLatest() {
        HttpURLConnection connection = null;
        try {
            connection = (HttpURLConnection) new URL("https://api.github.com/repos/" + REPO + "/releases/latest").openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("Accept", "application/vnd.github+json");
            connection.setRequestProperty("User-Agent", "Mogram-Android");
            if (connection.getResponseCode() != 200) return null;
            try (InputStream input = connection.getInputStream(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                for (int count; (count = input.read(buffer)) != -1; ) {
                    if (output.size() + count > 512 * 1024) return null;
                    output.write(buffer, 0, count);
                }
                return new JSONObject(new String(output.toByteArray(), StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }
}
