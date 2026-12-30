// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;

import java.util.ArrayDeque;

/** Режим тостера и анти-лаг: на время выключает анимации и эффекты. */
public final class PerfGuard {
    private static final long STEP = 200, LATE = 150, WINDOW = 10000;
    private static final ArrayDeque<Long> stalls = new ArrayDeque<>();
    private static Handler handler;
    private static long expected;
    private static volatile long calmUntil;

    private PerfGuard() {
    }

    public static boolean active() {
        start();
        return MogramSettings.getBool("lag.toaster")
                || calmUntil > 0 && SystemClock.elapsedRealtime() < calmUntil;
    }

    private static synchronized void start() {
        if (handler != null || ApplicationLoader.applicationContext == null) {
            return;
        }
        handler = new Handler(Looper.getMainLooper());
        expected = 0;
        handler.post(PerfGuard::beat);
    }

    private static void beat() {
        long now = SystemClock.elapsedRealtime();
        boolean watch = MogramSettings.getBool("lag.enabled") && !ApplicationLoader.mainInterfacePaused;
        if (watch && expected > 0 && now - expected > LATE) {
            stalls.add(now);
            while (!stalls.isEmpty() && now - stalls.peek() > WINDOW) {
                stalls.poll();
            }
            if (stalls.size() >= MogramSettings.getInt("lag.sensitivity")) {
                if (calmUntil < now) {
                    if (MogramSettings.getBool("lag.notify")) {
                        Toast.makeText(ApplicationLoader.applicationContext,
                                LocaleController.getString(R.string.MogAntiLagOn), Toast.LENGTH_SHORT).show();
                    }
                    if (MogramSettings.getBool("lag.cache")) {
                        CacheAutoClean.trimTo(MogramSettings.getInt("lag.cache_mb"));
                    }
                }
                calmUntil = now + MogramSettings.getInt("lag.calm") * 1000L;
            }
        }
        if (!watch) {
            stalls.clear();
        }
        expected = watch ? now + STEP : 0;
        handler.postDelayed(PerfGuard::beat, watch ? STEP : 2000);
    }
}
