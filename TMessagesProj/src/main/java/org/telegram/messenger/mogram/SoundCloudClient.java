// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SoundCloud public v2 + authenticated client matching Desktop mogram_soundcloud.cpp.
 * Stores optional OAuth token strictly in MODE_PRIVATE SharedPreferences and restricts
 * requests to SoundCloud HTTPS hosts.
 */
public final class SoundCloudClient {
    public static final class Track {
        public final String id;
        public final String title;
        public final String artist;
        public final String artworkUrl;
        public final String permalinkUrl;
        public final String streamLookupUrl;
        public final String trackAuthorization;
        public final long durationMs;

        public Track(String id, String title, String artist, String artworkUrl,
                     String permalinkUrl, String streamLookupUrl, String trackAuthorization,
                     long durationMs) {
            this.id = id;
            this.title = title;
            this.artist = artist;
            this.artworkUrl = artworkUrl;
            this.permalinkUrl = permalinkUrl;
            this.streamLookupUrl = streamLookupUrl;
            this.trackAuthorization = trackAuthorization;
            this.durationMs = durationMs;
        }
    }

    public interface Callback<T> {
        void onResult(T value, String error);
    }

    private static final String PREFS = "mogram_sc_auth";
    private static final String KEY_TOKEN = "oauth_token";
    private static final String KEY_USER = "user_name";
    private static final String KEY_CLIENT_ID = "client_id";
    private static final String API_V2 = "https://api-v2.soundcloud.com";
    private static final String HOME = "https://soundcloud.com/";
    private static final String UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/128.0 Mobile Safari/537.36";
    private static final int MAX_JSON_BYTES = 4 * 1024 * 1024;
    private static final Pattern ASSET_PATTERN = Pattern.compile("https://a-v2\\.sndcdn\\.com/assets/[^\"']+\\.js");
    private static final Pattern CLIENT_ID_PATTERN = Pattern.compile("client_id[\"']?\\s*[:=]\\s*[\"']([A-Za-z0-9]{32})[\"']");
    private static final Pattern TOKEN_PATTERN = Pattern.compile(
        "^([A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}\\.[A-Za-z0-9_-]{10,}|[0-9]+-[0-9]+-[0-9]+-[A-Za-z0-9_-]{6,})$");

    private static final ExecutorService EXEC = Executors.newCachedThreadPool();

    private SoundCloudClient() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static boolean isValidToken(String raw) {
        if (TextUtils.isEmpty(raw) || raw.length() > 4096) {
            return false;
        }
        return TOKEN_PATTERN.matcher(raw.trim()).matches();
    }

    public static boolean isSignedIn() {
        return !TextUtils.isEmpty(getToken());
    }

    public static String getToken() {
        String token = prefs().getString(KEY_TOKEN, "");
        return isValidToken(token) ? token.trim() : "";
    }

    public static String getUsername() {
        return prefs().getString(KEY_USER, "");
    }

    public static void saveSession(String token, String username) {
        if (!isValidToken(token)) {
            return;
        }
        prefs().edit()
            .putString(KEY_TOKEN, token.trim())
            .putString(KEY_USER, username == null ? "" : username.trim())
            .apply();
    }

    public static void clearSession() {
        prefs().edit().remove(KEY_TOKEN).remove(KEY_USER).apply();
    }

    public static void verifyAndSaveToken(String token, Callback<String> cb) {
        if (!isValidToken(token)) {
            post(cb, null, "Invalid token format");
            return;
        }
        final String clean = token.trim();
        EXEC.execute(() -> {
            try {
                String cid = ensureClientIdSync(false);
                if (TextUtils.isEmpty(cid)) {
                    saveSession(clean, "SoundCloud");
                    post(cb, "SoundCloud", null);
                    return;
                }
                String url = API_V2 + "/me?client_id=" + encode(cid);
                String body = httpGet(url, clean);
                if (TextUtils.isEmpty(body)) {
                    post(cb, null, "Auth failed");
                    return;
                }
                JSONObject obj = new JSONObject(body);
                String user = obj.optString("username", obj.optString("full_name", "SoundCloud"));
                saveSession(clean, user);
                post(cb, user, null);
            } catch (Exception e) {
                post(cb, null, e.getMessage());
            }
        });
    }

