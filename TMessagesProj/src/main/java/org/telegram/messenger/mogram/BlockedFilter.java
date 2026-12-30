// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;

/**
 * Hides messages from blacklisted users in group/channel chats when filters.hide_blocked is enabled.
 */
public final class BlockedFilter {
    private BlockedFilter() {
    }

    public static boolean isEnabled() {
        return MogramSettings.getBool("filters.hide_blocked");
    }

    public static boolean shouldHide(int account, MessageObject message, long chatDialogId) {
        if (!isEnabled() || message == null || message.messageOwner == null) {
            return false;
        }
        if (!DialogObject.isChatDialog(chatDialogId)) {
            return false;
        }
        TLRPC.Peer from = message.messageOwner.from_id;
        if (from == null) {
            return false;
        }
        long senderId = MessageObject.getPeerId(from);
        if (senderId <= 0 || senderId == UserConfig.getInstance(account).getClientUserId()) {
            return false;
        }
        MessagesController mc = MessagesController.getInstance(account);
        if (mc.totalBlockedCount == -1 && !mc.loadingBlockedPeers) {
            mc.getBlockedPeers(true);
        }
        return mc.blockePeers.indexOfKey(senderId) >= 0;
    }
}
