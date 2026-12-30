// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;

import org.telegram.messenger.ApplicationLoader;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Local snippet storage (;name -> saved text) with span-safe expansion before sending.
 */
public final class SnippetsStore {
    private static final String PREFS_NAME = "mogram_snippets";
    private static final int MAX_NAME_LEN = 24;
    private static final int MAX_TEXT_LEN = 4000;
    private static final Pattern NAME_PATTERN = Pattern.compile("^[\\p{L}\\d_]{1,24}$");
    private static final Pattern TOKEN_PATTERN = Pattern.compile("(^|(?<=\\s));([\\p{L}\\d_]{1,24})(?![\\p{L}\\d_])");

    private SnippetsStore() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static boolean isValidName(String name) {
        return !TextUtils.isEmpty(name) && NAME_PATTERN.matcher(name.trim()).matches();
    }

    public static List<String> names() {
        Map<String, ?> all = prefs().getAll();
        if (all == null || all.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> list = new ArrayList<>(all.keySet());
        Collections.sort(list);
        return list;
    }

    public static String get(String name) {
        if (TextUtils.isEmpty(name)) {
            return "";
        }
        String key = normalize(name);
        String val = prefs().getString(key, "");
        return val != null ? val : "";
    }

    public static Map<String, String> getAll() {
        Map<String, ?> raw = prefs().getAll();
        if (raw == null || raw.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> out = new HashMap<>();
        for (Map.Entry<String, ?> e : raw.entrySet()) {
            if (e.getValue() instanceof String) {
                out.put(e.getKey(), (String) e.getValue());
            }
        }
        return out;
    }

    public static void set(String name, String text) {
        if (TextUtils.isEmpty(name)) {
            return;
        }
        String key = normalize(name);
        if (key.isEmpty()) {
            return;
        }
        String clipped = text != null ? text : "";
        if (clipped.length() > MAX_TEXT_LEN) {
            clipped = clipped.substring(0, MAX_TEXT_LEN);
        }
        prefs().edit().putString(key, clipped).apply();
    }

    public static boolean remove(String name) {
        if (TextUtils.isEmpty(name)) {
            return false;
        }
        String key = normalize(name);
        if (!prefs().contains(key)) {
            return false;
        }
        prefs().edit().remove(key).apply();
        return true;
    }

    public static CharSequence expand(CharSequence input) {
        if (TextUtils.isEmpty(input)) {
            return input;
        }
        String plain = input.toString();
        if (plain.indexOf(';') < 0) {
            return input;
        }
        Map<String, String> map = getAll();
        if (map.isEmpty()) {
            return input;
        }
        Matcher m = TOKEN_PATTERN.matcher(plain);
        List<int[]> ranges = null;
        List<String> replacements = null;
        while (m.find()) {
            String key = m.group(2).toLowerCase(Locale.ROOT);
            String val = map.get(key);
            if (val != null) {
                if (ranges == null) {
                    ranges = new ArrayList<>();
                    replacements = new ArrayList<>();
                }
                int prefixLen = m.group(1) != null ? m.group(1).length() : 0;
                ranges.add(new int[]{m.start() + prefixLen, m.end()});
                replacements.add(val);
            }
        }
        if (ranges == null) {
            return input;
        }
        SpannableStringBuilder ssb = new SpannableStringBuilder(input);
        for (int i = ranges.size() - 1; i >= 0; i--) {
            int[] r = ranges.get(i);
            ssb.replace(r[0], r[1], replacements.get(i));
        }
        return ssb;
    }

    private static String normalize(String raw) {
        String key = raw.trim().toLowerCase(Locale.ROOT);
        while (key.startsWith(";")) {
            key = key.substring(1);
        }
        return key.length() > MAX_NAME_LEN ? key.substring(0, MAX_NAME_LEN) : key;
    }
}
