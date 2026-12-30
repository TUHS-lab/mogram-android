// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.MessagesStorage;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.NativeByteBuffer;
import org.telegram.tgnet.TLRPC;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Per-account SQLite storage for deleted messages and edit revisions.
 * Matches Desktop mogram_history_store.cpp semantics.
 */
public final class MogHistoryDatabase extends SQLiteOpenHelper {
    public static final int KIND_DELETED = 1;
    public static final int KIND_EDITED = 2;

    private static final int SCHEMA_VERSION = 1;
    private static final ConcurrentHashMap<Integer, MogHistoryDatabase> INSTANCES = new ConcurrentHashMap<>();
    private static final ExecutorService IO_EXEC = Executors.newSingleThreadExecutor();

    public static final class Snapshot {
        public long dialogId;
        public int msgId;
        public int kind;
        public int rev;
        public int msgDate;
        public int eventDate;
        public long fromId;
        public String text = "";
        public String mediaDesc = "";
        public int replyTo;
    }

    private final int account;
    private final Set<String> editedKeysCache = Collections.synchronizedSet(new HashSet<>());
    private volatile boolean cacheWarmed = false;
    private int writeCounter = 0;

    private MogHistoryDatabase(Context ctx, int account) {
        super(ctx, "mogram_history_" + account + ".db", null, SCHEMA_VERSION);
        this.account = account;
        warmCacheAsync();
    }

    public static MogHistoryDatabase getInstance(int account) {
        return INSTANCES.computeIfAbsent(account,
            a -> new MogHistoryDatabase(ApplicationLoader.applicationContext, a));
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS history_msg ("
            + "dialog_id INTEGER NOT NULL,"
            + "msg_id INTEGER NOT NULL,"
            + "kind INTEGER NOT NULL,"
            + "rev INTEGER NOT NULL DEFAULT 0,"
            + "msg_date INTEGER NOT NULL DEFAULT 0,"
            + "event_date INTEGER NOT NULL DEFAULT 0,"
            + "from_id INTEGER NOT NULL DEFAULT 0,"
            + "text TEXT,"
            + "media_desc TEXT,"
            + "reply_to INTEGER NOT NULL DEFAULT 0,"
            + "PRIMARY KEY (dialog_id, kind, msg_id, rev)"
            + ")");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_time ON history_msg(kind, event_date DESC, msg_id DESC)");
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_dialog ON history_msg(dialog_id, kind, event_date DESC)");
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
    }

    public static boolean shouldSaveDeleted() {
        return MogramSettings.getBool("history.save_deleted");
    }

    public static boolean shouldSaveEdited() {
        return MogramSettings.getBool("history.save_edited");
    }

    public static boolean shouldShowGhost(int chatMode, boolean sent, MessageObject obj) {
        return shouldSaveDeleted() && MogramSettings.getBool("history.show_ghosts")
                && chatMode == 0 && !sent && obj != null && !obj.isSending()
                && canKeepDeleted(obj.currentAccount, obj.getDialogId(), obj.messageOwner);
    }

    public static boolean shouldDimDeleted() {
        return MogramSettings.get("history.dim_deleted", true);
    }

    private boolean isBotDialogIfFiltered(long dialogId) {
        if (MogramSettings.getBool("history.save_for_bots")) {
            return false;
        }
        if (dialogId > 0) {
            TLRPC.User u = MessagesController.getInstance(account).getUser(dialogId);
            return u != null && u.bot;
        }
        return false;
    }

