// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.mogram.Badges;
import org.telegram.messenger.mogram.MediaFingerprint;
import org.telegram.messenger.mogram.RegDateEstimator;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.io.FileInputStream;
import java.io.RandomAccessFile;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Message Info sheet matching Desktop mogram_message_info.cpp.
 * Displays IDs, timestamps, registration date, forward origin, media metadata, and platform fingerprint.
 */
public final class MogramMessageInfoSheet {
    private MogramMessageInfoSheet() {
    }

    private static final class Row {
        final String label;
        final String value;

        Row(String label, String value) {
            this.label = label;
            this.value = value;
        }
    }

    public static void show(BaseFragment fragment, MessageObject msg) {
        Activity act = fragment != null ? fragment.getParentActivity() : null;
        if (act == null || msg == null || msg.messageOwner == null) {
            return;
        }
        int account = fragment.getCurrentAccount();
        Theme.ResourcesProvider rp = fragment.getResourceProvider();
        BottomSheet sheet = new BottomSheet(act, false, rp);

        List<Row> rows = collect(act, account, msg);
        StringBuilder copyAll = new StringBuilder();
        for (Row r : rows) {
            copyAll.append(r.label).append(": ").append(r.value).append('\n');
        }

        LinearLayout container = new LinearLayout(act);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(18), dp(14), dp(18), dp(18));

