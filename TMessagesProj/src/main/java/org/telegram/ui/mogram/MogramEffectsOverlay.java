// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.telegram.messenger.mogram.MogramSettings;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/**
 * Lightweight particle burst overlay for deleted chat messages (Shards, Dynamite, Portal, Dust).
 */
public final class MogramEffectsOverlay extends View implements Choreographer.FrameCallback {
    private static final int MAX_BURSTS = 6;

    private static final class Tile {
        final Rect src = new Rect();
        float cx, cy, w, h;
        float vx, vy;
        float angle0, spin, delay;
    }

    private static final class Smoke {
        float x, y, vx, vy, radius, delay;
    }

    private static final class Burst {
        Bitmap bitmap;
        final RectF area = new RectF();
        int style;
        long startMs;
        int durationMs;
        int accent;
        final List<Tile> tiles = new ArrayList<>();
        final List<Smoke> smoke = new ArrayList<>();
    }

    private final List<Burst> bursts = new ArrayList<>();
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint effectPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF dstRect = new RectF();
    private final Random rng = new Random();
    private boolean running = false;

    public MogramEffectsOverlay(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
    }

    public static void playDelete(ViewGroup host, View target, boolean outgoing) {
        if (host == null || target == null || target.getWidth() <= 0 || target.getHeight() <= 0) {
            return;
        }
        if (!MogramSettings.get("fx.delete.enabled", true)) {
            return;
        }
        if (MogramSettings.getBool("fx.delete.only_own") && !outgoing) {
            return;
        }
        MogramEffectsOverlay overlay = findOrAttach(host);
        if (overlay == null || overlay.bursts.size() >= MAX_BURSTS) {
            return;
        }
        overlay.captureAndSpawn(host, target);
    }

