// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessageObject;
import org.telegram.tgnet.TLRPC;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * HTTPS client for Saveinator API matching Desktop mogram_saveinator.cpp.
 */
public final class SaveinatorClient {
    private static final String API_URL = "https://saveinator-hooks.xdshka.party";
    private static final String API_KEY = "SmPzzuTM6en_vn7AtgUKcLvB_ObB7QqafyGuBGuxl1E";
    private static final String USER_AGENT = "Saveinator-Mogram/1.0";
    private static final int MAX_FILES = 10;
    private static final int TIMEOUT_MS = 300_000;
    private static final long MAX_FILE_SIZE = 512L * 1024L * 1024L;

    public static final String[] MEDIA_VALUES = {"auto", "video", "audio", "photos", "article"};
    public static final int[] HEIGHT_VALUES = {0, 1080, 720, 480, 360};

    private static final String[] KNOWN_HOSTS = {
        "youtube.com", "youtu.be", "tiktok.com", "x.com", "twitter.com",
        "instagram.com", "instagr.am", "reddit.com", "redd.it", "pin.it",
        "spotify.com", "soundcloud.com", "vk.com", "vk.ru", "vkontakte.ru",
        "twitch.tv"
    };

    private static final Map<String, String> MIME_EXT = new HashMap<>();
    static {
        MIME_EXT.put("image/jpeg", "jpg");
        MIME_EXT.put("image/png", "png");
        MIME_EXT.put("image/webp", "webp");
        MIME_EXT.put("image/gif", "gif");
        MIME_EXT.put("video/mp4", "mp4");
        MIME_EXT.put("video/webm", "webm");
        MIME_EXT.put("video/quicktime", "mov");
        MIME_EXT.put("video/x-matroska", "mkv");
        MIME_EXT.put("audio/mpeg", "mp3");
        MIME_EXT.put("audio/mp4", "m4a");
        MIME_EXT.put("audio/ogg", "ogg");
        MIME_EXT.put("audio/wav", "wav");
        MIME_EXT.put("audio/flac", "flac");
        MIME_EXT.put("text/plain", "txt");
    }

    private static final Pattern URL_PATTERN = Pattern.compile("https?://[^\\s<>\"'()]+", Pattern.CASE_INSENSITIVE);
    private static final Set<String> ACTIVE = Collections.synchronizedSet(new HashSet<>());
    private static final ExecutorService EXEC = Executors.newCachedThreadPool();

    public static final class DownloadedItem {
        public final File file;
        public final String contentType;

        DownloadedItem(File file, String contentType) {
            this.file = file;
            this.contentType = contentType;
        }
    }

    public static final class Result {
        public final List<DownloadedItem> files = new ArrayList<>();
        public String text = "";
    }

    public interface Callback {
        void onStatus(String message);
        void onComplete(Result result);
        void onError(String message);
    }

    private SaveinatorClient() {
    }

    public static boolean isEnabled() {
        return MogramSettings.getBool("saveinator.enabled");
    }

    public static boolean isSupportedHost(String host) {
        if (TextUtils.isEmpty(host)) {
            return false;
        }
        String h = host.toLowerCase(Locale.US);
        for (String known : KNOWN_HOSTS) {
            if (h.equals(known) || h.endsWith("." + known)) {
                return true;
            }
        }
        return h.startsWith("music.yandex.") || h.contains(".pinterest.") || h.startsWith("pinterest.");
    }