    private static boolean canKeepDeleted(int account, long dialogId, TLRPC.Message msg) {
        if (msg == null || msg.id <= 0 || dialogId == 0 || DialogObject.isEncryptedDialog(dialogId)
                || msg.action != null && !(msg.action instanceof TLRPC.TL_messageActionEmpty)
                || msg.noforwards || msg.ttl_period != 0 || MessageObject.isEphemeral(msg)
                || MessageObject.isSecretMedia(msg)
                || MessageObject.getMedia(msg) instanceof TLRPC.TL_messageMediaPaidMedia) {
            return false;
        }
        MessagesController controller = MessagesController.getInstance(account);
        if (controller.isPeerNoForwards(dialogId)) {
            return false;
        }
        if (MogramSettings.getBool("history.save_for_bots")) {
            return true;
        }
        TLRPC.User peer = dialogId > 0 ? controller.getUser(dialogId) : null;
        TLRPC.User sender = msg.from_id instanceof TLRPC.TL_peerUser ? controller.getUser(msg.from_id.user_id) : null;
        return (peer == null || !peer.bot) && (sender == null || !sender.bot);
    }

    public void recordDeleted(long dialogId, TLRPC.Message msg) {
        if (!shouldSaveDeleted() || !canKeepDeleted(account, dialogId, msg)) {
            return;
        }
        Snapshot s = toSnapshot(dialogId, msg, KIND_DELETED, 0);
        if (TextUtils.isEmpty(s.text) && TextUtils.isEmpty(s.mediaDesc)) {
            return;
        }
        final java.io.File source = (MessageObject.isVoiceMessage(msg) || MessageObject.isRoundVideoMessage(msg))
                && MogramSettings.getBool("history.save_files")
                ? org.telegram.messenger.FileLoader.getInstance(account).getPathToMessage(msg) : null;
        IO_EXEC.execute(() -> {
            insertSnapshotSync(s, false);
            saveFile(s, source);
        });
    }

    private static java.io.File mediaDir() {
        return new java.io.File(org.telegram.messenger.ApplicationLoader.applicationContext.getFilesDir(), "mogram_history_media");
    }

    private String filePrefix(long dialogId, int msgId) {
        return account + "_" + dialogId + "_" + msgId + ".";
    }

    /** Копируется только то, что уже скачано: лишних загрузок нет. */
    private void saveFile(Snapshot s, java.io.File source) {
        int limit = MogramSettings.getInt("history.save_files_mb");
        if (source == null || !source.isFile() || limit > 0 && source.length() > limit * 1024L * 1024L) {
            return;
        }
        java.io.File dir = mediaDir();
        if (!dir.isDirectory() && !dir.mkdirs()) {
            return;
        }
        String name = source.getName();
        String extension = name.substring(name.lastIndexOf('.') + 1);
        try {
            org.telegram.messenger.AndroidUtilities.copyFile(source, new java.io.File(dir, filePrefix(s.dialogId, s.msgId) + extension));
        } catch (java.io.IOException e) {
            FileLog.e(e);
        }
    }

    /** Сохранённый файл удалённого сообщения или null. */
    public java.io.File savedFile(Snapshot s) {
        java.io.File[] files = mediaDir().listFiles();
        if (files != null && s.kind == KIND_DELETED) {
            for (java.io.File file : files) {
                if (file.getName().startsWith(filePrefix(s.dialogId, s.msgId))) {
                    return file;
                }
            }
        }
        return null;
    }

    /** Убирает файлы, чьих записей в истории больше нет. */
    private void sweepFiles(SQLiteDatabase db) {
        java.io.File[] files = mediaDir().listFiles();
        if (files == null) {
            return;
        }
        for (java.io.File file : files) {
            String[] parts = file.getName().split("[_.]");
            if (parts.length < 4 || !parts[0].equals(String.valueOf(account))) {
                continue;
            }
            if (android.database.DatabaseUtils.queryNumEntries(db, "history_msg", "dialog_id = ? AND msg_id = ? AND kind = ?",
                    new String[]{parts[1], parts[2], String.valueOf(KIND_DELETED)}) == 0) {
                file.delete();
            }
        }
    }

