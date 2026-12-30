// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.DcPingHelper;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Telegram DC1..DC5 latency checker dialog matching Desktop mogram_ping.cpp.
 */
public final class DcPingDialog {
    private DcPingDialog() {
    }

    public static void show(BaseFragment fragment) {
        Activity act = fragment != null ? fragment.getParentActivity() : null;
        if (act == null) {
            return;
        }
        Theme.ResourcesProvider rp = fragment.getResourceProvider();
        LinearLayout container = new LinearLayout(act);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(8), dp(20), dp(8));

        TextView[] valueViews = new TextView[DcPingHelper.DATACENTERS.length];
        int fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp);
        int sub = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp);

        for (int i = 0; i < DcPingHelper.DATACENTERS.length; i++) {
            DcPingHelper.Datacenter dc = DcPingHelper.DATACENTERS[i];
            LinearLayout row = new LinearLayout(act);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(7), 0, dp(7));

            TextView name = new TextView(act);
            name.setText(MogUi.str(act, dc.titleRes));
            name.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            name.setTextColor(fg);
            row.addView(name, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            TextView val = new TextView(act);
            val.setText("...");
            val.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            val.setTypeface(AndroidUtilities.bold());
            val.setTextColor(sub);
            valueViews[i] = val;
            row.addView(val, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            container.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        Runnable runPing = () -> {
            for (TextView tv : valueViews) {
                tv.setText("...");
                tv.setTextColor(sub);
            }
            DcPingHelper.pingAll((idx, ms) -> {
                TextView tv = valueViews[idx];
                if (ms >= 0) {
                    tv.setText(ms + " ms");
                    tv.setTextColor(ms < 120 ? 0xff34c759 : (ms < 250 ? 0xffff9f0a : 0xffff453a));
                } else {
                    tv.setText(MogUi.str(act, "MogDcOffline"));
                    tv.setTextColor(0xffff453a);
                }
            });
        };

        AlertDialog.Builder b = new AlertDialog.Builder(act, rp);
        b.setTitle(MogUi.str(act, "MogPingTitle"));
        b.setView(container);
        b.setNeutralButton(MogUi.str(act, "MogPingRetest"), null);
        b.setPositiveButton(LocaleController.getString(R.string.Close), null);
        AlertDialog dialog = b.create();
        dialog.setOnShowListener(d -> {
            if (dialog.getButton(AlertDialog.BUTTON_NEUTRAL) != null) {
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> runPing.run());
            }
        });
        dialog.show();
        runPing.run();
    }
}
