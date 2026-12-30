// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.text.TextUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.NotificationsController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.Utilities;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.BulletinFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Runtime execution of dot-prefixed quick commands (.mute, .ban, .del, .calc, .cr, .tr, .id, etc.).
 */
public final class QuickCommands {
    private static final Pattern LANG_RE = Pattern.compile("^[a-z]{2,3}(-[a-z]{2,4})?$");

    private QuickCommands() {
    }

    /**
     * Evaluates a potential quick command. Returns:
     * - null if not handled (normal message send proceeds)
     * - "" if consumed locally (message input should be cleared, nothing sent)
     * - non-empty String if command produced replacement text to send instead
     */
    public static String tryHandle(
            int currentAccount,
            ChatActivity fragment,
            long dialogId,
            long topicId,
            CharSequence rawMessage,
            MessageObject replyingMessage,
            MessageObject threadMessage) {
        if (!MogramSettings.getBool("commands.enabled") || TextUtils.isEmpty(rawMessage)) {
            return null;
        }
        String rawText = rawMessage.toString();
        QuickCommandsParser.ParsedCommand cmd = QuickCommandsParser.parse(
                rawText, MogramSettings.getString("commands.aliases"));
        if (cmd == null) {
            return null;
        }

        switch (cmd.command) {
            case "calc": {
                Double val = InlineEvaluator.evaluateCalc(cmd.arg);
                if (val == null || TextUtils.isEmpty(cmd.arg)) {
                    toast(fragment, R.string.MogCmdCalcFailed);
                    return "";
                }
                return cmd.arg + " = " + InlineEvaluator.formatNumber(val);
            }
            case "cr": {
                InlineEvaluator.Conversion conv = InlineEvaluator.convertCurrencyCommand(
                        cmd.arg, CurrencyRatesCache.getRates());
                if (conv != null && conv.needsRates) {
                    CurrencyRatesCache.refresh(true, null);
                    toast(fragment, R.string.MogCmdRatesLoading);
                    return "";
                }
                if (conv == null) {
                    toast(fragment, R.string.MogCmdCrInvalid);
                    return "";
                }
                return conv.text;
            }
            case "help": {
                showHelpDialog(fragment);
                return "";
            }
            case "archive":
            case "unarchive": {
                int folderId = "archive".equals(cmd.command) ? 1 : 0;
                MessagesController.getInstance(currentAccount).addDialogToFolder(dialogId, folderId, 0, 0);
                toast(fragment, "archive".equals(cmd.command) ? R.string.MogCmdArchived : R.string.MogCmdUnarchived);
                return "";
            }
            case "tag": {
                MogNotesStore.setTag(dialogId, cmd.arg);
                toast(fragment, TextUtils.isEmpty(cmd.arg) ? R.string.MogTagCleared : R.string.MogTagSaved);
                return "";
            }
            case "note": {
                MogNotesStore.setNote(dialogId, cmd.arg);
                toast(fragment, TextUtils.isEmpty(cmd.arg) ? R.string.MogNoteCleared : R.string.MogNoteSaved);
                return "";
            }
            case "snip": {
                handleSnip(fragment, cmd.arg);
                return "";
            }
            case "id": {
                handleId(currentAccount, fragment, dialogId, replyingMessage);
                return "";
            }
            case "save": {
                if (replyingMessage == null) {
                    toast(fragment, R.string.MogCmdNeedReply);
                    return "";
                }
                long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
                ArrayList<MessageObject> list = new ArrayList<>();
                list.add(replyingMessage);
                SendMessagesHelper.getInstance(currentAccount).sendMessage(
                        list, selfId, true, false, true, 0, null, -1, 0);
                toast(fragment, R.string.MogCmdSaved);
                return "";
            }
            case "pin":
            case "unpin": {
                handlePin(currentAccount, fragment, dialogId, replyingMessage, "unpin".equals(cmd.command));
                return "";
            }
            case "del": {
                handleDelete(currentAccount, fragment, dialogId, (int) topicId, cmd, replyingMessage);
                return "";
            }
            case "mute":
            case "unmute": {
                handleMute(currentAccount, fragment, dialogId, topicId, cmd, replyingMessage, "mute".equals(cmd.command));
                return "";
            }
            case "ban":
            case "unban":
            case "kick": {
                handleModeration(currentAccount, fragment, dialogId, cmd.command, replyingMessage);
                return "";
            }
            case "dl": {
                handleDownload(currentAccount, fragment, replyingMessage);
                return "";
            }
            case "tr": {
                handleTranslate(currentAccount, fragment, dialogId, cmd.arg, replyingMessage, threadMessage);
                return "";
            }
            default:
                return null;
        }
    }

