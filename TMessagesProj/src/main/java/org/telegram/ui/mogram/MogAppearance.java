package org.telegram.ui.mogram;

import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.view.View;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.ui.Components.AnimatedFileDrawable;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;

public final class MogAppearance {
    private static SharedPreferences prefs(long owner) {
        return ApplicationLoader.applicationContext.getSharedPreferences("mog_look_" + owner, 0);
    }

    static void selectCard(long owner, int index) {
        prefs(owner).edit().putInt("card", index).apply();
    }

    public static float[] card(int account) {
        int center, edge, ink;
        switch (prefs(UserConfig.getInstance(account).getClientUserId()).getInt("card", 0)) {
            case 1: center = 0x494950; edge = 0x17171a; ink = 0xc3c3ca; break;
            case 2: center = 0x167465; edge = 0x083b36; ink = 0xb9f9e4; break;
            case 3: center = 0x995435; edge = 0x522d21; ink = 0xffdbbd; break;
            default: return null;
        }
        return new float[]{0,1,1,0,1,1,.5f,.5f,1,1,
                center,edge,ink,0xffffff,center,edge,ink,0xffffff};
    }

    private static File folder(long owner) {
        return new File(ApplicationLoader.applicationContext.getFilesDir(), "mog_cover_" + owner);
    }

