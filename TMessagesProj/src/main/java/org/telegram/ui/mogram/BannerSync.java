// This file is part of Mogram. SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import java.io.*;
import java.net.URL;
import java.security.SecureRandom;
import java.util.concurrent.*;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;

final class BannerSync {
    private static final String BASE = "https://2.26.255.7/v1/profile-banners";
    private static final int LIMIT = 50*1024*1024;
    private static final ExecutorService queue = Executors.newSingleThreadExecutor();
    private static Context app() { return ApplicationLoader.applicationContext; }
    private static SharedPreferences prefs(long owner) {
        return app().getSharedPreferences("mog_sync_"+owner,0);
    }
    static boolean enabled(long owner) { return owner > 0 && prefs(owner).getBoolean("enabled",false); }
    static void enable(long owner, boolean value) { prefs(owner).edit().putBoolean("enabled",value).apply(); }

    static final class Banner {
        final File file;
        final float x,y,zoom,contrast,brightness,saturation;
        Banner(File file, JSONObject crop) {
            this.file = file;
            x = clamp(crop,"x",.5f,0,1);
            y = clamp(crop,"y",.5f,0,1);
            zoom = clamp(crop,"zoom",1,1,3);
            contrast = clamp(crop,"contrast",1,.5f,1.5f);
            brightness = clamp(crop,"brightness",0,-.5f,.5f);
            saturation = clamp(crop,"saturation",1,0,2);
        }
        static float clamp(JSONObject crop,String key,float def,float min,float max) {
            return crop == null ? def : (float)Math.min(max,Math.max(min,crop.optDouble(key,def)));
        }
    }

    private static HttpsURLConnection connect(String path) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection)new URL(BASE+path).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(6000);
        c.setReadTimeout(14000);
        c.setUseCaches(false);
        return c;
    }
    private static void copy(InputStream input, OutputStream output, int limit) throws IOException {
        byte[] buffer = new byte[32768];
        int n;
        while ((n = input.read(buffer)) != -1) {
            if ((limit -= n) < 0) throw new IOException();
            output.write(buffer,0,n);
        }
    }
    private static void read(String path,OutputStream out,int max) throws IOException {
        HttpsURLConnection c = connect(path);
        try {
            if (c.getResponseCode()!=200 || c.getContentLength()>max) throw new IOException();
            try (InputStream in=c.getInputStream()) { copy(in,out,max); }
        } finally { c.disconnect(); }
    }
    private static void validate(File file, boolean image) throws Exception {
        if (image) {
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(file.getPath(),opts);
            if (opts.outWidth<=0 || opts.outHeight<=0 || (long)opts.outWidth*opts.outHeight>24000000) throw new IOException();
            return;
        }
        MediaMetadataRetriever probe = new MediaMetadataRetriever();
        try {
            probe.setDataSource(file.getPath());
            int w = Integer.parseInt(probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH));
            int h = Integer.parseInt(probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT));
            long ms = Long.parseLong(probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            if (w<=0 || h<=0 || (long)w*h>2073600 || ms<=0 || ms>12100 ||
                    !"video/mp4".equals(probe.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE))) throw new IOException();
        } finally { probe.release(); }
    }
    static void load(long owner,long user,Consumer<Banner> done) {
        queue.execute(() -> {
            if (owner <= 0 || user <= 0) return;
            File tmp = null;
            try {
                ByteArrayOutputStream data = new ByteArrayOutputStream();
                read("/profile/"+user,data,4096);
                JSONObject meta = new JSONObject(data.toString("UTF-8")).optJSONObject("banner");
                if (meta == null) return;
                String asset = meta.optString("asset");
                if (!asset.matches("[a-f0-9]{32}")) return;
                boolean image = "image".equals(meta.optString("kind"));
                File dir = new File(app().getCacheDir(),"mog-banners");
                dir.mkdirs();
                File target = new File(dir,asset+(image ? ".jpg" : ".mp4"));
                if (!target.isFile()) {
                    tmp = File.createTempFile("banner",".tmp",dir);
                    try (FileOutputStream stream = new FileOutputStream(tmp)) { read("/media/"+asset+".mp4",stream,LIMIT); }
                    validate(tmp,image);
                    if (!tmp.renameTo(target)) return;
                }
                target.setLastModified(System.currentTimeMillis());
                File[] files = dir.listFiles();
                if (files != null) {
                    java.util.Arrays.sort(files, (a,b) -> Long.compare(b.lastModified(),a.lastModified()));
                    long size=0;
                    for (File f:files) if ((size+=f.length())>100L*1024*1024 && !f.equals(target)) f.delete();
                }
                Banner banner = new Banner(target,meta.optJSONObject("crop"));
                AndroidUtilities.runOnUIThread(() -> done.accept(banner));
            } catch (Exception ignored) {
                // Leave the native profile background intact on timeout or unavailable media.
            } finally { if (tmp!=null) tmp.delete(); }
        });
    }

    private static String device(long owner) throws IOException {
        File file = new File(app().getNoBackupFilesDir(),"mog-banner-"+owner+".device");
        byte[] key = new byte[32];
        if (file.isFile()) {
            try (DataInputStream in = new DataInputStream(new FileInputStream(file))) { in.readFully(key); }
        } else {
            new SecureRandom().nextBytes(key);
            try (FileOutputStream out = new FileOutputStream(file)) { out.write(key); }
        }
        StringBuilder auth = new StringBuilder("device.").append(owner).append('.');
        for (byte b:key) auth.append(Integer.toHexString(256+(b&255)).substring(1));
        return auth.toString();
    }

    static void publish(long owner, File file, Consumer<Boolean> done) {
        queue.execute(() -> {
            boolean ok = false;
            HttpsURLConnection c = null;
            try {
                if (owner<=0 || !file.isFile() || file.length()>LIMIT || file.length()==0) throw new IOException();
                c=connect("/upload");
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode((int)file.length());
                c.setRequestProperty("Authorization","Bearer "+device(owner));
                c.setRequestProperty("Content-Type","application/octet-stream");
                c.setRequestProperty("X-Crop-X","0.5");
                c.setRequestProperty("X-Crop-Y","0.5");
                c.setRequestProperty("X-Crop-Zoom","1");
                c.setRequestProperty("X-Brightness","0");
                c.setRequestProperty("X-Contrast","1");
                c.setRequestProperty("X-Saturation","1");
                c.setRequestProperty("X-Blur","0");
                try (FileInputStream in=new FileInputStream(file); OutputStream out=c.getOutputStream()) { copy(in,out,LIMIT); }
                ok = c.getResponseCode()>=200 && c.getResponseCode()<300;
            } catch (Exception ignored) {
                // Never log a request with the device credential.
            } finally { if(c!=null)c.disconnect(); }
            boolean success=ok;
            AndroidUtilities.runOnUIThread(() -> done.accept(success));
        });
    }
}
