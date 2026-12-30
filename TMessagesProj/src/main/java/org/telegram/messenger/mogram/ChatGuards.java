// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.Context;
import android.os.SystemClock;
import android.text.TextUtils;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;
import org.telegram.messenger.UserConfig;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Automated incoming spam guards: sticker flood, threat keywords, non-contact PMs, mass group invites.
 * Matches Desktop mogram_misc.cpp Guard section.
 */
public final class ChatGuards {
    private static final long APP_START_MS = SystemClock.elapsedRealtime();
    private static final Map<Long, ArrayDeque<Long>> STICKER_LOGS = new HashMap<>();
    private static final Set<Long> SEEN_INVITE_CHATS = Collections.synchronizedSet(new HashSet<>());
    private static final ArrayDeque<Long> MASS_ADD_TIMES = new ArrayDeque<>();

    private ChatGuards() {
    }

    public static void onIncomingMessages(int account, long dialogId, ArrayList<MessageObject> messages) {
        if (messages == null || messages.isEmpty()) {
            return;
        }
        if (dialogId < 0) {
            long selfId = UserConfig.getInstance(account).getClientUserId();
            for (int i = 0; i < messages.size(); i++) {
                MessageObject obj = messages.get(i);
                if (obj != null && obj.messageOwner != null && obj.messageOwner.action instanceof TLRPC.TL_messageActionChatAddUser) {
                    TLRPC.TL_messageActionChatAddUser act = (TLRPC.TL_messageActionChatAddUser) obj.messageOwner.action;
                    if (act.users != null && act.users.contains(selfId)) {
                        onInvitedToChat(account, -dialogId, obj.getFromChatId());
                    }
                }
            }
            return;
        }
        if (dialogId <= 0) {
            return;
        }
        MessagesController mc = MessagesController.getInstance(account);
        TLRPC.User user = mc.getUser(dialogId);
        if (user == null || user.self || user.bot || user.verified) {
            return;
        }
        boolean isContact = user.contact || ContactsController.getInstance(account).contactsDict.get(user.id) != null;
        if (MogramSettings.getBool("guard.contacts_only") && !isContact) {
            // Auto-mute unsolicited PM notifications from strangers if enabled.
            try {
                if (!mc.isDialogMuted(dialogId, 0)) {
                    org.telegram.messenger.NotificationsController.getInstance(account).muteDialog(dialogId, 0, true);
                }
            } catch (Throwable ignored) {
            }
        }
        boolean onlyStrangers = MogramSettings.get("guard.only_strangers", true);
        if (onlyStrangers && isContact) {
            return;
        }

        for (int i = 0; i < messages.size(); i++) {
            MessageObject obj = messages.get(i);
            if (obj == null || obj.isOutOwner() || obj.messageOwner == null || obj.messageOwner.action != null) {
                continue;
            }
            if (MogramSettings.getBool("guard.stickers") && obj.isSticker()) {
                if (recordStickerFlood(user.id)) {
                    blockWithToast(mc, user, LocaleController.getString(R.string.MogGuardBlockedStickers));
                    return;
                }
            }
            if (MogramSettings.getBool("guard.threats") && !isThreatExempt(user)) {
                String txt = obj.messageText != null ? obj.messageText.toString().toLowerCase(Locale.ROOT) : "";
                if (!txt.isEmpty() && matchesThreat(txt)) {
                    blockWithToast(mc, user, LocaleController.getString(R.string.MogGuardBlockedThreats));
                    return;
                }
            }
        }
    }

