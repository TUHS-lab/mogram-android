// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.graphics.drawable.Drawable;
import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.UserConfig;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.BackupImageView;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Caches mymoka and iOSTelegram custom emoji documents for settings rows and dialogs.
 */
public final class PackIcons {
    private static final PackIcons INSTANCE = new PackIcons();

    public static PackIcons getInstance() {
        return INSTANCE;
    }

    private final Map<String, TLRPC.Document> altDocs = new HashMap<>();
    private final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
    private TLRPC.TL_messages_stickerSet ownSet;
    private TLRPC.Document ownLogoDoc;
    private TLRPC.Document ownHeartDoc;
    private TLRPC.TL_messages_stickerSet iosSet;
    private int loadedAccount = -1;

    private PackIcons() {
    }

    public static String normalizeEmoji(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\uFE0F", "").trim();
    }

    public void addListener(Runnable r) {
        if (r != null) {
            listeners.addIfAbsent(r);
        }
    }

    public void removeListener(Runnable r) {
        listeners.remove(r);
    }

    private void notifyListeners() {
        AndroidUtilities.runOnUIThread(() -> {
            for (Runnable r : listeners) {
                r.run();
            }
        });
    }

    public void ensure(int account) {
        if (account < 0) {
            account = UserConfig.selectedAccount;
        }
        if (loadedAccount == account && (ownSet != null && iosSet != null)) {
            return;
        }
        final int requested = account;
        if (account != loadedAccount) {
            altDocs.clear();
            iosSet = ownSet = null;
            ownHeartDoc = ownLogoDoc = null;
        }
        loadedAccount = account;
        final MediaDataController mdc = MediaDataController.getInstance(account);

        TLRPC.TL_inputStickerSetShortName ownReq = new TLRPC.TL_inputStickerSetShortName();
        ownReq.short_name = "mymoka";
        mdc.getStickerSet(ownReq, 0, false, set -> {
            if (loadedAccount != requested || set == null || set.documents == null || set.documents.isEmpty()) {
                return;
            }
            ownSet = set;
            ownLogoDoc = set.documents.get(0);
            if (set.documents.size() > 3) {
                ownHeartDoc = set.documents.get(3);
            }
            notifyListeners();
        });

        TLRPC.TL_inputStickerSetShortName iosReq = new TLRPC.TL_inputStickerSetShortName();
        iosReq.short_name = "iOSTelegram";
        mdc.getStickerSet(iosReq, 0, false, set -> {
            if (loadedAccount != requested || set == null || set.documents == null) {
                return;
            }
            iosSet = set;
            Map<Long, TLRPC.Document> byId = new HashMap<>();
            for (TLRPC.Document doc : set.documents) {
                if (doc != null) {
                    byId.put(doc.id, doc);
                    String alt = MessageObject.findAnimatedEmojiEmoticon(doc, null);
                    String norm = normalizeEmoji(alt);
                    if (!TextUtils.isEmpty(norm)) {
                        if (!altDocs.containsKey(norm)) altDocs.put(norm, doc);
                    }
                }
            }
            if (set.packs != null) {
                for (TLRPC.TL_stickerPack pack : set.packs) {
                    String norm = normalizeEmoji(pack.emoticon);
                    if (!TextUtils.isEmpty(norm) && !altDocs.containsKey(norm) && pack.documents != null && !pack.documents.isEmpty()) {
                        TLRPC.Document doc = byId.get(pack.documents.get(0));
                        if (doc != null) {
                            altDocs.put(norm, doc);
                        }
                    }
                }
            }
            notifyListeners();
        });
    }

    public boolean bindOwnHeart(BackupImageView view) {
        if (view == null || ownHeartDoc == null || ownSet == null) {
            return false;
        }
        // A single cycle in settings. Never change playback for a shared chat sticker.
        view.getImageReceiver().setUniqKeyPrefix("mog_settings_");
        view.getImageReceiver().setAutoRepeat(2);
        view.setImage(ImageLocation.getForDocument(ownHeartDoc), "128_128", (Drawable) null, ownSet);
        return true;
    }

    public boolean bindOwnLogo(BackupImageView view) {
        if (view == null || ownLogoDoc == null || ownSet == null) {
            return false;
        }
        // A single cycle in settings. Never change playback for a shared chat sticker.
        view.getImageReceiver().setUniqKeyPrefix("mog_settings_");
        view.getImageReceiver().setAutoRepeat(2);
        view.setImage(ImageLocation.getForDocument(ownLogoDoc), "64_64", (Drawable) null, ownSet);
        return true;
    }

    public boolean bindAlt(BackupImageView view, String altEmoji) {
        if (view == null || TextUtils.isEmpty(altEmoji) || iosSet == null) {
            return false;
        }
        TLRPC.Document doc = altDocs.get(normalizeEmoji(altEmoji));
        if (doc == null) {
            return false;
        }
        // A single cycle in settings. Never change playback for a shared chat sticker.
        view.getImageReceiver().setUniqKeyPrefix("mog_settings_");
        view.getImageReceiver().setAutoRepeat(2);
        view.setImage(ImageLocation.getForDocument(doc), "64_64", (Drawable) null, iosSet);
        return true;
    }
}