    static void save(long owner, Uri uri, java.util.function.Consumer<Boolean> done) {
        Utilities.globalQueue.postRunnable(() -> {
            File dir = folder(owner);
            File tmp = null;
            boolean ok = false;
            try {
                String prior = prefs(owner).getString("file", "");
                String next = "";
                if (uri != null) {
                    if (!"content".equals(uri.getScheme()) || owner <= 0) throw new IllegalArgumentException();
                    dir.mkdirs();
                    tmp = File.createTempFile("cover", ".part", dir);
                    try (InputStream in = ApplicationLoader.applicationContext.getContentResolver().openInputStream(uri);
                         FileOutputStream out = new FileOutputStream(tmp)) {
                        byte[] bytes = new byte[32768];
                        int n, total = 0;
                        while ((n = in.read(bytes)) > 0) {
                            if ((total += n) > 20 * 1024 * 1024) throw new IllegalArgumentException();
                            out.write(bytes, 0, n);
                        }
                    }
                    BitmapFactory.Options opts = new BitmapFactory.Options();
                    opts.inJustDecodeBounds = true;
                    BitmapFactory.decodeFile(tmp.getPath(), opts);
                    boolean video = opts.outWidth <= 0;
                    if (video) {
                        MediaMetadataRetriever probe = new MediaMetadataRetriever();
                        try {
                            probe.setDataSource(tmp.getPath());
                            long duration = Long.parseLong(probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                            int width = Integer.parseInt(probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
                            int height = Integer.parseInt(probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
                            if (duration <= 0 || duration > 12000 || width <= 0 || height <= 0
                                    || (long) width * height > 2073600 || !"video/mp4".equals(probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)))
                                throw new IllegalArgumentException();
                        } finally {
                            probe.release();
                        }
                    } else if (opts.outHeight <= 0 || (long) opts.outWidth * opts.outHeight > 24000000) {
                        throw new IllegalArgumentException();
                    }
                    next = tmp.getName() + (video ? ".mp4" : ".jpg");
                    if (!tmp.renameTo(new File(dir, next))) throw new IllegalStateException();
                }
                ok = prefs(owner).edit().putString("file", next).commit();
                if (ok && !prior.isEmpty()) new File(dir, prior).delete();
            } catch (Exception ignored) {
            } finally {
                if (tmp != null) tmp.delete();
            }
            boolean saved = ok;
            AndroidUtilities.runOnUIThread(() -> done.accept(saved));
        });
    }

    private final ImageReceiver receiver;
    private final int account;
    private final long owner;
    private String loaded;
    private long user;
    private BannerSync.Banner remote;

    static File local(long owner) {
        return new File(folder(owner),prefs(owner).getString("file",""));
    }
    private int generation;

    public MogAppearance(View view, int account, long userId) {
        this.account = account;
        this.owner = UserConfig.getInstance(account).getClientUserId();
        user = userId > 0 ? userId : owner;
        receiver = new ImageReceiver(view);
        receiver.setAllowDecodeSingleFrame(true);
    }

    public void resume() {
        String name = user == owner ? prefs(owner).getString("file", "") : "";
        receiver.onAttachedToWindow();
        if (name.equals(loaded)) {
            receiver.startAnimation();
            return;
        }
        loaded = name;
        int token = ++generation;
        receiver.setImageBitmap((Bitmap) null);
        receiver.setColorFilter(null);
        remote = null;
        if (name.isEmpty()) {
            BannerSync.load(owner,user,banner -> {
                if (generation != token) return;
                remote = banner;
                loaded = banner.file.getName();
                display(banner.file,token);
                if (banner.contrast != 1 || banner.brightness != 0 || banner.saturation != 1) {
                    android.graphics.ColorMatrix color = new android.graphics.ColorMatrix();
                    color.setSaturation(banner.saturation);
                    float c = banner.contrast;
                    float shift = 128 * (1 - c) + 255 * banner.brightness;
                    color.postConcat(new android.graphics.ColorMatrix(new float[]{
                            c,0,0,0,shift, 0,c,0,0,shift, 0,0,c,0,shift, 0,0,0,1,0
                    }));
                    receiver.setColorFilter(new android.graphics.ColorMatrixColorFilter(color));
                }
            });
            return;
        }
        display(new File(folder(owner), name), token);
    }

    private void display(File file,int token) {
        if (file.getName().endsWith(".mp4")) {
            receiver.setImageBitmap(new AnimatedFileDrawable(file, false, 0, 0, null, null, null, 0, account, false, null));
            receiver.startAnimation();
        } else {
            Utilities.globalQueue.postRunnable(() -> {
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inJustDecodeBounds = true;
                BitmapFactory.decodeFile(file.getPath(), opts);
                opts.inSampleSize = 1;
                while (Math.max(opts.outWidth, opts.outHeight) / opts.inSampleSize > 1600) opts.inSampleSize *= 2;
                opts.inJustDecodeBounds = false;
                Bitmap result = BitmapFactory.decodeFile(file.getPath(), opts);
                AndroidUtilities.runOnUIThread(() -> {
                    if (generation == token && result != null) receiver.setImageBitmap(result);
                });
            });
        }
    }

    public void pause() {
        generation++;
        loaded = null;
        receiver.stopAnimation();
        receiver.setImageBitmap((Bitmap) null);
        receiver.onDetachedFromWindow();
    }

    public boolean draw(Canvas canvas, int width, float height) {
        if (loaded == null || loaded.isEmpty() || height <= 0) return false;
        int save = canvas.save();
        canvas.clipRect(0, 0, width, height);
        int w = receiver.getBitmapWidth(), h = receiver.getBitmapHeight();
        if (remote != null && w > 0 && h > 0) {
            float scale = Math.max(width/(float)w,height/h)*remote.zoom;
            receiver.setImageCoords((width-w*scale)*remote.x,(height-h*scale)*remote.y,w*scale,h*scale);
        } else receiver.setImageCoords(0,0,width,height);
        boolean painted = receiver.draw(canvas);
        if (painted) {
            if (shade == null || shadeHeight != height) {
                shadeHeight = height;
                shade = new android.graphics.LinearGradient(0, 0, 0, height,
                        new int[]{0x12000000, 0x30000000, 0xb8000000},
                        new float[]{0f, .52f, 1f}, android.graphics.Shader.TileMode.CLAMP);
                shadePaint.setShader(shade);
            }
            canvas.drawRect(0, 0, width, height, shadePaint);
        }
        canvas.restoreToCount(save);
        return painted;
    }

    private final android.graphics.Paint shadePaint = new android.graphics.Paint();
    private android.graphics.LinearGradient shade;
    private float shadeHeight;
}
