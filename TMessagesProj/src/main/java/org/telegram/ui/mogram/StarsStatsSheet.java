// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Telegram Stars spending analytics sheet matching Desktop mogram_stars_stats.cpp.
 */
public final class StarsStatsSheet {
    private static final int MAX_REQUESTS = 50;
    private static final int MONTHS = 12;

    private StarsStatsSheet() {
    }

    public static void show(BaseFragment fragment) {
        Activity act = fragment != null ? fragment.getParentActivity() : null;
        if (act == null) {
            return;
        }
        int account = fragment.getCurrentAccount();
        Theme.ResourcesProvider rp = fragment.getResourceProvider();
        BottomSheet sheet = new BottomSheet(act, false, rp);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(16));

        TextView title = new TextView(act);
        title.setText(MogUi.str(act, "MogStarsTitle"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        ScrollView scroll = new ScrollView(act);
        LinearLayout content = new LinearLayout(act);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content);
        root.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, dp(360), 0, 0, 0, 12));

        TextView closeBtn = MogUi.makePillButton(act, LocaleController.getString(R.string.Close), MogUi.PILL_LIGHT, rp);
        closeBtn.setOnClickListener(v -> sheet.dismiss());
        root.addView(closeBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 44));

        sheet.setCustomView(root);
        sheet.show();

        TextView loading = new TextView(act);
        loading.setText(LocaleController.getString(R.string.Loading));
        loading.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
        content.addView(loading);

        List<TL_stars.StarsTransaction> txList = new ArrayList<>();
        loadPage(account, "", 0, txList, () -> {
            if (!sheet.isShowing()) {
                return;
            }
            content.removeAllViews();
            render(act, account, content, txList, rp);
        });
    }

    private static void loadPage(int account, String offset, int count, List<TL_stars.StarsTransaction> acc, Runnable done) {
        if (count >= MAX_REQUESTS) {
            AndroidUtilities.runOnUIThread(done);
            return;
        }
        TL_stars.TL_payments_getStarsTransactions req = new TL_stars.TL_payments_getStarsTransactions();
        req.peer = new TLRPC.TL_inputPeerSelf();
        req.outbound = true;
        req.offset = offset != null ? offset : "";
        req.limit = 100;
        ConnectionsManager.getInstance(account).sendRequest(req, (res, err) -> {
            if (res instanceof TL_stars.StarsStatus) {
                TL_stars.StarsStatus status = (TL_stars.StarsStatus) res;
                MessagesController.getInstance(account).putUsers(status.users, false);
                MessagesController.getInstance(account).putChats(status.chats, false);
                if (status.history != null) {
                    acc.addAll(status.history);
                }
                if (status.next_offset != null && !status.next_offset.isEmpty()) {
                    loadPage(account, status.next_offset, count + 1, acc, done);
                    return;
                }
            }
            AndroidUtilities.runOnUIThread(done);
        });
    }

    private static String categoryName(Context ctx, TL_stars.StarsTransaction t) {
        if (t.gift || t.stargift != null || t.stargift_upgrade || t.stargift_resale) {
            return MogUi.str(ctx, "MogStarsCatGifts");
        }
        if (t.extended_media != null && !t.extended_media.isEmpty()) {
            return MogUi.str(ctx, "MogStarsCatMedia");
        }
        if (t.reaction) {
            return MogUi.str(ctx, "MogStarsCatReactions");
        }
        if (t.paid_message || t.paid_messages > 0) {
            return MogUi.str(ctx, "MogStarsCatPaidMsg");
        }
        if (t.subscription || t.subscription_period > 0) {
            return MogUi.str(ctx, "MogStarsCatSubs");
        }
        return MogUi.str(ctx, "MogStarsCatBots");
    }

    private static void render(Context ctx, int account, LinearLayout content, List<TL_stars.StarsTransaction> txs, Theme.ResourcesProvider rp) {
        long total = 0;
        long last30 = 0;
        long selfId = UserConfig.getInstance(account).getClientUserId();
        long toSelf = 0;
        long nowSec = System.currentTimeMillis() / 1000L;

        Calendar cal = Calendar.getInstance();
        int nowMonthKey = cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH);

        Map<String, Long> byCat = new LinkedHashMap<>();
        Map<Long, Long> byPeer = new HashMap<>();
        Map<Integer, Long> byMonth = new HashMap<>();

        for (TL_stars.StarsTransaction t : txs) {
            if (t.pending || t.failed || t.refund) {
                continue;
            }
            long amt = Math.abs(t.amount != null ? t.amount.amount : 0L);
            if (amt <= 0) {
                continue;
            }
            total += amt;
            if (nowSec - t.date <= 30L * 86400L) {
                last30 += amt;
            }
            String cat = categoryName(ctx, t);
            byCat.put(cat, byCat.getOrDefault(cat, 0L) + amt);

            if (t.peer != null && t.peer.peer != null) {
                long pid = org.telegram.messenger.MessageObject.getPeerId(t.peer.peer);
                if (pid == selfId) {
                    toSelf += amt;
                } else if (pid != 0) {
                    byPeer.put(pid, byPeer.getOrDefault(pid, 0L) + amt);
                }
            }

            cal.setTimeInMillis(t.date * 1000L);
            int mk = cal.get(Calendar.YEAR) * 12 + cal.get(Calendar.MONTH);
            byMonth.put(mk, byMonth.getOrDefault(mk, 0L) + amt);
        }

        NumberFormat nf = NumberFormat.getIntegerInstance(Locale.getDefault());
        addHeader(ctx, content, MogUi.str(ctx, "MogStarsSummary"), rp);
        addRow(ctx, content, MogUi.str(ctx, "MogStarsAllTime"), nf.format(total) + " ★", rp);
        addRow(ctx, content, MogUi.str(ctx, "MogStarsLast30"), nf.format(last30) + " ★", rp);
        addRow(ctx, content, MogUi.str(ctx, "MogStarsToSelf"), nf.format(toSelf) + " ★", rp);

        addHeader(ctx, content, MogUi.str(ctx, "MogStarsByMonth"), rp);
        String[] labels = new String[MONTHS];
        long[] values = new long[MONTHS];
        String[] monthsShort = {"1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12"};
        for (int i = MONTHS - 1; i >= 0; i--) {
            int mk = nowMonthKey - i;
            labels[MONTHS - 1 - i] = monthsShort[Math.floorMod(mk, 12)];
            values[MONTHS - 1 - i] = byMonth.getOrDefault(mk, 0L);
        }
        content.addView(new BarChartView(ctx, labels, values, rp), LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 130, 0, 6, 0, 6));

        addHeader(ctx, content, MogUi.str(ctx, "MogStarsByCategory"), rp);
        List<Map.Entry<String, Long>> cats = new ArrayList<>(byCat.entrySet());
        Collections.sort(cats, (a, b) -> Long.compare(b.getValue(), a.getValue()));
        for (Map.Entry<String, Long> e : cats) {
            addRow(ctx, content, e.getKey(), nf.format(e.getValue()) + " ★", rp);
        }

        if (!byPeer.isEmpty()) {
            addHeader(ctx, content, MogUi.str(ctx, "MogStarsTopPeers"), rp);
            List<Map.Entry<Long, Long>> peers = new ArrayList<>(byPeer.entrySet());
            Collections.sort(peers, (a, b) -> Long.compare(b.getValue(), a.getValue()));
            MessagesController mc = MessagesController.getInstance(account);
            for (int i = 0; i < Math.min(7, peers.size()); i++) {
                long pid = peers.get(i).getKey();
                String name = "ID " + pid;
                if (pid > 0 && mc.getUser(pid) != null) {
                    name = UserObject.getUserName(mc.getUser(pid));
                } else if (pid < 0 && mc.getChat(-pid) != null) {
                    name = mc.getChat(-pid).title;
                }
                addRow(ctx, content, name, nf.format(peers.get(i).getValue()) + " ★", rp);
            }
        }
    }

    private static void addHeader(Context ctx, LinearLayout parent, String text, Theme.ResourcesProvider rp) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setTextColor(MogUi.accentColor(rp));
        parent.addView(tv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 4));
    }

    private static void addRow(Context ctx, LinearLayout parent, String left, String right, Theme.ResourcesProvider rp) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(3), 0, dp(3));

        TextView l = new TextView(ctx);
        l.setText(left);
        l.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        l.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        row.addView(l, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        TextView r = new TextView(ctx);
        r.setText(right);
        r.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        r.setTypeface(AndroidUtilities.bold());
        r.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        row.addView(r, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.END));

        parent.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private static final class BarChartView extends View {
        private final String[] labels;
        private final long[] values;
        private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();
        private final int activeColor;
        private final int emptyColor;
        private final int labelColor;

        BarChartView(Context ctx, String[] labels, long[] values, Theme.ResourcesProvider rp) {
            super(ctx);
            this.labels = labels;
            this.values = values;
            this.activeColor = MogUi.accentColor(rp);
            this.emptyColor = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp), 0.25f);
            this.labelColor = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp);
            textPaint.setTextSize(dp(11));
            textPaint.setTextAlign(Paint.Align.CENTER);
        }

        @Override
        protected void onDraw(Canvas c) {
            int n = values.length;
            if (n == 0) {
                return;
            }
            long top = 1;
            for (long v : values) {
                top = Math.max(top, v);
            }
            float w = getWidth();
            float h = getHeight();
            float labelH = dp(18);
            float chartH = h - labelH - dp(8);
            float slot = w / n;
            float barW = Math.max(dp(4), slot * 0.56f);

            for (int i = 0; i < n; i++) {
                float bh = Math.max(dp(3), chartH * (values[i] / (float) top));
                float x = slot * i + (slot - barW) / 2f;
                barPaint.setColor(values[i] > 0 ? activeColor : emptyColor);
                rect.set(x, chartH - bh + dp(4), x + barW, chartH + dp(4));
                c.drawRoundRect(rect, dp(4), dp(4), barPaint);

                textPaint.setColor(labelColor);
                c.drawText(labels[i], slot * i + slot / 2f, h - dp(4), textPaint);
            }
        }
    }
}
