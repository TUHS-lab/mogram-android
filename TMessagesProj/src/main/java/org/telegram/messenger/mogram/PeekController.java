// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.widget.Toast;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.Vector;

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Peeks exact "last seen" time without Telegram Premium by briefly opening our own
 * LastSeen privacy rule to a single target user, fetching their status, and restoring the rule.
 */
public final class PeekController {
    private static final String PREFS = "mogram_peek";
    private static final String KEY_RESTORE_PREFIX = "restore_";
    private static final String KEY_SEEN_PREFIX = "seen_";
    private static final int MAX_ATTEMPTS = 4;
    private static final long RETRY_DELAY_MS = 700L;
    private static final int MAX_RESTORE_ATTEMPTS = 5;
    private static final long RESTORE_DELAY_MS = 2100L;
    private static final int MAX_STORED = 500;

    private static volatile boolean running = false;
    private static final Set<Integer> restoredAccounts = new HashSet<>();

    private static final class PeekResult {
        final boolean online;
        final int time;
        final int checkedAt;

        PeekResult(boolean online, int time, int checkedAt) {
            this.online = online;
            this.time = time;
            this.checkedAt = checkedAt;
        }
    }

    private interface FetchCallback {
        void onResult(PeekResult result);
    }

    private PeekController() {
    }