    public static void searchTracks(String query, Callback<List<Track>> cb) {
        final String q = query == null ? "" : query.trim();
        if (q.isEmpty()) {
            post(cb, Collections.emptyList(), null);
            return;
        }
        EXEC.execute(() -> {
            try {
                String cid = ensureClientIdSync(false);
                if (TextUtils.isEmpty(cid)) {
                    post(cb, Collections.emptyList(), "No client_id");
                    return;
                }
                String url = API_V2 + "/search/tracks?q=" + encode(q) + "&limit=25&client_id=" + encode(cid);
                String body = httpGet(url, getToken());
                if (TextUtils.isEmpty(body)) {
                    cid = ensureClientIdSync(true);
                    if (!TextUtils.isEmpty(cid)) {
                        body = httpGet(API_V2 + "/search/tracks?q=" + encode(q) + "&limit=25&client_id=" + encode(cid), getToken());
                    }
                }
                if (TextUtils.isEmpty(body)) {
                    post(cb, Collections.emptyList(), "Request failed");
                    return;
                }
                JSONObject root = new JSONObject(body);
                post(cb, parseTracksArray(root.optJSONArray("collection")), null);
            } catch (Exception e) {
                post(cb, Collections.emptyList(), e.getMessage());
            }
        });
    }

    public static void relatedTracks(Track seed, Callback<List<Track>> cb) {
        EXEC.execute(() -> {
            try {
                String cid = ensureClientIdSync(false);
                if (TextUtils.isEmpty(cid)) {
                    post(cb, Collections.emptyList(), "No client_id");
                    return;
                }
                String url = API_V2 + "/tracks/" + encode(seed.id) + "/related?limit=30&client_id=" + encode(cid);
                String body = httpGet(url, getToken());
                if (TextUtils.isEmpty(body)) {
                    post(cb, Collections.emptyList(), "Request failed");
                    return;
                }
                post(cb, parseTracksArray(new JSONObject(body).optJSONArray("collection")), null);
            } catch (Exception e) {
                post(cb, Collections.emptyList(), "Request failed");
            }
        });
    }

    public static void loadMyLikes(Callback<List<Track>> cb) {
        final String token = getToken();
        if (TextUtils.isEmpty(token)) {
            post(cb, Collections.emptyList(), "Sign in required");
            return;
        }
        EXEC.execute(() -> {
            try {
                String cid = ensureClientIdSync(false);
                if (TextUtils.isEmpty(cid)) {
                    post(cb, Collections.emptyList(), "No client_id");
                    return;
                }
                String meBody = httpGet(API_V2 + "/me?client_id=" + encode(cid), token);
                if (TextUtils.isEmpty(meBody)) {
                    post(cb, Collections.emptyList(), "Session expired");
                    return;
                }
                JSONObject me = new JSONObject(meBody);
                String uid = me.optString("id");
                if (TextUtils.isEmpty(uid)) {
                    post(cb, Collections.emptyList(), "Missing user id");
                    return;
                }
                String likesBody = httpGet(API_V2 + "/users/" + encode(uid) + "/likes?limit=40&client_id=" + encode(cid), token);
                if (TextUtils.isEmpty(likesBody)) {
                    post(cb, Collections.emptyList(), "Likes fetch failed");
                    return;
                }
                JSONArray coll = new JSONObject(likesBody).optJSONArray("collection");
                List<Track> out = new ArrayList<>();
                if (coll != null) {
                    for (int i = 0; i < coll.length(); i++) {
                        JSONObject item = coll.optJSONObject(i);
                        if (item == null) continue;
                        JSONObject tr = item.optJSONObject("track");
                        if (tr != null) {
                            Track parsed = parseTrack(tr);
                            if (parsed != null) out.add(parsed);
                        }
                    }
                }
                post(cb, out, null);
            } catch (Exception e) {
                post(cb, Collections.emptyList(), e.getMessage());
            }
        });
    }

    public static void resolveStreamUrl(Track track, Callback<String> cb) {
        if (track == null || TextUtils.isEmpty(track.streamLookupUrl)) {
            post(cb, null, "No stream available");
            return;
        }
        EXEC.execute(() -> {
            try {
                String cid = ensureClientIdSync(false);
                if (TextUtils.isEmpty(cid)) {
                    post(cb, null, "No client_id");
                    return;
                }
                String sep = track.streamLookupUrl.contains("?") ? "&" : "?";
                StringBuilder u = new StringBuilder(track.streamLookupUrl).append(sep).append("client_id=").append(encode(cid));
                if (!TextUtils.isEmpty(track.trackAuthorization)) {
                    u.append("&track_authorization=").append(encode(track.trackAuthorization));
                }
                String body = httpGet(u.toString(), getToken());
                if (TextUtils.isEmpty(body)) {
                    post(cb, null, "Stream resolve failed");
                    return;
                }
                String direct = new JSONObject(body).optString("url");
                if (!isSafeMediaUrl(direct)) {
                    post(cb, null, "Invalid stream URL");
                    return;
                }
                post(cb, direct, null);
            } catch (Exception e) {
                post(cb, null, e.getMessage());
            }
        });
    }

