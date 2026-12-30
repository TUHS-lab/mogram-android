// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.util.ArrayList;
import java.util.List;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;

/**
 * Device-local pinned dialogs stored in MogramSettings ("chats.local_pins" CSV).
 * Sorted ahead of Telegram server pins without modifying folder limits or syncing to server.
 */
public final class LocalPinsController {
    private static final String KEY_PINS = "chats.local_pins";

    private LocalPinsController() {
    }

    public static List<Long> getPinnedIds() {
        String raw = MogramSettings.getString(KEY_PINS, "");
        List<Long> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        String[] parts = raw.split(",");
        for (String p : parts) {
            String t = p.trim();
            if (t.isEmpty()) {
                continue;
            }
            try {
                long v = Long.parseLong(t);
                if (v != 0L && !out.contains(v)) {
                    out.add(v);
                }
            } catch (NumberFormatException ignore) {
            }
        }
        return out;
    }

    public static int pinIndex(long dialogId) {
        List<Long> ids = getPinnedIds();
        for (int i = 0; i < ids.size(); i++) {
            if (ids.get(i) == dialogId) {
                return 10 + i;
            }
        }
        return 0;
    }

    public static boolean isPinned(long dialogId) {
        return pinIndex(dialogId) != 0;
    }

    public static boolean toggle(int account, long dialogId) {
        List<Long> ids = getPinnedIds();
        boolean pinned;
        if (ids.remove(Long.valueOf(dialogId))) {
            pinned = false;
        } else {
            ids.add(0, dialogId);
            pinned = true;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(ids.get(i));
        }
        MogramSettings.setString(KEY_PINS, sb.toString());
        AndroidUtilities.runOnUIThread(() -> {
            MessagesController mc = MessagesController.getInstance(account);
            mc.sortDialogs(null);
            NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.dialogsNeedReload, true);
        });
        return pinned;
    }
}