    /**
     * Must run inside storageQueue BEFORE putMessages overwrites messages_v2!
     */
    public void recordPreEditFromStorage(MessagesStorage storage, long dialogId, ArrayList<MessageObject> editedList) {
        if (!shouldSaveEdited() || storage == null || editedList == null || editedList.isEmpty()) {
            return;
        }
        if (isBotDialogIfFiltered(dialogId)) {
            return;
        }
        for (int i = 0; i < editedList.size(); i++) {
            MessageObject newObj = editedList.get(i);
            if (newObj == null || newObj.messageOwner == null || newObj.getId() <= 0) {
                continue;
            }
            TLRPC.Message oldMsg = readMessageSync(storage, dialogId, newObj.getId());
            if (oldMsg == null) {
                continue;
            }
            String oldText = safe(oldMsg.message);
            String newText = safe(newObj.messageOwner.message);
            String oldMedia = describeMedia(oldMsg);
            String newMedia = describeMedia(newObj.messageOwner);
            if (oldText.equals(newText) && oldMedia.equals(newMedia)) {
                continue;
            }
            Snapshot s = toSnapshot(dialogId, oldMsg, KIND_EDITED, -1);
            if (TextUtils.isEmpty(s.text) && TextUtils.isEmpty(s.mediaDesc)) {
                continue;
            }
            insertSnapshotSync(s, true);
            editedKeysCache.add(dialogId + ":" + s.msgId);
        }
    }

    private TLRPC.Message readMessageSync(MessagesStorage storage, long dialogId, int mid) {
        org.telegram.SQLite.SQLiteCursor cursor = null;
        try {
            cursor = storage.getDatabase().queryFinalized(
                "SELECT data FROM messages_v2 WHERE uid = " + dialogId + " AND mid = " + mid
            );
            if (cursor.next()) {
                NativeByteBuffer data = cursor.byteBufferValue(0);
                if (data != null) {
                    TLRPC.Message msg = TLRPC.Message.TLdeserialize(data, data.readInt32(false), false);
                    if (msg != null) {
                        msg.readAttachPath(data, org.telegram.messenger.UserConfig.getInstance(account).getClientUserId());
                    }
                    data.reuse();
                    return msg;
                }
            }
        } catch (Throwable e) {
            FileLog.e(e);
        } finally {
            if (cursor != null) {
                cursor.dispose();
            }
        }
        return null;
    }

    public boolean hasRevisions(long dialogId, int msgId) {
        String k = dialogId + ":" + msgId;
        if (editedKeysCache.contains(k)) {
            return true;
        }
        if (cacheWarmed) {
            return false;
        }
        warmCacheAsync();
        return false;
    }

    public void warmCacheAsync() {
        if (cacheWarmed) {
            return;
        }
        IO_EXEC.execute(() -> {
            if (cacheWarmed) {
                return;
            }
            try (Cursor c = getReadableDatabase().rawQuery(
                    "SELECT DISTINCT dialog_id, msg_id FROM history_msg WHERE kind = ?",
                    new String[]{String.valueOf(KIND_EDITED)})) {
                while (c.moveToNext()) {
                    editedKeysCache.add(c.getLong(0) + ":" + c.getInt(1));
                }
                cacheWarmed = true;
            } catch (Throwable e) {
                FileLog.e(e);
            }
        });
    }

