// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.browser.Browser;
import org.telegram.messenger.mogram.MogramSettingsRegistry;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.UItem;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UniversalFragment;

import java.util.ArrayList;
import java.util.Locale;

/**
 * Root Mogram hub matching Desktop MogramSettings (categories, global search, links, attribution).
 */
public final class MogramSettingsActivity extends UniversalFragment {
    private static final int ID_DESKTOP = 202;
    private static final int ID_ANDROID_SRC = 203;

    private String searchQuery = "";
    private final Runnable updateResults = () -> {
        if (listView != null && listView.adapter != null) {
            listView.adapter.update(false);
            listView.scrollToPosition(0);
        }
    };

    private void filter(String query) {
        if (searchQuery.equals(query)) return;
        searchQuery = query;
        AndroidUtilities.cancelRunOnUIThread(updateResults);
        AndroidUtilities.runOnUIThread(updateResults, query.isEmpty() ? 0 : 110);
    }


    @Override
    public boolean onFragmentCreate() {
        return super.onFragmentCreate();
    }

    @Override
    public void onFragmentDestroy() {
        AndroidUtilities.cancelRunOnUIThread(updateResults);
        super.onFragmentDestroy();
    }

    @Override
    public View createView(Context context) {
        View root = super.createView(context);
        listView.setSections(dp(MogUi.OUTER_SIDE_DP), dp(MogUi.CARD_RADIUS_DP), false);
        actionBar.setCastShadows(false);

        ActionBarMenu menu = actionBar.createMenu();
        ActionBarMenuItem searchItem = menu.addItem(0, R.drawable.outline_header_search, resourceProvider)
            .setIsSearchField(true)
            .setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                @Override
                public void onSearchCollapse() {
                    filter("");
                }

                @Override
                public void onTextChanged(EditText editText) {
                    filter(editText.getText().toString());
                }
            });
        searchItem.setSearchFieldHint(LocaleController.getString(R.string.Search));
        return root;
    }

    @Override
    protected CharSequence getTitle() {
        return MogUi.str(getContext(), "MogramHubTitle");
    }

    @Override
    protected void fillItems(ArrayList<UItem> items, UniversalAdapter adapter) {
        Context ctx = getContext();
        String q = searchQuery.trim().toLowerCase(Locale.ROOT);

        if (!TextUtils.isEmpty(q)) {
            boolean any = false;
            for (MogramSettingsRegistry.Entry entry : MogramSettingsRegistry.entries()) {
                if (entry.hidden) {
                    continue;
                }
                String title = MogUi.str(ctx, entry.titleRes);
                String desc = MogUi.str(ctx, entry.descriptionRes);
                String sec = MogUi.str(ctx, entry.sectionTitleRes);
                if (title.toLowerCase(Locale.ROOT).contains(q)
                        || desc.toLowerCase(Locale.ROOT).contains(q)
                        || sec.toLowerCase(Locale.ROOT).contains(q)
                        || entry.key.toLowerCase(Locale.ROOT).contains(q)) {
                    MogSettingRowCell cell = new MogSettingRowCell(ctx, resourceProvider);
                    cell.bind(entry, searchQuery, null, () -> {
                        org.telegram.messenger.mogram.MogramAppearance.onSettingChanged(entry.key);
                        if (entry.requiresRestart) MogUi.scheduleRestartPrompt(this);
                        listView.adapter.update(false);
                    }, v -> {
                        presentFragment(new MogramCategoryActivity(entry.category, searchQuery));
                    });
                    items.add(UItem.asCustom(cell));
                    any = true;
                }
            }
            if (!any) {
                items.add(UItem.asShadow(MogUi.str(ctx, "MogSearchNoResults")));
            }
            return;
        }

        items.add(UItem.asCustom(shortcuts(ctx)));
        items.add(UItem.asShadow(null));

        for (MogramSettingsRegistry.CategoryMeta cat : MogramSettingsRegistry.categories()) {
            if (MogramSettingsRegistry.CAT_PRIVACY.equals(cat.id)
                    || MogramSettingsRegistry.CAT_SYSTEM.equals(cat.id)) {
                items.add(UItem.asShadow(null));
            }
            items.add(UItem.asCustom(makeCategoryRow(ctx, cat)));
        }
        items.add(UItem.asShadow(null));

        items.add(UItem.asCustom(makeLinkRow(ctx, ID_DESKTOP, MogUi.str(ctx, "MogDesktopSource"), "🔗", 0xff2a64c8, "https://github.com/TUHS-lab/mogram")));
        items.add(UItem.asCustom(makeLinkRow(ctx, ID_ANDROID_SRC, LocaleController.getString(R.string.MogramSource), "📄", 0xff8e8e93, "https://github.com/TUHS-lab/mogram-android")));
        items.add(UItem.asShadow(LocaleController.getString(R.string.MogramAttribution)));
    }

    // Два вида плагинов: движок exteraGram и командные плагины Mogram в формате ПК.
    private void showPluginKinds(Context context) {
        showDialog(new org.telegram.ui.ActionBar.AlertDialog.Builder(context, resourceProvider)
                .setTitle(LocaleController.getString(R.string.Plugins))
                .setItems(new CharSequence[]{
                        LocaleController.getString(R.string.MogPluginsKindEngine),
                        LocaleController.getString(R.string.MogPluginsKindDesktop)
                }, (dialog, which) -> presentFragment(which == 0
                        ? new com.exteragram.messenger.plugins.ui.PluginsActivity()
                        : new MogPluginsActivity()))
                .create());
    }

    private View shortcuts(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(6), dp(6), dp(6), dp(6));
        row.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        shortcut(row, R.drawable.bot_music, "MogMusicHubTitle", v -> MogramPlayerActivity.open(this));
        shortcut(row, R.drawable.msg_channel, "MogFeedTitle", v -> presentFragment(new MogramFeedActivity()));
        shortcut(row, R.drawable.msg_theme, "MogShortcutLook",
                v -> presentFragment(new MogramCategoryActivity(MogramSettingsRegistry.CAT_LOOK)));
        return row;
    }

    private void shortcut(LinearLayout row, int icon, String key, View.OnClickListener click) {
        Context context = row.getContext();
        TextView button = new TextView(context);
        button.setGravity(Gravity.CENTER);
        button.setText(MogUi.str(context, key));
        button.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        button.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        button.setTypeface(AndroidUtilities.bold());
        button.setMaxLines(2);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setPadding(dp(3), dp(10), dp(3), dp(8));
        android.graphics.drawable.Drawable glyph = context.getDrawable(icon).mutate();
        glyph.setColorFilter(MogUi.accentColor(resourceProvider), android.graphics.PorterDuff.Mode.SRC_IN);
        glyph.setBounds(0, 0, dp(24), dp(24));
        button.setCompoundDrawables(null, glyph, null, null);
        button.setCompoundDrawablePadding(dp(5));
        button.setBackground(MogUi.roundRect(Theme.multAlpha(button.getCurrentTextColor(), .055f), 14));
        button.setOnClickListener(click);
        MogUi.pressFeedback(button);
        row.addView(button, LayoutHelper.createLinear(0, LayoutHelper.MATCH_PARENT, 1f, 2, 0, 2, 0));
    }

    private View makeCategoryRow(Context ctx, MogramSettingsRegistry.CategoryMeta cat) {
        return makeIconRow(
            ctx,
            MogUi.str(ctx, cat.titleRes),
            cat.altEmoji,
            cat.id,
            cat.accentColor,
            !cat.availableOnAndroid ? MogUi.str(ctx, "MogComingSoon") : null,
            v -> {
                if (MogramSettingsRegistry.CAT_PLUGINS.equals(cat.id)) {
                    showPluginKinds(ctx);
                } else {
                    presentFragment(new MogramCategoryActivity(cat.id));
                }
            }
        );
    }

    private View makeLinkRow(Context ctx, int id, String title, String emoji, int color, String url) {
        return makeIconRow(ctx, title, emoji, String.valueOf(id), color, null, v -> Browser.openUrl(getParentActivity(), url));
    }

    private View makeIconRow(
            Context ctx,
            String title,
            String altEmoji,
            String iconKey,
            int plateColor,
            String badge,
            View.OnClickListener onClick) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(16), dp(11), dp(14), dp(11));
        row.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);

        FrameLayout plate = new FrameLayout(ctx);
        ImageView glyph = new ImageView(ctx);
        int icon;
        switch (iconKey) {
            case "important": icon = R.drawable.msg_info; break;
            case "plugins": icon = R.drawable.settings_features; break;
            case "look": icon = R.drawable.msg_theme; break;
            case "privacy": icon = R.drawable.settings_privacy; break;
            case "security": icon = R.drawable.msg_secret; break;
            case "history": icon = R.drawable.msg_delete; break;
            case "chats": icon = R.drawable.settings_chat; break;
            case "music": icon = R.drawable.bot_music; break;
            case "system": icon = R.drawable.msg_settings; break;
            case "tools": icon = R.drawable.msg_edit; break;
            case "commands": icon = R.drawable.menu_reply; break;
            case "203": icon = R.drawable.settings_devices; break;
            default: icon = R.drawable.msg_link;
        }
        glyph.setImageResource(icon);
        glyph.setColorFilter(0xffffffff);
        glyph.setScaleType(ImageView.ScaleType.FIT_CENTER);
        plate.addView(glyph, LayoutHelper.createFrame(20, 20, Gravity.CENTER));
        // тот же квадрат с градиентом, что и в основных настройках
        org.telegram.ui.SettingsActivity.SettingCell.Background background = new org.telegram.ui.SettingsActivity.SettingCell.Background();
        background.setColor(androidx.core.graphics.ColorUtils.blendARGB(plateColor, 0xffffffff, 0.14f), plateColor);
        plate.setBackground(background);
        row.addView(plate, LayoutHelper.createLinear(28, 28, 0, 0, 14, 0));

        TextView tv = new TextView(ctx);
        tv.setText(title);
        tv.setTypeface(AndroidUtilities.mogRegular());
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        tv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
        row.addView(tv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        if (!TextUtils.isEmpty(badge)) {
            int gray = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider);
            TextView bv = new TextView(ctx);
            bv.setText(badge);
            bv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
            bv.setTypeface(AndroidUtilities.bold());
            bv.setTextColor(gray);
            bv.setPadding(dp(7), dp(2), dp(7), dp(2));
            bv.setBackground(MogUi.roundRect(Theme.multAlpha(gray, 0.16f), 8));
            row.addView(bv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
        }

        ImageView chevron = new ImageView(ctx);
        chevron.setScaleX(LocaleController.isRTL ? -1f : 1f);
        chevron.setImageResource(R.drawable.msg_arrowright);
        chevron.setColorFilter(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider));
        row.addView(chevron, LayoutHelper.createLinear(20, 20));

        MogUi.pressFeedback(row);
        row.setOnClickListener(onClick);
        return row;
    }

    @Override
    protected void onClick(UItem item, View view, int position, float x, float y) {
    }

    @Override
    protected boolean onLongClick(UItem item, View view, int position, float x, float y) {
        return false;
    }
}
