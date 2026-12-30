// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.Context;
import android.text.TextUtils;

import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_keyboard;
import org.telegram.messenger.utils.tlutils.TLKeyboardHelper;

/**
 * Slice 2.4 utility hooks for chat tweaks: selection limits, full numbers,
 * copy with author, bot inline button payload extraction, DC & offline RegDate helpers.
 */
public final class MogramTweaks {
    private MogramTweaks() {
    }

    public static int selectionLimit() {
        int val = MogramSettings.getInt("chats.selection_limit", 500);
        if (val < 100) {
            return 100;
        }
        if (val > 3000) {
            return 3000;
        }
        return val;
    }

    public static String formatFullNumber(int number) {
        String digits = Integer.toString(Math.abs(number));
        StringBuilder sb = new StringBuilder(digits.length() + digits.length() / 3 + 1);
        if (number < 0) {
            sb.append('-');
        }
        int len = digits.length();
        for (int i = 0; i < len; i++) {
            if (i > 0 && (len - i) % 3 == 0) {
                sb.append(' ');
            }
            sb.append(digits.charAt(i));
        }
        return sb.toString();
    }

    public static String formatWithAuthor(int account, MessageObject msg) {
        if (msg == null || msg.messageOwner == null) {
            return "";
        }
        long ms = msg.messageOwner.date * 1000L;
        String dateStr = new SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.US).format(new Date(ms));
        String author = resolveAuthorName(account, msg);
        String body = "";
        if (msg.messageOwner.message != null && !msg.messageOwner.message.isEmpty()) {
            body = msg.messageOwner.message;
        } else if (!TextUtils.isEmpty(msg.caption)) {
            body = msg.caption.toString();
        } else if (!TextUtils.isEmpty(msg.messageText)) {
            body = msg.messageText.toString();
        }
        if (author.isEmpty()) {
            return "[" + dateStr + "] " + body;
        }
        return "[" + dateStr + "] " + author + ": " + body;
    }

    private static String resolveAuthorName(int account, MessageObject msg) {
        MessagesController mc = MessagesController.getInstance(account);
        if (msg.messageOwner != null && msg.messageOwner.post_author != null && !msg.messageOwner.post_author.isEmpty()) {
            return msg.messageOwner.post_author;
        }
        long senderId = msg.getFromChatId();
        if (senderId > 0) {
            TLRPC.User u = mc.getUser(senderId);
            if (u != null) {
                String n = ContactsController.formatName(u.first_name, u.last_name).trim();
                if (!n.isEmpty()) {
                    return n;
                }
                if (u.username != null) {
                    return "@" + u.username;
                }
            }
        } else if (senderId < 0) {
            TLRPC.Chat c = mc.getChat(-senderId);
            if (c != null && c.title != null) {
                return c.title;
            }
        }
        return "";
    }

    public static boolean copyWithAuthor(int account, MessageObject msg) {
        String text = formatWithAuthor(account, msg);
        if (text.isEmpty()) {
            return false;
        }
        AndroidUtilities.addToClipboard(text);
        return true;
    }

    public static String extractBotButtonPayload(TL_keyboard.KeyboardButtonProto button) {
        if (button == null) {
            return null;
        }
        TL_keyboard.TL_inlineButtonTypeCallback cb = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeCallback.class);
        if (cb != null && cb.data != null) {
            String utf8 = decodeReadableUtf8(cb.data);
            return utf8 != null ? utf8 : bytesToHex(cb.data);
        }
        TL_keyboard.TL_inlineButtonTypeUrl url = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeUrl.class);
        if (url != null && url.url != null) {
            return url.url;
        }
        TL_keyboard.TL_inlineButtonTypeUrlAuth auth = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeUrlAuth.class);
        if (auth != null && auth.url != null) {
            return auth.url;
        }
        TL_keyboard.TL_inlineButtonTypeWebView wv = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeWebView.class);
        if (wv != null && wv.url != null) {
            return wv.url;
        }
        TL_keyboard.TL_inlineButtonTypeSwitchInline sw = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeSwitchInline.class);
        if (sw != null && sw.query != null) {
            return sw.query;
        }
        TL_keyboard.TL_inlineButtonTypeCopy cp = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeCopy.class);
        if (cp != null && cp.copy_text != null) {
            return cp.copy_text;
        }
        TL_keyboard.TL_inlineButtonTypeUserProfile up = TLKeyboardHelper.getType(button, TL_keyboard.TL_inlineButtonTypeUserProfile.class);
        if (up != null && up.user_id != 0) {
            return "tg://user?id=" + up.user_id;
        }
        String txt = button.getText();
        if (txt != null && !txt.isEmpty()) {
            return txt;
        }
        return null;
    }

    private static String decodeReadableUtf8(byte[] data) {
        if (data == null || data.length == 0) {
            return "";
        }
        String s = new String(data, StandardCharsets.UTF_8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\uFFFD' || (c < 0x20 && c != '\n' && c != '\r' && c != '\t')) {
                return null;
            }
        }
        return s;
    }

    private static String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(Character.forDigit((b >> 4) & 0xF, 16));
            sb.append(Character.forDigit(b & 0xF, 16));
        }
        return sb.toString();
    }

    public static int getPeerDcId(TLRPC.User user, TLRPC.Chat chat) {
        if (user != null && user.photo != null && user.photo.dc_id > 0) {
            return user.photo.dc_id;
        }
        if (chat != null && chat.photo != null && chat.photo.dc_id > 0) {
            return chat.photo.dc_id;
        }
        return 0;
    }

    public static boolean isRussian() {
        try {
            String lang = org.telegram.messenger.LocaleController.getInstance().getCurrentLocaleInfo().getLangCode();
            return lang != null && lang.toLowerCase(Locale.US).startsWith("ru");
        } catch (Throwable ignore) {
            return false;
        }
    }
}
