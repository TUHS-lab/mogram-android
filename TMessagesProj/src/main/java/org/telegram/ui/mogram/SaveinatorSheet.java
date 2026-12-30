// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.messenger.mogram.SaveinatorClient;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Interactive Saveinator download sheet for links from YouTube/TikTok/X/Instagram/Spotify/etc.
 */
public final class SaveinatorSheet {
    private static final String[] MEDIA_LABELS = {
        "MogSaveMediaAuto", "MogSaveMediaVideo", "MogSaveMediaAudio", "MogSaveMediaPhotos", "MogSaveMediaArticle"
    };
    private static final String[] QUALITY_LABELS = {
        "MogSaveQualBest", "1080p", "720p", "480p", "360p"
    };

    private SaveinatorSheet() {
    }

    public static void show(BaseFragment fragment, long dialogId, String url) {
        Activity act = fragment != null ? fragment.getParentActivity() : null;
        if (act == null || TextUtils.isEmpty(url)) {
            return;
        }
        Theme.ResourcesProvider rp = fragment.getResourceProvider();
        BottomSheet sheet = new BottomSheet(act, false, rp);

        LinearLayout root = new LinearLayout(act);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(18), dp(14), dp(18), dp(18));

        TextView title = new TextView(act);
        title.setText(MogUi.str(act, "MogSaveinatorTitle"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 4));

        TextView urlTv = new TextView(act);
        urlTv.setText(url);
        urlTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        urlTv.setSingleLine(true);
        urlTv.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        urlTv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
        root.addView(urlTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        final int[] mediaIdx = {Math.max(0, Math.min(MogramSettings.getInt("saveinator.media"), MEDIA_LABELS.length - 1))};
        final int[] qualIdx = {Math.max(0, Math.min(MogramSettings.getInt("saveinator.quality"), QUALITY_LABELS.length - 1))};

        TextView lblMedia = makeSectionLabel(act, MogUi.str(act, "MogSaveFormat"), rp);
        root.addView(lblMedia, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));
        LinearLayout mediaRow = new LinearLayout(act);
        mediaRow.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView mediaScroll = new HorizontalScrollView(act);
        mediaScroll.setHorizontalScrollBarEnabled(false);
        mediaScroll.addView(mediaRow);
        root.addView(mediaScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        TextView lblQual = makeSectionLabel(act, MogUi.str(act, "MogSaveQuality"), rp);
        root.addView(lblQual, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));
        LinearLayout qualRow = new LinearLayout(act);
        qualRow.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView qualScroll = new HorizontalScrollView(act);
        qualScroll.setHorizontalScrollBarEnabled(false);
        qualScroll.addView(qualRow);
        root.addView(qualScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        TextView statusTv = new TextView(act);
        statusTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        statusTv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
        statusTv.setVisibility(View.GONE);
        root.addView(statusTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        Runnable refreshChips = new Runnable() {
            @Override
            public void run() {
                fillChips(act, mediaRow, MEDIA_LABELS, true, mediaIdx[0], rp, idx -> {
                    mediaIdx[0] = idx;
                    MogramSettings.setInt("saveinator.media", idx);
                    boolean hasVideo = (idx == 0 || idx == 1);
                    lblQual.setVisibility(hasVideo ? View.VISIBLE : View.GONE);
                    qualScroll.setVisibility(hasVideo ? View.VISIBLE : View.GONE);
                    run();
                });
                fillChips(act, qualRow, QUALITY_LABELS, false, qualIdx[0], rp, idx -> {
                    qualIdx[0] = idx;
                    MogramSettings.setInt("saveinator.quality", idx);
                    run();
                });
            }
        };
        boolean hasVideoInit = (mediaIdx[0] == 0 || mediaIdx[0] == 1);
        lblQual.setVisibility(hasVideoInit ? View.VISIBLE : View.GONE);
        qualScroll.setVisibility(hasVideoInit ? View.VISIBLE : View.GONE);
        refreshChips.run();

        TextView downloadBtn = MogUi.makePillButton(act, MogUi.str(act, "MogSaveDownload"), MogUi.PILL_ACTIVE, rp);
        downloadBtn.setOnClickListener(v -> {
            downloadBtn.setEnabled(false);
            downloadBtn.setAlpha(0.6f);
            statusTv.setVisibility(View.VISIBLE);
            statusTv.setText(MogUi.str(act, "MogSaveWorking"));

            SaveinatorClient.download(url, mediaIdx[0], qualIdx[0], new SaveinatorClient.Callback() {
                @Override
                public void onStatus(String message) {
                    statusTv.setText(MogUi.str(act, "MogSaveDownloading") + " " + message);
                }

                @Override
                public void onComplete(SaveinatorClient.Result result) {
                    sheet.dismiss();
                    deliverToChat(fragment, dialogId, result);
                }

                @Override
                public void onError(String message) {
                    downloadBtn.setEnabled(true);
                    downloadBtn.setAlpha(1f);
                    statusTv.setText(MogUi.str(act, message));
                }
            });
        });
        root.addView(downloadBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 46));

        sheet.setCustomView(root);
        sheet.show();
    }

    private interface IntCb {
        void onPick(int idx);
    }

    private static TextView makeSectionLabel(Context ctx, String text, Theme.ResourcesProvider rp) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
        return tv;
    }

    private static void fillChips(Context ctx, LinearLayout row, String[] labels, boolean resKeys, int selected, Theme.ResourcesProvider rp, IntCb cb) {
        row.removeAllViews();
        int accent = MogUi.accentColor(rp);
        int neutral = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp), 0.16f);
        int black = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp);
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            TextView chip = new TextView(ctx);
            chip.setText(resKeys ? MogUi.str(ctx, labels[i]) : labels[i]);
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            chip.setTypeface(AndroidUtilities.bold());
            boolean sel = (i == selected);
            chip.setTextColor(sel ? 0xffffffff : black);
            chip.setPadding(dp(12), dp(7), dp(12), dp(7));
            chip.setBackground(MogUi.roundRect(sel ? accent : neutral, 16));
            chip.setOnClickListener(v -> cb.onPick(idx));
            row.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
        }
    }

    private static void deliverToChat(BaseFragment fragment, long dialogId, SaveinatorClient.Result result) {
        if (fragment == null) {
            return;
        }
        int account = fragment.getCurrentAccount();
        for (SaveinatorClient.DownloadedItem item : result.files) {
            String path = item.file.getAbsolutePath();
            if (item.contentType.startsWith("image/")) {
                SendMessagesHelper.prepareSendingPhoto(
                    fragment.getAccountInstance(), path, null, dialogId,
                    null, null, null, null, null, null, null, 0, null, true, 0, 0, null
                );
            } else {
                SendMessagesHelper.prepareSendingDocument(
                    fragment.getAccountInstance(), path, path, null, null, item.contentType, dialogId,
                    null, null, null, null, null, true, 0, null, null, false
                );
            }
        }
        if (!TextUtils.isEmpty(result.text)) {
            SendMessagesHelper.getInstance(account).sendMessage(
                SendMessagesHelper.SendMessageParams.of(result.text, dialogId, null, null, null, true, null, null, null, false, 0, 0, null, false)
            );
        }
        BulletinFactory.of(fragment).createSimpleBulletin(R.raw.done, MogUi.str(fragment.getContext(), "MogSaveDone")).show();
    }
}
