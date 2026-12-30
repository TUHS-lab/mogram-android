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

    // Градиентный фон чата: анимированные обои самого Telegram с нашими цветами.
    private static final int[][] GRADIENT_DARK = {
            {0xff1b1b1d, 0xff2b2b2f, 0xff161618, 0xff252528}, // графит
            {0xff10242b, 0xff1d3a35, 0xff1a1f3a, 0xff2a2344}, // аврора
            {0xff33181f, 0xff3d2417, 0xff241a33, 0xff3a1c2c}, // закат
            {0xff0f1d33, 0xff12303d, 0xff151a2e, 0xff0f2a3a}, // океан
            {0xff2b1033, 0xff101c3d, 0xff33102a, 0xff0d2b33}, // неон
            {0xff14271a, 0xff232b16, 0xff10261f, 0xff1c2f1c}, // лес
    };
    private static final int[][] GRADIENT_LIGHT = {
            {0xffe9e9eb, 0xffd8d8dc, 0xfff1f1f3, 0xffdedee2},
            {0xffcdeee4, 0xffd6e2f7, 0xffe4dcf5, 0xffd2f0d9},
            {0xfff8d9cf, 0xfffbe6c4, 0xfff0d6ea, 0xfffad2d9},
            {0xffd2e6f8, 0xffcfeef0, 0xffdfe2f7, 0xffd8f0fb},
            {0xffefd3f5, 0xffd3ddfb, 0xfffbd4ea, 0xffd0f1f6},
            {0xffd8ecd3, 0xffeaefcb, 0xffd2ede0, 0xffdfeed6},
    };
    private static org.telegram.ui.Components.MotionBackgroundDrawable gradient;
    private static int gradientKey = -1;

    public static android.graphics.drawable.Drawable gradientWallpaper() {
        if (org.telegram.messenger.ApplicationLoader.applicationContext == null
                || !MogramSettings.getBool("look.gradient.enabled")) {
            return null;
        }
        if (Theme.getActiveTheme() == null) {
            return null;
        }
        boolean dark = Theme.isCurrentThemeDark();
        int preset = Math.max(0, Math.min(GRADIENT_DARK.length - 1, MogramSettings.getInt("look.gradient.preset")));
        int key = preset * 2 + (dark ? 1 : 0);
        if (gradient == null || gradientKey != key) {
            int[] c = (dark ? GRADIENT_DARK : GRADIENT_LIGHT)[preset];
            gradient = new org.telegram.ui.Components.MotionBackgroundDrawable(c[0], c[1], c[2], c[3], false);
            gradientKey = key;
        }
        return gradient;
    }

    /** Серая тема: пузыри и всё, что в них нарисовано, без цвета. */
    public static Integer grayBubble(int key, int color) {
        if (key == Theme.key_chat_outBubbleGradient1 || key == Theme.key_chat_outBubbleGradient2
                || key == Theme.key_chat_outBubbleGradient3) {
            return 0;
        }
        for (int k : new int[]{Theme.key_chat_inBubble, Theme.key_chat_inBubbleSelected, Theme.key_chat_outBubble,
                Theme.key_chat_outBubbleSelected, Theme.key_chat_messageTextIn, Theme.key_chat_messageTextOut,
                Theme.key_chat_messageLinkIn, Theme.key_chat_messageLinkOut, Theme.key_chat_outTimeText,
                Theme.key_chat_outSentCheck, Theme.key_chat_outSentCheckRead, Theme.key_chat_outViews,
                Theme.key_chat_outReplyLine, Theme.key_chat_outReplyNameText, Theme.key_chat_inReplyLine,
                Theme.key_chat_inReplyNameText, Theme.key_chat_outForwardedNameText, Theme.key_chat_inForwardedNameText,
                Theme.key_chat_outAudioSeekbarFill, Theme.key_chat_inAudioSeekbarFill, Theme.key_chat_outLoader,
                Theme.key_chat_inLoader, Theme.key_chat_outFileNameText, Theme.key_chat_inFileNameText,
                Theme.key_chat_outSiteNameText, Theme.key_chat_inSiteNameText}) {
            if (k == key) {
                int g = (int) (0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color) + 0.5f);
                return Color.argb(Color.alpha(color), g, g, g);
            }
        }
        return null;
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
        } else if (key != null && key.startsWith("look.gradient.")) {
            AndroidUtilities.runOnUIThread(() -> org.telegram.messenger.NotificationCenter.getGlobalInstance()
                    .postNotificationName(org.telegram.messenger.NotificationCenter.didSetNewWallpapper));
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
