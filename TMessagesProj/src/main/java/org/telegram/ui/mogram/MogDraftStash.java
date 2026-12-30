// This file is part of Mogram. SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.widget.Toast;

import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.ChatActivityEnterView;

import java.util.ArrayList;

public final class MogDraftStash {
    private MogDraftStash() {}

    public static void show(ChatActivity chat, ChatActivityEnterView field, long owner, long peer, long topic) {
        Context c = chat.getParentActivity();
        if (c == null || owner <= 0 || !field.isAttachedToWindow()) return;
        if (field.isEditingMessage() || field.isRecordingAudioVideo()) {
            Toast.makeText(c, MogUi.str(c, "MogStashUnavailable"), Toast.LENGTH_SHORT).show();
            return;
        }
        SharedPreferences store = c.getSharedPreferences("mog_stash_" + owner, Context.MODE_PRIVATE);
        String key = peer + "_" + topic;
        String saved = store.getString(key, "");
        CharSequence draft = field.getFieldText();
        String text = draft == null ? "" : draft.toString();
        String title = MogUi.str(c, "MogStash");
        ArrayList<String> labels = new ArrayList<>();
        ArrayList<Runnable> actions = new ArrayList<>();
        // Preserve the original single slot as the newest entry.
        ArrayList<String> entries = new ArrayList<>();
        for (int i=0;i<12;i++) {
            String entry = store.getString(i==0 ? key : key+"_"+i,"");
            if (!entry.isEmpty()) entries.add(entry);
        }
        Runnable persist = () -> {
            SharedPreferences.Editor editor = store.edit();
            for (int i=0;i<12;i++) {
                String slot = i==0 ? key : key+"_"+i;
                if (i<entries.size()) editor.putString(slot,entries.get(i));
                else editor.remove(slot);
            }
            editor.apply();
        };
        if (!text.trim().isEmpty() && (entries.size()<12 || entries.contains(text))) {
            labels.add(MogUi.str(c,"MogStashSave"));
            actions.add(() -> {
                entries.remove(text);
                entries.add(0,text);
                persist.run();
                field.setFieldText("");
            });
        }
        for (int i=0;i<entries.size();i++) {
            final int index=i;
            String value=entries.get(i);
            String summary=value.replace('\n',' ').trim();
            labels.add((i+1)+". "+(summary.length()>54 ? summary.substring(0,54)+"…" : summary));
            actions.add(() -> chat.showDialog(new AlertDialog.Builder(c).setTitle(title)
                    .setMessage(value.length()>512 ? value.substring(0,512)+"…" : value)
                    .setItems(new String[]{MogUi.str(c,"MogStashInsert"),MogUi.str(c,"MogStashDrop")},(dlg,choice) -> {
                        if (chat.isFinished || !field.isAttachedToWindow() || chat.getDialogId()!=peer
                                || chat.getTopicId()!=topic || chat.getUserConfig().getClientUserId()!=owner
                                || field.isEditingMessage() || field.isRecordingAudioVideo()
                                || !value.equals(store.getString(index==0 ? key : key+"_"+index,""))) return;
                        if (choice==0) {
                            CharSequence current = field.getFieldText();
                            field.setFieldText(TextUtils.isEmpty(current) ? value : TextUtils.concat(current,"\n",value));
                        } else {
                            entries.remove(index);
                            persist.run();
                        }
                    }).create()));
        }
        if (actions.isEmpty()) {
            Toast.makeText(c, MogUi.str(c, "MogStashEmpty"), Toast.LENGTH_LONG).show();
            return;
        }
        chat.showDialog(new AlertDialog.Builder(c).setTitle(title+"  "+entries.size()+"/12")
                .setMessage(MogUi.str(c, "MogStashInfo"))
                .setItems(labels.toArray(new String[0]), (dialog, index) -> {
                    CharSequence now = field.getFieldText();
                    if (chat.isFinished || !field.isAttachedToWindow() || chat.getDialogId() != peer
                            || chat.getTopicId() != topic || chat.getUserConfig().getClientUserId() != owner
                            || field.isEditingMessage() || field.isRecordingAudioVideo()
                            || !text.equals(now == null ? "" : now.toString())
                            || !saved.equals(store.getString(key, ""))) {
                        Toast.makeText(c, MogUi.str(c, "MogStashChanged"), Toast.LENGTH_SHORT).show();
                        return;
                    }
                    actions.get(index).run();
                }).create());
    }
}
