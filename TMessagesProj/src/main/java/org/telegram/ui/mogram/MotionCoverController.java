// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.mogram.LrcParser;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.messenger.mogram.SoundCloudClient;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fetches high-resolution cover art from iTunes / SoundCloud when player.motion_covers
 * is enabled and extracts dominant gradient palette colors for player.cover_colors.
 */
public final class MotionCoverController {
    public interface CoverCallback {
        void onCover(Bitmap bitmap, int topColor, int bottomColor);
    }

    private static final int MAX_IMAGE_BYTES = 8 * 1024 * 1024;
    private static final ExecutorService EXEC = Executors.newCachedThreadPool();
    private static final Map<String, Bitmap> COVER_CACHE = new LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Bitmap> eldest) {
            return size() > 16;
        }
    };

    private MotionCoverController() {
    }

    public static void resolveCover(String directUrl, String title, String artist, CoverCallback cb) {
        final String key = (directUrl == null ? "" : directUrl) + "|" + (title == null ? "" : title) + "|" + (artist == null ? "" : artist);
        synchronized (COVER_CACHE) {
            Bitmap cached = COVER_CACHE.get(key);
            if (cached != null && !cached.isRecycled()) {
                int[] cols = extractColors(cached);
                AndroidUtilities.runOnUIThread(() -> cb.onCover(cached, cols[0], cols[1]));
                return;
            }
        }
        EXEC.execute(() -> {
            Bitmap bmp = null;
            if (!TextUtils.isEmpty(directUrl) && isSafeArtUrl(directUrl)) {
                bmp = downloadBitmap(directUrl);
            }
            if (bmp == null && MogramSettings.get("player.motion_covers", true) && !TextUtils.isEmpty(title)) {
                String clean = LrcParser.withoutBrackets(LrcParser.cleanTitle(title, artist));
                String term = TextUtils.isEmpty(artist) ? clean : (artist + " " + clean);
                String artUrl = lookupItunesArt(term);
                if (!TextUtils.isEmpty(artUrl)) {
                    bmp = downloadBitmap(artUrl);
                }
            }
            if (bmp != null) {
                synchronized (COVER_CACHE) {
                    COVER_CACHE.put(key, bmp);
                }
            }
            final Bitmap finalBmp = bmp;
            final int[] cols = extractColors(bmp);
            AndroidUtilities.runOnUIThread(() -> cb.onCover(finalBmp, cols[0], cols[1]));
        });
    }

    public static int[] extractColors(Bitmap bmp) {
        int defaultTop = 0xff1f2232;
        int defaultBottom = 0xff0d0e14;
        if (bmp == null || bmp.isRecycled() || bmp.getWidth() < 4 || bmp.getHeight() < 4) {
            return new int[]{defaultTop, defaultBottom};
        }
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        long r1 = 0, g1 = 0, b1 = 0, c1 = 0;
        long r2 = 0, g2 = 0, b2 = 0, c2 = 0;
        int stepX = Math.max(1, w / 16);
        int stepY = Math.max(1, h / 16);
        for (int y = 0; y < h; y += stepY) {
            for (int x = 0; x < w; x += stepX) {
                int px = bmp.getPixel(x, y);
                int r = (px >> 16) & 0xff;
                int g = (px >> 8) & 0xff;
                int b = px & 0xff;
                if (y < h / 2) {
                    r1 += r; g1 += g; b1 += b; c1++;
                } else {
                    r2 += r; g2 += g; b2 += b; c2++;
                }
            }
        }
        if (c1 == 0 || c2 == 0) {
            return new int[]{defaultTop, defaultBottom};
        }
        int top = darkenColor((int) (r1 / c1), (int) (g1 / c1), (int) (b1 / c1), 0.45f);
        int bot = darkenColor((int) (r2 / c2), (int) (g2 / c2), (int) (b2 / c2), 0.25f);
        return new int[]{top, bot};
    }

    private static int darkenColor(int r, int g, int b, float scale) {
        int dr = Math.max(12, Math.min(180, Math.round(r * scale)));
        int dg = Math.max(12, Math.min(180, Math.round(g * scale)));
        int db = Math.max(18, Math.min(180, Math.round(b * scale)));
        return 0xff000000 | (dr << 16) | (dg << 8) | db;
    }

    private static String lookupItunesArt(String term) {
        HttpURLConnection conn = null;
        try {
            String u = "https://itunes.apple.com/search?term=" + URLEncoder.encode(term, "UTF-8") + "&entity=song&limit=2";
            conn = (HttpURLConnection) new URL(u).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(12000);
            conn.setRequestProperty("User-Agent", "Mogram/1.1");
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[4096];
                int n;
                int total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > 1024 * 1024) return null;
                    out.write(buf, 0, n);
                }
                JSONObject root = new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
                JSONArray results = root.optJSONArray("results");
                if (results != null && results.length() > 0) {
                    String art = results.optJSONObject(0).optString("artworkUrl100", "");
                    if (!TextUtils.isEmpty(art)) {
                        return art.replace("100x100bb", "600x600bb");
                    }
                }
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) conn.disconnect();
        }
        return null;
    }

    private static Bitmap downloadBitmap(String rawUrl) {
        if (!isSafeArtUrl(rawUrl)) return null;
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(rawUrl).openConnection();
            conn.setConnectTimeout(10000);
            conn.setReadTimeout(15000);
            if (conn.getResponseCode() != 200) return null;
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int total = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_IMAGE_BYTES) return null;
                    out.write(buf, 0, n);
                }
                byte[] bytes = out.toByteArray();
                return BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static boolean isSafeArtUrl(String rawUrl) {
        if (TextUtils.isEmpty(rawUrl)) return false;
        try {
            Uri uri = Uri.parse(rawUrl);
            if (!"https".equals(uri.getScheme())) return false;
            String host = uri.getHost();
            if (TextUtils.isEmpty(host)) return false;
            return host.endsWith(".mzstatic.com")
                || host.endsWith(".sndcdn.com")
                || SoundCloudClient.isSafeMediaUrl(rawUrl);
        } catch (Exception ignored) {
            return false;
        }
    }
}