package org.telegram.messenger.mogram;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.TLRPC;

// Оценка даты регистрации по ID, без запросов на чужие серверы.
public final class Badges {

    private Badges() {
    }

    private static boolean russian() {
        return LocaleController.getInstance().getCurrentLocale() != null
                && "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());
    }

    public static String offlineRegDate(int account, long userId, boolean isChat) {
        if (userId <= 0) {
            return "";
        }
        if (isChat) {
            return RegDateEstimator.formatEstimate(RegDateEstimator.estimateChatOrChannel(userId), russian());
        }
        long photoDate = 0L;
        TLRPC.UserFull full = MessagesController.getInstance(account).getUserFull(userId);
        if (full != null && full.profile_photo != null && full.profile_photo.date > 0) {
            photoDate = full.profile_photo.date;
        }
        return RegDateEstimator.formatEstimate(RegDateEstimator.estimateUser(userId, photoDate), russian());
    }
}
