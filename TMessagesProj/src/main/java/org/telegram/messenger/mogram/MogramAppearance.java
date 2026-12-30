// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.SharedPreferences;
import android.graphics.Color;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.ActionBar.Theme;

/**
 * Custom chat bubble radius, outgoing/incoming bubble colors, and text color overrides.
 */
public final class MogramAppearance {
    private MogramAppearance() {
    }

    private static volatile Boolean gray;

    // Theme.getColor зовётся очень часто: настройку держим в памяти.
    public static boolean grayTheme() {
        Boolean value = gray;
        if (value == null) {
            gray = value = MogramSettings.getBool("look.gray");
        }
        return value;
    }

    public static void syncBubbleRadiusFromSettings() {
        int configured = MogramSettings.getInt("look.round_bubbles");
        if (configured >= 6 && configured <= 28 && SharedConfig.bubbleRadius != configured) {
            SharedConfig.bubbleRadius = configured;
            try {
                SharedPreferences.Editor editor = MessagesController.getGlobalMainSettings().edit();
                editor.putInt("bubbleRadius", configured);
                editor.apply();
            } catch (Throwable ignored) {
            }
        }
    }

    public static void onSettingChanged(String key) {
        if ("look.gray".equals(key)) {
            gray = null;
            AndroidUtilities.runOnUIThread(() -> Theme.applyChatTheme(false, true));
        } else if ("look.round_bubbles".equals(key)) {
            syncBubbleRadiusFromSettings();
            AndroidUtilities.runOnUIThread(() -> Theme.applyChatTheme(false, true));
        } else if ("bubbles.enabled".equals(key)
                || "look.bubble_out_bg".equals(key)
                || "look.bubble_out_text".equals(key)
                || "look.bubble_in_bg".equals(key)
                || "look.bubble_in_text".equals(key)) {
            AndroidUtilities.runOnUIThread(() -> Theme.applyChatTheme(false, true));
        }
    }

    // Theme.getColor runs for every view. Only chat colors need a preference snapshot.
    private static volatile BubblePalette palette;

    private static final class BubblePalette {
        final boolean enabled = MogramSettings.getBool("bubbles.enabled");
        final Integer out = enabled ? parseColorSetting("look.bubble_out_bg") : null;
        final Integer in = enabled ? parseColorSetting("look.bubble_in_bg") : null;
        final Integer outText = enabled ? parseColorSetting("look.bubble_out_text") : null;
        final Integer inText = enabled ? parseColorSetting("look.bubble_in_text") : null;
        final Integer outSelected = out == null ? null : shiftLighter(out, 0.12f);
        final Integer inSelected = in == null ? null : shiftLighter(in, 0.12f);
        final Integer outShadow = out == null ? null : shadowColor(out);
        final Integer inShadow = in == null ? null : shadowColor(in);
    }

    static {
        MogramSettings.addListener(key -> {
            if ("*".equals(key) || "bubbles.enabled".equals(key)
                    || (key != null && key.startsWith("look.bubble_"))) {
                synchronized (MogramAppearance.class) {
                    palette = null;
                }
            }
        });
    }

    private static synchronized BubblePalette loadPalette() {
        if (palette == null) palette = new BubblePalette();
        return palette;
    }

    public static Integer overrideChatColor(int key) {
        boolean outgoing = key == Theme.key_chat_outBubble || key == Theme.key_chat_outBubbleGradient1
                || key == Theme.key_chat_outBubbleGradient2 || key == Theme.key_chat_outBubbleGradient3;
        if (!outgoing && key != Theme.key_chat_inBubble && key != Theme.key_chat_inBubbleSelected
                && key != Theme.key_chat_outBubbleSelected && key != Theme.key_chat_inBubbleShadow
                && key != Theme.key_chat_outBubbleShadow && key != Theme.key_chat_messageTextOut
                && key != Theme.key_chat_messageTextIn) return null;
        BubblePalette colors = palette;
        if (colors == null) colors = loadPalette();
        if (outgoing) return colors.out;
        if (key == Theme.key_chat_inBubble) return colors.in;
        if (key == Theme.key_chat_inBubbleSelected) return colors.inSelected;
        if (key == Theme.key_chat_outBubbleSelected) return colors.outSelected;
        if (key == Theme.key_chat_inBubbleShadow) return colors.inShadow;
        if (key == Theme.key_chat_outBubbleShadow) return colors.outShadow;
        return key == Theme.key_chat_messageTextOut ? colors.outText : colors.inText;
    }

    public static Integer parseColorSetting(String key) {
        String raw = MogramSettings.getString(key).trim();
        if (TextUtils.isEmpty(raw)) {
            return null;
        }
        try {
            String hex = raw.startsWith("#") ? raw : ("#" + raw);
            return Color.parseColor(hex);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static int shiftLighter(int color, float amount) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] = Math.min(1f, hsv[2] + (1f - hsv[2]) * amount);
        return Color.HSVToColor(Color.alpha(color), hsv);
    }

    private static int shadowColor(int color) {
        int r = (int) (Color.red(color) * 0.66f);
        int g = (int) (Color.green(color) * 0.66f);
        int b = (int) (Color.blue(color) * 0.66f);
        return Color.argb(60, r, g, b);
    }
}
