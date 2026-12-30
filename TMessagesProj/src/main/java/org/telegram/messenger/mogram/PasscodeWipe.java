// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.app.ActivityManager;
import android.content.Context;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.UserConfig;

/** Стирание после нескольких неверных код-паролей подряд. По умолчанию выключено. */
public final class PasscodeWipe {
    private static final int[] LIMITS = {0, 3, 5, 10};

    private PasscodeWipe() {
    }

    /** @return true, если стирание запущено. */
    public static boolean onBadTry(int tries) {
        int choice = MogramSettings.getInt("passguard.wipe");
        if (choice <= 0 || choice >= LIMITS.length || tries < LIMITS[choice]) {
            return false;
        }
        if (MogramSettings.getInt("passguard.wipe_action") == 1) {
            ActivityManager manager = (ActivityManager) ApplicationLoader.applicationContext.getSystemService(Context.ACTIVITY_SERVICE);
            return manager != null && manager.clearApplicationUserData();
        }
        for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
            if (UserConfig.getInstance(a).isClientActivated()) {
                MessagesController.getInstance(a).performLogout(1);
            }
        }
        return true;
    }
}
