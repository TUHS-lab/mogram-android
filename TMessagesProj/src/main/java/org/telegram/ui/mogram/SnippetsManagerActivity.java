// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.SnippetsStore;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;
import java.util.List;

/**
 * Manager UI for local ;name text snippets.
 */
public final class SnippetsManagerActivity extends UniversalFragment {
    private static final int ID_ADD = 1;
    private static final int ID_ITEM = 2;

    @Override
    protected CharSequence getTitle() {
        return MogUi.str(getContext(), "MogSnippetsTitle");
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
        items.add(UItem.asButton(ID_ADD, R.drawable.msg_add, MogUi.str(ctx, "MogSnippetsAdd")).accent());

        List<String> names = SnippetsStore.names();
        if (!names.isEmpty()) {
            items.add(UItem.asHeader(MogUi.str(ctx, "MogSnippetsListHeader")));
            for (String name : names) {
                String val = SnippetsStore.get(name);
                UItem row = UItem.asButton(ID_ITEM, ";" + name, val.length() > 48 ? val.substring(0, 48) + "..." : val);
                row.object = name;
                items.add(row);
            }
        }
        items.add(UItem.asShadow(MogUi.str(ctx, "MogSnippetsNote")));
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_ADD) {
            showEditorDialog(null);
        } else if (item.id == ID_ITEM && item.object instanceof String) {
            showEditorDialog((String) item.object);
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        if (item.id == ID_ITEM && item.object instanceof String) {
            confirmDelete((String) item.object);
            return true;
        }
        return false;
    }

    private void showEditorDialog(String existingName) {
        Context ctx = getParentActivity();
        if (ctx == null) {
            return;
        }
        boolean editing = existingName != null;
        LinearLayout layout = new LinearLayout(ctx);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(20), dp(8), dp(20), dp(4));

        EditText nameEdit = new EditText(ctx);
        nameEdit.setSingleLine(true);
        nameEdit.setHint(MogUi.str(ctx, "MogSnippetNameHint"));
        nameEdit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        nameEdit.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourceProvider));
        if (editing) {
            nameEdit.setText(existingName);
            nameEdit.setEnabled(false);
        }
        layout.addView(nameEdit, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        EditText bodyEdit = new EditText(ctx);
        bodyEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        bodyEdit.setMinLines(3);
        bodyEdit.setMaxLines(6);
        bodyEdit.setHint(MogUi.str(ctx, "MogSnippetTextHint"));
        bodyEdit.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        bodyEdit.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, resourceProvider));
        if (editing) {
            bodyEdit.setText(SnippetsStore.get(existingName));
        }
        layout.addView(bodyEdit, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, resourceProvider);
        builder.setTitle(MogUi.str(ctx, editing ? "MogSnippetEdit" : "MogSnippetsAdd"));
        builder.setView(layout);
        if (editing) {
            builder.setNeutralButton(LocaleController.getString(R.string.Delete), (d, w) -> confirmDelete(existingName));
        }
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
            String rawName = editing ? existingName : nameEdit.getText().toString().trim();
            while (rawName.startsWith(";")) {
                rawName = rawName.substring(1);
            }
            if (!SnippetsStore.isValidName(rawName)) {
                BulletinFactory.of(this).createErrorBulletin(MogUi.str(ctx, "MogSnippetBadName")).show();
                return;
            }
            String body = bodyEdit.getText().toString();
            if (TextUtils.isEmpty(body.trim())) {
                BulletinFactory.of(this).createErrorBulletin(MogUi.str(ctx, "MogSnippetEmptyBody")).show();
                return;
            }
            SnippetsStore.set(rawName, body);
            listView.adapter.update(true);
        });
        builder.show();
    }

    private void confirmDelete(String name) {
        Context ctx = getParentActivity();
        if (ctx == null) {
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(ctx, resourceProvider);
        b.setTitle(MogUi.str(ctx, "MogSnippetsTitle"));
        b.setMessage(MogUi.str(ctx, "MogDeleteConfirm") + " ;" + name + "?");
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.setPositiveButton(LocaleController.getString(R.string.Delete), (d, w) -> {
            SnippetsStore.remove(name);
            listView.adapter.update(true);
        });
        b.show();
    }
}
