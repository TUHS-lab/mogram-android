package org.telegram.ui.mogram;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Shader;
import android.os.SystemClock;
import android.view.View;

import org.telegram.messenger.mogram.SongSpectrum;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.audioinfo.AudioInfo;

import static org.telegram.messenger.AndroidUtilities.dp;

/** Passive in-app meter. Never attach to the global mix or request a permission. */
public final class MogSongMeter extends View {
    interface Source { boolean sample(float[] bands); }

    private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint surface = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Matrix transform = new Matrix();
    private final float[] level = new float[SongSpectrum.BANDS];
    private boolean running, listening;
    private boolean customSource;
    private Bitmap artwork;
    private Source source = MediaController.getInstance()::sampleSongSpectrum;
    private int accent = NEUTRAL;
    private static final int NEUTRAL = 0xffd0d0d0;
    private String coverKey;
    private Bitmap foundCover;

    public MogSongMeter(Context context) {
        super(context);
        surface.setColor(0xff151517);
    }

    void setSource(Source source) {
        this.source = source;
        customSource = true;
        java.util.Arrays.fill(level, 0);
        invalidate();
    }

    void setArtwork(Bitmap cover, int[] colors) {
        if (artwork == cover) return;
        artwork = cover;
        if (cover == null || cover.isRecycled()
                || android.os.Build.VERSION.SDK_INT >= 26 && cover.getConfig() == Bitmap.Config.HARDWARE) {
            setAccent(NEUTRAL);
            return;
        }
        int[] palette = colors == null ? MotionCoverController.extractColors(cover) : colors;
        setAccent(androidx.core.graphics.ColorUtils.blendARGB(palette[0], 0xffffffff, .44f));
    }

    int accent() {
        return accent;
    }

    // Та же обложка Telegram (превью файла или артворк), что и в штатном плеере.
    private final org.telegram.messenger.ImageReceiver loader = new org.telegram.messenger.ImageReceiver(this);

    private void loadTelegramCover(org.telegram.messenger.MessageObject song, String key) {
        org.telegram.tgnet.TLRPC.Document document = song.getDocument();
        org.telegram.tgnet.TLRPC.PhotoSize thumb = document == null ? null
                : org.telegram.messenger.FileLoader.getClosestPhotoSizeWithSize(document.thumbs, 360);
        if (!(thumb instanceof org.telegram.tgnet.TLRPC.TL_photoSize)
                && !(thumb instanceof org.telegram.tgnet.TLRPC.TL_photoSizeProgressive)) {
            thumb = null;
        }
        org.telegram.messenger.ImageLocation file = thumb == null ? null
                : org.telegram.messenger.ImageLocation.getForDocument(thumb, document);
        String url = song.getArtworkUrl(false);
        loader.setDelegate((receiver, set, isThumb, memCache) -> {
            Bitmap bitmap = receiver.getBitmap();
            if (!set || bitmap == null || !key.equals(coverKey)) return;
            foundCover = bitmap;
            setArtwork(bitmap, null);
            if (island != null) island.refresh();
        });
        if (!android.text.TextUtils.isEmpty(url)) {
            loader.setImage(org.telegram.messenger.ImageLocation.getForPath(url), null, file, null, null, 0, null, song, 1);
        } else if (file != null) {
            loader.setImage(null, null, file, null, null, 0, null, song, 1);
        } else {
            loader.clearImage();
        }
    }

    Bitmap artwork() {
        return artwork;
    }

    // Обложки в самом файле нет: ищем её так же, как экран плеера.
    private Bitmap coverOfPlaying() {
        MediaController media = MediaController.getInstance();
        AudioInfo info = media.getAudioInfo();
        Bitmap local = info == null ? null : info.getSmallCover() != null ? info.getSmallCover() : info.getCover();
        if (local != null) return local;
        org.telegram.messenger.MessageObject song = media.getPlayingMessageObject();
        if (song == null || !song.isMusic()) return null;
        String key = song.getDialogId() + ":" + song.getId();
        if (!key.equals(coverKey)) {
            coverKey = key;
            foundCover = null;
            loadTelegramCover(song, key);
            MotionCoverController.resolveCover("", song.getMusicTitle(), song.getMusicAuthor(), (bmp, top, bottom) -> {
                if (!key.equals(coverKey) || foundCover != null || bmp == null) return;
                foundCover = bmp;
                setArtwork(bmp, null);
                if (island != null) island.refresh();
            });
        }
        return foundCover;
    }

