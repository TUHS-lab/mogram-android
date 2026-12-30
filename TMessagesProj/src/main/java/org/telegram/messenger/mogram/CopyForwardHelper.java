// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.Context;
import android.text.TextUtils;
import android.widget.Toast;

import org.telegram.messenger.AccountInstance;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Bypasses protected chat restrictions (chats.bypass_protection) and re-uploads protected
 * or secret messages as fresh copies when forwarding.
 */
public final class CopyForwardHelper {
    private static final long OLD_TEMP_AGE_MS = 3600_000L;

    private static final ThreadLocal<Integer> rawDepth = new ThreadLocal<Integer>() {
        @Override
        protected Integer initialValue() {
            return 0;
        }
    };

    private CopyForwardHelper() {
    }

    public static boolean bypass() {
        Integer depth = rawDepth.get();
        return (depth == null || depth == 0) && MogramSettings.getBool("chats.bypass_protection");
    }

    public static boolean isMessageNoForwards(MessageObject msg) {
        return !bypass() && msg != null && msg.messageOwner != null && msg.messageOwner.noforwards;
    }

    public static void enterRaw() {
        Integer d = rawDepth.get();
        rawDepth.set((d == null ? 0 : d) + 1);
    }

    public static void exitRaw() {
        Integer d = rawDepth.get();
        rawDepth.set(d != null && d > 0 ? d - 1 : 0);
    }

    public static boolean needsCopy(int account, List<MessageObject> messages) {
        if (messages == null || messages.isEmpty()) {
            return false;
        }
        enterRaw();
        try {
            MessagesController mc = MessagesController.getInstance(account);
            for (MessageObject msg : messages) {
                if (msg == null) {
                    continue;
                }
                if (msg.messageOwner != null && (msg.messageOwner.noforwards || msg.messageOwner instanceof TLRPC.TL_message_secret)) {
                    return true;
                }
                if (mc.isPeerNoForwards(msg.getDialogId())) {
                    return true;
                }
                if (msg.isSecretMedia()) {
                    return true;
                }
                if (msg.messageOwner != null && msg.messageOwner.ttl > 0) {
                    return true;
                }
                if (msg.messageOwner != null && msg.messageOwner.media != null && msg.messageOwner.media.ttl_seconds > 0) {
                    return true;
                }
            }
            return false;
        } finally {
            exitRaw();
        }
    }

    public static void copyForward(
            int account,
            ArrayList<MessageObject> sourceMessages,
            long peer,
            boolean hideCaption,
            boolean notify,
            int scheduleDate,
            int scheduleRepeatPeriod,
            MessageObject replyToTopMsg) {
        if (sourceMessages == null || sourceMessages.isEmpty()) {
            return;
        }
        cleanTemp();
        ArrayList<MessageObject> sorted = new ArrayList<>(sourceMessages);
        Collections.sort(sorted, (a, b) -> {
            int cmp = Integer.compare(a.messageOwner.date, b.messageOwner.date);
            return cmp != 0 ? cmp : Integer.compare(a.getId(), b.getId());
        });

        showToast(LocaleController.getString(R.string.MogCopyForwardStarting));
        CopyJob job = new CopyJob(account, sorted, peer, hideCaption, notify, scheduleDate, scheduleRepeatPeriod, replyToTopMsg);
        job.start();
    }

    private static File tempDir() {
        Context ctx = ApplicationLoader.applicationContext;
        File root = ctx != null ? ctx.getCacheDir() : new File(".");
        return new File(root, "mogram_copy");
    }