    public void loadRevisions(long dialogId, int msgId, Utilities.Callback<List<Snapshot>> cb) {
        IO_EXEC.execute(() -> {
            List<Snapshot> out = new ArrayList<>();
            try (Cursor c = getReadableDatabase().rawQuery(
                    "SELECT dialog_id, msg_id, kind, rev, msg_date, event_date, from_id, text, media_desc, reply_to "
                        + "FROM history_msg WHERE dialog_id = ? AND msg_id = ? AND kind = ? ORDER BY rev ASC",
                    new String[]{String.valueOf(dialogId), String.valueOf(msgId), String.valueOf(KIND_EDITED)})) {
                while (c.moveToNext()) {
                    out.add(fromCursor(c));
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
            AndroidUtilities.runOnUIThread(() -> cb.run(out));
        });
    }

    public void loadByKind(int kind, long dialogId, String query, int limit, int offset, Utilities.Callback<List<Snapshot>> cb) {
        IO_EXEC.execute(() -> {
            List<Snapshot> out = new ArrayList<>();
            StringBuilder sql = new StringBuilder(
                "SELECT dialog_id, msg_id, kind, rev, msg_date, event_date, from_id, text, media_desc, reply_to FROM history_msg WHERE kind = ?"
            );
            List<String> args = new ArrayList<>();
            args.add(String.valueOf(kind));
            if (dialogId != 0) {
                sql.append(" AND dialog_id = ?");
                args.add(String.valueOf(dialogId));
            }
            if (!TextUtils.isEmpty(query)) {
                sql.append(" AND (text LIKE ? OR media_desc LIKE ?)");
                String like = "%" + query + "%";
                args.add(like);
                args.add(like);
            }
            sql.append(" ORDER BY event_date DESC, msg_id DESC LIMIT ? OFFSET ?");
            args.add(String.valueOf(limit));
            args.add(String.valueOf(offset));

            try (Cursor c = getReadableDatabase().rawQuery(sql.toString(), args.toArray(new String[0]))) {
                while (c.moveToNext()) {
                    out.add(fromCursor(c));
                }
            } catch (Throwable e) {
                FileLog.e(e);
            }
            AndroidUtilities.runOnUIThread(() -> cb.run(out));
        });
    }

    public void deleteSnapshot(Snapshot s, Runnable onDone) {
        if (s == null) {
            return;
        }
        IO_EXEC.execute(() -> {
            try {
                getWritableDatabase().delete(
                    "history_msg",
                    "dialog_id = ? AND kind = ? AND msg_id = ? AND rev = ?",
                    new String[]{
                        String.valueOf(s.dialogId),
                        String.valueOf(s.kind),
                        String.valueOf(s.msgId),
                        String.valueOf(s.rev)
                    }
                );
                sweepFiles(getWritableDatabase());
            } catch (Throwable e) {
                FileLog.e(e);
            }
            if (onDone != null) {
                AndroidUtilities.runOnUIThread(onDone);
            }
        });
    }

    public void clearAll(Runnable onDone) {
        IO_EXEC.execute(() -> {
            try {
                getWritableDatabase().delete("history_msg", null, null);
                editedKeysCache.clear();
                sweepFiles(getWritableDatabase());
            } catch (Throwable e) {
                FileLog.e(e);
            }
            if (onDone != null) {
                AndroidUtilities.runOnUIThread(onDone);
            }
        });
    }

    private synchronized void insertSnapshotSync(Snapshot s, boolean autoNextRev) {
        try {
            SQLiteDatabase db = getWritableDatabase();
            int rev = s.rev;
            if (autoNextRev) {
                try (Cursor c = db.rawQuery(
                        "SELECT COALESCE(MAX(rev), 0) + 1 FROM history_msg WHERE dialog_id = ? AND kind = ? AND msg_id = ?",
                        new String[]{String.valueOf(s.dialogId), String.valueOf(s.kind), String.valueOf(s.msgId)})) {
                    if (c.moveToFirst()) {
                        rev = c.getInt(0);
                    }
                }
            }
            ContentValues cv = new ContentValues();
            cv.put("dialog_id", s.dialogId);
            cv.put("msg_id", s.msgId);
            cv.put("kind", s.kind);
            cv.put("rev", rev);
            cv.put("msg_date", s.msgDate);
            cv.put("event_date", s.eventDate);
            cv.put("from_id", s.fromId);
            cv.put("text", s.text);
            cv.put("media_desc", s.mediaDesc);
            cv.put("reply_to", s.replyTo);
            db.insertWithOnConflict("history_msg", null, cv, SQLiteDatabase.CONFLICT_IGNORE);
            writeCounter++;
            if (writeCounter >= 100) {
                writeCounter = 0;
                pruneInternal(db);
            }
        } catch (Throwable e) {
            FileLog.e(e);
        }
    }

    private void pruneInternal(SQLiteDatabase db) {
        int days = MogramSettings.getInt("history.keep_days");
        if (days > 0) {
            long cutoff = (System.currentTimeMillis() / 1000L) - (long) days * 86400L;
            db.delete("history_msg", "event_date < ?", new String[]{String.valueOf(cutoff)});
        }
        int perChat = MogramSettings.getInt("history.keep_per_chat");
        if (perChat > 0) {
            db.execSQL("DELETE FROM history_msg WHERE rowid IN (SELECT rowid FROM ("
                    + "SELECT h.rowid AS rowid FROM history_msg h WHERE (SELECT COUNT(*) FROM history_msg n "
                    + "WHERE n.dialog_id = h.dialog_id AND n.rowid > h.rowid) >= " + perChat + "))");
        }
        int megabytes = MogramSettings.getInt("history.keep_mb");
        if (megabytes > 0) {
            long limit = megabytes * 1024L * 1024L;
            // Страницы файла не сжимаются без VACUUM, поэтому считаем занятые.
            long size;
            while ((size = usedBytes(db)) > limit) {
                long before = android.database.DatabaseUtils.queryNumEntries(db, "history_msg");
                if (before == 0) {
                    break;
                }
                db.execSQL("DELETE FROM history_msg WHERE rowid IN (SELECT rowid FROM history_msg "
                        + "ORDER BY rowid LIMIT " + Math.max(1, before / 10) + ")");
            }
        }
        sweepFiles(db);
    }

    private static long usedBytes(SQLiteDatabase db) {
        long pages = android.database.DatabaseUtils.longForQuery(db, "PRAGMA page_count", null);
        long free = android.database.DatabaseUtils.longForQuery(db, "PRAGMA freelist_count", null);
        return (pages - free) * db.getPageSize();
    }

    private static Snapshot toSnapshot(long dialogId, TLRPC.Message msg, int kind, int rev) {
        Snapshot s = new Snapshot();
        s.dialogId = dialogId;
        s.msgId = msg.id;
        s.kind = kind;
        s.rev = rev;
        s.msgDate = msg.date;
        s.eventDate = (int) (System.currentTimeMillis() / 1000L);
        if (msg.from_id != null) {
            s.fromId = org.telegram.messenger.MessageObject.getPeerId(msg.from_id);
        } else if (dialogId > 0) {
            s.fromId = dialogId;
        }
        s.text = safe(msg.message);
        s.mediaDesc = describeMedia(msg);
        if (msg.reply_to != null) {
            s.replyTo = msg.reply_to.reply_to_msg_id;
        }
        return s;
    }

    private static Snapshot fromCursor(Cursor c) {
        Snapshot s = new Snapshot();
        s.dialogId = c.getLong(0);
        s.msgId = c.getInt(1);
        s.kind = c.getInt(2);
        s.rev = c.getInt(3);
        s.msgDate = c.getInt(4);
        s.eventDate = c.getInt(5);
        s.fromId = c.getLong(6);
        s.text = safe(c.getString(7));
        s.mediaDesc = safe(c.getString(8));
        s.replyTo = c.getInt(9);
        return s;
    }

    public static String describeMedia(TLRPC.Message msg) {
        if (msg == null || msg.media == null || msg.media instanceof TLRPC.TL_messageMediaEmpty) {
            return "";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaPhoto) {
            return "[Photo]";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaDocument && msg.media.document != null) {
            TLRPC.Document doc = msg.media.document;
            String name = FileLoader.getDocumentFileName(doc);
            if (!TextUtils.isEmpty(name)) {
                return "[" + name + "]";
            }
            if (!TextUtils.isEmpty(doc.mime_type)) {
                return "[" + doc.mime_type + "]";
            }
            return "[Media]";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaGeo) {
            return "[Location]";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaContact) {
            return "[Contact]";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaPoll) {
            return "[Poll]";
        }
        if (msg.media instanceof TLRPC.TL_messageMediaWebPage && msg.media.webpage != null) {
            return !TextUtils.isEmpty(msg.media.webpage.url) ? "[" + msg.media.webpage.url + "]" : "[WebPage]";
        }
        return "[Media]";
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }
}
