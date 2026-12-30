// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.Context;
import android.text.TextUtils;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.Locale;

/**
 * Strips EXIF/XMP/IPTC/COM/PNG metadata from image files before sending when privacy.strip_metadata is enabled.
 */
public final class MetadataStripper {
    private static final int MAX_SIZE_BYTES = 50 * 1024 * 1024;

    private MetadataStripper() {
    }

    public static boolean isEnabled() {
        return MogramSettings.getBool("privacy.strip_metadata");
    }

    public static String stripFileIfNeeded(String path) {
        if (!isEnabled() || TextUtils.isEmpty(path)) {
            return path;
        }
        String lower = path.toLowerCase(Locale.US);
        if (!lower.endsWith(".jpg") && !lower.endsWith(".jpeg") && !lower.endsWith(".png")) {
            return path;
        }
        File src = new File(path);
        if (!src.isFile() || src.length() < 8 || src.length() > MAX_SIZE_BYTES) {
            return path;
        }
        try {
            byte[] original;
            try (FileInputStream in = new FileInputStream(src);
                 ByteArrayOutputStream baos = new ByteArrayOutputStream((int) src.length())) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    baos.write(buf, 0, n);
                }
                original = baos.toByteArray();
            }
            byte[] stripped = MetadataStripperLogic.stripMetadata(original);
            if (stripped == null || stripped.length == 0 || stripped.length == original.length) {
                return path;
            }
            Context ctx = ApplicationLoader.applicationContext;
            File cacheRoot = ctx != null ? ctx.getCacheDir() : src.getParentFile();
            File dir = new File(cacheRoot, "mogram_stripped");
            if (!dir.exists()) {
                dir.mkdirs();
            }
            cleanOldTemp(dir);
            String ext = lower.endsWith(".png") ? ".png" : ".jpg";
            File dst = new File(dir, "clean_" + System.currentTimeMillis() + "_" + Math.abs(src.getName().hashCode()) + ext);
            try (FileOutputStream out = new FileOutputStream(dst)) {
                out.write(stripped);
            }
            return dst.getAbsolutePath();
        } catch (Throwable t) {
            FileLog.e(t);
            return path;
        }
    }

    private static void cleanOldTemp(File dir) {
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        long cutoff = System.currentTimeMillis() - 3600_000L;
        for (File f : files) {
            if (f.lastModified() < cutoff) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }
}
