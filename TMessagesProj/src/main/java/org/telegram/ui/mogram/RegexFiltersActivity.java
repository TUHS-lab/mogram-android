// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.InputType;
import android.text.TextUtils;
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
import org.telegram.messenger.mogram.RegexFilterStore;
import org.telegram.messenger.mogram.RegexMessageFilter;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings page to add, toggle, and remove regex message hide filters.
 */
public final class RegexFiltersActivity extends BaseFragment {
    private static final int MENU_ADD = 1;

    private LinearLayout listLayout;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(MogUi.str(context, "MogRegexFiltersTitle"));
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
        List<RegexMessageFilter.Rule> rules = new ArrayList<>(RegexFilterStore.getRules());
        int fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider);
        int sub = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider);
        int bg = Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider);

        TextView note = new TextView(ctx);
        note.setText(MogUi.str(ctx, "MogRegexFiltersNote"));
        note.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        note.setTextColor(sub);
        listLayout.addView(note, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 4, 0, 4, 12));

        if (rules.isEmpty()) {
            TextView empty = new TextView(ctx);
            empty.setText(MogUi.str(ctx, "MogRegexFiltersEmpty"));
            empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            empty.setTextColor(sub);
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(0, dp(32), 0, dp(32));
            listLayout.addView(empty);
            return;
        }

        for (int i = 0; i < rules.size(); i++) {
            final int idx = i;
            RegexMessageFilter.Rule r = rules.get(i);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(14), dp(10), dp(14), dp(10));
            row.setBackground(MogUi.roundRect(bg, 12));

            TextView tv = new TextView(ctx);
            String flags = (r.ignoreCase ? "i" : "") + (r.reversed ? " rev" : "") + (r.enabled ? "" : " OFF");
            tv.setText(r.pattern + (flags.isEmpty() ? "" : "  [" + flags.trim() + "]"));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            tv.setTextColor(fg);
            row.addView(tv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            row.setOnClickListener(v -> {
                r.enabled = !r.enabled;
                RegexFilterStore.saveRules(rules);
                rebuild(ctx);
            });
            row.setOnLongClickListener(v -> {
                rules.remove(idx);
                RegexFilterStore.saveRules(rules);
                rebuild(ctx);
                return true;
            });

            listLayout.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
        }
    }

    private void showAddDialog(Context ctx) {
        LinearLayout box = new LinearLayout(ctx);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(10), dp(20), dp(4));

        EditText input = new EditText(ctx);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(MogUi.str(ctx, "MogRegexPatternHint"));
        input.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        box.addView(input);

        CheckBox ignoreCase = new CheckBox(ctx);
        ignoreCase.setText(MogUi.str(ctx, "MogRegexIgnoreCase"));
        ignoreCase.setChecked(true);
        ignoreCase.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        box.addView(ignoreCase);

        CheckBox reversed = new CheckBox(ctx);
        reversed.setText(MogUi.str(ctx, "MogRegexReversed"));
        reversed.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        box.addView(reversed);

        AlertDialog.Builder b = new AlertDialog.Builder(ctx, resourceProvider);
        b.setTitle(MogUi.str(ctx, "MogRegexAddTitle"));
        b.setView(box);
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
            String pat = input.getText().toString().trim();
            if (!RegexMessageFilter.isValid(pat, ignoreCase.isChecked())) {
                AlertDialog.Builder err = new AlertDialog.Builder(ctx, resourceProvider);
                err.setMessage(MogUi.str(ctx, "MogRegexInvalid"));
                err.setPositiveButton(LocaleController.getString(R.string.OK), null);
                err.show();
                return;
            }
            List<RegexMessageFilter.Rule> rules = new ArrayList<>(RegexFilterStore.getRules());
            RegexMessageFilter.Rule nr = new RegexMessageFilter.Rule();
            nr.pattern = pat;
            nr.ignoreCase = ignoreCase.isChecked();
            nr.reversed = reversed.isChecked();
            nr.enabled = true;
            rules.add(nr);
            RegexFilterStore.saveRules(rules);
            rebuild(ctx);
        });
        b.show();
    }
}
