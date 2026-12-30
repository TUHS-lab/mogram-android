// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Pure-Java codec for Desktop-compatible .mogset JSON files.
 */
public final class MogramPresetCodec {
    private MogramPresetCodec() {
    }

    public static final String FORMAT_ID = "mogset";
    public static final int FORMAT_VERSION = 1;
    public static final String APP_TAG = "7.3.3-mogram-android";

    public static final String ERR_NOT_OBJECT = "not_object";
    public static final String ERR_WRONG_FORMAT = "wrong_format";
    public static final String ERR_NEWER_VERSION = "newer_version";
    public static final String ERR_NO_VALUES = "no_values";

    public static final class ImportSummary {
        public int changed;
        public int unknown;
        public int invalid;
    }

    public static final class ParseResult {
        public boolean ok;
        public String errorCode = "";
        public final ImportSummary summary = new ImportSummary();
        public final Map<String, Object> validKnown = new LinkedHashMap<>();
        public final Map<String, Object> unknownValues = new LinkedHashMap<>();
    }

    /**
     * Converts HH:MM string (Desktop) or integer minutes 0..1439 into HH:MM string.
     */
    public static String normalizeTimeString(Object raw) {
        if (raw instanceof Number) {
            double d = ((Number) raw).doubleValue();
            if (d != Math.rint(d)) {
                return null;
            }
            int minutes = (int) d;
            if (minutes < 0 || minutes >= 1440) {
                return null;
            }
            return String.format(Locale.US, "%02d:%02d", minutes / 60, minutes % 60);
        }
        if (raw instanceof String) {
            String s = ((String) raw).trim();
            int colon = s.indexOf(':');
            if (colon <= 0 || colon >= s.length() - 1) {
                return null;
            }
            try {
                int h = Integer.parseInt(s.substring(0, colon));
                int m = Integer.parseInt(s.substring(colon + 1));
                if (h >= 0 && h < 24 && m >= 0 && m < 60) {
                    return String.format(Locale.US, "%02d:%02d", h, m);
                }
            } catch (NumberFormatException ignored) {
            }
        }
        return null;
    }

    public static int parseMinutes(String hhmm, int fallback) {
        if (hhmm != null) {
            int colon = hhmm.indexOf(':');
            if (colon > 0 && colon < hhmm.length() - 1) {
                try {
                    int h = Integer.parseInt(hhmm.substring(0, colon).trim());
                    int m = Integer.parseInt(hhmm.substring(colon + 1).trim());
                    if (h >= 0 && h < 24 && m >= 0 && m < 60) {
                        return h * 60 + m;
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        }
        return fallback;
    }

    public static Object normalize(MogramSettingsRegistry.Entry entry, Object raw) {
        if (entry == null || raw == null || entry.kind == MogramSettingsRegistry.Kind.ACTION) {
            return null;
        }
        switch (entry.kind) {
            case BOOL:
                return (raw instanceof Boolean) ? raw : null;
            case INT:
                if (raw instanceof Number) {
                    double d = ((Number) raw).doubleValue();
                    if (d != Math.rint(d) || d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
                        return null;
                    }
                    int val = (int) d;
                    if (val >= entry.minValue && val <= entry.maxValue) {
                        return val;
                    }
                }
                return null;
            case CHOICE:
                if (raw instanceof Number) {
                    double d = ((Number) raw).doubleValue();
                    if (d != Math.rint(d) || d < Integer.MIN_VALUE || d > Integer.MAX_VALUE) {
                        return null;
                    }
                    int val = (int) d;
                    if (val >= 0 && val < entry.choiceRes.length) {
                        return val;
                    }
                }
                return null;
            case COLOR:
                if (!(raw instanceof String)) {
                    return null;
                }
                String color = ((String) raw).trim();
                if (color.isEmpty()) {
                    return "";
                }
                if (color.startsWith("#")) {
                    String hex = color.substring(1);
                    if (hex.length() == 6 && isHex(hex)) {
                        return "#" + hex.toLowerCase(Locale.US);
                    }
                    if (hex.length() == 8 && isHex(hex)) {
                        return "#" + hex.toLowerCase(Locale.US);
                    }
                }
                return null;
            case STRING:
                if ("ghost.schedule_from".equals(entry.key) || "ghost.schedule_to".equals(entry.key)) {
                    return normalizeTimeString(raw);
                }
                return (raw instanceof String) ? raw : null;
            default:
                return null;
        }
    }

    private static boolean isHex(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!ok) {
                return false;
            }
        }
        return true;
    }

    public static String exportJson(
            Map<String, Object> currentValues,
            Collection<MogramSettingsRegistry.Entry> entries,
            Map<String, Object> unknownValues) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (entries != null) {
            for (MogramSettingsRegistry.Entry entry : entries) {
                if (entry.kind == MogramSettingsRegistry.Kind.ACTION) {
                    continue;
                }
                Object cur = currentValues != null && currentValues.containsKey(entry.key)
                    ? currentValues.get(entry.key)
                    : entry.defaultValue;
                Object fixed = normalize(entry, cur);
                if (fixed != null && !Objects.equals(fixed, entry.defaultValue)) {
                    values.put(entry.key, fixed);
                }
            }
        }
        if (unknownValues != null) {
            for (Map.Entry<String, Object> u : unknownValues.entrySet()) {
                if (MogramSettingsRegistry.find(u.getKey()) == null && u.getValue() != null) {
                    values.put(u.getKey(), u.getValue());
                }
            }
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("format", FORMAT_ID);
        root.put("app", APP_TAG);
        root.put("version", FORMAT_VERSION);
        root.put("values", values);
        return MogramJson.stringify(root, true);
    }

    @SuppressWarnings("unchecked")
    public static ParseResult previewImport(String json, Map<String, Object> currentValues) {
        ParseResult res = new ParseResult();
        Map<String, Object> root;
        try {
            root = MogramJson.parseObject(json);
        } catch (IllegalArgumentException e) {
            res.errorCode = ERR_NOT_OBJECT;
            return res;
        }
        Object formatObj = root.get("format");
        if (!(formatObj instanceof String) || !FORMAT_ID.equals(formatObj)) {
            res.errorCode = ERR_WRONG_FORMAT;
            return res;
        }
        Object versionObj = root.get("version");
        if (versionObj instanceof Number) {
            if (((Number) versionObj).intValue() > FORMAT_VERSION) {
                res.errorCode = ERR_NEWER_VERSION;
                return res;
            }
        } else if (versionObj != null) {
            res.errorCode = ERR_NOT_OBJECT;
            return res;
        }
        Object valuesObj = root.get("values");
        if (!(valuesObj instanceof Map)) {
            res.errorCode = ERR_NO_VALUES;
            return res;
        }
        Map<String, Object> values = (Map<String, Object>) valuesObj;
        for (Map.Entry<String, Object> kv : values.entrySet()) {
            String key = kv.getKey();
            MogramSettingsRegistry.Entry entry = MogramSettingsRegistry.find(key);
            if (entry == null) {
                res.summary.unknown++;
                if (kv.getValue() != null) {
                    res.unknownValues.put(key, kv.getValue());
                }
                continue;
            }
            Object fixed = normalize(entry, kv.getValue());
            if (fixed == null) {
                res.summary.invalid++;
                continue;
            }
            Object current = currentValues != null && currentValues.containsKey(key)
                ? currentValues.get(key)
                : entry.defaultValue;
            if (!Objects.equals(fixed, current)) {
                res.summary.changed++;
            }
            res.validKnown.put(key, fixed);
        }
        res.ok = true;
        return res;
    }
}
