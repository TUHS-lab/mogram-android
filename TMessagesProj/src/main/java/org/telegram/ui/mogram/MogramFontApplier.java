// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;

import org.telegram.messenger.mogram.FancyFontTransform;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.ui.Components.QuoteSpan;
import org.telegram.ui.Components.TextStyleSpan;

/**
 * Applies configured outgoing message font style (chats.font) unless the message
 * is a command or already carries manual formatting spans.
 */
public final class MogramFontApplier {
    private MogramFontApplier() {
    }

    public static CharSequence apply(CharSequence message) {
        if (TextUtils.isEmpty(message)) {
            return message;
        }
        int mode = MogramSettings.getInt("chats.font");
        if (mode <= FancyFontTransform.MODE_NORMAL) {
            return message;
        }
        String raw = message.toString();
        if (FancyFontTransform.shouldSkipMessage(raw)) {
            return message;
        }
        if (message instanceof Spanned) {
            Spanned sp = (Spanned) message;
            TextStyleSpan[] existingStyles = sp.getSpans(0, sp.length(), TextStyleSpan.class);
            QuoteSpan[] existingQuotes = sp.getSpans(0, sp.length(), QuoteSpan.class);
            if ((existingStyles != null && existingStyles.length > 0)
                    || (existingQuotes != null && existingQuotes.length > 0)) {
                return message;
            }
        }
        if (FancyFontTransform.isEntityMode(mode)) {
            SpannableStringBuilder ssb = message instanceof SpannableStringBuilder
                ? (SpannableStringBuilder) message
                : new SpannableStringBuilder(message);
            int len = ssb.length();
            if (mode == FancyFontTransform.MODE_QUOTE) {
                QuoteSpan.putQuote(ssb, 0, len, false);
                return ssb;
            }
            TextStyleSpan.TextStyleRun run = new TextStyleSpan.TextStyleRun();
            switch (mode) {
                case FancyFontTransform.MODE_BOLD:
                    run.flags |= TextStyleSpan.FLAG_STYLE_BOLD;
                    break;
                case FancyFontTransform.MODE_ITALIC:
                    run.flags |= TextStyleSpan.FLAG_STYLE_ITALIC;
                    break;
                case FancyFontTransform.MODE_BOLD_ITALIC:
                    run.flags |= TextStyleSpan.FLAG_STYLE_BOLD | TextStyleSpan.FLAG_STYLE_ITALIC;
                    break;
                case FancyFontTransform.MODE_UNDERLINE:
                    run.flags |= TextStyleSpan.FLAG_STYLE_UNDERLINE;
                    break;
                case FancyFontTransform.MODE_STRIKE:
                    run.flags |= TextStyleSpan.FLAG_STYLE_STRIKE;
                    break;
                case FancyFontTransform.MODE_MONO:
                    run.flags |= TextStyleSpan.FLAG_STYLE_MONO;
                    break;
                case FancyFontTransform.MODE_SPOILER:
                    run.flags |= TextStyleSpan.FLAG_STYLE_SPOILER;
                    break;
                default:
                    return message;
            }
            ssb.setSpan(new TextStyleSpan(run), 0, len, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            return ssb;
        }
        if (FancyFontTransform.isUnicodeMode(mode)) {
            return FancyFontTransform.transformText(raw, mode);
        }
        return message;
    }
}
