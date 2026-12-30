// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

/**
 * Pure-Java Streamer Mode policy & masking logic matching Desktop Mogram::Streamer.
 */
public final class StreamerPolicy {
    private StreamerPolicy() {
    }

    public static final char DOT = '\u2022';

    public static final int COPY_REAL = 0;
    public static final int COPY_BLOCK = 1;
    public static final int COPY_MASK = 2;

    public enum Field {
        PHONE,
        USERNAME,
        LINK,
        ID,
        NAME,
        NOTIFY
    }

    public static String keyFor(Field field) {
        switch (field) {
            case PHONE:
                return "streamer.phone";
            case USERNAME:
                return "streamer.username";
            case LINK:
                return "streamer.link";
            case ID:
                return "streamer.id";
            case NAME:
                return "streamer.name";
            case NOTIFY:
                return "streamer.notify";
        }
        return "streamer.enabled";
    }

    public static String dots(int count) {
        if (count <= 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(count);
        for (int i = 0; i < count; i++) {
            sb.append(DOT);
        }
        return sb.toString();
    }

    public static String maskPhone(String real) {
        if (real == null || real.isEmpty()) {
            return real == null ? "" : real;
        }
        StringBuilder sb = new StringBuilder(real.length());
        for (int i = 0; i < real.length(); i++) {
            char ch = real.charAt(i);
            sb.append(Character.isDigit(ch) ? DOT : ch);
        }
        return sb.toString();
    }

    public static String maskUsername(String real) {
        if (real == null || real.isEmpty()) {
            return real == null ? "" : real;
        }
        boolean hasAt = real.charAt(0) == '@';
        int len = real.length() - (hasAt ? 1 : 0);
        int dotCount = Math.max(5, Math.min(16, len));
        return (hasAt ? "@" : "") + dots(dotCount);
    }

    public static String maskUrl(String url) {
        if (url == null || url.isEmpty()) {
            return url == null ? "" : url;
        }
        int scheme = url.indexOf("://");
        int hostStart = scheme >= 0 ? scheme + 3 : 0;
        int slash = url.indexOf('/', hostStart);
        if (slash < 0 || slash + 1 >= url.length()) {
            return url;
        }
        return url.substring(0, slash + 1) + dots(6);
    }

    public static String maskName(String real) {
        if (real == null || real.isEmpty()) {
            return real == null ? "" : real;
        }
        int firstEnd = real.offsetByCodePoints(0, 1);
        return real.substring(0, firstEnd) + dots(3);
    }

    public static String mask(Field field, String real) {
        if (real == null || real.isEmpty()) {
            return real == null ? "" : real;
        }
        switch (field) {
            case PHONE:
                return maskPhone(real);
            case USERNAME:
                return maskUsername(real);
            case LINK:
                return maskUrl(real);
            case ID:
                return dots(9);
            case NAME:
                return maskName(real);
            case NOTIFY:
                return real;
        }
        return real;
    }

    public static boolean isActive(boolean enabled, boolean fieldFlag) {
        return enabled && fieldFlag;
    }

    public static boolean isCopyBlocked(boolean fieldActive, int copyMode) {
        return fieldActive && copyMode == COPY_BLOCK;
    }

    public static String forCopy(boolean fieldActive, int copyMode, Field field, String real) {
        String safe = real == null ? "" : real;
        if (!fieldActive) {
            return safe;
        }
        if (copyMode == COPY_BLOCK) {
            return "";
        }
        if (copyMode == COPY_MASK) {
            return mask(field, safe);
        }
        return safe;
    }
}
