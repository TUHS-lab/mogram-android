// This file is part of Mogram, https://github.com/TUHS-lab/mogram
// (c) 2026 @tuhss (https://t.me/tuhss). GPLv3 with the attribution term
// of MOGRAM_NOTICE.md (section 7(b)): keep this notice when copying.
package org.telegram.ui.mogram;

import android.content.res.Resources;
import android.graphics.*;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.messenger.mogram.QuoteRenderer;
import java.util.ArrayList;

// Android port of mogram_quote.cpp Compose and mogram_frame.cpp.
final class MogShot {
    static final class Mark {
        final RectF area;
        final int mode;
        Mark(RectF area, int mode) {
            this.area = new RectF(area);
            this.mode = mode;
        }
    }

    int card, gradient, padding = 20, quality = 3;
    boolean frame, shadow, watermark;
    int customA, customB;
    final ArrayList<Mark> marks = new ArrayList<>();
    final Rect content = new Rect();
    private Bitmap border;

    // Выбор в редакторе запоминается, как на ПК (настройки quote.*).
    MogShot() {
        card = MogramSettings.getInt("quote.card", 0);
        gradient = MogramSettings.getInt("quote.gradient", 6);
        padding = MogramSettings.getInt("quote.padding", 20);
        quality = Math.max(2, Math.min(4, MogramSettings.getInt("quote.quality", 3)));
        frame = MogramSettings.get("quote.ramka", false);
        shadow = MogramSettings.get("quote.shadow", false);
        watermark = MogramSettings.get("quote.watermark", true);
        customA = MogramSettings.getInt("quote.custom1", 0xff232526);
        customB = MogramSettings.getInt("quote.custom2", 0xff414345);
    }

    void save() {
        MogramSettings.setInt("quote.card", card);
        MogramSettings.setInt("quote.gradient", gradient);
        MogramSettings.setInt("quote.padding", padding);
        MogramSettings.setInt("quote.quality", quality);
        MogramSettings.setBool("quote.ramka", frame);
        MogramSettings.setBool("quote.shadow", shadow);
        MogramSettings.setInt("quote.custom1", customA);
        MogramSettings.setInt("quote.custom2", customB);
    }

    private static int trim(Bitmap src, Rect bounds) {
        int w = src.getWidth(), h = src.getHeight(), left = w, right = 0;
        int top = h, bottom = 0;
        int[] row = new int[w];
        for (int y = 0; y < h; y++) {
            src.getPixels(row, 0, w, 0, y, w, 1);
            int first = 0;
            while (first < w && (row[first] >>> 24) <= 6) {
                first++;
            }
            if (first == w) continue;
            int last = w - 1;
            while (last > first && (row[last] >>> 24) <= 6) {
                last--;
            }
            left = Math.min(left, first);
            right = Math.max(right, last + 1);
            top = Math.min(top, y);
            bottom = y + 1;
        }
        bounds.set(left, top, right, bottom);
        return right - left;
    }

    private final Rect crop = new Rect();
    Bitmap compose(Resources res, Bitmap src, float density) {
        if (crop.isEmpty() && trim(src, crop) <= 0) return null;
        float outer = card == 2 && gradient == 0 ? 0 : padding;
        float inner = 22;
        float w = crop.width() / density + 2 * (outer + inner + 8);
        float h = crop.height() / density + 2 * (outer + inner);
        float fw = frame ? w * 667 / 388 : w;
        float fh = frame ? h + w * 393 / 388 : h;
        float d = Math.min(quality, Math.min(4800f / Math.max(fw, fh),
                (float) Math.sqrt(5000000f / (fw * fh))));
        int width = Math.max(1, Math.round(w*d)), height = Math.max(1, Math.round(h*d));
        float s = frame ? width / 388f : 0;
        int l = Math.round(139*s), t = Math.round(191*s);
        int right = l + width, bottom = t + height;
        Bitmap out = Bitmap.createBitmap(right + Math.round(140*s), bottom + Math.round(202*s), Bitmap.Config.ARGB_8888);
        out.setDensity(Bitmap.DENSITY_NONE);
        Canvas c = new Canvas(out);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (frame) {
            if (border == null) border = BitmapFactory.decodeResource(res, R.drawable.mogram_ramka);
            c.drawColor(Color.WHITE);
            int[] x = {0,139,527,667}, y = {0,191,798,1000};
            int[] dx = {0,l,right,out.getWidth()}, dy = {0,t,bottom,out.getHeight()};
            for (int i = 0; i < 3; i++) for (int k = 0; k < 3; k++) {
                if (i == 1 && k == 1) continue;
                c.drawBitmap(border, new Rect(x[i],y[k],x[i+1],y[k+1]),
                        new Rect(dx[i],dy[k],dx[i+1],dy[k+1]), p);
            }
        }
        c.clipRect(l,t,right,bottom);
        if (gradient != 0) {
            QuoteRenderer.GradientPreset g = gradient < 0 ? null : QuoteRenderer.GRADIENTS[gradient];
            p.setShader(new LinearGradient(l,t,right,bottom,g == null ? customA : g.colorA,
                    g == null ? customB : g.colorB, Shader.TileMode.CLAMP));
            c.drawRect(l,t,right,bottom,p);
            p.setShader(null);
        }
        float pad = outer*d;
        if (card != 2) {
            if (shadow && gradient != 0) p.setShadowLayer(8*d,0,14*d,0x96000000);
            p.setColor(card == 0 ? 0xff0e1621 : 0xffe9eef2);
            c.drawRoundRect(l+pad,t+pad,right-pad,bottom-pad,20*d,20*d,p);
            p.clearShadowLayer();
        }
        int px = Math.round((outer+inner+8)*d), py = Math.round((outer+inner)*d);
        content.set(l+px,t+py,right-px,bottom-py);
        c.drawBitmap(src,crop,content,p);
        if (watermark && (card != 2 || outer > 0)) {
            p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            p.setTextSize(11*d);
            p.setColor(card == 0 ? 0x61ffffff : card == 1 ? 0x61000000 : 0x99ffffff);
            p.setTextAlign(Paint.Align.RIGHT);
            c.drawText("Mogram",right-(card == 2 ? pad : pad+22*d),
                    bottom-(card == 2 ? pad/2 : pad+11*d)-(p.ascent()+p.descent())/2,p);
        }
        for (Mark mark : marks) {
            RectF a = mark.area;
            Rect r = new Rect(content.left+(int)(a.left*content.width()),content.top+(int)(a.top*content.height()),
                    content.left+(int)Math.ceil(a.right*content.width()), content.top+(int)Math.ceil(a.bottom*content.height()));
            if (!r.intersect(content)) continue;
            if (mark.mode == QuoteRenderer.MASK_FILL) {
                p.setColor(0xff17191c);
                c.drawRect(r,p);
            } else {
                int block = Math.max(1,Math.round(d * (mark.mode == QuoteRenderer.MASK_BLUR ? 7 : 10)));
                Bitmap small = Bitmap.createBitmap(Math.max(1,r.width()/block),Math.max(1,r.height()/block),Bitmap.Config.ARGB_8888);
                p.setAlpha(255);
                p.setFilterBitmap(true);
                new Canvas(small).drawBitmap(out,r,new Rect(0,0,small.getWidth(),small.getHeight()),p);
                p.setFilterBitmap(mark.mode == QuoteRenderer.MASK_BLUR);
                c.drawBitmap(small,null,r,p);
                small.recycle();
            }
        }
        return out;
    }
}
