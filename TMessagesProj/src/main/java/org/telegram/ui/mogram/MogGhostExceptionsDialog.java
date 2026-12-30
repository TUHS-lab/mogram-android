// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.util.List;

/**
 * Dialog listing chats excluded from Ghost auto-read blocking with per-row remove and clear-all actions.
 */
public final class MogGhostExceptionsDialog {
    private MogGhostExceptionsDialog() {
    }

    public static void show(BaseFragment fragment, Runnable onChanged) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        Context ctx = fragment.getParentActivity();
        Theme.ResourcesProvider rp = fragment.getResourceProvider();
        int account = fragment.getCurrentAccount();

        List<Long> ids = MogramSettings.getReadExceptions();
        LinearLayout listLayout = new LinearLayout(ctx);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setPadding(dp(16), dp(8), dp(16), dp(8));

        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, rp);
        builder.setTitle(MogUi.str(ctx, "MogGhostExceptionsTitle"));

        if (ids.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText(MogUi.str(ctx, "MogGhostExceptionsEmpty"));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            empty.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
            empty.setPadding(dp(8), dp(12), dp(8), dp(12));
            listLayout.addView(empty);
            builder.setView(listLayout);
            builder.setPositiveButton(MogUi.str(ctx, "MogClose"), null);
            builder.show();
            return;
        }

        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(listLayout);
        final AlertDialog[] dialogRef = new AlertDialog[1];
        MessagesController mc = MessagesController.getInstance(account);

        for (long dialogId : ids) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(8), dp(4), dp(8));

            BackupImageView avatar = new BackupImageView(ctx);
            avatar.setRoundRadius(dp(18));
            AvatarDrawable ad = new AvatarDrawable();
            String title = Long.toString(dialogId);
            String sub = "ID: " + dialogId;

            if (DialogObject.isEncryptedDialog(dialogId)) {
                int encId = DialogObject.getEncryptedChatId(dialogId);
                TLRPC.EncryptedChat enc = mc.getEncryptedChat(encId);
                if (enc != null) {
                    TLRPC.User u = mc.getUser(enc.user_id);
                    if (u != null) {
                        ad.setInfo(account, u);
                        avatar.setForUserOrChat(u, ad);
                        title = UserObject.getUserName(u) + " (Secret)";
                    }
                }
            } else if (dialogId > 0) {
                TLRPC.User u = mc.getUser(dialogId);
                if (u != null) {
                    ad.setInfo(account, u);
                    avatar.setForUserOrChat(u, ad);
                    title = UserObject.getUserName(u);
                }
            } else {
                TLRPC.Chat c = mc.getChat(-dialogId);
                if (c != null) {
                    ad.setInfo(account, c);
                    avatar.setForUserOrChat(c, ad);
                    title = !TextUtils.isEmpty(c.title) ? c.title : title;
                    sub = ChatObject.isChannelAndNotMegaGroup(c) ? "Channel " + (-dialogId) : "Group " + (-dialogId);
                }
            }
            if (avatar.getImageReceiver().getDrawable() == null) {
                ad.setInfo(dialogId, title, null);
                avatar.setImageDrawable(ad);
            }
            row.addView(avatar, LayoutHelper.createLinear(36, 36, 0, 0, 12, 0));

            LinearLayout texts = new LinearLayout(ctx);
            texts.setOrientation(LinearLayout.VERTICAL);

            TextView tv = new TextView(ctx);
            tv.setText(title);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            tv.setTypeface(AndroidUtilities.bold());
            tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
            texts.addView(tv);

            TextView sv = new TextView(ctx);
            sv.setText(sub);
            sv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            sv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
            sv.setSingleLine(true);
            texts.addView(sv);

            row.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 8, 0));

            ImageView del = new ImageView(ctx);
            del.setImageResource(R.drawable.msg_delete);
            del.setScaleType(ImageView.ScaleType.CENTER);
            del.setColorFilter(0xffff453a);
            del.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(18), 0, Theme.multAlpha(0xffff453a, 0.16f)));
            del.setOnClickListener(v -> {
                MogramSettings.toggleReadException(dialogId);
                row.setVisibility(View.GONE);
                if (onChanged != null) {
                    onChanged.run();
                }
                if (MogramSettings.getReadExceptions().isEmpty() && dialogRef[0] != null) {
                    dialogRef[0].dismiss();
                }
            });
            row.addView(del, LayoutHelper.createLinear(36, 36));
            listLayout.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        builder.setView(scroll);
        builder.setNeutralButton(MogUi.str(ctx, "MogClearAll"), (d, w) -> {
            MogramSettings.clearReadExceptions();
            if (onChanged != null) {
                onChanged.run();
            }
            BulletinFactory.of(fragment).createSimpleBulletin(R.raw.ic_ban, MogUi.str(ctx, "MogGhostExceptionsCleared")).show();
        });
        builder.setPositiveButton(MogUi.str(ctx, "MogClose"), null);
        dialogRef[0] = builder.create();
        dialogRef[0].show();
    }
}
