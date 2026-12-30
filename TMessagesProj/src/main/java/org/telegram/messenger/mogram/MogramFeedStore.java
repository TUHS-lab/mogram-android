// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Per-account persistent channel feed categories and sources.
 */
public final class MogramFeedStore {
    public static final int MAX_CATEGORIES = 20;
    public static final int MAX_SOURCES = 32;

    public static final class Category {
        public final String id;
        public String name;
        public final List<Long> sources = new ArrayList<>();

        public Category(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private MogramFeedStore() {
    }

    private static SharedPreferences prefs(int account) {
        return ApplicationLoader.applicationContext.getSharedPreferences("mogram_feed_" + account, Context.MODE_PRIVATE);
    }

    public static List<Category> load(int account) {
        String raw = prefs(account).getString("categories", "");
        List<Category> out = new ArrayList<>();
        if (!TextUtils.isEmpty(raw)) {
            try {
                JSONArray arr = new JSONArray(raw);
                for (int i = 0; i < arr.length() && out.size() < MAX_CATEGORIES; i++) {
                    JSONObject obj = arr.optJSONObject(i);
                    if (obj == null) {
                        continue;
                    }
                    String id = obj.optString("id", UUID.randomUUID().toString());
                    String name = obj.optString("name", "").trim();
                    if (name.isEmpty()) {
                        continue;
                    }
                    Category cat = new Category(id, name);
                    JSONArray src = obj.optJSONArray("sources");
                    if (src != null) {
                        for (int j = 0; j < src.length() && cat.sources.size() < MAX_SOURCES; j++) {
                            long did = src.optLong(j, 0L);
                            if (did != 0L && !cat.sources.contains(did)) {
                                cat.sources.add(did);
                            }
                        }
                    }
                    out.add(cat);
                }
            } catch (Throwable ignore) {
            }
        }
        return out;
    }

    public static void save(int account, List<Category> categories) {
        try {
            JSONArray arr = new JSONArray();
            for (Category c : categories) {
                JSONObject obj = new JSONObject();
                obj.put("id", c.id);
                obj.put("name", c.name);
                JSONArray src = new JSONArray();
                for (long did : c.sources) {
                    src.put(did);
                }
                obj.put("sources", src);
                arr.put(obj);
            }
            prefs(account).edit().putString("categories", arr.toString()).apply();
        } catch (Throwable ignore) {
        }
    }

    public static int getSelectedIndex(int account, int count) {
        if (count <= 0) {
            return -1;
        }
        int idx = prefs(account).getInt("selected", 0);
        return Math.max(0, Math.min(idx, count - 1));
    }

    public static void setSelectedIndex(int account, int index) {
        prefs(account).edit().putInt("selected", Math.max(0, index)).apply();
    }
}