    public static String normalizeSupportedUrl(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return null;
        }
        String s = raw.trim();
        while (!s.isEmpty() && ".,;:!?)]}".indexOf(s.charAt(s.length() - 1)) >= 0) {
            s = s.substring(0, s.length() - 1);
        }
        if (!s.contains("://")) {
            s = "https://" + s;
        }
        try {
            URL u = new URL(s);
            String scheme = u.getProtocol().toLowerCase(Locale.US);
            if (("https".equals(scheme) || "http".equals(scheme)) && isSupportedHost(u.getHost())) {
                return s;
            }
        } catch (Throwable ignore) {
        }
        return null;
    }

    public static String extractSupportedUrl(MessageObject msg) {
        if (msg == null) {
            return null;
        }
        if (msg.messageOwner != null && msg.messageOwner.entities != null) {
            for (TLRPC.MessageEntity e : msg.messageOwner.entities) {
                if (!TextUtils.isEmpty(e.url)) {
                    String norm = normalizeSupportedUrl(e.url);
                    if (norm != null) {
                        return norm;
                    }
                }
            }
            if (msg.messageOwner.media != null && msg.messageOwner.media.webpage != null
                    && !TextUtils.isEmpty(msg.messageOwner.media.webpage.url)) {
                String norm = normalizeSupportedUrl(msg.messageOwner.media.webpage.url);
                if (norm != null) {
                    return norm;
                }
            }
        }
        CharSequence text = msg.messageText;
        if (!TextUtils.isEmpty(text)) {
            Matcher m = URL_PATTERN.matcher(text.toString());
            while (m.find()) {
                String norm = normalizeSupportedUrl(m.group());
                if (norm != null) {
                    return norm;
                }
            }
        }
        return null;
    }

    public static void download(String url, int mediaIndex, int qualityIndex, Callback callback) {
        String link = normalizeSupportedUrl(url);
        if (link == null) {
            AndroidUtilities.runOnUIThread(() -> callback.onError("MogSaveinatorUnsupported"));
            return;
        }
        if (!ACTIVE.add(link)) {
            AndroidUtilities.runOnUIThread(() -> callback.onError("MogSaveinatorAlready"));
            return;
        }
        String media = MEDIA_VALUES[Math.max(0, Math.min(mediaIndex, MEDIA_VALUES.length - 1))];
        int maxHeight = (mediaIndex == 0 || mediaIndex == 1)
            ? HEIGHT_VALUES[Math.max(0, Math.min(qualityIndex, HEIGHT_VALUES.length - 1))]
            : 0;

        EXEC.execute(() -> {
            long start = System.currentTimeMillis();
            File jobDir = null;
            try {
                JSONObject reqJson = new JSONObject();
                reqJson.put("url", link);
                reqJson.put("media", media);
                reqJson.put("limit", MAX_FILES);
                if (maxHeight > 0) {
                    reqJson.put("max_height", maxHeight);
                }
                JSONObject created = requestJson("POST", "/api/v1/downloads", reqJson.toString());
                String id = created.optString("id", "");
                if (!id.matches("^[a-f0-9-]{36}$")) {
                    throw new IllegalStateException("MogSaveinatorFailed");
                }
                JSONObject statusObj = created;
                int polls = 0;
                while (true) {
                    String st = statusObj.optString("status", "");
                    if ("ready".equals(st)) {
                        break;
                    }
                    if (!"queued".equals(st) && !"running".equals(st)) {
                        String err = statusObj.optString("error", "failed");
                        throw new IllegalStateException(mapError(err));
                    }
                    if (System.currentTimeMillis() - start > TIMEOUT_MS) {
                        throw new IllegalStateException("MogSaveinatorTimeout");
                    }
                    int delay = polls < 3 ? 700 : (polls < 8 ? 1200 : 2000);
                    polls++;
                    Thread.sleep(delay);
                    statusObj = requestJson("GET", "/api/v1/downloads/" + id, null);
                }

                JSONArray files = statusObj.optJSONArray("files");
                if (files == null || files.length() == 0) {
                    throw new IllegalStateException("MogSaveinatorNoMedia");
                }
                File root = new File(ApplicationLoader.applicationContext.getCacheDir(), "saveinator");
                jobDir = new File(root, id);
                if (!jobDir.exists() && !jobDir.mkdirs()) {
                    throw new IllegalStateException("MogSaveinatorFailed");
                }

                Result res = new Result();
                int count = Math.min(files.length(), MAX_FILES);
                for (int i = 0; i < count; i++) {
                    final int idx = i + 1;
                    AndroidUtilities.runOnUIThread(() -> callback.onStatus(idx + "/" + count));
                    JSONObject item = files.getJSONObject(i);
                    String filePath = item.optString("url", "");
                    String contentType = item.optString("content_type", "");
                    long expectedSize = item.optLong("size", 0L);
                    String ext = MIME_EXT.get(contentType);
                    if (ext == null || !filePath.startsWith("/api/v1/downloads/" + id + "/files/")) {
                        throw new IllegalStateException("MogSaveinatorFailed");
                    }
                    if (expectedSize <= 0 || expectedSize > MAX_FILE_SIZE) {
                        throw new IllegalStateException("MogSaveinatorTooLarge");
                    }
                    File outFile = new File(jobDir, "media_" + i + "." + ext);
                    downloadFile(filePath, outFile, expectedSize);
                    if ("text/plain".equals(contentType)) {
                        byte[] bytes = readAll(outFile);
                        res.text = new String(bytes, StandardCharsets.UTF_8).trim();
                    } else {
                        res.files.add(new DownloadedItem(outFile, contentType));
                    }
                }
                AndroidUtilities.runOnUIThread(() -> callback.onComplete(res));
            } catch (Throwable t) {
                if (jobDir != null) {
                    deleteRecursive(jobDir);
                }
                String msg = t.getMessage();
                String code = (msg != null && msg.startsWith("MogSaveinator")) ? msg : "MogSaveinatorFailed";
                AndroidUtilities.runOnUIThread(() -> callback.onError(code));
            } finally {
                ACTIVE.remove(link);
            }
        });
    }

    private static JSONObject requestJson(String method, String path, String body) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(API_URL + path).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(20_000);
        conn.setReadTimeout(30_000);
        conn.setRequestProperty("Authorization", "Bearer " + API_KEY);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        if (body != null) {
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");
            byte[] payload = body.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload);
            }
        }
        int status = conn.getResponseCode();
        InputStream in = status >= 400 ? conn.getErrorStream() : conn.getInputStream();
        byte[] respBytes = in != null ? readStreamLimited(in, 64 * 1024) : new byte[0];
        conn.disconnect();
        JSONObject obj = new JSONObject(new String(respBytes, StandardCharsets.UTF_8));
        if (status == 200 || status == 202) {
            return obj;
        }
        if (status == 400 && obj.has("error")) {
            throw new IllegalStateException(mapError(obj.optString("error")));
        }
        if (status == 429) {
            throw new IllegalStateException("MogSaveinatorBusy");
        }
        throw new IllegalStateException("MogSaveinatorFailed");
    }

    private static void downloadFile(String path, File dst, long expectedSize) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(API_URL + path).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(20_000);
        conn.setReadTimeout(60_000);
        conn.setRequestProperty("Authorization", "Bearer " + API_KEY);
        conn.setRequestProperty("User-Agent", USER_AGENT);
        int status = conn.getResponseCode();
        if (status != 200) {
            conn.disconnect();
            throw new IllegalStateException("MogSaveinatorFailed");
        }
        long written = 0;
        try (InputStream in = new BufferedInputStream(conn.getInputStream());
             FileOutputStream fos = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) >= 0) {
                written += n;
                if (written > expectedSize) {
                    throw new IllegalStateException("MogSaveinatorTooLarge");
                }
                fos.write(buf, 0, n);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static byte[] readStreamLimited(InputStream in, int maxBytes) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[4096];
        int total = 0;
        int n;
        while ((n = in.read(buf)) >= 0) {
            total += n;
            if (total > maxBytes) {
                break;
            }
            bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private static byte[] readAll(File f) throws Exception {
        try (InputStream in = new BufferedInputStream(new java.io.FileInputStream(f))) {
            return readStreamLimited(in, 256 * 1024);
        }
    }

    private static void deleteRecursive(File f) {
        if (f.isDirectory()) {
            File[] list = f.listFiles();
            if (list != null) {
                for (File c : list) {
                    deleteRecursive(c);
                }
            }
        }
        f.delete();
    }

    private static String mapError(String code) {
        if ("capacity_exceeded".equals(code) || "shutting_down".equals(code)) {
            return "MogSaveinatorBusy";
        }
        if ("unsupported_url".equals(code)) {
            return "MogSaveinatorUnsupported";
        }
        if ("no_media".equals(code)) {
            return "MogSaveinatorNoMedia";
        }
        if ("too_large".equals(code)) {
            return "MogSaveinatorTooLarge";
        }
        if ("timeout".equals(code)) {
            return "MogSaveinatorTimeout";
        }
        return "MogSaveinatorFailed";
    }
}
