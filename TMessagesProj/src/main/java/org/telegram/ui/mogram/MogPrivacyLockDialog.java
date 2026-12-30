// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.PrivacyLockController;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Switch;

import java.util.Locale;

/**
 * 1-click Private Mode dialog matching Desktop ShowPrivacyLockBox.
 */
public final class MogPrivacyLockDialog {
    private MogPrivacyLockDialog() {
    }

    public static void show(BaseFragment fragment, Runnable onDone) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        Context ctx = fragment.getParentActivity();
        Theme.ResourcesProvider rp = fragment.getResourceProvider();
        int account = fragment.getCurrentAccount();

        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(10), dp(20), dp(6));

        TextView note = new TextView(ctx);
        note.setText(MogUi.str(ctx, "MogPrivacyLockIntro"));
        note.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        note.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
        container.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        boolean[] selection = PrivacyLockController.loadSelection();
        for (int i = 0; i < PrivacyLockController.ROWS.length; i++) {
            final int idx = i;
            PrivacyLockController.LockRow item = PrivacyLockController.ROWS[i];

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(7), 0, dp(7));

            TextView tv = new TextView(ctx);
            tv.setText(MogUi.str(ctx, item.titleRes));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
            row.addView(tv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 12, 0));

            Switch sw = new Switch(ctx, rp);
            sw.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
            sw.setChecked(selection[idx], false);
            sw.setClickable(false);
            sw.setFocusable(false);
            row.addView(sw, LayoutHelper.createLinear(44, 28));

            row.setOnClickListener(v -> {
                selection[idx] = !selection[idx];
                sw.setChecked(selection[idx], true);
            });
            container.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        ScrollView scroll = new ScrollView(ctx);
        scroll.addView(container);

        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, rp);
        builder.setTitle(MogUi.str(ctx, "MogPrivacyLockTitle"));
        builder.setView(scroll);
        if (PrivacyLockController.isLocked(account)) {
            builder.setNeutralButton(MogUi.str(ctx, "MogPrivacyLockRestore"), (d, w) -> {
                PrivacyLockController.restore(account);
                BulletinFactory.of(fragment).createSimpleBulletin(R.raw.contact_check, MogUi.str(ctx, "MogPrivacyLockRestored")).show();
                if (onDone != null) {
                    onDone.run();
                }
            });
        }
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(MogUi.str(ctx, "MogPrivacyLockApply"), (d, w) -> {
            int locked = PrivacyLockController.lock(account, selection);
            if (locked > 0) {
                BulletinFactory.of(fragment).createSimpleBulletin(
                    R.raw.contact_check,
                    String.format(Locale.getDefault(), MogUi.str(ctx, "MogPrivacyLockAppliedFmt"), locked)
                ).show();
            }
            if (onDone != null) {
                onDone.run();
            }
        });
        builder.show();
    }
}
