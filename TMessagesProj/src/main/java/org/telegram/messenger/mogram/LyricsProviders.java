// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** Запасные источники текста песни: NetEase и KuGou. Отбор кандидатов как на ПК. */
final class LyricsProviders {
    private static final int MAX_BYTES = 1024 * 1024;

    private LyricsProviders() {
    }

    static LrcParser.Lyrics netease(String title, String artist, long durationMs) {
        try {
            JSONObject found = get("https://music.163.com/api/search/get?type=1&limit=8&s="
                    + encode(artist + " " + title), "https://music.163.com/");
            JSONObject result = found.optJSONObject("result");
            JSONArray songs = result == null ? null : result.optJSONArray("songs");
            String wanted = lower(title), wantedArtist = lower(artist);
            for (int i = 0; songs != null && i < songs.length(); i++) {
                JSONObject song = songs.getJSONObject(i);
                String name = lower(song.optString("name"));
                if (name.isEmpty() || wanted.length() >= 2 && !name.contains(wanted) && !wanted.contains(name)) {
                    continue;
                }
                boolean artistOk = false;
                JSONArray artists = song.optJSONArray("artists");
                for (int k = 0; artists != null && k < artists.length(); k++) {
                    String who = lower(artists.getJSONObject(k).optString("name"));
                    artistOk |= !wantedArtist.isEmpty() && !who.isEmpty()
                            && (who.contains(wantedArtist) || wantedArtist.contains(who));
                }
                double source = song.optDouble("duration", 0);
                double diff = durationMs > 0 ? Math.abs(source - durationMs) : 0;
                double ratio = ratio(durationMs, source);
                long id = song.optLong("id");
                boolean exact = LrcParser.withoutBrackets(name).equals(LrcParser.withoutBrackets(wanted));
                if (id == 0 || !artistOk && (!exact || durationMs <= 0 || diff > 1000)
                        || durationMs > 0 && diff > 12000 && (ratio <= 0.5 || ratio >= 2)) {
                    continue;
                }
                JSONObject lyric = get("https://music.163.com/api/song/lyric?lv=1&id=" + id, "https://music.163.com/");
                JSONObject lrc = lyric.optJSONObject("lrc");
                if (lrc == null) {
                    continue;
                }
                // Строки с авторами текста и музыки не показываем.
                String text = lrc.optString("lyric").replaceAll(
                        "(?m)^\\[[0-9:.]+\\]\\s*(作词|作曲|编曲|制作|作詞|词|曲|Lyrics|Music|Composer|Producer|Arranger)\\s*[:：].*$", "");
                LrcParser.Lyrics parsed = LrcParser.parseLrc(text);
                if (parsed.found) {
                    return LrcParser.scaleTimes(parsed, ratio);
                }
            }
            return LrcParser.Lyrics.empty();
        } catch (Exception ignored) {
            return LrcParser.Lyrics.unavailable();
        }
    }

    static LrcParser.Lyrics kugou(String title, String artist, long durationMs) {
        try {
            JSONObject found = get("https://lyrics.kugou.com/search?ver=1&man=yes&client=pc&keyword="
                    + encode(artist + " " + title) + "&duration=" + Math.max(durationMs, 0), "https://www.kugou.com/");
            JSONArray candidates = found.optJSONArray("candidates");
            String wanted = lower(title), wantedArtist = lower(artist);
            int tried = 0;
            for (int i = 0; candidates != null && i < candidates.length() && tried < 5; i++) {
                JSONObject item = candidates.getJSONObject(i);
                String singer = lower(item.optString("singer"));
                String song = lower(LrcParser.withoutBrackets(LrcParser.cleanTitle(item.optString("song"), item.optString("singer"))));
                if (wanted.isEmpty() || !song.equals(wanted) || !wantedArtist.isEmpty()
                        && (singer.isEmpty() || !singer.contains(wantedArtist) && !wantedArtist.contains(singer))) {
                    continue;
                }
                double source = item.optDouble("duration", 0);
                double ratio = ratio(durationMs, source);
                String id = item.optString("id"), key = item.optString("accesskey");
                if (id.isEmpty() || key.isEmpty() || durationMs > 0
                        && (source <= 0 || Math.abs(source - durationMs) > 12000 && (ratio <= 0.5 || ratio >= 2))) {
                    continue;
                }
                tried++;
                JSONObject file = get("https://lyrics.kugou.com/download?ver=1&client=pc&fmt=lrc&charset=utf8&id="
                        + encode(id) + "&accesskey=" + encode(key), "https://www.kugou.com/");
                String text = new String(Base64.decode(file.optString("content"), Base64.DEFAULT), StandardCharsets.UTF_8);
                LrcParser.Lyrics parsed = LrcParser.parseLrc(text);
                if (parsed.found) {
                    return LrcParser.scaleTimes(parsed, ratio);
                }
            }
            return LrcParser.Lyrics.empty();
        } catch (Exception ignored) {
            return LrcParser.Lyrics.unavailable();
        }
    }

    private static double ratio(long durationMs, double source) {
        return durationMs > 0 && source > 0 ? durationMs / source : 1;
    }

    private static String lower(String value) {
        return value.trim().toLowerCase(Locale.ROOT);
    }

    private static String encode(String value) throws Exception {
        return URLEncoder.encode(value.trim(), "UTF-8").replace("+", "%20");
    }

    private static JSONObject get(String url, String referer) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        try {
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            connection.setRequestProperty("Referer", referer);
            connection.setRequestProperty("User-Agent", "Mozilla/5.0");
            if (connection.getResponseCode() != 200) {
                throw new java.io.IOException("HTTP " + connection.getResponseCode());
            }
            try (InputStream in = connection.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                for (int n; (n = in.read(buffer)) > 0; ) {
                    if (out.size() + n > MAX_BYTES) {
                        throw new java.io.IOException("too large");
                    }
                    out.write(buffer, 0, n);
                }
                return new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }
}