    private static void cleanTemp() {
        File dir = tempDir();
        File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        long cutoff = System.currentTimeMillis() - OLD_TEMP_AGE_MS;
        for (File f : files) {
            if (f.lastModified() < cutoff) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
    }

    private static String copyToTemp(File src, String preferredName) {
        if (src == null || !src.isFile() || src.length() <= 0) {
            return null;
        }
        File dir = tempDir();
        if (!dir.exists()) {
            dir.mkdirs();
        }
        String clean = TextUtils.isEmpty(preferredName) ? src.getName() : preferredName;
        clean = clean.replace('/', '_').replace('\\', '_');
        if (clean.isEmpty()) {
            clean = "file";
        }
        File dst = new File(dir, UUID.randomUUID().toString().substring(0, 8) + "_" + clean);
        try (FileInputStream in = new FileInputStream(src);
             FileOutputStream out = new FileOutputStream(dst)) {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return dst.getAbsolutePath();
        } catch (Throwable t) {
            FileLog.e(t);
            return null;
        }
    }

    private static void showToast(String text) {
        Context ctx = ApplicationLoader.applicationContext;
        if (ctx != null && !TextUtils.isEmpty(text)) {
            AndroidUtilities.runOnUIThread(() -> Toast.makeText(ctx, text, Toast.LENGTH_SHORT).show());
        }
    }

    private static final class CopyJob implements NotificationCenter.NotificationCenterDelegate {
        final int account;
        final ArrayList<MessageObject> items;
        final long peer;
        final boolean hideCaption;
        final boolean notify;
        final int scheduleDate;
        final int scheduleRepeatPeriod;
        final MessageObject replyToTopMsg;

        int index = 0;
        int sent = 0;
        boolean observing = false;

        CopyJob(int account, ArrayList<MessageObject> items, long peer, boolean hideCaption,
                boolean notify, int scheduleDate, int scheduleRepeatPeriod, MessageObject replyToTopMsg) {
            this.account = account;
            this.items = items;
            this.peer = peer;
            this.hideCaption = hideCaption;
            this.notify = notify;
            this.scheduleDate = scheduleDate;
            this.scheduleRepeatPeriod = scheduleRepeatPeriod;
            this.replyToTopMsg = replyToTopMsg;
        }

        void start() {
            AndroidUtilities.runOnUIThread(this::processNext);
        }

        private void subscribe() {
            if (!observing) {
                observing = true;
                NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.fileLoaded);
                NotificationCenter.getInstance(account).addObserver(this, NotificationCenter.fileLoadFailed);
            }
        }

        private void unsubscribe() {
            if (observing) {
                observing = false;
                NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileLoaded);
                NotificationCenter.getInstance(account).removeObserver(this, NotificationCenter.fileLoadFailed);
            }
        }

        @Override
        public void didReceivedNotification(int id, int account, Object... args) {
            if (id == NotificationCenter.fileLoaded || id == NotificationCenter.fileLoadFailed) {
                processNext();
            }
        }

        private void processNext() {
            while (index < items.size()) {
                MessageObject first = items.get(index);
                ArrayList<MessageObject> batch = new ArrayList<>();
                batch.add(first);
                long groupId = first.getGroupId();
                if (groupId != 0) {
                    for (int i = index + 1; i < items.size(); i++) {
                        if (items.get(i).getGroupId() != groupId) {
                            break;
                        }
                        batch.add(items.get(i));
                    }
                }

                if (!ensureDownloaded(batch)) {
                    subscribe();
                    return;
                }

                sendBatch(batch);
                index += batch.size();
            }
            unsubscribe();
            showToast(LocaleController.formatString(R.string.MogCopyForwardDone, sent));
        }

        private boolean ensureDownloaded(ArrayList<MessageObject> batch) {
            FileLoader fl = FileLoader.getInstance(account);
            for (MessageObject msg : batch) {
                if (isTextOnly(msg) || isStickerMsg(msg)) {
                    continue;
                }
                File f = fl.getPathToMessage(msg.messageOwner);
                if (f != null && f.isFile() && f.length() > 0) {
                    continue;
                }
                TLRPC.Photo photo = msg.getPhoto();
                if (photo != null) {
                    TLRPC.PhotoSize big = FileLoader.getClosestPhotoSizeWithSize(photo.sizes, AndroidUtilities.getPhotoSize());
                    if (big != null) {
                        fl.loadFile(ImageLocation.getForPhoto(big, photo), msg, "jpg", FileLoader.PRIORITY_HIGH, 0);
                        return false;
                    }
                }
                TLRPC.Document doc = msg.getDocument();
                if (doc != null) {
                    fl.loadFile(doc, msg, FileLoader.PRIORITY_HIGH, 0);
                    return false;
                }
            }
            return true;
        }

