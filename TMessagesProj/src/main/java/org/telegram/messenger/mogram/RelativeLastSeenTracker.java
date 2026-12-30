// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;

/**
 * Tracks live activity timestamps for users whose last-seen status is hidden,
 * showing "seen N min ago" / "был(а) N мин назад" when privacy.relativeLastSeen is enabled.
 */
public final class RelativeLastSeenTracker {
    private static final long MAX_AGE_SECONDS = 7L * 24L * 3600L;
    private static final ConcurrentHashMap<Long, Long> LAST_SEEN_SEC = new ConcurrentHashMap<>();

    private RelativeLastSeenTracker() {
    }

    public static void record(long userId) {
        if (userId > 0) {
            LAST_SEEN_SEC.put(userId, System.currentTimeMillis() / 1000L);
        }
    }

    public static void onUserUpdated(TLRPC.User user) {
        if (user == null || user.self || user.bot || user.status == null) {
            return;
        }
        if (user.status instanceof TLRPC.TL_userStatusOnline) {
            record(user.id);
        } else if (user.status.expires > 0) {
            LAST_SEEN_SEC.remove(user.id);
        }
    }

    public static boolean isHiddenStatus(TLRPC.User user) {
        if (user == null || user.self || user.bot || user.status == null) {
            return false;
        }
        int expires = user.status.expires;
        return expires == -100 || expires == -101 || expires == -102
            || expires == -1000 || expires == -1001 || expires == -1002
            || user.status instanceof TLRPC.TL_userStatusRecently
            || user.status instanceof TLRPC.TL_userStatusLastWeek
            || user.status instanceof TLRPC.TL_userStatusLastMonth;
    }

    public static CharSequence augment(TLRPC.User user, CharSequence original) {
        if (user == null || !MogramSettings.getBool("privacy.relativeLastSeen", false)) {
            return original;
        }
        if (!isHiddenStatus(user)) {
            return original;
        }
        Long ts = LAST_SEEN_SEC.get(user.id);
        if (ts == null || ts <= 0) {
            return original;
        }
        long now = System.currentTimeMillis() / 1000L;
        long diff = Math.max(0L, now - ts);
        if (diff > MAX_AGE_SECONDS) {
            return original;
        }
        boolean ru = false;
        try {
            String lang = LocaleController.getInstance().getCurrentLocaleInfo().getLangCode();
            ru = lang != null && lang.toLowerCase(Locale.US).startsWith("ru");
        } catch (Throwable ignore) {
        }
        String rel;
        if (diff < 60L) {
            rel = ru ? "только что" : "just now";
        } else if (diff < 3600L) {
            long mins = diff / 60L;
            rel = ru ? (mins + " мин назад") : (mins + " min ago");
        } else if (diff < 86400L) {
            long hrs = diff / 3600L;
            rel = ru ? (hrs + " ч назад") : (hrs + " h ago");
        } else {
            long days = diff / 86400L;
            rel = ru ? (days + " д назад") : (days + " d ago");
        }
        String prefix = LocaleController.getString(R.string.MogRelativeSeenPrefix);
        if (prefix == null || prefix.isEmpty()) {
            prefix = ru ? "был(а)" : "seen";
        }
        if (original == null || original.length() == 0) {
            return prefix + " " + rel;
        }
        return original + " (" + prefix + " " + rel + ")";
    }
}
