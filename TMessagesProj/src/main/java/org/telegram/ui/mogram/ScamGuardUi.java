// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import android.app.Activity;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.URLSpan;

import org.telegram.messenger.ContactsController;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.messenger.mogram.ScamGuard;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.URLSpanReplacement;

import java.util.ArrayList;
import java.util.List;

/**
 * UI helper bridging pure-Java ScamGuard with Telegram message objects and link clicks.
 */
public final class ScamGuardUi {
    private static volatile boolean bypassOnce = false;

    private ScamGuardUi() {
    }

    public static boolean isEnabled() {
        return MogramSettings.get("scam.guard", true);
    }

    public static boolean checkLinkClick(BaseFragment fragment, MessageObject msg, Object spanObj, String url, Runnable proceed) {
        if (!isEnabled() || bypassOnce || fragment == null || msg == null || TextUtils.isEmpty(url)) {
            return false;
        }
        if (msg.isOutOwner()) {
            return false;
        }
        long fromId = msg.getFromChatId();
        int acc = msg.currentAccount;
        if (fromId > 0) {
            TLRPC.User u = MessagesController.getInstance(acc).getUser(fromId);
            if (u != null && (u.verified || u.bot || u.self)) {
                return false;
            }
        }
        String shown = "";
        if (msg.messageText instanceof Spanned && spanObj instanceof URLSpan) {
            Spanned sp = (Spanned) msg.messageText;
            int st = sp.getSpanStart(spanObj);
            int en = sp.getSpanEnd(spanObj);
            if (st >= 0 && en > st && en <= sp.length()) {
                shown = sp.subSequence(st, en).toString();
            }
        } else if (spanObj instanceof URLSpanReplacement) {
            shown = ((URLSpanReplacement) spanObj).getURL();
        }
        String reason = ScamGuard.linkReason(shown, url);
        if (reason.isEmpty()) {
            return false;
        }
        Activity act = fragment.getParentActivity();
        if (act == null) {
            return false;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(act, fragment.getResourceProvider());
        b.setTitle(MogUi.str(act, "MogScamWarningTitle"));
        b.setMessage(reasonMessage(act, reason, url));
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.setPositiveButton(MogUi.str(act, "MogScamOpenAnyway"), (d, w) -> {
            bypassOnce = true;
            try {
                proceed.run();
            } finally {
                bypassOnce = false;
            }
        });
        b.show();
        return true;
    }

    public static String inspectMessageWarning(int account, MessageObject msg) {
        if (!isEnabled() || msg == null || msg.isOutOwner() || msg.messageOwner == null) {
            return "";
        }
        boolean isService = msg.messageOwner.action != null;
        long fromId = msg.getFromChatId();
        boolean isBot = false;
        boolean isVerified = false;
        boolean isStranger = true;
        if (fromId == 777000L) {
            return "";
        }
        if (fromId > 0) {
            TLRPC.User u = MessagesController.getInstance(account).getUser(fromId);
            if (u != null) {
                isBot = u.bot;
                isVerified = u.verified || u.self;
                isStranger = !(u.contact || ContactsController.getInstance(account).contactsDict.get(u.id) != null);
            }
        }
        String text = msg.messageText != null ? msg.messageText.toString() : "";
        List<ScamGuard.LinkEntity> links = extractLinks(msg);
        return ScamGuard.inspectMessage(text, links, isStranger, isService, isBot, isVerified);
    }

    private static List<ScamGuard.LinkEntity> extractLinks(MessageObject msg) {
        List<ScamGuard.LinkEntity> list = new ArrayList<>();
        if (msg.messageOwner != null && msg.messageOwner.entities != null && msg.messageOwner.message != null) {
            String raw = msg.messageOwner.message;
            for (TLRPC.MessageEntity e : msg.messageOwner.entities) {
                if (e instanceof TLRPC.TL_messageEntityTextUrl && !TextUtils.isEmpty(e.url)) {
                    int s = Math.max(0, Math.min(e.offset, raw.length()));
                    int end = Math.max(s, Math.min(e.offset + e.length, raw.length()));
                    list.add(new ScamGuard.LinkEntity(raw.substring(s, end), e.url));
                }
            }
        }
        return list;
    }

    private static String reasonMessage(Activity act, String reason, String url) {
        String key;
        switch (reason) {
            case ScamGuard.REASON_SPOOF_DOMAIN:
                key = "MogScamReasonSpoof";
                break;
            case ScamGuard.REASON_IMPERSONATION:
                key = "MogScamReasonBrand";
                break;
            case ScamGuard.REASON_HIDDEN_MINIAPP:
                key = "MogScamReasonMiniApp";
                break;
            case ScamGuard.REASON_GARANT:
                key = "MogScamReasonGarant";
                break;
            default:
                key = "MogScamReasonGeneric";
                break;
        }
        return MogUi.str(act, key) + "\n\n" + url;
    }
}