        private void sendBatch(ArrayList<MessageObject> batch) {
            boolean allMediaForAlbum = batch.size() > 1;
            for (MessageObject msg : batch) {
                if (!(msg.isPhoto() || msg.isVideo())) {
                    allMediaForAlbum = false;
                    break;
                }
                File f = FileLoader.getInstance(account).getPathToMessage(msg.messageOwner);
                if (f == null || !f.isFile() || f.length() <= 0) {
                    allMediaForAlbum = false;
                    break;
                }
            }

            if (allMediaForAlbum) {
                ArrayList<SendMessagesHelper.SendingMediaInfo> infos = new ArrayList<>(batch.size());
                for (MessageObject msg : batch) {
                    File src = FileLoader.getInstance(account).getPathToMessage(msg.messageOwner);
                    String tmp = copyToTemp(src, msg.isVideo() ? "video.mp4" : "photo.jpg");
                    if (tmp == null) {
                        continue;
                    }
                    SendMessagesHelper.SendingMediaInfo info = new SendMessagesHelper.SendingMediaInfo();
                    info.path = tmp;
                    info.isVideo = msg.isVideo();
                    if (!hideCaption && msg.messageOwner != null && !TextUtils.isEmpty(msg.messageOwner.message)) {
                        info.caption = msg.messageOwner.message;
                        if (msg.messageOwner.entities != null && !msg.messageOwner.entities.isEmpty()) {
                            info.entities = new ArrayList<>(msg.messageOwner.entities);
                        }
                    }
                    infos.add(info);
                }
                if (!infos.isEmpty()) {
                    SendMessagesHelper.prepareSendingMedia(
                            AccountInstance.getInstance(account),
                            infos, peer, null, replyToTopMsg, null, null,
                            false, true, null, notify, scheduleDate, scheduleRepeatPeriod,
                            0, false, null, null, 0, false, 0, 0, null);
                    sent += infos.size();
                    return;
                }
            }

            for (MessageObject msg : batch) {
                sendSingle(msg);
            }
        }

