// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;

import java.util.ArrayList;
import java.util.List;

/**
 * 2x Bitmap renderer for styled message quote cards matching Desktop mogram_quote.cpp.
 */
public final class QuoteRenderer {
    public static final int MASK_NONE = 0;
    public static final int MASK_BLUR = 1;
    public static final int MASK_PIXELATE = 2;
    public static final int MASK_FILL = 3;

    public static final class GradientPreset {
        public final String titleRes;
        public final int colorA;
        public final int colorB;

        GradientPreset(String titleRes, int colorA, int colorB) {
            this.titleRes = titleRes;
            this.colorA = colorA;
            this.colorB = colorB;
        }
    }

    public static final GradientPreset[] GRADIENTS = new GradientPreset[] {
        new GradientPreset("MogQuoteBgSolid", 0, 0),
        new GradientPreset("MogQuoteGradSunset", 0xfff6d365, 0xfffda085),
        new GradientPreset("MogQuoteGradOcean", 0xff4facfe, 0xff00c6fb),
        new GradientPreset("MogQuoteGradNight", 0xff0f2027, 0xff2c5364),
        new GradientPreset("MogQuoteGradViolet", 0xff8e2de2, 0xff4a00e0),
        new GradientPreset("MogQuoteGradMint", 0xff11998e, 0xff38ef7d),
        new GradientPreset("MogQuoteGradGraphite", 0xff232526, 0xff414345),
        new GradientPreset("MogQuoteGradLight", 0xfff5f7fa, 0xffc3cfe2)
    };

    private static final int[] NAME_COLORS = new int[] {
        0xffe17076, 0xffe0935a, 0xffa06cd8, 0xff65b46a,
        0xff4fb9c9, 0xff4f9de6, 0xffd86aa8
    };

    public static int nameColor(long peerId) {
        int idx = (int) (Math.abs(peerId) % NAME_COLORS.length);
        return NAME_COLORS[idx];
    }

    public static final class Line {
        public String name = "";
        public int nameColor = 0xff4f9de6;
        public Bitmap avatar;
        public String text = "";
        public String time = "";
        public boolean out = false;
        public boolean first = true;
    }

    public static final class Options {
        public boolean dark = true;
        public int namesMask = MASK_NONE;
        public int avatarsMask = MASK_NONE;
        public boolean showTime = true;
        public boolean transparent = false;
        public int gradientIndex = 0;
        public boolean watermark = true;
        public int widthPx = 640;
    }

    private QuoteRenderer() {
    }

