// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.mogram.MogramSettings;

import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * Floating FPS and 1% low counter overlay matching Desktop mogram_perf.cpp.
 */
public final class FpsOverlay {
    private static TextView labelView;
    private static boolean active = false;
    private static final ArrayDeque<Long> framesNs = new ArrayDeque<>();
    private static long lastUpdateMs = 0L;

    private static final Choreographer.FrameCallback FRAME_CB = new Choreographer.FrameCallback() {
        @Override
        public void doFrame(long frameTimeNanos) {
            if (!active || labelView == null) {
                return;
            }
            framesNs.addLast(frameTimeNanos);
            while (!framesNs.isEmpty() && frameTimeNanos - framesNs.peekFirst() > 5_000_000_000L) {
                framesNs.removeFirst();
            }
            long nowMs = frameTimeNanos / 1_000_000L;
            if (nowMs - lastUpdateMs >= 500L) {
                lastUpdateMs = nowMs;
                int fps = 0;
                for (Long ts : framesNs) {
                    if (frameTimeNanos - ts <= 1_000_000_000L) {
                        fps++;
                    }
                }
                int low = 0;
                if (framesNs.size() > 10) {
                    Long[] arr = framesNs.toArray(new Long[0]);
                    long[] gaps = new long[arr.length - 1];
                    for (int i = 1; i < arr.length; i++) {
                        gaps[i - 1] = arr[i] - arr[i - 1];
                    }
                    Arrays.sort(gaps);
                    long worst = gaps[Math.min(gaps.length - 1, (gaps.length * 99) / 100)];
                    if (worst > 0) {
                        low = (int) Math.round(1_000_000_000.0 / worst);
                    }
                }
                labelView.setText(fps + " fps  1% low " + low);
            }
            Choreographer.getInstance().postFrameCallback(this);
        }
    };

    private FpsOverlay() {
    }

    public static void sync(FrameLayout rootContainer) {
        if (rootContainer == null) {
            return;
        }
        boolean enabled = MogramSettings.getBool("lag.fps_counter");
        if (enabled && !active) {
            Context ctx = rootContainer.getContext();
            labelView = new TextView(ctx);
            labelView.setText("fps ...");
            labelView.setTextColor(0xffffffff);
            labelView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            labelView.setTypeface(AndroidUtilities.bold());
            labelView.setPadding(dp(8), dp(4), dp(8), dp(4));
            labelView.setBackground(MogUi.roundRect(0xaa000000, 8));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP | Gravity.LEFT
            );
            lp.leftMargin = dp(10);
            lp.topMargin = AndroidUtilities.statusBarHeight + dp(6);
            rootContainer.addView(labelView, lp);
            active = true;
            framesNs.clear();
            Choreographer.getInstance().postFrameCallback(FRAME_CB);
        } else if (!enabled && active) {
            active = false;
            Choreographer.getInstance().removeFrameCallback(FRAME_CB);
            framesNs.clear();
            if (labelView != null && labelView.getParent() instanceof ViewGroup) {
                ((ViewGroup) labelView.getParent()).removeView(labelView);
            }
            labelView = null;
        } else if (enabled && labelView != null) {
            labelView.bringToFront();
        }
    }
}