    public static void onInvitedToChat(int account, long chatId, long inviterId) {
        if (!MogramSettings.getBool("guard.mass_add")) {
            return;
        }
        if (SystemClock.elapsedRealtime() - APP_START_MS < 90_000L) {
            return;
        }
        if (!SEEN_INVITE_CHATS.add(chatId)) {
            return;
        }
        MessagesController mc = MessagesController.getInstance(account);
        TLRPC.User inviter = inviterId > 0 ? mc.getUser(inviterId) : null;
        if (inviter != null && (inviter.contact || ContactsController.getInstance(account).contactsDict.get(inviterId) != null)) {
            return;
        }

        long now = SystemClock.elapsedRealtime();
        int windowMin = Math.max(1, MogramSettings.getInt("guard.mass_minutes"));
        long windowMs = windowMin * 60_000L;
        int threshold = Math.max(2, MogramSettings.getInt("guard.mass_count"));

        synchronized (MASS_ADD_TIMES) {
            MASS_ADD_TIMES.addLast(now);
            while (!MASS_ADD_TIMES.isEmpty() && now - MASS_ADD_TIMES.peekFirst() > windowMs) {
                MASS_ADD_TIMES.removeFirst();
            }
            if (MogramSettings.getBool("guard.mass_leave")) {
                mc.deleteParticipantFromChat(chatId, mc.getUser(UserConfig.getInstance(account).getClientUserId()));
            }
            if (MASS_ADD_TIMES.size() >= threshold) {
                MASS_ADD_TIMES.clear();
                restrictInvitesToContacts(account);
                showToast(LocaleController.getString(R.string.MogGuardMassInviteTriggered));
            }
        }
    }

    private static boolean recordStickerFlood(long userId) {
        int maxCount = Math.max(2, MogramSettings.getInt("guard.sticker_count"));
        long windowMs = Math.max(1, MogramSettings.getInt("guard.sticker_seconds")) * 1000L;
        long now = SystemClock.elapsedRealtime();
        synchronized (STICKER_LOGS) {
            ArrayDeque<Long> q = STICKER_LOGS.computeIfAbsent(userId, k -> new ArrayDeque<>());
            q.addLast(now);
            while (!q.isEmpty() && now - q.peekFirst() > windowMs) {
                q.removeFirst();
            }
            if (q.size() >= maxCount) {
                STICKER_LOGS.remove(userId);
                return true;
            }
            return false;
        }
    }

    private static boolean matchesThreat(String lowerText) {
        String raw = MogramSettings.getString("guard.threat_words");
        if (TextUtils.isEmpty(raw)) {
            return false;
        }
        String[] parts = raw.split("[,\\n;]");
        for (String p : parts) {
            String w = p.trim().toLowerCase(Locale.ROOT);
            if (!w.isEmpty() && lowerText.contains(w)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isThreatExempt(TLRPC.User user) {
        if (user == null) {
            return false;
        }
        String raw = MogramSettings.getString("guard.threat_exempt");
        if (TextUtils.isEmpty(raw)) {
            return false;
        }
        String idStr = String.valueOf(user.id);
        String uname = !TextUtils.isEmpty(user.username) ? user.username.toLowerCase(Locale.ROOT) : "";
        for (String part : raw.split("[,\\n;\\s]+")) {
            String clean = part.trim().toLowerCase(Locale.ROOT);
            if (clean.startsWith("@")) {
                clean = clean.substring(1);
            }
            if (clean.equals(idStr) || (!uname.isEmpty() && clean.equals(uname))) {
                return true;
            }
        }
        return false;
    }

    private static void blockWithToast(MessagesController mc, TLRPC.User user, String reason) {
        mc.blockPeer(user.id);
        String name = !TextUtils.isEmpty(user.first_name) ? user.first_name : String.valueOf(user.id);
        showToast(name + ": " + reason);
    }

    private static void restrictInvitesToContacts(int account) {
        try {
            TL_account.setPrivacy req = new TL_account.setPrivacy();
            req.key = new TLRPC.TL_inputPrivacyKeyChatInvite();
            req.rules.add(new TLRPC.TL_inputPrivacyValueAllowContacts());
            ConnectionsManager.getInstance(account).sendRequest(req, (res, err) -> {
                if (err == null && res instanceof TL_account.privacyRules) {
                    ContactsController.getInstance(account).setPrivacyRules(
                        ((TL_account.privacyRules) res).rules,
                        ContactsController.PRIVACY_RULES_TYPE_INVITE
                    );
                }
            });
        } catch (Throwable ignored) {
        }
    }

    private static void showToast(String msg) {
        AndroidUtilities.runOnUIThread(() -> {
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx != null && !TextUtils.isEmpty(msg)) {
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show();
            }
        });
    }
}