    public static Bitmap makeCircleAvatar(Bitmap src, int sizePx) {
        if (src == null || src.isRecycled()) {
            return null;
        }
        Bitmap out = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        c.drawCircle(sizePx / 2f, sizePx / 2f, sizePx / 2f, p);
        p.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC_IN));
        Rect srcRect = new Rect(0, 0, src.getWidth(), src.getHeight());
        Rect dstRect = new Rect(0, 0, sizePx, sizePx);
        c.drawBitmap(src, srcRect, dstRect, p);
        return out;
    }

    public static Bitmap maskBitmap(Bitmap src, int mask) {
        if (src == null || mask == MASK_NONE) {
            return src;
        }
        int w = Math.max(1, src.getWidth());
        int h = Math.max(1, src.getHeight());
        if (mask == MASK_FILL) {
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(out);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xff787878);
            RectF rf = new RectF(0, h * 0.1f, w, h * 0.9f);
            c.drawRoundRect(rf, h * 0.2f, h * 0.2f, p);
            return out;
        }
        int factor = (mask == MASK_BLUR) ? 6 : 9;
        boolean filter = (mask == MASK_BLUR);
        Bitmap down = Bitmap.createScaledBitmap(src, Math.max(1, w / factor), Math.max(1, h / factor), filter);
        if (mask == MASK_BLUR) {
            Bitmap down2 = Bitmap.createScaledBitmap(down, Math.max(1, down.getWidth() / 2), Math.max(1, down.getHeight() / 2), true);
            if (down2 != down) {
                down.recycle();
            }
            down = down2;
        }
        Bitmap up = Bitmap.createScaledBitmap(down, w, h, filter);
        if (down != src && down != up) {
            down.recycle();
        }
        return up;
    }

    public static Bitmap render(List<Line> lines, Options opts) {
        if (lines == null || lines.isEmpty()) {
            return null;
        }

        final int width = Math.max(360, Math.min(1000, opts.widthPx));
        final int pad = 24;
        final int gap = 6;
        final int avatar = 40;
        final int avatarGap = 10;
        final int maxBubble = width - pad * 2 - avatar - avatarGap;
        final int textMaxW = maxBubble - 28;

        int bubbleIn = opts.dark ? 0xff212d3b : 0xffffffff;
        int bubbleOut = opts.dark ? 0xff2b5278 : 0xffeffdde;
        int solidBg = opts.dark ? 0xff0e1621 : 0xffe6ebee;
        int textColor = opts.dark ? 0xffffffff : 0xff000000;
        int timeColor = opts.dark ? 0x82ffffff : 0x6e000000;

        TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setTextSize(17f);
        textPaint.setColor(textColor);

        TextPaint namePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        namePaint.setTextSize(15f);
        namePaint.setFakeBoldText(true);

        TextPaint timePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        timePaint.setTextSize(12f);
        timePaint.setColor(timeColor);

        TextPaint wmPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        wmPaint.setTextSize(11f);
        wmPaint.setColor(opts.dark ? 0x66ffffff : 0x55000000);

        List<StaticLayout> layouts = new ArrayList<>(lines.size());
        List<RectF> bubbles = new ArrayList<>(lines.size());

        int y = pad;
        Paint.FontMetrics nameFm = namePaint.getFontMetrics();
        float nameH = nameFm.descent - nameFm.ascent;
        Paint.FontMetrics timeFm = timePaint.getFontMetrics();
        float timeH = timeFm.descent - timeFm.ascent;

        for (Line line : lines) {
            int top = y + (line.first ? 6 : 0);
            String txt = (line.text != null && !line.text.isEmpty()) ? line.text : "...";
            StaticLayout sl = StaticLayout.Builder.obtain(txt, 0, txt.length(), textPaint, textMaxW)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build();
            layouts.add(sl);

            float maxLineW = 0f;
            for (int i = 0; i < sl.getLineCount(); i++) {
                maxLineW = Math.max(maxLineW, sl.getLineWidth(i));
            }
            int bubbleW = Math.max((int) Math.ceil(maxLineW), 56);
            float innerH = sl.getHeight();
            if (line.first && line.name != null && !line.name.isEmpty()) {
                int nw = (int) Math.ceil(namePaint.measureText(line.name));
                bubbleW = Math.max(bubbleW, Math.min(nw, textMaxW));
                innerH += nameH + 4f;
            }
            if (opts.showTime && line.time != null && !line.time.isEmpty()) {
                int tw = (int) Math.ceil(timePaint.measureText(line.time));
                bubbleW = Math.max(bubbleW, Math.min(textMaxW, (int) Math.ceil(maxLineW) + tw + 12));
                innerH += timeH + 2f;
            }
            int bh = (int) Math.ceil(innerH + 20f);
            int bx0 = pad + avatar + avatarGap;
            bubbles.add(new RectF(bx0, top, bx0 + bubbleW + 28, top + bh));
            y = top + bh + gap;
        }
        int totalH = y + pad - gap + (opts.watermark ? 14 : 0);

        if (totalH > 4096 || totalH <= 0) return null;
        final int scale = totalH <= 2048 ? 2 : 1;
        Bitmap out = Bitmap.createBitmap(width * scale, totalH * scale, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(out);
        c.scale(scale, scale);

        if (!opts.transparent) {
            Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            if (opts.gradientIndex > 0 && opts.gradientIndex < GRADIENTS.length) {
                GradientPreset g = GRADIENTS[opts.gradientIndex];
                bgPaint.setShader(new LinearGradient(0, 0, width, totalH, g.colorA, g.colorB, Shader.TileMode.CLAMP));
                c.drawRoundRect(new RectF(0, 0, width, totalH), 22f, 22f, bgPaint);
            } else {
                bgPaint.setColor(solidBg);
                c.drawRect(0, 0, width, totalH, bgPaint);
            }
        }

        Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Paint bitmapPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);

        for (int i = 0; i < lines.size(); i++) {
            Line line = lines.get(i);
            RectF b = bubbles.get(i);
            if (line.first && line.avatar != null && !line.avatar.isRecycled()) {
                Bitmap av = maskBitmap(line.avatar, opts.avatarsMask);
                c.drawBitmap(av, null, new RectF(pad, b.top, pad + avatar, b.top + avatar), bitmapPaint);
                if (av != line.avatar) {
                    av.recycle();
                }
            }
            bubblePaint.setColor(line.out ? bubbleOut : bubbleIn);
            c.drawRoundRect(b, 16f, 16f, bubblePaint);

            float ty = b.top + 10f;
            if (line.first && line.name != null && !line.name.isEmpty()) {
                float availW = b.width() - 28f;
                String drawnName = line.name;
                while (drawnName.length() > 1 && namePaint.measureText(drawnName) > availW) {
                    drawnName = drawnName.substring(0, drawnName.length() - 1);
                }
                if (opts.namesMask == MASK_NONE) {
                    namePaint.setColor(line.nameColor);
                    c.drawText(drawnName, b.left + 14f, ty - nameFm.ascent, namePaint);
                } else {
                    int sw = Math.max(4, Math.min((int) Math.ceil(namePaint.measureText(drawnName)) + 4, (int) availW));
                    int sh = Math.max(4, (int) Math.ceil(nameH));
                    Bitmap strip = Bitmap.createBitmap(sw * scale, sh * scale, Bitmap.Config.ARGB_8888);
                    Canvas sc = new Canvas(strip);
                    sc.scale(scale, scale);
                    namePaint.setColor(line.nameColor);
                    sc.drawText(drawnName, 0f, -nameFm.ascent, namePaint);
                    Bitmap masked = maskBitmap(strip, opts.namesMask);
                    c.drawBitmap(masked, null, new RectF(b.left + 14f, ty, b.left + 14f + sw, ty + sh), bitmapPaint);
                    if (masked != strip) {
                        masked.recycle();
                    }
                    strip.recycle();
                }
                ty += nameH + 4f;
            }

            c.save();
            c.translate(b.left + 14f, ty);
            layouts.get(i).draw(c);
            c.restore();

            if (opts.showTime && line.time != null && !line.time.isEmpty()) {
                float tw = timePaint.measureText(line.time);
                c.drawText(line.time, b.right - 14f - tw, b.bottom - 10f - timeFm.descent, timePaint);
            }
        }

        if (opts.watermark) {
            String wm = "Mogram";
            float ww = wmPaint.measureText(wm);
            c.drawText(wm, width - pad - ww, totalH - 10f, wmPaint);
        }

        return out;
    }
}