        TextView title = new TextView(act);
        title.setText(MogUi.str(act, "MogMsgInfoTitle"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        container.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        ScrollView scroll = new ScrollView(act);
        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);

        int labelColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp);
        int valColor = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp);

        for (Row r : rows) {
            TextView lv = new TextView(act);
            lv.setText(r.label);
            lv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            lv.setTextColor(labelColor);
            list.addView(lv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));

            TextView vv = new TextView(act);
            vv.setText(r.value);
            vv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            vv.setTextColor(valColor);
            vv.setTextIsSelectable(true);
            list.addView(vv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 4));
        }
        scroll.addView(list);
        container.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, dp(320), 0, 0, 0, 12));

        TextView copyBtn = MogUi.makePillButton(act, LocaleController.getString(R.string.Copy), MogUi.PILL_ACTIVE, rp);
        copyBtn.setOnClickListener(v -> {
            AndroidUtilities.addToClipboard(copyAll.toString().trim());
            sheet.dismiss();
            BulletinFactory.of(fragment).createCopyBulletin(LocaleController.getString(R.string.TextCopied)).show();
        });
        container.addView(copyBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 46));

        sheet.setCustomView(container);
        sheet.show();
    }

    private static List<Row> collect(Context ctx, int account, MessageObject msg) {
        List<Row> rows = new ArrayList<>();
        TLRPC.Message m = msg.messageOwner;
        MessagesController mc = MessagesController.getInstance(account);
        SimpleDateFormat df = new SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault());

        rows.add(new Row(MogUi.str(ctx, "MogMsgInfoId"), String.valueOf(m.id)));
        long did = msg.getDialogId();
        String chatName = did > 0
            ? (mc.getUser(did) != null ? UserObject.getUserName(mc.getUser(did)) : String.valueOf(did))
            : (mc.getChat(-did) != null ? mc.getChat(-did).title : String.valueOf(did));
        rows.add(new Row(MogUi.str(ctx, "MogMsgInfoChat"), chatName + " (" + did + ")"));
        rows.add(new Row(MogUi.str(ctx, "MogMsgInfoSent"), df.format(new Date(m.date * 1000L))));

        long fromId = msg.getFromChatId();
        if (fromId > 0) {
            TLRPC.User u = mc.getUser(fromId);
            String uName = u != null ? UserObject.getUserName(u) : "";
            StringBuilder authorSb = new StringBuilder();
            if (!TextUtils.isEmpty(uName)) {
                authorSb.append(uName).append(" (").append(fromId).append(")");
            } else {
                authorSb.append(fromId);
            }
            String reg = Badges.offlineRegDate(account, fromId, false);
            if (!TextUtils.isEmpty(reg)) {
                authorSb.append(" · ").append(reg);
            }
            rows.add(new Row(MogUi.str(ctx, "MogMsgInfoAuthor"), authorSb.toString()));
        }

        if (m.edit_date > 0) {
            rows.add(new Row(MogUi.str(ctx, "MogMsgInfoEdited"), df.format(new Date(m.edit_date * 1000L))));
        }

        if (m.fwd_from != null) {
            String fwdName = m.fwd_from.from_name;
            if (TextUtils.isEmpty(fwdName) && m.fwd_from.from_id != null) {
                long fid = org.telegram.messenger.MessageObject.getPeerId(m.fwd_from.from_id);
                if (fid > 0 && mc.getUser(fid) != null) {
                    fwdName = UserObject.getUserName(mc.getUser(fid));
                } else if (fid < 0 && mc.getChat(-fid) != null) {
                    fwdName = mc.getChat(-fid).title;
                } else {
                    fwdName = String.valueOf(fid);
                }
            }
            if (!TextUtils.isEmpty(fwdName)) {
                rows.add(new Row(MogUi.str(ctx, "MogMsgInfoForwardedFrom"), fwdName));
            }
            if (m.fwd_from.date > 0) {
                rows.add(new Row(MogUi.str(ctx, "MogMsgInfoOrigDate"), df.format(new Date(m.fwd_from.date * 1000L))));
            }
            if (m.fwd_from.channel_post > 0) {
                rows.add(new Row(MogUi.str(ctx, "MogMsgInfoOrigId"), String.valueOf(m.fwd_from.channel_post)));
            }
        }

        TLRPC.Document doc = msg.getDocument();
        if (doc != null) {
            String fname = org.telegram.messenger.FileLoader.getDocumentFileName(doc);
            if (TextUtils.isEmpty(fname)) {
                fname = doc.mime_type;
            }
            if (!TextUtils.isEmpty(fname)) {
                rows.add(new Row(MogUi.str(ctx, "MogMsgInfoFile"), fname));
            }
            if (!TextUtils.isEmpty(doc.mime_type)) {
                rows.add(new Row(MogUi.str(ctx, "MogMsgInfoMime"), doc.mime_type));
            }
            rows.add(new Row(MogUi.str(ctx, "MogMsgInfoSize"), AndroidUtilities.formatFileSize(doc.size)));
            double dur = msg.getDuration();
            if (dur > 0) {
                rows.add(new Row(MogUi.str(ctx, "MogMsgInfoDuration"), String.format(Locale.US, "%.1f s", dur)));
            }

            if (msg.isVoice() || msg.isRoundVideo()) {
                File f = FileLoader.getInstance(account).getPathToMessage(m);
                if (f != null && f.exists()) {
                    String platform = "";
                    if (msg.isVoice()) {
                        byte[] prefix = readPrefix(f, 256 * 1024);
                        MediaFingerprint.OggVoiceInfo vi = MediaFingerprint.inspectVoiceOgg(prefix);
                        if (vi.sampleRate > 0 || !vi.vendor.isEmpty()) {
                            StringBuilder sb = new StringBuilder();
                            if (vi.sampleRate > 0) {
                                sb.append(vi.sampleRate).append(" Hz");
                            }
                            if (!vi.vendor.isEmpty()) {
                                if (sb.length() > 0) sb.append(", ");
                                sb.append(vi.vendor);
                            }
                            rows.add(new Row(MogUi.str(ctx, "MogMsgInfoVoiceHdr"), sb.toString()));
                        }
                        platform = vi.platform;
                    } else {
                        try (RandomAccessFile raf = new RandomAccessFile(f, "r")) {
                            platform = MediaFingerprint.roundVideoPlatform(new MediaFingerprint.FileSource(raf));
                        } catch (Throwable ignore) {
                        }
                    }
                    rows.add(new Row(MogUi.str(ctx, "MogMsgInfoPlatform"),
                        !TextUtils.isEmpty(platform) ? platform : MogUi.str(ctx, "MogMsgInfoUnknownPlatform")));
                } else {
                    rows.add(new Row(MogUi.str(ctx, "MogMsgInfoPlatform"), MogUi.str(ctx, "MogMsgInfoDownloadFirst")));
                }
            }
        } else if (m.media != null && m.media.photo != null) {
            rows.add(new Row(MogUi.str(ctx, "MogMsgInfoPhotoId"), String.valueOf(m.media.photo.id)));
        }

        if (m.views > 0) {
            rows.add(new Row(MogUi.str(ctx, "MogMsgInfoViews"), String.valueOf(m.views)));
        }
        return rows;
    }

    private static byte[] readPrefix(File f, int maxBytes) {
        try (FileInputStream fis = new FileInputStream(f)) {
            int len = (int) Math.min(maxBytes, f.length());
            byte[] buf = new byte[len];
            int off = 0;
            while (off < len) {
                int n = fis.read(buf, off, len - off);
                if (n <= 0) break;
                off += n;
            }
            if (off == len) return buf;
            byte[] trimmed = new byte[off];
            System.arraycopy(buf, 0, trimmed, 0, off);
            return trimmed;
        } catch (Throwable e) {
            return new byte[0];
        }
    }
}
