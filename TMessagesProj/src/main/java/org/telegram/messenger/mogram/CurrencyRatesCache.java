// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.text.TextUtils;

import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.Utilities;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.Map;

/**
 * Cached USD-base currency and crypto exchange rates for inline evaluation and .cr commands.
 * Mirrors desktop CurrencyRates(): Coinbase v2 primary, jsdelivr currency-api fallback.
 */
public final class CurrencyRatesCache {
    private static final long REFRESH_INTERVAL_MS = 6L * 60 * 60 * 1000;
    private static final long CRYPTO_REFRESH_MS = 20L * 1000;
    private static final long RETRY_INTERVAL_MS = 10L * 60 * 1000;
    private static final long MAX_AGE_MS = 24L * 60 * 60 * 1000;
    private static final int MAX_BYTES = 192 * 1024;

    private static volatile Map<String, Double> cachedRates = Collections.emptyMap();
    private static volatile String cachedDate = "";
    private static volatile long fetchedAtMs = 0L;
    private static volatile long lastAttemptMs = 0L;
    private static volatile boolean requesting = false;

    private CurrencyRatesCache() {
    }

    public static Map<String, Double> getRates() {
        if (System.currentTimeMillis() - fetchedAtMs > MAX_AGE_MS) {
            return Collections.emptyMap();
        }
        return cachedRates;
    }

    public static String getDate() {
        return cachedDate;
    }

    public static void refresh(boolean cryptoFresh, Runnable onUpdatedUi) {
        long now = System.currentTimeMillis();
        long minInterval = cryptoFresh ? CRYPTO_REFRESH_MS : REFRESH_INTERVAL_MS;
        long retryCooldown = cryptoFresh ? CRYPTO_REFRESH_MS : RETRY_INTERVAL_MS;
        synchronized (CurrencyRatesCache.class) {
            if (requesting) {
                return;
            }
            if (now - lastAttemptMs < retryCooldown) {
                return;
            }
            if (!cachedRates.isEmpty() && now - fetchedAtMs < minInterval) {
                return;
            }
            requesting = true;
            lastAttemptMs = now;
        }
        Utilities.globalQueue.postRunnable(() -> {
            try {
                Map<String, Double> parsed = fetchCoinbase();
                String date = "";
                if (parsed == null) {
                    String[] dateOut = new String[1];
                    parsed = fetchFallback(dateOut);
                    date = dateOut[0] != null ? dateOut[0] : "";
                }
                if (parsed != null && parsed.size() >= 20) {
                    cachedRates = Collections.unmodifiableMap(parsed);
                    cachedDate = date;
                    fetchedAtMs = System.currentTimeMillis();
                    if (onUpdatedUi != null) {
                        AndroidUtilities.runOnUIThread(onUpdatedUi);
                    }
                }
            } catch (Throwable e) {
                FileLog.e(e);
            } finally {
                requesting = false;
            }
        });
    }

    private static Map<String, Double> fetchCoinbase() {
        String body = httpGet("https://api.coinbase.com/v2/exchange-rates?currency=USD");
        if (TextUtils.isEmpty(body)) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(body);
            JSONObject data = root.optJSONObject("data");
            JSONObject ratesObj = data != null ? data.optJSONObject("rates") : null;
            if (ratesObj == null) {
                return null;
            }
            Map<String, Double> out = new HashMap<>();
            Iterator<String> keys = ratesObj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                double val = parsePositiveDouble(ratesObj.optString(k, ""));
                if (val > 0) {
                    out.put(k.toLowerCase(Locale.ROOT), val);
                }
            }
            Double usd = out.get("usd");
            if (usd == null || Math.abs(usd - 1.0) > 1e-5) {
                return null;
            }
            return out;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private static Map<String, Double> fetchFallback(String[] dateOut) {
        String body = httpGet("https://cdn.jsdelivr.net/npm/@fawazahmed0/currency-api@latest/v1/currencies/usd.min.json");
        if (TextUtils.isEmpty(body)) {
            return null;
        }
        try {
            JSONObject root = new JSONObject(body);
            if (dateOut != null && dateOut.length > 0) {
                dateOut[0] = root.optString("date", "");
            }
            JSONObject table = root.optJSONObject("usd");
            if (table == null) {
                return null;
            }
            Map<String, Double> out = new HashMap<>();
            Iterator<String> keys = table.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                double val = table.optDouble(k, -1.0);
                if (val > 0 && Double.isFinite(val)) {
                    out.put(k.toLowerCase(Locale.ROOT), val);
                }
            }
            Double usd = out.get("usd");
            if (usd == null || Math.abs(usd - 1.0) > 1e-5) {
                return null;
            }
            return out;
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        }
    }

    private static double parsePositiveDouble(String raw) {
        if (TextUtils.isEmpty(raw)) {
            return -1;
        }
        try {
            double v = Double.parseDouble(raw);
            return v > 0 && Double.isFinite(v) ? v : -1;
        } catch (NumberFormatException ignored) {
            return -1;
        }
    }

    private static String httpGet(String urlStr) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Accept", "application/json");
            conn.setRequestProperty("User-Agent", "Mogram");
            if (conn.getResponseCode() != 200) {
                return null;
            }
            try (InputStream in = conn.getInputStream()) {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                int total = 0;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_BYTES) {
                        return null;
                    }
                    baos.write(buf, 0, n);
                }
                return new String(baos.toByteArray(), StandardCharsets.UTF_8);
            }
        } catch (Throwable e) {
            FileLog.e(e);
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