        private void sendSingle(MessageObject msg) {
            SendMessagesHelper helper = SendMessagesHelper.getInstance(account);
            String rawText = (msg.messageOwner != null && !TextUtils.isEmpty(msg.messageOwner.message))
                    ? msg.messageOwner.message : null;
            ArrayList<TLRPC.MessageEntity> entities = (msg.messageOwner != null && msg.messageOwner.entities != null && !msg.messageOwner.entities.isEmpty())
                    ? new ArrayList<>(msg.messageOwner.entities) : null;
            String caption = hideCaption ? null : rawText;
            ArrayList<TLRPC.MessageEntity> captionEntities = hideCaption ? null : entities;

            if (isTextOnly(msg)) {
                if (!TextUtils.isEmpty(rawText)) {
                    SendMessagesHelper.SendMessageParams p = SendMessagesHelper.SendMessageParams.of(
                            rawText, peer, null, replyToTopMsg, null, false, entities,
                            null, null, notify, scheduleDate, scheduleRepeatPeriod, null, false);
                    helper.sendMessage(p);
                    sent++;
                }
                return;
            }

            if (isStickerMsg(msg)) {
                TLRPC.Document doc = msg.getDocument();
                if (doc != null) {
                    helper.sendSticker(doc, null, peer, null, replyToTopMsg, null, null, null,
                            notify, scheduleDate, scheduleRepeatPeriod, true, null, null, 0, 0, null);
                    sent++;
                }
                return;
            }

            File src = FileLoader.getInstance(account).getPathToMessage(msg.messageOwner);
            if (src == null || !src.isFile() || src.length() <= 0) {
                if (!TextUtils.isEmpty(rawText)) {
                    SendMessagesHelper.SendMessageParams p = SendMessagesHelper.SendMessageParams.of(
                            rawText, peer, null, replyToTopMsg, null, false, entities,
                            null, null, notify, scheduleDate, scheduleRepeatPeriod, null, false);
                    helper.sendMessage(p);
                    sent++;
                }
                return;
            }

            if (msg.isVoice()) {
                TLRPC.Document origDoc = msg.getDocument();
                String tmp = copyToTemp(src, "voice.ogg");
                if (tmp != null) {
                    TLRPC.TL_document fresh = new TLRPC.TL_document();
                    fresh.id = 0;
                    fresh.date = ConnectionsManager.getInstance(account).getCurrentTime();
                    fresh.size = new File(tmp).length();
                    fresh.mime_type = "audio/ogg";
                    fresh.file_reference = new byte[0];
                    TLRPC.TL_documentAttributeAudio audioAttr = new TLRPC.TL_documentAttributeAudio();
                    audioAttr.voice = true;
                    if (origDoc != null) {
                        for (TLRPC.DocumentAttribute a : origDoc.attributes) {
                            if (a instanceof TLRPC.TL_documentAttributeAudio) {
                                audioAttr.duration = a.duration;
                                audioAttr.waveform = a.waveform;
                                audioAttr.flags = a.flags;
                                break;
                            }
                        }
                    }
                    fresh.attributes.add(audioAttr);
                    SendMessagesHelper.SendMessageParams p = SendMessagesHelper.SendMessageParams.of(
                            fresh, null, tmp, peer, null, replyToTopMsg, caption, captionEntities,
                            null, null, notify, scheduleDate, scheduleRepeatPeriod, 0, null, null, false);
                    helper.sendMessage(p);
                    sent++;
                }
                return;
            }

            if (msg.isPhoto() || msg.isVideo() || msg.isGif()) {
                String defName = msg.isPhoto() ? "photo.jpg" : (msg.isGif() ? "animation.mp4" : "video.mp4");
                String tmp = copyToTemp(src, defName);
                if (tmp != null) {
                    SendMessagesHelper.SendingMediaInfo info = new SendMessagesHelper.SendingMediaInfo();
                    info.path = tmp;
                    info.isVideo = msg.isVideo() || msg.isGif();
                    info.caption = caption;
                    info.entities = captionEntities;
                    ArrayList<SendMessagesHelper.SendingMediaInfo> one = new ArrayList<>(1);
                    one.add(info);
                    SendMessagesHelper.prepareSendingMedia(
                            AccountInstance.getInstance(account),
                            one, peer, null, replyToTopMsg, null, null,
                            false, false, null, notify, scheduleDate, scheduleRepeatPeriod,
                            0, false, null, null, 0, false, 0, 0, null);
                    sent++;
                }
                return;
            }

            String filename = msg.getDocumentName();
            String tmp = copyToTemp(src, filename);
            if (tmp != null) {
                ArrayList<String> paths = new ArrayList<>(1);
                paths.add(tmp);
                SendMessagesHelper.prepareSendingDocuments(
                        AccountInstance.getInstance(account),
                        paths, paths, null, caption, captionEntities, null, peer,
                        null, replyToTopMsg, null, null, null, notify,
                        scheduleDate, scheduleRepeatPeriod, null, null, 0, false, 0, 0, null);
                sent++;
            }
        }

        private static boolean isTextOnly(MessageObject msg) {
            if (msg == null || msg.messageOwner == null || msg.messageOwner.media == null) {
                return true;
            }
            TLRPC.MessageMedia media = msg.messageOwner.media;
            return media instanceof TLRPC.TL_messageMediaEmpty
                    || media instanceof TLRPC.TL_messageMediaWebPage
                    || (msg.getPhoto() == null && msg.getDocument() == null);
        }

        private static boolean isStickerMsg(MessageObject msg) {
            return msg != null && (msg.isSticker() || msg.isAnimatedSticker() || msg.isVideoSticker());
        }
    }
}
