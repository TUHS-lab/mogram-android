// Mogram: замена помощника exteraGram, шапка остаётся обычной.
package com.exteragram.messenger.utils.ui;

import androidx.core.graphics.ColorUtils;

import org.telegram.ui.ActionBar.ActionBar;

public final class ChatHeaderUiHelper {
    public static void applyChatHeaderGlassStyle(ActionBar actionBar, boolean glass) {
    }

    public static boolean isLightChatStatusBar(ActionBar actionBar, int color, boolean glass) {
        return ColorUtils.calculateLuminance(color) > 0.7;
    }
}