    private static void handleSnip(ChatActivity fragment, String arg) {
        if (TextUtils.isEmpty(arg) || "list".equalsIgnoreCase(arg)) {
            java.util.List<String> names = SnippetsStore.names();
            if (names.isEmpty()) {
                toast(fragment, R.string.MogCmdSnipEmpty);
            } else {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < names.size(); i++) {
                    if (i > 0) sb.append(", ");
                    sb.append(';').append(names.get(i));
                }
                toastText(fragment, LocaleController.getString(R.string.MogSnippetsListHeader) + ": " + sb);
            }
            return;
        }
        String[] parts = arg.split("\\s+", 2);
        String first = parts[0];
        String rest = parts.length > 1 ? parts[1].trim() : "";
        if ("del".equalsIgnoreCase(first)) {
            toast(fragment, SnippetsStore.remove(rest) ? R.string.MogCmdSnipDeleted : R.string.MogCmdSnipNotFound);
            return;
        }
        if (!SnippetsStore.isValidName(first)) {
            toast(fragment, R.string.MogSnippetBadName);
            return;
        }
        if (TextUtils.isEmpty(rest)) {
            String existing = SnippetsStore.get(first);
            toastText(fragment, TextUtils.isEmpty(existing)
                    ? LocaleController.getString(R.string.MogCmdSnipNotFound)
                    : existing);
            return;
        }
        SnippetsStore.set(first, rest);
        toastText(fragment, LocaleController.getString(R.string.MogCmdSnipSavedPrefix) + first.toLowerCase(Locale.ROOT));
    }

    private static void handleId(int currentAccount, ChatActivity fragment, long dialogId, MessageObject replied) {
        MessagesController mc = MessagesController.getInstance(currentAccount);
        long authorId = replied != null ? replied.getFromChatId() : (dialogId > 0 ? dialogId : 0);
        TLRPC.User authorUser = authorId > 0 ? mc.getUser(authorId) : null;
        StringBuilder sb = new StringBuilder();
        sb.append("Author ID: ").append(authorId != 0 ? authorId : "unknown");
        if (authorUser != null && !TextUtils.isEmpty(authorUser.username)) {
            sb.append("\n@").append(authorUser.username);
        }
        sb.append("\nChat ID: ").append(dialogId);
        if (replied != null) {
            sb.append("\nMessage ID: ").append(replied.getId());
            if (dialogId < 0) {
                TLRPC.Chat chat = mc.getChat(-dialogId);
                if (chat != null && ChatObject.isChannel(chat)) {
                    String link = !TextUtils.isEmpty(chat.username)
                            ? ("https://t.me/" + chat.username + "/" + replied.getId())
                            : ("https://t.me/c/" + chat.id + "/" + replied.getId());
                    sb.append("\n").append(link);
                }
            }
        }
        String text = sb.toString();
        AndroidUtilities.addToClipboard(text);
        toastText(fragment, text);
    }

    private static void handlePin(int currentAccount, ChatActivity fragment, long dialogId, MessageObject replied, boolean unpin) {
        if (replied == null) {
            toast(fragment, R.string.MogCmdNeedReply);
            return;
        }
        MessagesController mc = MessagesController.getInstance(currentAccount);
        TLRPC.Chat chat = dialogId < 0 ? mc.getChat(-dialogId) : null;
        TLRPC.User user = dialogId > 0 ? mc.getUser(dialogId) : null;
        if (chat != null && !ChatObject.canPinMessages(chat)) {
            toast(fragment, R.string.MogCmdNoRights);
            return;
        }
        mc.pinMessage(chat, user, replied.getId(), unpin, false, false);
        toast(fragment, unpin ? R.string.MogCmdUnpinned : R.string.MogCmdPinned);
    }

    private static void handleDelete(
            int currentAccount,
            ChatActivity fragment,
            long dialogId,
            int topicId,
            QuickCommandsParser.ParsedCommand cmd,
            MessageObject replied) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        MessagesController mc = MessagesController.getInstance(currentAccount);
        TLRPC.Chat chat = dialogId < 0 ? mc.getChat(-dialogId) : null;
        long targetUserId = replied != null ? replied.getFromChatId() : 0;

        if (cmd.isAll && replied != null && chat != null && ChatObject.isChannel(chat) && ChatObject.canUserDoAction(chat, ChatObject.ACTION_DELETE_MESSAGES)) {
            TLRPC.User byUser = targetUserId > 0 ? mc.getUser(targetUserId) : null;
            TLRPC.Chat byChat = targetUserId < 0 ? mc.getChat(-targetUserId) : null;
            if (byUser != null || byChat != null) {
                AlertDialog.Builder b = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
                b.setTitle(LocaleController.getString(R.string.Delete));
                b.setMessage(LocaleController.getString(R.string.MogCmdDelAllConfirm));
                b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
                b.setPositiveButton(LocaleController.getString(R.string.Delete), (d, w) ->
                        mc.deleteUserChannelHistory(chat, byUser, byChat, 0));
                fragment.showDialog(b.create());
                return;
            }
        }

        ArrayList<Integer> ids = new ArrayList<>();
        ArrayList<Long> randoms = new ArrayList<>();
        boolean inSchedule = fragment.isInScheduleMode();
        if (replied != null && !cmd.hasNumber && !cmd.isAll) {
            if (replied.canDeleteMessage(inSchedule, chat)) {
                ids.add(replied.getId());
                if (replied.messageOwner != null && replied.messageOwner.random_id != 0) {
                    randoms.add(replied.messageOwner.random_id);
                }
            }
        } else {
            int limit = cmd.isAll ? 200 : Math.max(1, Math.min(cmd.hasNumber ? cmd.numberValue : 1, 100));
            long selfId = UserConfig.getInstance(currentAccount).getClientUserId();
            ArrayList<MessageObject> list = fragment.messages;
            if (list != null) {
                // messages list is newest-first in ChatActivity, scan both directions cleanly by date/id order
                ArrayList<MessageObject> copy = new ArrayList<>(list);
                Collections.sort(copy, (a, b) -> Integer.compare(b.getId(), a.getId()));
                for (MessageObject msg : copy) {
                    if (ids.size() >= limit) {
                        break;
                    }
                    if (msg == null || msg.messageOwner == null || msg.getId() <= 0) {
                        continue;
                    }
                    boolean matchAuthor = targetUserId != 0
                            ? msg.getFromChatId() == targetUserId
                            : (msg.isOutOwner() || msg.getFromChatId() == selfId);
                    if (matchAuthor && msg.canDeleteMessage(inSchedule, chat)) {
                        ids.add(msg.getId());
                        randoms.add(msg.messageOwner.random_id);
                    }
                }
            }
        }

        if (ids.isEmpty()) {
            toast(fragment, R.string.MogCmdNothingToDelete);
            return;
        }
        AlertDialog.Builder confirm = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        confirm.setTitle(LocaleController.getString(R.string.Delete));
        confirm.setMessage(LocaleController.formatString("MogCmdDelCountConfirm", R.string.MogCmdDelCountConfirm, ids.size()));
        confirm.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        confirm.setPositiveButton(LocaleController.getString(R.string.Delete), (d, w) ->
                mc.deleteMessages(ids, randoms, null, dialogId, topicId, true, fragment.getChatMode()));
        fragment.showDialog(confirm.create());
    }

    private static void handleMute(
            int currentAccount,
            ChatActivity fragment,
            long dialogId,
            long topicId,
            QuickCommandsParser.ParsedCommand cmd,
            MessageObject replied,
            boolean isMute) {
        MessagesController mc = MessagesController.getInstance(currentAccount);
        TLRPC.Chat chat = dialogId < 0 ? mc.getChat(-dialogId) : null;
        TLRPC.User target = null;
        if (replied != null && replied.getFromChatId() > 0 && replied.getFromChatId() != UserConfig.getInstance(currentAccount).getClientUserId()) {
            target = mc.getUser(replied.getFromChatId());
        }
        if (target != null && chat != null && chat.megagroup && ChatObject.canBlockUsers(chat)) {
            TLRPC.TL_chatBannedRights rights = new TLRPC.TL_chatBannedRights();
            if (isMute) {
                rights.send_messages = true;
                rights.send_media = true;
                rights.send_stickers = true;
                rights.send_gifs = true;
                rights.send_games = true;
                rights.send_inline = true;
                rights.embed_links = true;
                rights.send_polls = true;
                rights.send_photos = true;
                rights.send_videos = true;
                rights.send_roundvideos = true;
                rights.send_audios = true;
                rights.send_voices = true;
                rights.send_docs = true;
                rights.send_plain = true;
                rights.until_date = cmd.durationSeconds > 0
                        ? ConnectionsManager.getInstance(currentAccount).getCurrentTime() + cmd.durationSeconds
                        : 0;
            }
            TLRPC.User finalTarget = target;
            mc.setParticipantBannedRole(chat.id, finalTarget, null, rights, true, fragment, () ->
                    toast(fragment, isMute ? R.string.MogCmdUserMuted : R.string.MogCmdUserUnmuted));
            return;
        }
        NotificationsController nc = NotificationsController.getInstance(currentAccount);
        if (!isMute) {
            nc.setDialogNotificationsSettings(dialogId, topicId, NotificationsController.SETTING_MUTE_UNMUTE);
            toast(fragment, R.string.MogCmdChatUnmuted);
        } else if (cmd.durationSeconds > 0) {
            nc.muteUntil(dialogId, topicId, cmd.durationSeconds);
            toast(fragment, R.string.MogCmdChatMuted);
        } else {
            nc.setDialogNotificationsSettings(dialogId, topicId, NotificationsController.SETTING_MUTE_FOREVER);
            toast(fragment, R.string.MogCmdChatMuted);
        }
    }

    private static void handleModeration(
            int currentAccount,
            ChatActivity fragment,
            long dialogId,
            String command,
            MessageObject replied) {
        MessagesController mc = MessagesController.getInstance(currentAccount);
        TLRPC.Chat chat = dialogId < 0 ? mc.getChat(-dialogId) : null;
        TLRPC.User target = null;
        if (replied != null && replied.getFromChatId() > 0 && replied.getFromChatId() != UserConfig.getInstance(currentAccount).getClientUserId()) {
            target = mc.getUser(replied.getFromChatId());
        }
        if (target != null && chat != null) {
            if (!ChatObject.canBlockUsers(chat)) {
                toast(fragment, R.string.MogCmdNoRights);
                return;
            }
            if (ChatObject.isChannel(chat)) {
                TLRPC.TL_chatBannedRights rights = new TLRPC.TL_chatBannedRights();
                if ("ban".equals(command) || "kick".equals(command)) {
                    rights.view_messages = true;
                }
                TLRPC.User finalTarget = target;
                mc.setParticipantBannedRole(chat.id, finalTarget, null, rights, true, fragment, () -> {
                    if ("kick".equals(command)) {
                        AndroidUtilities.runOnUIThread(() -> {
                            TLRPC.TL_chatBannedRights clear = new TLRPC.TL_chatBannedRights();
                            mc.setParticipantBannedRole(chat.id, finalTarget, null, clear, true, fragment);
                            toast(fragment, R.string.MogCmdUserKicked);
                        }, 1500);
                    } else {
                        toast(fragment, "ban".equals(command) ? R.string.MogCmdUserBanned : R.string.MogCmdUserUnbanned);
                    }
                });
            } else if ("ban".equals(command) || "kick".equals(command)) {
                mc.deleteParticipantFromChat(chat.id, target);
                toast(fragment, "kick".equals(command) ? R.string.MogCmdUserKicked : R.string.MogCmdUserBanned);
            }
            return;
        }
        if (dialogId > 0 && dialogId != UserConfig.getInstance(currentAccount).getClientUserId()) {
            if ("ban".equals(command)) {
                mc.blockPeer(dialogId);
                toast(fragment, R.string.MogCmdUserBanned);
            } else if ("unban".equals(command)) {
                mc.unblockPeer(dialogId);
                toast(fragment, R.string.MogCmdUserUnbanned);
            } else {
                toast(fragment, R.string.MogCmdNeedReply);
            }
            return;
        }
        toast(fragment, R.string.MogCmdNeedReply);
    }

    private static void handleDownload(int currentAccount, ChatActivity fragment, MessageObject replied) {
        if (replied == null || fragment == null || fragment.getParentActivity() == null) {
            toast(fragment, R.string.MogCmdNeedMediaReply);
            return;
        }
        File f = FileLoader.getInstance(currentAccount).getPathToMessage(replied.messageOwner);
        if (f == null || !f.exists()) {
            if (replied.getDocument() != null) {
                FileLoader.getInstance(currentAccount).loadFile(replied.getDocument(), replied, FileLoader.PRIORITY_HIGH, 0);
                toast(fragment, R.string.MogCmdDownloading);
            } else {
                toast(fragment, R.string.MogCmdNeedMediaReply);
            }
            return;
        }
        int saveType = 2;
        if (replied.isPhoto()) {
            saveType = 0;
        } else if (replied.isVideo()) {
            saveType = 1;
        } else if (replied.isMusic()) {
            saveType = 3;
        }
        String name = replied.getFileName();
        String mime = replied.getDocument() != null ? replied.getDocument().mime_type : null;
        MediaController.saveFile(f.getAbsolutePath(), fragment.getParentActivity(), saveType, name, mime, uri ->
                toast(fragment, uri != null ? R.string.MogCmdDownloaded : R.string.MogExportFailed));
    }

    private static void handleTranslate(
            int currentAccount,
            ChatActivity fragment,
            long dialogId,
            String arg,
            MessageObject replied,
            MessageObject threadMessage) {
        String[] parts = arg.split("\\s+", 2);
        String lang = parts[0].toLowerCase(Locale.ROOT);
        String src = parts.length > 1 ? parts[1].trim() : "";
        if (!LANG_RE.matcher(lang).matches()) {
            toast(fragment, R.string.MogCmdTrLang);
            return;
        }
        if (TextUtils.isEmpty(src) && replied != null && replied.messageOwner != null && !TextUtils.isEmpty(replied.messageOwner.message)) {
            src = replied.messageOwner.message;
        }
        if (TextUtils.isEmpty(src)) {
            toast(fragment, R.string.MogCmdTrNoText);
            return;
        }
        TLRPC.TL_messages_translateText req = new TLRPC.TL_messages_translateText();
        req.flags |= 2;
        TLRPC.TL_textWithEntities t = new TLRPC.TL_textWithEntities();
        t.text = src;
        req.text.add(t);
        req.to_lang = lang;
        toast(fragment, R.string.MogCmdTranslating);
        ConnectionsManager.getInstance(currentAccount).sendRequest(req, (res, err) -> AndroidUtilities.runOnUIThread(() -> {
            if (err != null || !(res instanceof TLRPC.TL_messages_translateResult)) {
                toast(fragment, R.string.MogCmdTrFailed);
                return;
            }
            TLRPC.TL_messages_translateResult tr = (TLRPC.TL_messages_translateResult) res;
            if (tr.result == null || tr.result.isEmpty() || TextUtils.isEmpty(tr.result.get(0).text)) {
                toast(fragment, R.string.MogCmdTrFailed);
                return;
            }
            String outText = tr.result.get(0).text;
            SendMessagesHelper.SendMessageParams params = SendMessagesHelper.SendMessageParams.of(outText, dialogId);
            params.replyToMsg = replied;
            params.replyToTopMsg = threadMessage;
            SendMessagesHelper.getInstance(currentAccount).sendMessage(params);
        }));
    }

    private static void showHelpDialog(ChatActivity fragment) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(fragment.getParentActivity(), fragment.getResourceProvider());
        b.setTitle(LocaleController.getString(R.string.MogCommandsHelpTitle));
        b.setMessage(LocaleController.getString(R.string.MogCommandsHelpBody));
        b.setPositiveButton(LocaleController.getString(R.string.OK), null);
        fragment.showDialog(b.create());
    }

    private static void toast(ChatActivity fragment, int resId) {
        toastText(fragment, LocaleController.getString(resId));
    }

    private static void toastText(ChatActivity fragment, String msg) {
        if (fragment != null && !TextUtils.isEmpty(msg)) {
            AndroidUtilities.runOnUIThread(() ->
                    BulletinFactory.of(fragment).createSimpleBulletin(R.raw.info, msg).show());
        }
    }
}
