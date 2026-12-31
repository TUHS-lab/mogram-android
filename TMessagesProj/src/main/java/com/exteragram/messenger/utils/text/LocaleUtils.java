// Mogram: разбор текста из exteraGram (GPL-3), только то, что нужно движку плагинов.
package com.exteragram.messenger.utils.text;

import static org.telegram.messenger.AndroidUtilities.dp;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.text.Html;
import android.text.Spannable;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ImageSpan;
import android.text.style.ReplacementSpan;
import android.text.style.URLSpan;
import android.view.View;
import androidx.annotation.DrawableRes;
import androidx.core.content.ContextCompat;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.Emoji;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LinkifyPort;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AlertsCreator;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.ColoredImageSpan;
import org.telegram.ui.Components.URLSpanNoUnderline;
import org.telegram.ui.Components.URLSpanReplacement;
import org.telegram.ui.FilterCreateActivity;
import org.telegram.ui.LaunchActivity;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LocaleUtils {
    private static final Pattern MARKDOWN_LINK_PATTERN = Pattern.compile("\\[([^]]+?)]\\(" + "([^)\\s]+)\\)");
    private static final Pattern HEX_PATTERN = Pattern.compile("(?<![a-zA-Z0-9])#([A-Fa-f0-9]{6}|[A-Fa-f0-9]{8})(?![a-zA-Z0-9])");

    public static Spannable createCopySpan(BaseFragment fragment) {
        SpannableString copyText = new SpannableString(" ");
        Drawable copyIcon = ContextCompat.getDrawable(fragment.getParentActivity(), R.drawable.msg_copy).mutate();
        copyIcon.setColorFilter(new PorterDuffColorFilter(Theme.getColor(Theme.key_undo_cancelColor, fragment.getResourceProvider()), PorterDuff.Mode.SRC_IN));
        copyIcon.setBounds(0, 0, dp(22), dp(22));
        copyText.setSpan(new ImageSpan(copyIcon, ImageSpan.ALIGN_BOTTOM), 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        return copyText;
    }

    public static CharSequence applyNewSpan(CharSequence str) {
        return applyBadge(str, "NEW", Theme.key_featuredStickers_addButton, Theme.key_featuredStickers_buttonText);
    }

    public static CharSequence applyBadge(CharSequence str, CharSequence badge, int backgroundColorKey, int textColorKey) {
        if (str == null) str = "";
        SpannableStringBuilder spannableStringBuilder = new SpannableStringBuilder(str);
        spannableStringBuilder.append("  d");
        FilterCreateActivity.NewSpan span = new FilterCreateActivity.NewSpan(10);
        span.setText(badge == null ? "" : badge.toString());
        span.setTypeface(AndroidUtilities.bold());
        span.setColor(Theme.getColor(backgroundColorKey));
        spannableStringBuilder.setSpan(span, spannableStringBuilder.length() - 1, spannableStringBuilder.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return spannableStringBuilder;
    }

    public static CharSequence formatWithHtmlURLs(CharSequence charSequence) {
        if (TextUtils.isEmpty(charSequence)) {
            return charSequence;
        }
        Spannable spannable = new SpannableString(charSequence);
        URLSpan[] spans = spannable.getSpans(0, charSequence.length(), URLSpan.class);
        SpannableStringBuilder ssb = new SpannableStringBuilder(spannable);

        for (URLSpan urlSpan : spans) {
            int start = ssb.getSpanStart(urlSpan);
            int end = ssb.getSpanEnd(urlSpan);
            String url = urlSpan.getURL();
            ssb.removeSpan(urlSpan);

            URLSpanNoUnderline newSpan = new URLSpanNoUnderline(url) {
                @Override
                public void onClick(View widget) {
                    super.onClick(widget);
                }
            };
            ssb.setSpan(newSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return ssb;
    }

    public static CharSequence formatWithUsernames(CharSequence text) {
        return formatWithUsernames(text, LaunchActivity.getSafeLastFragment());
    }

    public static CharSequence formatWithUsernames(CharSequence text, BaseFragment fragment) {
        return formatWithUsernames(text, fragment, null);
    }

    public static CharSequence formatWithUsernames(CharSequence text, BaseFragment fragment, Runnable onClick) {
        if (TextUtils.isEmpty(text)) {
            return text;
        }
        SpannableStringBuilder stringBuilder = new SpannableStringBuilder(text);
        int start = -1;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '@') {
                start = i;
            } else if (start != -1 && (i + 1 == text.length() ||
                    !(Character.isLetterOrDigit(text.charAt(i + 1)) || text.charAt(i + 1) == '_'))) {
                int end = i + 1;
                if (end - start > 1) {
                    URLSpan[] spans = stringBuilder.getSpans(start, end, URLSpan.class);
                    if (spans != null && spans.length > 0) {
                        start = -1;
                        continue;
                    }
                    String username = text.subSequence(start, end).toString();
                    try {
                        URLSpanNoUnderline urlSpan = new URLSpanNoUnderline(username) {
                            @Override
                            public void onClick(View widget) {
                                if (onClick != null) {
                                    onClick.run();
                                }
                                if (fragment != null && fragment.getMessagesController() != null) {
                                    fragment.getMessagesController().openByUserName(username.substring(1), fragment, 1);
                                }
                            }
                        };
                        stringBuilder.setSpan(urlSpan, start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    } catch (Exception e) {
                        FileLog.e(e);
                    }
                }
                start = -1;
            }
        }

        return stringBuilder;
    }

    public static CharSequence fullyFormatText(CharSequence text) {
        return fullyFormatText(text, null, null);
    }

    public static CharSequence fullyFormatText(CharSequence text, BaseFragment fragment, Runnable onClick) {
        if (TextUtils.isEmpty(text)) {
            return text;
        }

        text = formatWithURLs(text);

        CharSequence[] arr = new CharSequence[]{text};
        parseMarkdownLinks(arr, onClick);
        text = arr[0];

        if (fragment != null && onClick != null) {
            text = formatWithUsernames(text, fragment, onClick);
        } else {
            text = formatWithUsernames(text);
        }

        text = AndroidUtilities.replaceTags(text);

        return text;
    }

    public static SpannableStringBuilder replaceArrows(Context context, CharSequence text, @DrawableRes int icon) {
        SpannableStringBuilder builder = new SpannableStringBuilder(text);
        int index = TextUtils.indexOf(builder, "->");
        while (index >= 0) {
            ColoredImageSpan span = new ColoredImageSpan(ContextCompat.getDrawable(context, icon).mutate(), ColoredImageSpan.ALIGN_CENTER);
            if (LocaleController.isRTL) {
                span.rotate(180);
            }
            builder.replace(index, index + 2, ">");
            builder.setSpan(span, index, index + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            index = TextUtils.indexOf(builder, "->", index + 1);
        }
        return builder;
    }

    public static CharSequence formatWithURLs(CharSequence charSequence) {
        if (TextUtils.isEmpty(charSequence)) {
            return charSequence;
        }

        SpannableStringBuilder stringBuilder = new SpannableStringBuilder(charSequence);
        Matcher matcher = LinkifyPort.WEB_URL.matcher(charSequence);

        while (matcher.find()) {
            try {
                URLSpanNoUnderline urlSpan = new URLSpanNoUnderline(ensureUrlHasHttps(matcher.group(0))) {
                    @Override
                    public void onClick(View widget) {
                        super.onClick(widget);
                    }
                };
                stringBuilder.setSpan(urlSpan, matcher.start(), matcher.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            } catch (Exception e) {
                FileLog.e(e);
            }
        }

        return stringBuilder;
    }

    public static void parseMarkdownLinks(CharSequence[] message) {
        parseMarkdownLinks(message, null);
    }

    public static void parseMarkdownLinks(CharSequence[] message, Runnable onClick) {
        if (message == null || message.length == 0 || message[0] == null) {
            return;
        }
        final SpannableStringBuilder out = new SpannableStringBuilder(message[0]);
        final java.util.regex.Matcher matcher = MARKDOWN_LINK_PATTERN.matcher(out.toString());
        final java.util.ArrayList<int[]> found = new java.util.ArrayList<>();
        final java.util.ArrayList<String> urls = new java.util.ArrayList<>();
        while (matcher.find()) {
            found.add(new int[]{matcher.start(), matcher.end(), matcher.start(1), matcher.end(1)});
            urls.add(matcher.group(2));
        }
        for (int i = found.size() - 1; i >= 0; i--) {
            final int[] at = found.get(i);
            final SpannableStringBuilder label = new SpannableStringBuilder(out.subSequence(at[2], at[3]));
            label.setSpan(new URLSpanNoUnderline(ensureUrlHasHttps(urls.get(i))) {
                @Override
                public void onClick(android.view.View widget) {
                    if (onClick != null) {
                        onClick.run();
                    }
                    super.onClick(widget);
                }
            }, 0, label.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.replace(at[0], at[1], label);
        }
        message[0] = out;
    }

    public static String ensureUrlHasHttps(String text) {
        if (text == null || text.contains("://") || !android.util.Patterns.WEB_URL.matcher(text).matches()) {
            return text;
        }
        return "https://" + text;
    }

}
