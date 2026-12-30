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
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.MogHistoryDatabase;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * BottomSheet displaying saved previous edit versions of a message.
 */
public final class MogramEditHistorySheet {
    private MogramEditHistorySheet() {
    }

    public static void show(BaseFragment fragment, MessageObject msg) {
        Activity act = fragment != null ? fragment.getParentActivity() : null;
        if (act == null || msg == null) {
            return;
        }
        Theme.ResourcesProvider rp = fragment.getResourceProvider();
        BottomSheet sheet = new BottomSheet(act, false, rp);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(16));

        TextView title = new TextView(act);
        title.setText(MogUi.str(act, "MogEditHistoryTitle"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        LinearLayout list = new LinearLayout(act);
        list.setOrientation(LinearLayout.VERTICAL);

        ScrollView scroll = new ScrollView(act);
        scroll.addView(list);
        root.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        sheet.setCustomView(root);
        sheet.show();

        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault());
        int fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp);
        int sub = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp);
        int cardBg = Theme.multAlpha(sub, 0.10f);

        MogHistoryDatabase.getInstance(fragment.getCurrentAccount()).loadRevisions(msg.getDialogId(), msg.getId(), revs -> {
            if (revs == null || revs.isEmpty()) {
                TextView empty = new TextView(act);
                empty.setText(MogUi.str(act, "MogHistoryEmpty"));
                empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
                empty.setTextColor(sub);
                list.addView(empty);
                return;
            }
            for (MogHistoryDatabase.Snapshot s : revs) {
                addRevisionCard(act, fragment, list, "#" + s.rev + "  " + fmt.format(new Date(s.eventDate * 1000L)), s.text, fg, sub, cardBg);
            }
            String curr = msg.messageText != null ? msg.messageText.toString() : "";
            if (!TextUtils.isEmpty(curr)) {
                addRevisionCard(act, fragment, list, MogUi.str(act, "MogEditHistoryCurrent"), curr, fg, sub, cardBg);
            }
        });
    }

    private static void addRevisionCard(Context ctx, BaseFragment fragment, LinearLayout parent, String header, String body, int fg, int sub, int bg) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(8), dp(12), dp(8));
        card.setBackground(MogUi.roundRect(bg, 10));

        TextView hdr = new TextView(ctx);
        hdr.setText(header);
        hdr.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        hdr.setTypeface(AndroidUtilities.bold());
        hdr.setTextColor(sub);
        card.addView(hdr);

        TextView tv = new TextView(ctx);
        tv.setText(body);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        tv.setTextColor(fg);
        card.addView(tv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));

        card.setOnClickListener(v -> {
            AndroidUtilities.addToClipboard(body);
            BulletinFactory.of(fragment).createCopyBulletin(LocaleController.getString(R.string.TextCopied)).show();
        });
        parent.addView(card, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));
    }
}
