// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.mogram.FakePasscode;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Manage fake passcodes and silent protective actions.
 */
public final class FakePasscodeActivity extends BaseFragment {
    private static final int MENU_ADD = 1;
    private LinearLayout listLayout;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(MogUi.str(context, "MogFakePasscodeTitle"));
        ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(MENU_ADD, R.drawable.msg_add);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_ADD) {
                    showAddDialog(context);
                }
            }
        });

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray, resourceProvider));

        listLayout = new LinearLayout(context);
        listLayout.setOrientation(LinearLayout.VERTICAL);
        listLayout.setPadding(dp(12), dp(12), dp(12), dp(24));

        ScrollView scroll = new ScrollView(context);
        scroll.addView(listLayout);
        root.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        rebuild(context);
        fragmentView = root;
        return fragmentView;
    }

    private void rebuild(Context ctx) {
        listLayout.removeAllViews();
        int fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider);
        int sub = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider);
        int bg = Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider);

        TextView note = new TextView(ctx);
        note.setText(SharedConfig.passcodeHash.isEmpty()
            ? MogUi.str(ctx, "MogFakePasscodeNeedReal")
            : MogUi.str(ctx, "MogFakePasscodeNote"));
        note.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        note.setTextColor(sub);
        listLayout.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 4, 0, 4, 12));

        List<FakePasscode.Entry> entries = FakePasscode.list();
        for (FakePasscode.Entry e : entries) {
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(10), dp(14), dp(10));
            card.setBackground(MogUi.roundRect(bg, 12));

            TextView title = new TextView(ctx);
            title.setText(e.name);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextColor(fg);
            card.addView(title);

            StringBuilder summary = new StringBuilder();
            summary.append(e.unlocks ? MogUi.str(ctx, "MogFakePasscodeUnlocks") : MogUi.str(ctx, "MogFakePasscodeSilent"));
            if (e.clearCache) summary.append(", ClearCache");
            if (e.clearProxies) summary.append(", ClearProxies");
            if (!e.logoutAccounts.isEmpty()) summary.append(", Logout(").append(e.logoutAccounts.size()).append(")");
            TextView desc = new TextView(ctx);
            desc.setText(summary.toString());
            desc.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            desc.setTextColor(sub);
            card.addView(desc, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

            card.setOnLongClickListener(v -> {
                AlertDialog.Builder del = new AlertDialog.Builder(ctx, resourceProvider);
                del.setTitle(e.name);
                del.setMessage(MogUi.str(ctx, "MogFakePasscodeDeleteConfirm"));
                del.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
                del.setPositiveButton(MogUi.str(ctx, "MogDeleteConfirm"), (d, w) -> {
                    FakePasscode.remove(e.id);
                    rebuild(ctx);
                });
                del.show();
                return true;
            });
            listLayout.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        }
    }

    private void showAddDialog(Context ctx) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(4));

        EditText nameIn = new EditText(ctx);
        nameIn.setSingleLine(true);
        nameIn.setHint(MogUi.str(ctx, "MogFakePasscodeNameHint"));
        nameIn.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        box.addView(nameIn);

        EditText codeIn = new EditText(ctx);
        codeIn.setSingleLine(true);
        codeIn.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        codeIn.setHint(MogUi.str(ctx, "MogFakePasscodeCodeHint"));
        codeIn.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        box.addView(codeIn);

        CheckBox unlocksCb = new CheckBox(ctx);
        unlocksCb.setText(MogUi.str(ctx, "MogFakePasscodeUnlocks"));
        unlocksCb.setChecked(true);
        unlocksCb.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        box.addView(unlocksCb);

        CheckBox cacheCb = new CheckBox(ctx);
        cacheCb.setText(MogUi.str(ctx, "MogFakePasscodeClearCache"));
        cacheCb.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        box.addView(cacheCb);

        CheckBox proxyCb = new CheckBox(ctx);
        proxyCb.setText(MogUi.str(ctx, "MogFakePasscodeClearProxies"));
        proxyCb.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        box.addView(proxyCb);

        CheckBox logoutCb = new CheckBox(ctx);
        logoutCb.setText(MogUi.str(ctx, "MogFakePasscodeLogoutCurrent"));
        logoutCb.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        box.addView(logoutCb);

        AlertDialog.Builder b = new AlertDialog.Builder(ctx, resourceProvider);
        b.setTitle(MogUi.str(ctx, "MogFakePasscodeAdd"));
        b.setView(box);
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
            List<Integer> logouts = new ArrayList<>();
            if (logoutCb.isChecked()) {
                logouts.add(UserConfig.selectedAccount);
            }
            boolean ok = FakePasscode.add(
                nameIn.getText().toString(),
                codeIn.getText().toString(),
                unlocksCb.isChecked(),
                cacheCb.isChecked(),
                proxyCb.isChecked(),
                logouts
            );
            if (!ok) {
                AlertDialog.Builder err = new AlertDialog.Builder(ctx, resourceProvider);
                err.setMessage(MogUi.str(ctx, "MogFakePasscodeInvalid"));
                err.setPositiveButton(LocaleController.getString(R.string.OK), null);
                err.show();
                return;
            }
            rebuild(ctx);
        });
        b.show();
    }
}
