// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.text.TextUtils;

import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;

import java.util.List;

/**
 * Android settings cache and message-hiding check for blocked users and regex filters.
 */
public final class RegexFilterStore {
    private static volatile String cachedRaw = null;
    private static volatile List<RegexMessageFilter.Rule> cachedRules = java.util.Collections.emptyList();

    private RegexFilterStore() {
    }

    public static synchronized List<RegexMessageFilter.Rule> getRules() {
        String raw = MogramSettings.getString("history.regex_rules");
        if (!raw.equals(cachedRaw)) {
            cachedRaw = raw;
            cachedRules = RegexMessageFilter.parseRules(raw);
        }
        return cachedRules;
    }

    public static synchronized void saveRules(List<RegexMessageFilter.Rule> rules) {
        String serialized = RegexMessageFilter.serializeRules(rules);
        cachedRaw = serialized;
        cachedRules = RegexMessageFilter.parseRules(serialized);
        MogramSettings.setString("history.regex_rules", serialized);
    }

    public static boolean shouldHideInChat(int account, long dialogId, MessageObject obj) {
        if (obj == null || obj.isOutOwner() || obj.messageOwner == null || obj.messageOwner.action != null) {
            return false;
        }
        if (MogramSettings.getBool("filters.hide_blocked")) {
            long senderId = obj.getFromChatId();
            if (senderId > 0 && MessagesController.getInstance(account).blockePeers.indexOfKey(senderId) >= 0) {
                return true;
            }
        }
        if (MogramSettings.getBool("history.filters_enabled")) {
            List<RegexMessageFilter.Rule> rules = getRules();
            if (!rules.isEmpty()) {
                String text = obj.messageText != null ? obj.messageText.toString() : "";
                if (TextUtils.isEmpty(text) && obj.caption != null) {
                    text = obj.caption.toString();
                }
                if (!TextUtils.isEmpty(text) && RegexMessageFilter.matchesAny(text, rules)) {
                    return true;
                }
            }
        }
        return false;
    }
}

