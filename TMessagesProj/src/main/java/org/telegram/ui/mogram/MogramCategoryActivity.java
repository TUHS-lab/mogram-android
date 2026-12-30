// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.app.TimePickerDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.MogramPresetCodec;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.messenger.mogram.MogramSettingsRegistry;
import org.telegram.messenger.mogram.PrivacyLockController;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Category settings page rendered dynamically from MogramSettingsRegistry.
 */
public final class MogramCategoryActivity extends UniversalFragment implements MogramSettings.Listener {
    private static final int REQ_EXPORT_MOGSET = 9101;
    private static final int REQ_IMPORT_MOGSET = 9102;

    private final String categoryId;
    private String searchQuery = "";
    private final Map<String, Integer> sectionPositions = new LinkedHashMap<>();
    private final Runnable refreshRows = () -> {
        if (listView != null && listView.adapter != null) listView.adapter.update(false);
    };

    private void requestRefresh() {
        AndroidUtilities.cancelRunOnUIThread(refreshRows);
        AndroidUtilities.runOnUIThread(refreshRows, 16);
    }

    public MogramCategoryActivity(String categoryId) {
        this(categoryId, "");
    }

    public MogramCategoryActivity(String categoryId, String initialQuery) {
        this.categoryId = categoryId != null ? categoryId : MogramSettingsRegistry.CAT_LOOK;
        this.searchQuery = initialQuery != null ? initialQuery : "";
    }

    @Override
    public boolean onFragmentCreate() {
        MogramSettings.addListener(this);
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        MogramSettings.removeListener(this);
        AndroidUtilities.cancelRunOnUIThread(refreshRows);
        super.onFragmentDestroy();
    }

    @Override
    public void onSettingChanged(String key) {
        requestRefresh();
    }