    private static MogramEffectsOverlay findOrAttach(ViewGroup host) {
        for (int i = host.getChildCount() - 1; i >= 0; i--) {
            View child = host.getChildAt(i);
            if (child instanceof MogramEffectsOverlay) {
                return (MogramEffectsOverlay) child;
            }
        }
        MogramEffectsOverlay overlay = new MogramEffectsOverlay(host.getContext());
        host.addView(overlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return overlay;
    }

    private void captureAndSpawn(ViewGroup host, View target) {
        int w = target.getWidth();
        int h = target.getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float scale = 1f;
        int maxSide = Math.max(w, h);
        if (maxSide > 480) {
            scale = 480f / maxSide;
        }
        int bw = Math.max(2, Math.round(w * scale));
        int bh = Math.max(2, Math.round(h * scale));
        Bitmap bmp;
        try {
            bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.scale(scale, scale);
            target.draw(c);
        } catch (Throwable ignored) {
            return;
        }

        int[] hostLoc = new int[2];
        int[] targetLoc = new int[2];
        host.getLocationInWindow(hostLoc);
        target.getLocationInWindow(targetLoc);

        Burst b = new Burst();
        b.bitmap = bmp;
        b.area.set(
            targetLoc[0] - hostLoc[0],
            targetLoc[1] - hostLoc[1],
            targetLoc[0] - hostLoc[0] + w,
            targetLoc[1] - hostLoc[1] + h
        );
        b.style = Math.max(0, Math.min(3, MogramSettings.getInt("fx.delete.style")));
        int dur = MogramSettings.getInt("fx.delete.duration");
        b.durationMs = Math.max(300, Math.min(2500, dur > 0 ? dur : 450));
        int fallbackAccent = b.style == 2 ? Color.rgb(138, 92, 255) : Color.rgb(255, 176, 43);
        b.accent = parseAccentColor(MogramSettings.getString("fx.delete.color"), fallbackAccent);

        int cellPx = dp(Math.max(6, Math.min(40, MogramSettings.getInt("fx.delete.size") > 0 ? MogramSettings.getInt("fx.delete.size") : 16)));
        int maxTiles = Math.max(30, Math.min(500, MogramSettings.getInt("fx.delete.max_particles") > 0 ? MogramSettings.getInt("fx.delete.max_particles") : 48));
        float speed = Math.max(0.3f, Math.min(3.0f, (MogramSettings.getInt("fx.delete.speed") > 0 ? MogramSettings.getInt("fx.delete.speed") : 100) / 100f));

        buildTiles(b, scale, cellPx, maxTiles, speed);
        if (b.tiles.isEmpty()) {
            bmp.recycle();
            return;
        }
        b.startMs = SystemClock.uptimeMillis();
        bursts.add(b);
        bringToFront();
        if (!running) {
            running = true;
            Choreographer.getInstance().postFrameCallback(this);
        }
    }

    private void buildTiles(Burst b, float scale, int cellPx, int maxTiles, float speed) {
        float w = b.area.width();
        float h = b.area.height();
        double step = Math.max(cellPx, dp(4));
        while (Math.ceil(w / step) * Math.ceil(h / step) > maxTiles) {
            step *= 1.12;
        }
        int cols = (int) Math.ceil(w / step);
        int rows = (int) Math.ceil(h / step);
        float cx = w / 2f;
        float cy = h / 2f;
        int bw = b.bitmap.getWidth();
        int bh = b.bitmap.getHeight();

        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                float x = (float) (c * step);
                float y = (float) (r * step);
                float tw = (float) Math.min(step, w - x);
                float th = (float) Math.min(step, h - y);
                int sx0 = Math.max(0, Math.min(bw - 1, Math.round(x * scale)));
                int sy0 = Math.max(0, Math.min(bh - 1, Math.round(y * scale)));
                int sx1 = Math.max(sx0 + 1, Math.min(bw, Math.round((x + tw) * scale)));
                int sy1 = Math.max(sy0 + 1, Math.min(bh, Math.round((y + th) * scale)));
                int sampleColor = b.bitmap.getPixel((sx0 + sx1) / 2, (sy0 + sy1) / 2);
                if (Color.alpha(sampleColor) <= 8) {
                    continue;
                }
                Tile t = new Tile();
                t.src.set(sx0, sy0, sx1, sy1);
                t.cx = x + tw / 2f;
                t.cy = y + th / 2f;
                t.w = tw;
                t.h = th;
                float dx = t.cx - cx;
                float dy = t.cy - cy;
                float dist = (float) Math.max(1.0, Math.hypot(dx, dy));
                float nx = dx / dist;
                float ny = dy / dist;
                t.angle0 = rand(-12f, 12f);
                switch (b.style) {
                    case 0: {
                        float v = dp(Math.round(rand(120, 380))) * speed;
                        t.vx = nx * v + dp(Math.round(rand(-60, 60)));
                        t.vy = ny * v - dp(Math.round(rand(80, 260))) * speed;
                        t.spin = rand(-420, 420) * speed;
                        t.delay = rand(0f, 0.08f);
                        break;
                    }
                    case 1: {
                        float v = dp(Math.round(rand(260, 760))) * speed;
                        t.vx = nx * v;
                        t.vy = ny * v - dp(Math.round(rand(60, 300))) * speed;
                        t.spin = rand(-720, 720) * speed;
                        break;
                    }
                    case 2:
                        t.delay = Math.min(0.28f, dist / (float) Math.max(1.0, Math.hypot(cx, cy)) * 0.28f) + rand(0f, 0.06f);
                        break;
                    case 3:
                    default:
                        t.vx = dp(Math.round(rand(30, 140))) * speed;
                        t.vy = dp(Math.round(rand(-90, -20))) * speed;
                        t.delay = Math.min(0.55f, (t.cx / Math.max(1f, w)) * 0.55f) + rand(0f, 0.1f);
                        t.angle0 = rand(0f, 6.28f);
                        break;
                }
                b.tiles.add(t);
            }
        }
        if (b.style == 1) {
            for (int i = 0; i < 8; i++) {
                Smoke s = new Smoke();
                s.x = cx + rand(-w * 0.3f, w * 0.3f);
                s.y = cy + rand(-h * 0.3f, h * 0.3f);
                s.vx = dp(Math.round(rand(-40, 40)));
                s.vy = dp(Math.round(rand(-70, -10)));
                s.radius = dp(Math.round(rand(24, 54)));
                s.delay = rand(0f, 0.25f);
                b.smoke.add(s);
            }
        }
    }

    @Override
    public void doFrame(long frameTimeNanos) {
        long now = SystemClock.uptimeMillis();
        Iterator<Burst> it = bursts.iterator();
        while (it.hasNext()) {
            Burst b = it.next();
            if (now - b.startMs >= b.durationMs) {
                if (b.bitmap != null && !b.bitmap.isRecycled()) {
                    b.bitmap.recycle();
                }
                it.remove();
            }
        }
        invalidate();
        if (!bursts.isEmpty()) {
            Choreographer.getInstance().postFrameCallback(this);
        } else {
            running = false;
        }
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (bursts.isEmpty()) {
            return;
        }
        long now = SystemClock.uptimeMillis();
        float gravity = dp(900);
        for (int i = 0; i < bursts.size(); i++) {
            Burst b = bursts.get(i);
            if (b.bitmap == null || b.bitmap.isRecycled()) {
                continue;
            }
            float T = clamp01((now - b.startMs) / (float) b.durationMs);
            float sec = (now - b.startMs) / 1000f;
            float ox = b.area.left;
            float oy = b.area.top;
            float cx = b.area.centerX();
            float cy = b.area.centerY();

            switch (b.style) {
                case 0:
                    for (Tile t : b.tiles) {
                        float lt = Math.max(0f, sec - t.delay);
                        float fade = clamp01((1f - T) / 0.4f);
                        float px = ox + t.cx + t.vx * lt;
                        float py = oy + t.cy + t.vy * lt + 0.5f * gravity * lt * lt;
                        drawTile(canvas, b.bitmap, t, px, py, t.angle0 + t.spin * lt, 1f, fade);
                    }
                    break;
                case 1: {
                    float boom = 0.16f;
                    if (T < boom) {
                        float k = T / boom;
                        float dx = (float) Math.sin(k * 60.0) * dp(3) * k;
                        float dy = (float) Math.cos(k * 50.0) * dp(2) * k;
                        dstRect.set(b.area);
                        dstRect.offset(dx, dy);
                        paint.setAlpha(255);
                        canvas.drawBitmap(b.bitmap, null, dstRect, paint);
                        effectPaint.setStyle(Paint.Style.FILL);
                        effectPaint.setShader(null);
                        effectPaint.setColor(b.accent);
                        effectPaint.setAlpha((int) (64 * k));
                        canvas.drawRect(b.area, effectPaint);
                        break;
                    }
                    float u = (T - boom) / (1f - boom);
                    float lt = Math.max(0f, sec - boom * b.durationMs / 1000f);
                    for (Tile t : b.tiles) {
                        float fade = clamp01((1f - u) / 0.5f);
                        float px = ox + t.cx + t.vx * lt;
                        float py = oy + t.cy + t.vy * lt + 0.5f * gravity * 0.6f * lt * lt;
                        drawTile(canvas, b.bitmap, t, px, py, t.angle0 + t.spin * lt, 1f - u * 0.4f, fade);
                    }
                    for (Smoke s : b.smoke) {
                        float k = clamp01((u - s.delay) / (1f - s.delay));
                        if (k <= 0f) continue;
                        float r = s.radius * (0.4f + k);
                        float sx = ox + s.x + s.vx * k;
                        float sy = oy + s.y + s.vy * k;
                        effectPaint.setStyle(Paint.Style.FILL);
                        effectPaint.setAlpha(255);
                        effectPaint.setShader(new RadialGradient(sx, sy, r,
                            Color.argb((int) (115 * (1f - k)), 70, 70, 70),
                            Color.TRANSPARENT, Shader.TileMode.CLAMP));
                        canvas.drawCircle(sx, sy, r, effectPaint);
                    }
                    float flash = clamp01(1f - u / 0.3f);
                    if (flash > 0f) {
                        float r = Math.max(b.area.width(), b.area.height()) * (0.35f + 0.5f * u);
                        effectPaint.setShader(new RadialGradient(cx, cy, r,
                            Color.argb((int) (215 * flash), Color.red(b.accent), Color.green(b.accent), Color.blue(b.accent)),
                            Color.TRANSPARENT, Shader.TileMode.CLAMP));
                        canvas.drawCircle(cx, cy, r, effectPaint);
                    }
                    break;
                }
                case 2: {
                    float rx = Math.max(dp(18), b.area.width() * 0.16f);
                    float ry = Math.max(dp(26), Math.min(b.area.height() * 0.62f, dp(90)));
                    float grow = clamp01(T / 0.15f);
                    float ringFade = T > 0.8f ? clamp01((1f - T) / 0.2f) : 1f;
                    float sx = rx * grow;
                    float sy = ry * grow;
                    effectPaint.setShader(null);
                    effectPaint.setStyle(Paint.Style.STROKE);
                    for (int ring = 3; ring >= 0; ring--) {
                        effectPaint.setColor(b.accent);
                        effectPaint.setAlpha((int) (56 * ringFade));
                        effectPaint.setStrokeWidth(dp(2 + ring * 2));
                        dstRect.set(cx - sx - ring, cy - sy - ring, cx + sx + ring, cy + sy + ring);
                        canvas.drawOval(dstRect, effectPaint);
                    }
                    for (Tile t : b.tiles) {
                        float k = clamp01((T - 0.1f - t.delay) / Math.max(0.05f, 0.9f - t.delay - 0.05f));
                        float e = k * k * (3f - 2f * k);
                        float relX = (ox + t.cx) - cx;
                        float relY = (oy + t.cy) - cy;
                        double swirl = e * 5.5 * (1.0 - e * 0.3);
                        float cs = (float) Math.cos(swirl);
                        float sn = (float) Math.sin(swirl);
                        float px = cx + (relX * cs - relY * sn) * (1f - e);
                        float py = cy + (relX * sn + relY * cs) * (1f - e);
                        drawTile(canvas, b.bitmap, t, px, py, t.angle0 + e * 540f, 1f - e, clamp01((1f - e) / 0.6f));
                    }
                    break;
                }
                case 3:
                default:
                    for (Tile t : b.tiles) {
                        float k = clamp01((T - t.delay) / Math.max(0.05f, 1f - t.delay));
                        if (k <= 0f) {
                            drawTile(canvas, b.bitmap, t, ox + t.cx, oy + t.cy, 0f, 1f, 1f);
                            continue;
                        }
                        float secK = k * b.durationMs / 1000f;
                        float px = ox + t.cx + t.vx * secK + (float) Math.sin(k * 7f + t.angle0) * dp(6);
                        float py = oy + t.cy + t.vy * secK;
                        drawTile(canvas, b.bitmap, t, px, py, t.angle0 * 15f, 1f - 0.5f * k, 1f - k);
                    }
                    break;
            }
        }
    }

    private void drawTile(Canvas canvas, Bitmap bmp, Tile t, float cx, float cy, float deg, float scale, float alpha) {
        if (alpha <= 0.01f || scale <= 0.01f) {
            return;
        }
        canvas.save();
        canvas.translate(cx, cy);
        if (deg != 0f) {
            canvas.rotate(deg);
        }
        if (scale != 1f) {
            canvas.scale(scale, scale);
        }
        dstRect.set(-t.w / 2f, -t.h / 2f, t.w / 2f, t.h / 2f);
        paint.setAlpha((int) (255 * clamp01(alpha)));
        canvas.drawBitmap(bmp, t.src, dstRect, paint);
        canvas.restore();
    }

    private float rand(float a, float b) {
        return a + (b - a) * rng.nextFloat();
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    private static int parseAccentColor(String raw, int fallback) {
        if (TextUtils.isEmpty(raw)) {
            return fallback;
        }
        try {
            String hex = raw.trim();
            if (!hex.startsWith("#")) {
                hex = "#" + hex;
            }
            return Color.parseColor(hex);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }
}