    void setAccent(int color) {
        if (accent == color) return;
        accent = color;
        updateInk(getWidth());
        invalidate();
    }

    private MogMusicIsland island;
    private Runnable openHub;

    public void setOpenHub(Runnable action) {
        openHub = action;
        setOnClickListener(v -> {
            if (island != null || !isShown() || !isAttachedToWindow()) return;
            island = new MogMusicIsland(this, openHub, () -> island = null);
            island.show();
        });
        setOnLongClickListener(v -> {
            if (island == null) openHub.run();
            return true;
        });
    }

    private void closeIsland() {
        if (island != null) island.close();
    }

    public void setPlaying(boolean active) {
        if (!customSource) {
            setArtwork(coverOfPlaying(), null);
        }
        if (active != running) {
            running = active;
            invalidate();
        }
        sync();
        if (island != null) island.refresh();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        loader.onAttachedToWindow();
        sync();
    }

    @Override protected void onDetachedFromWindow() {
        closeIsland();
        stop();
        loader.onDetachedFromWindow();
        super.onDetachedFromWindow();
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (visibility != VISIBLE) closeIsland();
        sync();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility != VISIBLE) closeIsland();
        sync();
    }

    private void sync() {
        boolean enabled = running && isAttachedToWindow() && isShown() && getWindowVisibility() == VISIBLE
                && (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled());
        if (!enabled) stop();
        else if (!listening) {
            SongSpectrum.listen(true);
            listening = true;
            postInvalidateOnAnimation();
        }
    }

    private void stop() {
        if (!listening) return;
        SongSpectrum.listen(false);
        listening = false;
        java.util.Arrays.fill(level, 0f);
        invalidate();
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        updateInk(w);
    }

    private void updateInk(int w) {
        if (w > 0) ink.setShader(new LinearGradient(0, 0, w, 0,
                new int[]{accent, androidx.core.graphics.ColorUtils.blendARGB(accent, 0xffffffff, .62f),
                        0xfffafafa, accent},
                null, Shader.TileMode.MIRROR));
    }

    // Mirror the same smoothed levels without opening a second audio effect.
    void drawLevels(Canvas canvas, int width, int height) {
        if (getWidth() <= 0) return;
        canvas.save();
        canvas.scale(width / (float) getWidth(), 1);
        final float left = dp(6);
        final float available = Math.max(0, getWidth() - 2 * left);
        final float bar = available / (2 * level.length - 1);
        final float span = Math.min(height, dp(18));
        for (int i = 0; i < level.length; i++) {
            float x = left + 2 * bar * i;
            float halfHeight = Math.max(bar, span * (.16f + .84f * level[i])) / 2f;
            canvas.drawRoundRect(x, height / 2f - halfHeight, x + bar, height / 2f + halfHeight,
                    bar / 2f, bar / 2f, ink);
        }
        canvas.restore();
    }

    @Override protected void onDraw(Canvas canvas) {
        float w = getWidth(), cy = getHeight() * .5f;
        float radius = Math.min(cy, dp(12));
        canvas.drawRoundRect(0, cy - radius, w, cy + radius, radius, radius, surface);
        long now = SystemClock.uptimeMillis();
        boolean fresh = listening && source.sample(level);
        if (fresh && ink.getShader() != null) {
            transform.setTranslate(w * .55f * (float) Math.sin(now * .0016), 0);
            ink.getShader().setLocalMatrix(transform);
        }
        if (!fresh) java.util.Arrays.fill(level, 0);
        drawLevels(canvas, getWidth(), getHeight());
        if (island != null) island.redrawMeter();
        if (fresh) postInvalidateOnAnimation();
        else if (listening) postInvalidateDelayed(32);
    }
}
