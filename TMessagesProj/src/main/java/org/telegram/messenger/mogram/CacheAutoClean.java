// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.Context;
import android.content.SharedPreferences;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;

import java.io.File;
import java.util.concurrent.Executors;

/**
 * Periodic media cache pruning controlled by misc.autoclean_days (0 = off).
 */
public final class CacheAutoClean {
    private static final long MIN_INTERVAL_MS = 12L * 3600L * 1000L;
    private static volatile boolean scheduled = false;

    private CacheAutoClean() {
    }

    public static void scheduleIfNeeded() {
        if (scheduled) {
            return;
        }
        scheduled = true;
        int days = MogramSettings.getInt("misc.autoclean_days");
        if (days <= 0) {
            return;
        }
        SharedPreferences prefs = ApplicationLoader.applicationContext.getSharedPreferences("mogram", Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long last = prefs.getLong("misc.last_autoclean_ms", 0L);
        if (now - last < MIN_INTERVAL_MS) {
            return;
        }
        Executors.newSingleThreadExecutor().execute(() -> {
            try {
                Thread.sleep(15_000L);
                int currentDays = MogramSettings.getInt("misc.autoclean_days");
                if (currentDays <= 0) {
                    return;
                }
                long cutoff = System.currentTimeMillis() - currentDays * 24L * 3600L * 1000L;
                int[] dirs = {
                    FileLoader.MEDIA_DIR_CACHE,
                    FileLoader.MEDIA_DIR_IMAGE,
                    FileLoader.MEDIA_DIR_VIDEO,
                    FileLoader.MEDIA_DIR_AUDIO,
                    FileLoader.MEDIA_DIR_DOCUMENT,
                    FileLoader.MEDIA_DIR_STORIES
                };
                for (int dirType : dirs) {
                    File d = FileLoader.getDirectory(dirType);
                    if (d != null && d.isDirectory()) {
                        pruneOld(d, cutoff);
                    }
                }
                prefs.edit().putLong("misc.last_autoclean_ms", System.currentTimeMillis()).apply();
            } catch (Throwable ignore) {
            }
        });
    }

    /** Удаляет самые старые файлы кэша и картинок, пока они не уложатся в предел. */
    public static void trimTo(int megabytes) {
        Executors.newSingleThreadExecutor().execute(() -> {
            java.util.ArrayList<File> files = new java.util.ArrayList<>();
            long total = 0;
            for (int type : new int[]{FileLoader.MEDIA_DIR_CACHE, FileLoader.MEDIA_DIR_IMAGE}) {
                File dir = FileLoader.getDirectory(type);
                File[] children = dir == null ? null : dir.listFiles();
                if (children == null) {
                    continue;
                }
                for (File file : children) {
                    if (file.isFile() && !file.getName().equals(".nomedia")) {
                        files.add(file);
                        total += file.length();
                    }
                }
            }
            java.util.HashMap<File, Long> modified = new java.util.HashMap<>();
            for (File file : files) {
                modified.put(file, file.lastModified());
            }
            java.util.Collections.sort(files, (a, b) -> Long.compare(modified.get(a), modified.get(b)));
            long limit = megabytes * 1024L * 1024L;
            for (int i = 0; i < files.size() && total > limit; i++) {
                long length = files.get(i).length();
                if (files.get(i).delete()) {
                    total -= length;
                }
            }
        });
    }

    private static void pruneOld(File dir, long cutoff) {
        File[] children = dir.listFiles();
        if (children == null) {
            return;
        }
        for (File f : children) {
            if (f.isFile()) {
                if (f.lastModified() > 0 && f.lastModified() < cutoff) {
                    f.delete();
                }
            } else if (f.isDirectory()) {
                pruneOld(f, cutoff);
            }
        }
    }
}
