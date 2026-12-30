// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.UserConfig;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Local per-peer tags and private notes stored in SQLite (equivalent to desktop mog_notes.json).
 */
public final class MogNotesStore {
    public static final int MAX_TAG = 24;
    public static final int MAX_NOTE = 2000;

    public static final class Entry {
        public final String tag;
        public final String note;

        public Entry(String tag, String note) {
            this.tag = tag == null ? "" : tag;
            this.note = note == null ? "" : note;
        }
    }

    private static final class DbHelper extends SQLiteOpenHelper {
        private static final String DB_NAME = "mogram_notes.db";
        private static final int DB_VERSION = 1;

        DbHelper(Context context) {
            super(context, DB_NAME, null, DB_VERSION);
        }

        @Override
        public void onCreate(SQLiteDatabase db) {
            db.execSQL("CREATE TABLE IF NOT EXISTS notes ("
                    + "peer_id INTEGER PRIMARY KEY,"
                    + "tag TEXT NOT NULL DEFAULT '',"
                    + "note TEXT NOT NULL DEFAULT '',"
                    + "updated_at INTEGER NOT NULL DEFAULT 0"
                    + ")");
        }

        @Override
        public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        }
    }

    private static final Object LOCK = new Object();
    private static final ConcurrentHashMap<Long, Entry> CACHE = new ConcurrentHashMap<>();
    private static volatile boolean loaded = false;
    private static final Entry EMPTY = new Entry("", "");
    private static final java.util.concurrent.atomic.AtomicBoolean queued = new java.util.concurrent.atomic.AtomicBoolean();

    // Never open SQLite from a cell draw. Editing still uses the synchronous accessor.
    public static String tagForDraw(long id) {
        if (id == 0) return "";
        if (!loaded) {
            if (queued.compareAndSet(false, true)) {
                org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
                    ensureLoaded();
                    if (!CACHE.isEmpty()) notifyRows();
                });
            }
            return "";
        }
        if (CACHE.isEmpty()) return "";
        Entry entry = CACHE.get(id);
        return entry == null ? "" : entry.tag;
    }
    private static DbHelper dbHelper;

    private static TextPaint pillTextPaint;
    private static Paint pillBgPaint;
    private static RectF pillRect;

    private MogNotesStore() {
    }

    private static void ensureLoaded() {
        if (loaded) {
            return;
        }
        synchronized (LOCK) {
            if (loaded) {
                return;
            }
            Context ctx = ApplicationLoader.applicationContext;
            if (ctx != null) {
                try {
                    if (dbHelper == null) {
                        dbHelper = new DbHelper(ctx);
                    }
                    SQLiteDatabase db = dbHelper.getReadableDatabase();
                    try (Cursor c = db.rawQuery("SELECT peer_id, tag, note FROM notes", null)) {
                        while (c.moveToNext()) {
                            long id = c.getLong(0);
                            String tag = normalizeTag(c.getString(1));
                            String note = normalizeNote(c.getString(2));
                            if (!tag.isEmpty() || !note.isEmpty()) {
                                CACHE.put(id, new Entry(tag, note));
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
            loaded = true;
        }
    }

    private static String normalizeTag(String tag) {
        if (tag == null) {
            return "";
        }
        String clean = tag.replace('\n', ' ').replace('\r', ' ').trim().replaceAll("\\s+", " ");
        if (clean.length() > MAX_TAG) {
            clean = clean.substring(0, MAX_TAG);
        }
        return clean;
    }

    private static String normalizeNote(String note) {
        if (note == null) {
            return "";
        }
        String clean = note.trim();
        if (clean.length() > MAX_NOTE) {
            clean = clean.substring(0, MAX_NOTE);
        }
        return clean;
    }

    public static Entry get(long peerId) {
        if (peerId == 0) {
            return EMPTY;
        }
        ensureLoaded();
        Entry e = CACHE.get(peerId);
        return e != null ? e : EMPTY;
    }

    public static String getTag(long peerId) {
        return get(peerId).tag;
    }

    public static String getNote(long peerId) {
        return get(peerId).note;
    }

    public static boolean hasAny(long peerId) {
        Entry e = get(peerId);
        return !e.tag.isEmpty() || !e.note.isEmpty();
    }

    public static void setTag(long peerId, String tag) {
        Entry prev = get(peerId);
        set(peerId, tag, prev.note);
    }

    public static void setNote(long peerId, String note) {
        Entry prev = get(peerId);
        set(peerId, prev.tag, note);
    }

    public static void set(long peerId, String tag, String note) {
        if (peerId == 0) {
            return;
        }
        ensureLoaded();
        String normTag = normalizeTag(tag);
        String normNote = normalizeNote(note);
        synchronized (LOCK) {
            if (normTag.isEmpty() && normNote.isEmpty()) {
                CACHE.remove(peerId);
            } else {
                CACHE.put(peerId, new Entry(normTag, normNote));
            }
            if (dbHelper == null && ApplicationLoader.applicationContext != null) {
                dbHelper = new DbHelper(ApplicationLoader.applicationContext);
            }
            if (dbHelper != null) {
                try {
                    SQLiteDatabase db = dbHelper.getWritableDatabase();
                    if (normTag.isEmpty() && normNote.isEmpty()) {
                        db.delete("notes", "peer_id = ?", new String[]{String.valueOf(peerId)});
                    } else {
                        ContentValues cv = new ContentValues();
                        cv.put("peer_id", peerId);
                        cv.put("tag", normTag);
                        cv.put("note", normNote);
                        cv.put("updated_at", System.currentTimeMillis() / 1000L);
                        db.insertWithOnConflict("notes", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        notifyRows();
    }

    private static void notifyRows() {
        AndroidUtilities.runOnUIThread(() -> {
            for (int a = 0; a < UserConfig.MAX_ACCOUNT_COUNT; a++) {
                if (UserConfig.getInstance(a).isClientActivated()) {
                    NotificationCenter.getInstance(a).postNotificationName(
                            NotificationCenter.updateInterfaces,
                            MessagesController.UPDATE_MASK_NAME | MessagesController.UPDATE_MASK_STATUS);
                }
            }
        });
    }

    /**
     * Paints a rounded tag pill right of dialog name, returning total width consumed (or 0 if skipped).
     */
    public static float paintTag(Canvas canvas, String tag, float left, float top, float maxRight, int color) {
        if (canvas == null || TextUtils.isEmpty(tag)) {
            return 0f;
        }
        if (pillTextPaint == null) {
            pillTextPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
            pillTextPaint.setTypeface(AndroidUtilities.bold());
            pillBgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
            pillRect = new RectF();
        }
        pillTextPaint.setTextSize(AndroidUtilities.dp(11.5f));
        float padX = AndroidUtilities.dp(6);
        float height = AndroidUtilities.dp(17);
        float available = maxRight - left;
        float ellipsisW = pillTextPaint.measureText("\u2026");
        if (available < 2f * padX + ellipsisW + AndroidUtilities.dp(6)) {
            return 0f;
        }
        CharSequence shown = TextUtils.ellipsize(tag, pillTextPaint, available - 2f * padX, TextUtils.TruncateAt.END);
        if (TextUtils.isEmpty(shown)) {
            return 0f;
        }
        float textW = pillTextPaint.measureText(shown, 0, shown.length());
        float width = Math.min(available, textW + 2f * padX);
        int bgColor = (color & 0x00FFFFFF) | (0x2E << 24);
        pillBgPaint.setColor(bgColor);
        pillRect.set(left, top + AndroidUtilities.dp(1.5f), left + width, top + AndroidUtilities.dp(1.5f) + height);
        float radius = height / 2f;
        canvas.drawRoundRect(pillRect, radius, radius, pillBgPaint);

        pillTextPaint.setColor(color);
        Paint.FontMetrics fm = pillTextPaint.getFontMetrics();
        float baseline = pillRect.centerY() - (fm.ascent + fm.descent) / 2f;
        canvas.drawText(shown, 0, shown.length(), left + padX, baseline, pillTextPaint);
        return width + AndroidUtilities.dp(4);
    }
}
