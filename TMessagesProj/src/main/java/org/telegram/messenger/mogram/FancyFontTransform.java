// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java outgoing font mode mapping (both Telegram entity kinds 1..8 and Unicode Latin styles 9..14).
 * Matches Desktop mogram_snippets.cpp semantics.
 */
public final class FancyFontTransform {
    public static final int MODE_NORMAL = 0;
    public static final int MODE_BOLD = 1;
    public static final int MODE_ITALIC = 2;
    public static final int MODE_BOLD_ITALIC = 3;
    public static final int MODE_UNDERLINE = 4;
    public static final int MODE_STRIKE = 5;
    public static final int MODE_MONO = 6;
    public static final int MODE_SPOILER = 7;
    public static final int MODE_QUOTE = 8;
    public static final int MODE_UNI_BOLD = 9;
    public static final int MODE_UNI_SCRIPT = 10;
    public static final int MODE_UNI_GOTHIC = 11;
    public static final int MODE_UNI_CIRCLES = 12;
    public static final int MODE_UNI_WIDE = 13;
    public static final int MODE_UNI_SMALL_CAPS = 14;

    public static final String[] CHOICE_RES = {
        "MogFontNormal",
        "MogFontBold",
        "MogFontItalic",
        "MogFontBoldItalic",
        "MogFontUnderline",
        "MogFontStrike",
        "MogFontMono",
        "MogFontSpoiler",
        "MogFontQuote",
        "MogFontUniBold",
        "MogFontUniScript",
        "MogFontUniGothic",
        "MogFontUniCircles",
        "MogFontUniWide",
        "MogFontUniSmallCaps"
    };

    private static final String SMALL_CAPS = "\u1d00\u0299\u1d04\u1d05\u1d07\ua730\u0262\u029c\u026a\u1d0a\u1d0b\u029f\u1d0d\u0274\u1d0f\u1d18\ua7af\u0280\ua731\u1d1b\u1d1c\u1d20\u1d21\u02e3\u028f\u1d22";
    private static final Pattern WORD_PATTERN = Pattern.compile("\\S+");
    private static final Pattern DOMAIN_PATTERN = Pattern.compile("[A-Za-z0-9_]+\\.[A-Za-z]{2,}");

    private FancyFontTransform() {
    }

    public static boolean shouldSkipMessage(String text) {
        if (text == null) {
            return true;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return true;
        }
        char first = trimmed.charAt(0);
        return first == '.' || first == '/' || first == '!' || first == ';';
    }

    public static boolean isEntityMode(int mode) {
        return mode >= MODE_BOLD && mode <= MODE_QUOTE;
    }

    public static boolean isUnicodeMode(int mode) {
        return mode >= MODE_UNI_BOLD && mode <= MODE_UNI_SMALL_CAPS;
    }

    public static boolean isProtectedWord(String word) {
        if (word == null || word.isEmpty()) {
            return false;
        }
        return word.indexOf('/') >= 0
            || word.indexOf('@') >= 0
            || word.indexOf('#') >= 0
            || word.indexOf(':') >= 0
            || DOMAIN_PATTERN.matcher(word).find();
    }

    public static String transformText(String text, int mode) {
        if (!isUnicodeMode(mode) || shouldSkipMessage(text)) {
            return text;
        }
        int kind = mode - MODE_UNI_BOLD;
        StringBuilder out = new StringBuilder(text.length());
        int last = 0;
        Matcher m = WORD_PATTERN.matcher(text);
        while (m.find()) {
            out.append(text, last, m.start());
            String word = m.group();
            out.append(isProtectedWord(word) ? word : mapLatin(word, kind));
            last = m.end();
        }
        out.append(text, last, text.length());
        return out.toString();
    }

    public static String mapLatin(String input, int kind) {
        if (input == null || input.isEmpty()) {
            return input == null ? "" : "";
        }
        StringBuilder sb = new StringBuilder(input.length() * 2);
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            boolean upper = c >= 'A' && c <= 'Z';
            boolean lower = c >= 'a' && c <= 'z';
            boolean digit = c >= '0' && c <= '9';
            if (!upper && !lower && !digit) {
                sb.append(c);
                continue;
            }
            int n = upper ? (c - 'A') : lower ? (c - 'a') : (c - '0');
            switch (kind) {
                case 0: // Bold
                    sb.appendCodePoint(upper ? (0x1D400 + n) : lower ? (0x1D41A + n) : (0x1D7CE + n));
                    break;
                case 1: // Script
                    if (digit) {
                        sb.append(c);
                    } else {
                        sb.appendCodePoint(upper ? (0x1D4D0 + n) : (0x1D4EA + n));
                    }
                    break;
                case 2: // Gothic
                    if (digit) {
                        sb.append(c);
                    } else {
                        sb.appendCodePoint(upper ? (0x1D56C + n) : (0x1D586 + n));
                    }
                    break;
                case 3: // Circles
                    if (digit) {
                        sb.appendCodePoint(n == 0 ? 0x24EA : (0x2460 + n - 1));
                    } else {
                        sb.appendCodePoint(upper ? (0x24B6 + n) : (0x24D0 + n));
                    }
                    break;
                case 4: // Wide
                    sb.appendCodePoint(upper ? (0xFF21 + n) : lower ? (0xFF41 + n) : (0xFF10 + n));
                    break;
                default: // Small caps
                    if (upper || lower) {
                        sb.append(SMALL_CAPS.charAt(n));
                    } else {
                        sb.append(c);
                    }
                    break;
            }
        }
        return sb.toString();
    }
}

