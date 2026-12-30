// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import android.content.Context;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.LinearLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.MogNotesStore;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Dialog editor for per-peer local tag and note (stored only on device).
 */
public final class MogNoteEditorSheet {
    private MogNoteEditorSheet() {
    }

    public static void show(BaseFragment fragment, long peerId, Runnable onSaved) {
        if (fragment == null || fragment.getParentActivity() == null || peerId == 0) {
            return;
        }
        Context context = fragment.getParentActivity();
        Theme.ResourcesProvider rp = fragment.getResourceProvider();
        MogNotesStore.Entry current = MogNotesStore.get(peerId);

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(8), AndroidUtilities.dp(24), AndroidUtilities.dp(4));

        EditTextBoldCursor tagEdit = new EditTextBoldCursor(context);
        tagEdit.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        tagEdit.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, rp));
        tagEdit.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, rp));
        tagEdit.setHeaderHintColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, rp));
        tagEdit.setHintColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, rp));
        tagEdit.setLineColors(
                Theme.getColor(Theme.key_windowBackgroundWhiteInputField, rp),
                Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, rp),
                Theme.getColor(Theme.key_text_RedRegular, rp));
        tagEdit.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        tagEdit.setCursorSize(AndroidUtilities.dp(20));
        tagEdit.setCursorWidth(1.5f);
        tagEdit.setSingleLine(true);
        tagEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        tagEdit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MogNotesStore.MAX_TAG)});
        tagEdit.setHint(LocaleController.getString(R.string.MogNoteTagHint));
        tagEdit.setText(current.tag);
        if (!current.tag.isEmpty()) {
            tagEdit.setSelection(current.tag.length());
        }
        container.addView(tagEdit, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 0, 0, 0, 12));

        EditTextBoldCursor noteEdit = new EditTextBoldCursor(context);
        noteEdit.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        noteEdit.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, rp));
        noteEdit.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, rp));
        noteEdit.setHeaderHintColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueHeader, rp));
        noteEdit.setHintColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText, rp));
        noteEdit.setLineColors(
                Theme.getColor(Theme.key_windowBackgroundWhiteInputField, rp),
                Theme.getColor(Theme.key_windowBackgroundWhiteInputFieldActivated, rp),
                Theme.getColor(Theme.key_text_RedRegular, rp));
        noteEdit.setCursorColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        noteEdit.setCursorSize(AndroidUtilities.dp(20));
        noteEdit.setCursorWidth(1.5f);
        noteEdit.setMinLines(2);
        noteEdit.setMaxLines(6);
        noteEdit.setGravity(Gravity.TOP | Gravity.START);
        noteEdit.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        noteEdit.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MogNotesStore.MAX_NOTE)});
        noteEdit.setHint(LocaleController.getString(R.string.MogNoteTextHint));
        noteEdit.setText(current.note);
        container.addView(noteEdit, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, rp);
        builder.setTitle(LocaleController.getString(R.string.MogNoteMenu));
        builder.setView(container);
        builder.setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
            String t = tagEdit.getText() != null ? tagEdit.getText().toString() : "";
            String n = noteEdit.getText() != null ? noteEdit.getText().toString() : "";
            MogNotesStore.set(peerId, t, n);
            BulletinFactory.of(fragment).createSimpleBulletin(
                    R.raw.ic_save_to_gallery,
                    MogNotesStore.hasAny(peerId)
                            ? LocaleController.getString(R.string.MogNoteSaved)
                            : LocaleController.getString(R.string.MogNoteCleared)).show();
            if (onSaved != null) {
                onSaved.run();
            }
        });
        if (!current.tag.isEmpty() || !current.note.isEmpty()) {
            builder.setNeutralButton(LocaleController.getString(R.string.MogReset), (d, w) -> {
                MogNotesStore.set(peerId, "", "");
                BulletinFactory.of(fragment).createSimpleBulletin(R.raw.ic_delete, LocaleController.getString(R.string.MogNoteCleared)).show();
                if (onSaved != null) {
                    onSaved.run();
                }
            });
        }
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        fragment.showDialog(builder.create());
    }
}
