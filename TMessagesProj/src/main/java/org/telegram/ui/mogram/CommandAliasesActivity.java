// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.messenger.mogram.QuickCommandsParser;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Manager UI for custom quick command aliases ("rm = del") and command reference.
 */
public final class CommandAliasesActivity extends UniversalFragment {
    private static final int ID_ADD = 1;
    private static final int ID_ALIAS = 2;

    @Override
    protected CharSequence getTitle() {
        return MogUi.str(getContext(), "MogAliasesTitle");
    }

    @Override
    public View createView(Context context) {
        View root = super.createView(context);
        listView.setSections(dp(MogUi.OUTER_SIDE_DP), dp(MogUi.CARD_RADIUS_DP), false);
        actionBar.setCastShadows(false);
        return root;
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        Context ctx = getContext();
        items.add(UItem.asButton(ID_ADD, R.drawable.msg_add, MogUi.str(ctx, "MogAliasAdd")).accent());

        List<QuickCommandsParser.AliasEntry> aliases = QuickCommandsParser.parseAliases(MogramSettings.getString("commands.aliases"));
        if (!aliases.isEmpty()) {
            items.add(UItem.asHeader(MogUi.str(ctx, "MogAliasesHeader")));
            for (int i = 0; i < aliases.size(); i++) {
                QuickCommandsParser.AliasEntry entry = aliases.get(i);
                UItem row = UItem.asButton(ID_ALIAS, "." + entry.alias, "." + entry.command);
                row.object = i;
                items.add(row);
            }
        }
        items.add(UItem.asShadow(MogUi.str(ctx, "MogAliasesNote")));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_ADD) {
            showAddDialog();
        } else if (item.id == ID_ALIAS && item.object instanceof Integer) {
            removeAt((Integer) item.object);
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }

    private void showAddDialog() {
        Context ctx = getParentActivity();
        if (ctx == null) {
            return;
        }
        List<String> commands = QuickCommandsParser.KNOWN_COMMANDS;
        CharSequence[] items = new CharSequence[commands.size()];
        for (int i = 0; i < commands.size(); i++) {
            items[i] = "." + commands.get(i);
        }
        AlertDialog.Builder pickCmd = new AlertDialog.Builder(ctx, resourceProvider);
        pickCmd.setTitle(MogUi.str(ctx, "MogAliasPickTarget"));
        pickCmd.setItems(items, (d, which) -> showAliasNameDialog(commands.get(which)));
        pickCmd.show();
    }

    private void showAliasNameDialog(String targetCommand) {
        Context ctx = getParentActivity();
        if (ctx == null) {
            return;
        }
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(8), dp(20), dp(4));

        EditText aliasEdit = new EditText(ctx);
        aliasEdit.setSingleLine(true);
        aliasEdit.setHint(MogUi.str(ctx, "MogAliasNameHint"));
        aliasEdit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        aliasEdit.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourceProvider));
        layout.addView(aliasEdit, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, resourceProvider);
        builder.setTitle("." + targetCommand);
        builder.setView(layout);
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
            String alias = aliasEdit.getText().toString().trim().toLowerCase(Locale.ROOT);
            while (alias.startsWith(".")) {
                alias = alias.substring(1);
            }
            final String cleanAlias = alias;
            if (TextUtils.isEmpty(cleanAlias) || cleanAlias.contains(" ") || cleanAlias.contains("=")) {
                BulletinFactory.of(this).createErrorBulletin(MogUi.str(ctx, "MogAliasInvalid")).show();
                return;
            }
            List<QuickCommandsParser.AliasEntry> current = new ArrayList<>(
                    QuickCommandsParser.parseAliases(MogramSettings.getString("commands.aliases")));
            current.removeIf(e -> e.alias.equals(cleanAlias));
            current.add(new QuickCommandsParser.AliasEntry(cleanAlias, targetCommand));
            MogramSettings.setString("commands.aliases", QuickCommandsParser.serializeAliases(current));
            listView.adapter.update(true);
        });
        builder.show();
    }

    private void removeAt(int index) {
        Context ctx = getParentActivity();
        if (ctx == null) {
            return;
        }
        List<QuickCommandsParser.AliasEntry> current = new ArrayList<>(
                QuickCommandsParser.parseAliases(MogramSettings.getString("commands.aliases")));
        if (index < 0 || index >= current.size()) {
            return;
        }
        QuickCommandsParser.AliasEntry target = current.get(index);
        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, resourceProvider);
        builder.setTitle(MogUi.str(ctx, "MogAliasesTitle"));
        builder.setMessage(MogUi.str(ctx, "MogDeleteConfirm") + " ." + target.alias + "?");
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.Delete), (d, w) -> {
            current.remove(index);
            MogramSettings.setString("commands.aliases", QuickCommandsParser.serializeAliases(current));
            listView.adapter.update(true);
        });
        builder.show();
    }
}