    private static SharedPreferences prefs() {
        Context ctx = ApplicationLoader.applicationContext;
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String selfKey(int account) {
        return Long.toString(UserConfig.getInstance(account).getClientUserId());
    }

    private static String seenKey(int account, long userId) {
        return selfKey(account) + ":" + userId;
    }

    private static void showToast(String text) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null && !TextUtils.isEmpty(text)) {
            AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show());
        }
    }

    public static boolean available(int account, TLRPC.User user) {
        if (user == null || user.self || user.bot || user.id <= 0) {
            return false;
        }
        if (UserObject.isDeleted(user) || UserObject.isService(user.id)) {
            return false;
        }
        return !UserConfig.getInstance(account).isPremium();
    }

    public static void checkRestoreOnStart(int account) {
        if (!UserConfig.getInstance(account).isClientActivated()) {
            return;
        }
        synchronized (restoredAccounts) {
            if (!restoredAccounts.add(account)) {
                return;
            }
        }
        restoreIfNeeded(account);
    }

    public static void restoreIfNeeded(int account) {
        if (running || !UserConfig.getInstance(account).isClientActivated()) {
            return;
        }
        String restoreKey = KEY_RESTORE_PREFIX + selfKey(account);
        String raw = prefs().getString(restoreKey, "");
        if (TextUtils.isEmpty(raw)) {
            return;
        }
        ArrayList<TLRPC.InputPrivacyRule> rules = PrivacyRulesHelper.deserializeInputRules(account, raw);
        if (rules == null || rules.isEmpty()) {
            prefs().edit().remove(restoreKey).apply();
            return;
        }
        running = true;
        restoreWithRetries(account, restoreKey, rules, 0, () -> running = false);
    }

    public static void start(int account, TLRPC.User user) {
        if (user == null) {
            return;
        }
        if (UserConfig.getInstance(account).isPremium()) {
            showToast(LocaleController.getString(R.string.MogPeekHasPremium));
            return;
        }
        if (running) {
            showToast(LocaleController.getString(R.string.MogPeekBusy));
            return;
        }
        running = true;
        final long targetId = user.id;
        final boolean[] completed = new boolean[]{false};
        AndroidUtilities.runOnUIThread(() -> {
            if (!completed[0]) {
                completed[0] = true;
                running = false;
                showToast(LocaleController.getString(R.string.MogPeekPrivacyLoadFailed));
            }
        }, 12000L);

        PrivacyRulesHelper.fetch(account, ContactsController.PRIVACY_RULES_TYPE_LASTSEEN, rules -> {
            if (completed[0]) {
                return;
            }
            completed[0] = true;
            TLRPC.User fresh = MessagesController.getInstance(account).getUser(targetId);
            if (fresh == null) {
                running = false;
                return;
            }
            begin(account, fresh, rules);
        });
    }

    private static void begin(int account, TLRPC.User user, ArrayList<TLRPC.PrivacyRule> originalRules) {
        final long userId = user.id;
        final int baseOpt = PrivacyRulesHelper.baseOption(originalRules);
        boolean inDisallow = false;
        if (originalRules != null) {
            for (TLRPC.PrivacyRule r : originalRules) {
                if (r instanceof TLRPC.TL_privacyValueDisallowUsers) {
                    if (((TLRPC.TL_privacyValueDisallowUsers) r).users.contains(userId)) {
                        inDisallow = true;
                        break;
                    }
                }
            }
        }
        final boolean alreadyAllowed = (baseOpt == PrivacyRulesHelper.OPT_EVERYBODY && !inDisallow);
        if (alreadyAllowed) {
            fetchStatus(account, userId, 0, result -> finishPeek(account, userId, result, false, null));
            return;
        }

        final String restoreKey = KEY_RESTORE_PREFIX + selfKey(account);
        final String serialized = PrivacyRulesHelper.serializeRules(originalRules);
        prefs().edit().putString(restoreKey, serialized).apply();

        showToast(LocaleController.getString(R.string.MogPeekStarting));
        ArrayList<TLRPC.InputPrivacyRule> modified = PrivacyRulesHelper.convertRules(account, originalRules, baseOpt, userId);
        PrivacyRulesHelper.save(account, ContactsController.PRIVACY_RULES_TYPE_LASTSEEN, modified, ok -> {
            if (!ok) {
                prefs().edit().remove(restoreKey).apply();
                finishPeek(account, userId, null, false, null);
                return;
            }
            ArrayList<TLRPC.InputPrivacyRule> restoreInput = PrivacyRulesHelper.deserializeInputRules(account, serialized);
            fetchStatus(account, userId, 0, result -> finishPeek(account, userId, result, true, restoreInput));
        });
    }

    private static void finishPeek(
            int account,
            long userId,
            PeekResult result,
            boolean needRestore,
            ArrayList<TLRPC.InputPrivacyRule> restoreRules) {
        Runnable finalize = () -> {
            running = false;
            TLRPC.User user = MessagesController.getInstance(account).getUser(userId);
            if (result != null) {
                storeResult(account, userId, result);
                String prefix = user != null ? UserObject.getFirstName(user) + ": " : "";
                showToast(prefix + exactText(result));
            } else {
                showToast(LocaleController.getString(R.string.MogPeekFailed));
            }
        };
        if (needRestore && restoreRules != null && !restoreRules.isEmpty()) {
            String restoreKey = KEY_RESTORE_PREFIX + selfKey(account);
            restoreWithRetries(account, restoreKey, restoreRules, 0, finalize);
        } else {
            finalize.run();
        }
    }

    private static void restoreWithRetries(
            int account,
            String restoreKey,
            ArrayList<TLRPC.InputPrivacyRule> rules,
            int attempt,
            Runnable finished) {
        PrivacyRulesHelper.save(account, ContactsController.PRIVACY_RULES_TYPE_LASTSEEN, rules, ok -> {
            if (ok) {
                prefs().edit().remove(restoreKey).apply();
                finished.run();
                return;
            }
            if (attempt + 1 >= MAX_RESTORE_ATTEMPTS) {
                showToast(LocaleController.getString(R.string.MogPeekRestoreFailed));
                finished.run();
                return;
            }
            AndroidUtilities.runOnUIThread(() ->
                    restoreWithRetries(account, restoreKey, rules, attempt + 1, finished), RESTORE_DELAY_MS);
        });
    }

    private static void fetchStatus(int account, long userId, int attempt, FetchCallback done) {
        TLRPC.User user = MessagesController.getInstance(account).getUser(userId);
        if (user == null) {
            done.onResult(null);
            return;
        }
        TLRPC.TL_users_getUsers req = new TLRPC.TL_users_getUsers();
        req.id.add(MessagesController.getInstance(account).getInputUser(user));
        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (error == null && response instanceof Vector) {
                Vector vec = (Vector) response;
                ArrayList<TLRPC.User> users = new ArrayList<>();
                PeekResult found = null;
                int now = ConnectionsManager.getInstance(account).getCurrentTime();
                for (Object obj : vec.objects) {
                    if (obj instanceof TLRPC.User) {
                        TLRPC.User u = (TLRPC.User) obj;
                        users.add(u);
                        if (u.id == userId) {
                            found = parseStatus(u.status, now);
                        }
                    }
                }
                if (!users.isEmpty()) {
                    MessagesController.getInstance(account).putUsers(users, false);
                }
                if (found != null || attempt + 1 >= MAX_ATTEMPTS) {
                    done.onResult(found);
                    return;
                }
                AndroidUtilities.runOnUIThread(() -> fetchStatus(account, userId, attempt + 1, done), RETRY_DELAY_MS);
            } else {
                done.onResult(null);
            }
        }));
    }

    private static PeekResult parseStatus(TLRPC.UserStatus status, int now) {
        if (status instanceof TLRPC.TL_userStatusOnline) {
            return new PeekResult(true, status.expires, now);
        } else if (status instanceof TLRPC.TL_userStatusOffline) {
            return new PeekResult(false, status.expires, now);
        }
        return null;
    }

    private static void storeResult(int account, long userId, PeekResult result) {
        SharedPreferences p = prefs();
        String key = KEY_SEEN_PREFIX + seenKey(account, userId);
        SharedPreferences.Editor editor = p.edit();
        List<String> seenKeys = new ArrayList<>();
        for (String k : p.getAll().keySet()) {
            if (k.startsWith(KEY_SEEN_PREFIX)) {
                seenKeys.add(k);
            }
        }
        if (seenKeys.size() >= MAX_STORED && !p.contains(key)) {
            editor.remove(seenKeys.get(0));
        }
        String val = (result.online ? "1" : "0") + "," + result.time + "," + result.checkedAt;
        editor.putString(key, val).apply();
        NotificationCenter.getInstance(account).postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_STATUS);
    }

    private static PeekResult loadResult(int account, long userId) {
        String raw = prefs().getString(KEY_SEEN_PREFIX + seenKey(account, userId), "");
        if (TextUtils.isEmpty(raw)) {
            return null;
        }
        String[] parts = raw.split(",");
        if (parts.length < 3) {
            return null;
        }
        try {
            boolean online = "1".equals(parts[0]);
            int time = Integer.parseInt(parts[1]);
            int checkedAt = Integer.parseInt(parts[2]);
            return new PeekResult(online, time, checkedAt);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String exactText(PeekResult result) {
        long sec = (result.online && result.checkedAt > 0) ? result.checkedAt : result.time;
        if (sec <= 0) {
            return LocaleController.getString(R.string.MogPeekFailed);
        }
        Date when = new Date(sec * 1000L);
        Date now = new Date();
        SimpleDateFormat timeFmt = new SimpleDateFormat("HH:mm:ss", Locale.getDefault());
        String timeStr = timeFmt.format(when);
        SimpleDateFormat dayFmt = new SimpleDateFormat("yyyyMMdd", Locale.US);
        String whenDay = dayFmt.format(when);
        String todayDay = dayFmt.format(now);
        String yesterdayDay = dayFmt.format(new Date(now.getTime() - 86400_000L));
        if (whenDay.equals(todayDay)) {
            return LocaleController.formatString(R.string.MogPeekLastSeenToday, timeStr);
        }
        if (whenDay.equals(yesterdayDay)) {
            return LocaleController.formatString(R.string.MogPeekLastSeenYesterday, timeStr);
        }
        String dateStr = DateFormat.getDateInstance(DateFormat.SHORT).format(when);
        return LocaleController.formatString(R.string.MogPeekLastSeenDateTime, dateStr, timeStr);
    }

    private static boolean isStatusHidden(TLRPC.User user) {
        if (user == null || user.status == null) {
            return false;
        }
        return user.status instanceof TLRPC.TL_userStatusRecently
                || user.status instanceof TLRPC.TL_userStatusLastWeek
                || user.status instanceof TLRPC.TL_userStatusLastMonth;
    }

    public static CharSequence augment(int account, TLRPC.User user, CharSequence telegramText) {
        if (telegramText == null || user == null) {
            return telegramText;
        }
        CharSequence resultText = telegramText;
        if (available(account, user) && isStatusHidden(user)) {
            PeekResult result = loadResult(account, user.id);
            if (result != null) {
                return resultText + " \u00b7 " + exactText(result);
            }
        }
        return RelativeLastSeenTracker.augment(user, resultText);
    }
}