    @Override
    public View createView(Context context) {
        View root = super.createView(context);
        listView.setSections(dp(MogUi.OUTER_SIDE_DP), dp(MogUi.CARD_RADIUS_DP), false);
        listView.setItemAnimator(null);
        actionBar.setCastShadows(false);

        ActionBarMenu menu = actionBar.createMenu();
        ActionBarMenuItem searchItem = menu.addItem(0, R.drawable.outline_header_search, resourceProvider)
            .setIsSearchField(true)
            .setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                @Override
                public void onSearchCollapse() {
                    searchQuery = "";
                    requestRefresh();
                }

                @Override
                public void onTextChanged(EditText editText) {
                    searchQuery = editText.getText().toString();
                    AndroidUtilities.cancelRunOnUIThread(refreshRows);
                    AndroidUtilities.runOnUIThread(refreshRows, searchQuery.isEmpty() ? 0 : 110);
                }
            });
        searchItem.setSearchFieldHint(LocaleController.getString(R.string.Search));
        if (!TextUtils.isEmpty(searchQuery)) {
            // Opening the field dispatches an empty text change before the initial query.
            String initial = searchQuery;
            searchItem.openSearch(false);
            searchItem.setSearchFieldText(initial, false);
        }
        return root;
    }

    @Override
    protected CharSequence getTitle() {
        MogramSettingsRegistry.CategoryMeta meta = MogramSettingsRegistry.findCategory(categoryId);
        return meta != null ? MogUi.str(getContext(), meta.titleRes) : MogUi.str(getContext(), "MogramHubTitle");
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        Context ctx = getContext();
        sectionPositions.clear();

        if (MogramSettingsRegistry.CAT_TOOLS.equals(categoryId) && TextUtils.isEmpty(searchQuery)) {
            items.add(UItem.asButton(-9105, R.drawable.outline_attach_camera_24, MogUi.str(ctx, "MogShotPreview")));
        }

        if (MogramSettingsRegistry.CAT_LOOK.equals(categoryId) && TextUtils.isEmpty(searchQuery)) {
            items.add(UItem.asCustomShadow(makeLookChipsBar(ctx)));
            items.add(UItem.asButton(-9103, R.drawable.msg_photoeditor, MogUi.str(ctx, "MogLocalCover")));
            long owner = getUserConfig().getClientUserId();
            items.add(UItem.asButton(-9106, R.drawable.msg_photos, MogUi.str(ctx,
                    BannerSync.enabled(owner) ? "MogCloudOn" : "MogCloudOff")));
            if (MogAppearance.local(owner).isFile())
                items.add(UItem.asButton(-9107,R.drawable.msg_mini_upload,MogUi.str(ctx,"MogPublishCover")));
            items.add(UItem.asButton(-9104, R.drawable.msg_payment_card, MogUi.str(ctx, "MogCardTheme")));
        }

        List<MogramSettingsRegistry.Entry> rawEntries = MogramSettingsRegistry.entriesForCategory(categoryId);
        Map<String, List<MogramSettingsRegistry.Entry>> sections = new LinkedHashMap<>();
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);

        for (MogramSettingsRegistry.Entry entry : rawEntries) {
            if (entry.hidden) {
                continue;
            }
            if (!TextUtils.isEmpty(q)) {
                String t = MogUi.str(ctx, entry.titleRes).toLowerCase(Locale.ROOT);
                String d = MogUi.str(ctx, entry.descriptionRes).toLowerCase(Locale.ROOT);
                String k = entry.key.toLowerCase(Locale.ROOT);
                String section = MogUi.str(ctx, entry.sectionTitleRes).toLowerCase(Locale.ROOT);
                if (!t.contains(q) && !d.contains(q) && !k.contains(q) && !section.contains(q)) {
                    continue;
                }
            }
            sections.computeIfAbsent(entry.sectionId, k -> new ArrayList<>()).add(entry);
        }

        if (sections.isEmpty()) {
            items.add(UItem.asShadow(MogUi.str(ctx, "MogSearchNoResults")));
            return;
        }

        for (Map.Entry<String, List<MogramSettingsRegistry.Entry>> sec : sections.entrySet()) {
            List<MogramSettingsRegistry.Entry> group = sec.getValue();
            MogramSettingsRegistry.Entry headEntry = group.get(0);
            sectionPositions.put(sec.getKey(), items.size());

            MogSectionHeaderCell header = new MogSectionHeaderCell(ctx, resourceProvider);
            boolean canResetSection = MogramSettings.isSectionChanged(categoryId, sec.getKey());
            header.bind(MogUi.str(ctx, headEntry.sectionTitleRes), canResetSection, v -> {
                MogramSettings.resetSection(categoryId, sec.getKey());
                requestRefresh();
            });
            items.add(UItem.asCustom(header));

            String note = "";
            for (MogramSettingsRegistry.Entry entry : group) {
                if (!TextUtils.isEmpty(entry.sectionNoteRes)) {
                    note = MogUi.str(ctx, entry.sectionNoteRes);
                }
                if (!TextUtils.isEmpty(entry.dependsOn) && !MogramSettings.getBool(entry.dependsOn) && TextUtils.isEmpty(q)) {
                    continue;
                }
                MogSettingRowCell cell = new MogSettingRowCell(ctx, resourceProvider);
                String overrideVal = null;
                if ("ghost.schedule_label".equals(entry.key)) {
                    overrideVal = formatScheduleValue(ctx);
                } else if ("ghost.exceptions_ui".equals(entry.key)) {
                    int cnt = MogramSettings.getReadExceptions().size();
                    overrideVal = cnt > 0 ? String.valueOf(cnt) : MogUi.str(ctx, "MogNone");
                } else if ("privacy.lock_all".equals(entry.key)) {
                    overrideVal = PrivacyLockController.isLocked(currentAccount)
                        ? MogUi.str(ctx, "MogActive")
                        : MogUi.str(ctx, "MogOpen");
                } else if ("snippets.manage".equals(entry.key)) {
                    int cnt = org.telegram.messenger.mogram.SnippetsStore.names().size();
                    overrideVal = cnt > 0 ? String.valueOf(cnt) : MogUi.str(ctx, "MogNone");
                } else if ("commands.aliases_ui".equals(entry.key)) {
                    int cnt = org.telegram.messenger.mogram.QuickCommandsParser.parseAliases(MogramSettings.getString("commands.aliases")).size();
                    overrideVal = cnt > 0 ? String.valueOf(cnt) : MogUi.str(ctx, "MogNone");
                }
                cell.bind(entry, searchQuery, overrideVal, () -> {
                    org.telegram.messenger.mogram.MogramAppearance.onSettingChanged(entry.key);
                    if (entry.requiresRestart) {
                        MogUi.scheduleRestartPrompt(this);
                    }
                    requestRefresh();
                }, v -> handleEntryClick(entry));
                items.add(UItem.asCustom(cell));
            }
            items.add(UItem.asShadow(TextUtils.isEmpty(note) ? null : note));
        }
    }

    private View makeLookChipsBar(Context ctx) {
        HorizontalScrollView scroll = new HorizontalScrollView(ctx);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(MogUi.OUTER_SIDE_DP), dp(6), dp(MogUi.OUTER_SIDE_DP), dp(6));

        addChip(ctx, row, MogUi.str(ctx, "MogChipBubbles"), "look_chat");
        addChip(ctx, row, MogUi.str(ctx, "MogChipColors"), "look_colors");
        addChip(ctx, row, MogUi.str(ctx, "MogChipAvatars"), "look_avatars");
        addChip(ctx, row, MogUi.str(ctx, "MogChipEffects"), "look_effects");

        scroll.addView(row);
        return scroll;
    }

    private void addChip(Context ctx, LinearLayout row, String label, String targetSection) {
        TextView chip = new TextView(ctx);
        chip.setText(label);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        chip.setTypeface(AndroidUtilities.bold());
        int black = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider);
        int bg = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider), 0.16f);
        chip.setTextColor(black);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(14), dp(6), dp(14), dp(6));
        chip.setMinimumHeight(dp(32));
        chip.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(16), bg, Theme.multAlpha(black, 0.15f)));
        MogUi.pressFeedback(chip);
        chip.setOnClickListener(v -> {
            Integer pos = sectionPositions.get(targetSection);
            if (pos != null && listView != null) {
                if (listView.getLayoutManager() == null) return;
                androidx.recyclerview.widget.LinearSmoothScroller scroller =
                        new androidx.recyclerview.widget.LinearSmoothScroller(ctx) {
                    @Override protected int getVerticalSnapPreference() { return SNAP_TO_START; }
                };
                scroller.setTargetPosition(pos);
                listView.getLayoutManager().startSmoothScroll(scroller);
            }
        });
        row.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 32, 0, 0, 8, 0));
    }

    private String formatScheduleValue(Context ctx) {
        if (!MogramSettings.getBool("ghost.schedule")) {
            return MogUi.str(ctx, "MogOff");
        }
        return MogramSettings.getString("ghost.schedule_from") + " - " + MogramSettings.getString("ghost.schedule_to");
    }

    private void handleEntryClick(MogramSettingsRegistry.Entry entry) {
        if (!entry.availableOnAndroid) {
            return;
        }
        switch (entry.kind) {
            case BOOL:
                MogramSettings.setBool(entry.key, !MogramSettings.getBool(entry.key));
                org.telegram.messenger.mogram.MogramAppearance.onSettingChanged(entry.key);
                if (entry.requiresRestart) {
                    MogUi.scheduleRestartPrompt(this);
                }
                requestRefresh();
                break;
            case CHOICE:
                showChoiceDialog(entry);
                break;
            case COLOR:
                MogUi.showColorPickerDialog(
                    getParentActivity(),
                    resourceProvider,
                    MogUi.str(getContext(), entry.titleRes),
                    MogramSettings.getString(entry.key),
                    color -> {
                        MogramSettings.setString(entry.key, color);
                        org.telegram.messenger.mogram.MogramAppearance.onSettingChanged(entry.key);
                        if (entry.requiresRestart) {
                            MogUi.scheduleRestartPrompt(this);
                        }
                        requestRefresh();
                    }
                );
                break;
            case STRING:
                showStringDialog(entry);
                break;
            case ACTION:
                handleAction(entry.key);
                break;
            case INT:
                break;
        }
    }

    private void handleAction(String key) {
        if ("ghost.schedule_label".equals(key)) {
            showGhostScheduleDialog();
        } else if ("ghost.exceptions_ui".equals(key)) {
            MogGhostExceptionsDialog.show(this, this::requestRefresh);
        } else if ("privacy.lock_all".equals(key)) {
            MogPrivacyLockDialog.show(this, this::requestRefresh);
        } else if ("snippets.manage".equals(key)) {
            presentFragment(new SnippetsManagerActivity());
        } else if ("commands.aliases_ui".equals(key)) {
            presentFragment(new CommandAliasesActivity());
        } else if ("feed.open".equals(key)) {
            presentFragment(new MogramFeedActivity());
        } else if ("misc.ping_dc".equals(key)) {
            DcPingDialog.show(this);
        } else if ("misc.stars_stats".equals(key)) {
            StarsStatsSheet.show(this);
        } else if ("history.browser".equals(key)) {
            presentFragment(new MogramHistoryActivity());
        } else if ("history.filters_ui".equals(key)) {
            presentFragment(new RegexFiltersActivity());
        } else if ("passcode.fake_manage".equals(key)) {
            presentFragment(new FakePasscodeActivity());
        } else if ("player.open_hub".equals(key)) {
            MogramPlayerActivity.open(this);
        } else if ("player.eq_ui".equals(key)) {
            AudioFilterController.showEqualizerDialog(getParentActivity(), resourceProvider, this::requestRefresh);
        } else if ("soundcloud.account".equals(key)) {
            if (org.telegram.messenger.mogram.SoundCloudClient.isSignedIn()) {
                Context ctx = getParentActivity();
                if (ctx != null) {
                    new AlertDialog.Builder(ctx, resourceProvider)
                        .setTitle(MogUi.str(ctx, "MogSoundCloudLogin"))
                        .setMessage(MogUi.str(ctx, "MogSoundCloudConnected") + ": " + org.telegram.messenger.mogram.SoundCloudClient.getUsername())
                        .setNeutralButton(MogUi.str(ctx, "MogSoundCloudLogout"), (d, w) -> {
                            org.telegram.messenger.mogram.SoundCloudClient.clearSession();
                            android.webkit.CookieManager.getInstance().removeAllCookies(null);
                            requestRefresh();
                        })
                        .setPositiveButton(LocaleController.getString(R.string.OK), null)
                        .show();
                }
            } else {
                presentFragment(new SoundCloudLoginActivity(this::requestRefresh));
            }
        } else if ("update.check".equals(key)) {
            org.telegram.messenger.mogram.MogramUpdater.check(this);
        } else if ("system.export_mogset".equals(key)) {
            startExportMogset();
        } else if ("system.import_mogset".equals(key)) {
            startImportMogset();
        } else if ("system.reset_all".equals(key)) {
            confirmResetAll();
        }
    }

    private CharSequence shapeLabel(Context context, String label, int shape, boolean selected) {
        final int size = dp(22);
        android.graphics.Bitmap mask = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        int color = selected ? MogUi.accentColor(resourceProvider)
                : Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider);
        paint.setColor(color);
        new android.graphics.Canvas(mask).drawPath(AvatarShapeRenderer.getPath(shape, 1, 1, size - 2, size - 2), paint);
        android.text.SpannableString text = new android.text.SpannableString("\uFFFC   " + label);
        text.setSpan(new android.text.style.ImageSpan(context, mask, android.text.style.DynamicDrawableSpan.ALIGN_BOTTOM),
                0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (selected) {
            text.setSpan(new android.text.style.ForegroundColorSpan(color), 1, text.length(),
                    android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return text;
    }

    private void showChoiceDialog(MogramSettingsRegistry.Entry entry) {
        Context ctx = getParentActivity();
        if (ctx == null || entry.choiceRes.length == 0) {
            return;
        }
        CharSequence[] labels = new CharSequence[entry.choiceRes.length];
        for (int i = 0; i < entry.choiceRes.length; i++) {
            String label = MogUi.str(ctx, entry.choiceRes[i]);
            labels[i] = entry.key.startsWith("look.avatar_shape_")
                    ? shapeLabel(ctx, label, i, i == MogramSettings.getInt(entry.key)) : label;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, resourceProvider);
        builder.setTitle(MogUi.str(ctx, entry.titleRes));
        builder.setItems(labels, (d, which) -> {
            MogramSettings.setInt(entry.key, which);
            org.telegram.messenger.mogram.MogramAppearance.onSettingChanged(entry.key);
            if ("player.audio_filter".equals(entry.key)) {
                AudioFilterController.onSettingChanged();
            }
            if ("look.app_icon".equals(entry.key)) {
                org.telegram.ui.LauncherIconController.LauncherIcon[] icons =
                    org.telegram.ui.LauncherIconController.LauncherIcon.values();
                if (which >= 0 && which < icons.length) {
                    org.telegram.ui.LauncherIconController.setIcon(icons[which]);
                }
            }
            if (entry.requiresRestart) {
                MogUi.scheduleRestartPrompt(this);
            }
            requestRefresh();
        });
        builder.show();
    }

    private void showStringDialog(MogramSettingsRegistry.Entry entry) {
        Context ctx = getParentActivity();
        if (ctx == null) {
            return;
        }
        EditText input = new EditText(ctx);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setText(MogramSettings.getString(entry.key));
        input.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        input.setPadding(dp(16), dp(12), dp(16), dp(12));

        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, resourceProvider);
        builder.setTitle(MogUi.str(ctx, entry.titleRes));
        builder.setView(input);
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
            MogramSettings.setString(entry.key, input.getText().toString());
            if (entry.requiresRestart) {
                MogUi.scheduleRestartPrompt(this);
            }
            requestRefresh();
        });
        builder.show();
    }

    private void showGhostScheduleDialog() {
        Context ctx = getParentActivity();
        if (ctx == null) {
            return;
        }
        String[] keys = {"ghost.schedule", "ghost.sched_read", "ghost.sched_online", "ghost.sched_typing", "ghost.sched_stories"};
        String[] labels = {
            MogUi.str(ctx, "MogGhostScheduleEnabled"),
            MogUi.str(ctx, "MogGhostDontRead"),
            MogUi.str(ctx, "MogGhostHideOnline"),
            MogUi.str(ctx, "MogGhostHideTyping"),
            MogUi.str(ctx, "MogGhostHideStories")
        };
        boolean[] checked = new boolean[keys.length];
        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(20), dp(8), dp(20), dp(4));

        for (int i = 0; i < keys.length; i++) {
            final int idx = i;
            checked[idx] = MogramSettings.getBool(keys[idx]);

            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(8), 0, dp(8));

            TextView tv = new TextView(ctx);
            tv.setText(labels[idx]);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
            row.addView(tv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 12, 0));

            org.telegram.ui.Components.Switch sw = new org.telegram.ui.Components.Switch(ctx, resourceProvider);
            sw.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
            sw.setChecked(checked[idx], false);
            sw.setClickable(false);
            sw.setFocusable(false);
            row.addView(sw, LayoutHelper.createLinear(44, 28));

            row.setOnClickListener(v -> {
                checked[idx] = !checked[idx];
                sw.setChecked(checked[idx], true);
            });
            container.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, resourceProvider);
        builder.setTitle(MogUi.str(ctx, "MogGhostSchedule") + " (" + MogramSettings.getString("ghost.schedule_from") + " - " + MogramSettings.getString("ghost.schedule_to") + ")");
        builder.setView(container);
        builder.setNeutralButton(LocaleController.getString(R.string.MogramScheduleTime), (d, w) -> {
            for (int i = 0; i < keys.length; i++) {
                MogramSettings.setBool(keys[i], checked[i]);
            }
            pickScheduleTimes();
        });
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
            for (int i = 0; i < keys.length; i++) {
                MogramSettings.setBool(keys[i], checked[i]);
            }
            requestRefresh();
        });
        builder.show();
    }

    private void pickScheduleTimes() {
        Activity act = getParentActivity();
        if (act == null) {
            return;
        }
        int from = MogramSettings.minute("ghost.schedule_from", 23 * 60);
        new TimePickerDialog(act, (p1, h1, m1) -> {
            MogramSettings.setMinute("ghost.schedule_from", h1 * 60 + m1);
            int to = MogramSettings.minute("ghost.schedule_to", 7 * 60);
            new TimePickerDialog(act, (p2, h2, m2) -> {
                MogramSettings.setMinute("ghost.schedule_to", h2 * 60 + m2);
                requestRefresh();
            }, to / 60, to % 60, true).show();
        }, from / 60, from % 60, true).show();
    }

    private void startExportMogset() {
        try {
            Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("application/json");
            intent.putExtra(Intent.EXTRA_TITLE, "mogram.mogset");
            startActivityForResult(intent, REQ_EXPORT_MOGSET);
        } catch (Throwable e) {
            FileLog.e(e);
            BulletinFactory.of(this).createErrorBulletin(MogUi.str(getContext(), "MogExportFailed")).show();
        }
    }

    private void startImportMogset() {
        try {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            intent.addCategory(Intent.CATEGORY_OPENABLE);
            intent.setType("*/*");
            startActivityForResult(intent, REQ_IMPORT_MOGSET);
        } catch (Throwable e) {
            FileLog.e(e);
            BulletinFactory.of(this).createErrorBulletin(MogUi.str(getContext(), "MogImportFailed")).show();
        }
    }

    private void confirmResetAll() {
        Context ctx = getParentActivity();
        if (ctx == null) {
            return;
        }
        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, resourceProvider);
        builder.setTitle(MogUi.str(ctx, "MogResetAllConfirmTitle"));
        builder.setMessage(MogUi.str(ctx, "MogResetAllConfirmDesc"));
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(MogUi.str(ctx, "MogReset"), (d, w) -> {
            MogramSettings.resetAll();
            requestRefresh();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, MogUi.str(ctx, "MogResetAllDone")).show();
        });
        builder.show();
    }

    @Override
    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {
        super.onActivityResultFragment(requestCode, resultCode, data);
        if (resultCode != Activity.RESULT_OK || data == null || data.getData() == null || getParentActivity() == null) {
            return;
        }
        Uri uri = data.getData();
        if (requestCode == 9103) {
            saveCover(uri);
        } else if (requestCode == REQ_EXPORT_MOGSET) {
            try (OutputStream out = getParentActivity().getContentResolver().openOutputStream(uri)) {
                if (out != null) {
                    out.write(MogramSettings.exportMogset().getBytes(StandardCharsets.UTF_8));
                    out.flush();
                    BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, MogUi.str(getContext(), "MogExportDone")).show();
                }
            } catch (Throwable e) {
                FileLog.e(e);
                BulletinFactory.of(this).createErrorBulletin(MogUi.str(getContext(), "MogExportFailed")).show();
            }
        } else if (requestCode == REQ_IMPORT_MOGSET) {
            try (InputStream in = getParentActivity().getContentResolver().openInputStream(uri)) {
                if (in == null) {
                    return;
                }
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                int n;
                while ((n = in.read(buf)) > 0 && baos.size() < 2 * 1024 * 1024) {
                    baos.write(buf, 0, n);
                }
                final String json = new String(baos.toByteArray(), StandardCharsets.UTF_8);
                MogramPresetCodec.ParseResult preview = MogramSettings.previewMogset(json);
                if (!preview.ok) {
                    String errMsg = resolveImportError(getContext(), preview.errorCode);
                    BulletinFactory.of(this).createErrorBulletin(errMsg).show();
                    return;
                }
                showImportConfirmDialog(json, preview.summary);
            } catch (Throwable e) {
                FileLog.e(e);
                BulletinFactory.of(this).createErrorBulletin(MogUi.str(getContext(), "MogImportFailed")).show();
            }
        }
    }

    private void showImportConfirmDialog(String json, MogramPresetCodec.ImportSummary summary) {
        Context ctx = getParentActivity();
        if (ctx == null) {
            return;
        }
        String msg = String.format(
            Locale.getDefault(),
            MogUi.str(ctx, "MogImportSummaryFmt"),
            summary.changed,
            summary.unknown,
            summary.invalid
        );
        AlertDialog.Builder builder = new AlertDialog.Builder(ctx, resourceProvider);
        builder.setTitle(MogUi.str(ctx, "MogImportPreviewTitle"));
        builder.setMessage(msg);
        builder.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        builder.setPositiveButton(MogUi.str(ctx, "MogImportApply"), (d, w) -> {
            MogramSettings.importMogset(json);
            requestRefresh();
            BulletinFactory.of(this).createSimpleBulletin(R.raw.contact_check, MogUi.str(ctx, "MogImportDone")).show();
        });
        builder.show();
    }

    private static String resolveImportError(Context ctx, String code) {
        if (MogramPresetCodec.ERR_WRONG_FORMAT.equals(code)) {
            return MogUi.str(ctx, "MogImportErrFormat");
        }
        if (MogramPresetCodec.ERR_NEWER_VERSION.equals(code)) {
            return MogUi.str(ctx, "MogImportErrVersion");
        }
        if (MogramPresetCodec.ERR_NO_VALUES.equals(code)) {
            return MogUi.str(ctx, "MogImportErrValues");
        }
        return MogUi.str(ctx, "MogImportErrNotObject");
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
        if (item.id == -9105) {
            presentFragment(MogramQuoteActivity.sample(currentAccount, getContext()));
            return;
        }
        Context c = getContext();
        if (item.id == -9106 || item.id == -9107) {
            long owner = getUserConfig().getClientUserId();
            boolean publish = item.id == -9107;
            if (!publish && BannerSync.enabled(owner)) {
                BannerSync.enable(owner,false);
                listView.adapter.update(true);
                return;
            }
            showDialog(new AlertDialog.Builder(c).setTitle(MogUi.str(c,publish ? "MogPublishCover":"MogCloudOff"))
                    .setMessage(MogUi.str(c,publish ? "MogPublishAsk":"MogCloudAsk"))
                    .setPositiveButton(LocaleController.getString(R.string.OK),(d,i) -> {
                        if (getUserConfig().getClientUserId()!=owner) return;
                        if (publish) BannerSync.publish(owner,MogAppearance.local(owner),ok ->
                                android.widget.Toast.makeText(c,MogUi.str(c,ok ? "MogPublished":"MogUploadFailed"),1).show());
                        else { BannerSync.enable(owner,true); listView.adapter.update(true); }
                    }).setNegativeButton(LocaleController.getString(R.string.Cancel),null).create());
            return;
        }
        if (item.id == -9103) {
            showDialog(new AlertDialog.Builder(c).setTitle(MogUi.str(c, "MogLocalCover"))
                    .setItems(new String[]{MogUi.str(c, "MogCoverFile"), MogUi.str(c, "MogCoverReset")}, (dialog, index) -> {
                        if (index == 0) {
                            startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                                    .setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/mp4"}), 9103);
                        } else saveCover(null);
                    }).create());
        } else if (item.id == -9104) {
            showDialog(new AlertDialog.Builder(c).setTitle(MogUi.str(c, "MogCardTheme"))
                    .setItems(new String[]{MogUi.str(c, "MogStockCard"), MogUi.str(c, "MogGraphiteCard"),
                            MogUi.str(c, "MogJadeCard"), MogUi.str(c, "MogCopperCard")}, (dialog, index) -> {
                        MogAppearance.selectCard(getUserConfig().getClientUserId(), index);
                        showSaved(true);
                    }).create());
        }
    }

    private void saveCover(Uri uri) {
        MogAppearance.save(getUserConfig().getClientUserId(), uri, this::showSaved);
    }

    private void showSaved(boolean ok) {
        if (ok && listView != null) listView.adapter.update(true);
        if (getParentActivity() != null && fragmentView != null) {
            android.widget.Toast.makeText(getContext(), MogUi.str(getContext(), ok ? "MogLookSaved" : "MogCoverError"),
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
