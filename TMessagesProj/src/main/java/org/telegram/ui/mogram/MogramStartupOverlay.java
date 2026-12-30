// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.telegram.messenger.R;
import org.telegram.messenger.mogram.MogramSettings;

/**
 * Startup logo fade-in/fade-out overlay matching Desktop fx.startup.enabled.
 */
public final class MogramStartupOverlay extends View implements Choreographer.FrameCallback {
    private static final long DURATION_MS = 620L;
    private static boolean shown;

    private final Drawable logo;
    private final Paint bgPaint = new Paint();
    private final Path clipPath = new Path();
    private long startMs;

    private MogramStartupOverlay(Context context) {
        super(context);
        setClickable(false);
        setFocusable(false);
        Drawable d = null;
        try {
            d = context.getPackageManager().getApplicationIcon(context.getApplicationInfo());
        } catch (Throwable ignored) {
        }
        if (d == null) {
            try {
                d = context.getResources().getDrawable(R.mipmap.icon_foreground_sa);
            } catch (Throwable ignored) {
            }
        }
        logo = d;
        bgPaint.setColor(Color.rgb(0x1c, 0x1c, 0x1c));
    }

    @Override protected void onDetachedFromWindow() {
        Choreographer.getInstance().removeFrameCallback(this);
        super.onDetachedFromWindow();
    }

    public static void playIfEnabled(ViewGroup host) {
        if (shown || host == null || !MogUi.motionEnabled() || !MogramSettings.get("fx.startup.enabled", true)) {
            return;
        }
        MogramStartupOverlay overlay = new MogramStartupOverlay(host.getContext());
        host.addView(overlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        shown = true;
        androidx.core.view.OneShotPreDrawListener.add(host, () -> {
            overlay.bringToFront();
            overlay.startMs = SystemClock.uptimeMillis();
            Choreographer.getInstance().postFrameCallback(overlay);
        });
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        long elapsed = SystemClock.uptimeMillis() - startMs;
        if (elapsed >= DURATION_MS) {
            if (getParent() instanceof ViewGroup) {
                ((ViewGroup) getParent()).removeView(this);
            }
            return;
        }
        invalidate();
        Choreographer.getInstance().postFrameCallback(this);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        float t = Math.max(0f, Math.min(1f, (SystemClock.uptimeMillis() - startMs) / (float) DURATION_MS));
        float appear = .85f + .15f * MogUi.OPEN.getInterpolation(Math.min(1f, t / .35f));
        float fade = 1f - easeOutCubic(Math.max(0f, (t - 0.35f) / 0.65f));
        bgPaint.setAlpha((int) (255 * fade));
        canvas.drawRect(0, 0, getWidth(), getHeight(), bgPaint);

        if (logo == null) {
            return;
        }
        int size = dp(96);
        float scale = (0.8f + 0.2f * appear) + 0.12f * (1f - fade);
        canvas.save();
        canvas.translate(getWidth() / 2f, getHeight() / 2f);
        canvas.scale(scale, scale);
        clipPath.rewind();
        clipPath.addCircle(0, 0, size / 2f, Path.Direction.CW);
        canvas.clipPath(clipPath);
        logo.setBounds(-size / 2, -size / 2, size / 2, size / 2);
        logo.setAlpha((int) (255 * fade * appear));
        logo.draw(canvas);
        canvas.restore();
    }

    private static float easeOutCubic(float x) {
        float inv = 1f - Math.max(0f, Math.min(1f, x));
        return 1f - inv * inv * inv;
    }
}