    private static List<Track> parseTracksArray(JSONArray arr) {
        List<Track> out = new ArrayList<>();
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject obj = arr.optJSONObject(i);
            Track t = parseTrack(obj);
            if (t != null) out.add(t);
        }
        return out;
    }

    private static Track parseTrack(JSONObject obj) {
        if (obj == null) return null;
        String id = obj.optString("id");
        if (TextUtils.isEmpty(id) && obj.has("id")) {
            id = String.valueOf(obj.optLong("id"));
        }
        String title = obj.optString("title").trim();
        if (TextUtils.isEmpty(id) || TextUtils.isEmpty(title)) {
            return null;
        }
        JSONObject user = obj.optJSONObject("user");
        String artist = user != null ? user.optString("username", "") : "";
        String artwork = obj.optString("artwork_url", "");
        if (TextUtils.isEmpty(artwork) && user != null) {
            artwork = user.optString("avatar_url", "");
        }
        if (!TextUtils.isEmpty(artwork)) {
            artwork = artwork.replace("-large.", "-t500x500.");
        }
        String permalink = obj.optString("permalink_url", "");
        String trackAuth = obj.optString("track_authorization", "");
        long durationMs = obj.optLong("duration", 0L);

        String progressiveUrl = "";
        String hlsUrl = "";
        JSONObject media = obj.optJSONObject("media");
        JSONArray transcodings = media != null ? media.optJSONArray("transcodings") : null;
        if (transcodings != null) {
            for (int i = 0; i < transcodings.length(); i++) {
                JSONObject tr = transcodings.optJSONObject(i);
                if (tr == null) continue;
                String tu = tr.optString("url");
                if (!isSafeMediaUrl(tu)) continue;
                JSONObject fmt = tr.optJSONObject("format");
                String proto = fmt != null ? fmt.optString("protocol") : "";
                if ("progressive".equals(proto) && TextUtils.isEmpty(progressiveUrl)) {
                    progressiveUrl = tu;
                } else if ("hls".equals(proto) && TextUtils.isEmpty(hlsUrl)) {
                    hlsUrl = tu;
                }
            }
        }
        String chosen = !TextUtils.isEmpty(progressiveUrl) ? progressiveUrl : hlsUrl;
        if (TextUtils.isEmpty(chosen)) {
            return null;
        }
        return new Track(id, title, artist, artwork, permalink, chosen, trackAuth, durationMs);
    }

    private static synchronized String ensureClientIdSync(boolean force) {
        if (!force) {
            String cached = prefs().getString(KEY_CLIENT_ID, "");
            if (!TextUtils.isEmpty(cached)) {
                return cached;
            }
        }
        String html = httpGet(HOME, null);
        if (TextUtils.isEmpty(html)) {
            return "";
        }
        List<String> scripts = new ArrayList<>();
        Matcher m = ASSET_PATTERN.matcher(html);
        while (m.find()) {
            scripts.add(m.group());
        }
        for (int i = scripts.size() - 1; i >= 0; i--) {
            String scriptUrl = scripts.get(i);
            if (!isSafeMediaUrl(scriptUrl)) continue;
            String js = httpGet(scriptUrl, null);
            if (TextUtils.isEmpty(js)) continue;
            Matcher cm = CLIENT_ID_PATTERN.matcher(js);
            if (cm.find()) {
                String cid = cm.group(1);
                prefs().edit().putString(KEY_CLIENT_ID, cid).apply();
                return cid;
            }
        }
        return "";
    }

    public static boolean isSafeMediaUrl(String raw) {
        if (TextUtils.isEmpty(raw)) return false;
        try {
            Uri uri = Uri.parse(raw);
            if (!"https".equals(uri.getScheme())) return false;
            if (!TextUtils.isEmpty(uri.getUserInfo()) || uri.getPort() != -1) return false;
            String host = uri.getHost();
            if (TextUtils.isEmpty(host)) return false;
            return "api-v2.soundcloud.com".equals(host)
                || "api.soundcloud.com".equals(host)
                || "soundcloud.com".equals(host)
                || host.endsWith(".sndcdn.com")
                || host.endsWith(".soundcloud.cloud");
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String httpGet(String rawUrl, String oauthToken) {
        if (!isSafeMediaUrl(rawUrl)) return null;
        HttpURLConnection conn = null;
        try {
            URL url = new URL(rawUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("User-Agent", UA);
            if (!TextUtils.isEmpty(oauthToken)) {
                conn.setRequestProperty("Authorization", "OAuth " + oauthToken);
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                return null;
            }
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int total = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_JSON_BYTES) return null;
                    out.write(buf, 0, n);
                }
                return new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String encode(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (Exception ignored) {
            return s;
        }
    }

    private static <T> void post(Callback<T> cb, T val, String err) {
        if (cb == null) return;
        AndroidUtilities.runOnUIThread(() -> cb.onResult(val, err));
    }
}
