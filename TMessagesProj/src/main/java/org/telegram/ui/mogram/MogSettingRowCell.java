// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Color;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.BackgroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.messenger.mogram.MogramSettingsRegistry;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.Switch;

import java.util.Locale;

/**
 * Reusable Desktop-style setting row cell supporting all registry kinds inside M3 cards.
 */
public final class MogSettingRowCell extends LinearLayout {
    private final Theme.ResourcesProvider resourcesProvider;
    private final LinearLayout textColumn;
    private final LinearLayout titleLine;
    private final TextView titleView;
    private final TextView badgeView;
    private final TextView descView;
    private final FrameLayout exampleSlot;
    private final SeekBar seekBar;

    private final ImageView resetButton;
    private final TextView valueView;
    private final View colorSwatch;
    private final Switch switchView;
    private final ImageView chevronView;

    private MogramSettingsRegistry.Entry currentEntry;

    public MogSettingRowCell(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
        setOrientation(VERTICAL);
        setMinimumHeight(dp(52));
        setPadding(dp(16), dp(12), dp(16), dp(12));
        MogUi.pressFeedback(this);

        LinearLayout topRow = new LinearLayout(context);
        topRow.setOrientation(HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        textColumn = new LinearLayout(context);
        textColumn.setOrientation(VERTICAL);

        titleLine = new LinearLayout(context);
        titleLine.setOrientation(HORIZONTAL);
        titleLine.setGravity(Gravity.CENTER_VERTICAL);

        titleView = new TextView(context);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16);
        titleView.setTypeface(AndroidUtilities.bold());
        titleLine.addView(titleView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

        badgeView = new TextView(context);
        badgeView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11);
        badgeView.setTypeface(AndroidUtilities.bold());
        badgeView.setPadding(dp(7), dp(2), dp(7), dp(2));
        badgeView.setVisibility(View.GONE);
        titleLine.addView(badgeView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 6, 0, 0, 0));

        textColumn.addView(titleLine, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        descView = new TextView(context);
        descView.setTypeface(AndroidUtilities.mogRegular());
        descView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        descView.setLineSpacing(dp(2), 1f);
        textColumn.addView(descView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        exampleSlot = new FrameLayout(context);
        exampleSlot.setVisibility(View.GONE);
        textColumn.addView(exampleSlot, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 0));

        topRow.addView(textColumn, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, 0, 0, 14, 0));

        resetButton = new ImageView(context);
        resetButton.setImageResource(R.drawable.msg_reset);
        resetButton.setScaleType(ImageView.ScaleType.CENTER);
        resetButton.setVisibility(View.GONE);
        topRow.addView(resetButton, LayoutHelper.createLinear(32, 32, 0, 0, 4, 0));

        valueView = new TextView(context);
        valueView.setTypeface(AndroidUtilities.mogRegular());
        valueView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        valueView.setFontFeatureSettings("tnum, lnum");
        valueView.setMaxWidth(dp(94));
        valueView.setMaxLines(2);
        valueView.setEllipsize(TextUtils.TruncateAt.END);
        valueView.setVisibility(View.GONE);
        topRow.addView(valueView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 6, 0));

        colorSwatch = new View(context);
        colorSwatch.setVisibility(View.GONE);
        topRow.addView(colorSwatch, LayoutHelper.createLinear(24, 24, 0, 0, 4, 0));

        switchView = new Switch(context, resourcesProvider);
        switchView.setColors(Theme.key_switchTrack, Theme.key_switchTrackChecked, Theme.key_windowBackgroundWhite, Theme.key_windowBackgroundWhite);
        switchView.setVisibility(View.GONE);
        switchView.setClickable(false);
        switchView.setFocusable(false);
        topRow.addView(switchView, LayoutHelper.createLinear(44, 28));

        chevronView = new ImageView(context);
        chevronView.setImageResource(R.drawable.msg_arrowright);
        chevronView.setScaleType(ImageView.ScaleType.CENTER);
        chevronView.setVisibility(View.GONE);
        topRow.addView(chevronView, LayoutHelper.createLinear(20, 20));

        addView(topRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        seekBar = new SeekBar(context);
        seekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(MogUi.accentColor(resourcesProvider)));
        seekBar.setThumbTintList(android.content.res.ColorStateList.valueOf(MogUi.accentColor(resourcesProvider)));
        seekBar.setVisibility(View.GONE);
        addView(seekBar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

        updateColors();
    }

    public void updateColors() {
        titleView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourcesProvider));
        int gray = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourcesProvider);
        descView.setTextColor(gray);
        valueView.setTextColor(MogUi.accentColor(resourcesProvider));
        chevronView.setColorFilter(gray);
        resetButton.setColorFilter(gray);
        resetButton.setBackground(Theme.createSimpleSelectorRoundRectDrawable(
            dp(16), Color.TRANSPARENT, Theme.multAlpha(gray, 0.2f)));
        badgeView.setTextColor(gray);
        badgeView.setBackground(MogUi.roundRect(Theme.multAlpha(gray, 0.16f), 8));
    }

    public void bind(
            MogramSettingsRegistry.Entry entry,
            String searchQuery,
            String overrideActionValue,
            Runnable onChanged,
            OnClickListener onRowClick) {
        this.currentEntry = entry;
        Context ctx = getContext();

        boolean depOk = TextUtils.isEmpty(entry.dependsOn) || MogramSettings.getBool(entry.dependsOn);
        boolean enabled = entry.availableOnAndroid && depOk;
        setAlpha(enabled ? 1f : 0.48f);

        String titleText = MogUi.str(ctx, entry.titleRes);
        String descText = entry.key.startsWith("look.avatar_shape_") && TextUtils.isEmpty(searchQuery)
                ? "" : MogUi.str(ctx, entry.descriptionRes);
        titleView.setText(highlightQuery(titleText, searchQuery));
        if (!TextUtils.isEmpty(descText)) {
            descView.setText(highlightQuery(descText, searchQuery));
            descView.setVisibility(View.VISIBLE);
        } else {
            descView.setVisibility(View.GONE);
        }

        if (!entry.availableOnAndroid) {
            badgeView.setText(MogUi.str(ctx, "MogComingSoon"));
            badgeView.setVisibility(View.VISIBLE);
        } else {
            badgeView.setVisibility(View.GONE);
        }

        exampleSlot.removeAllViews();
        if (!TextUtils.isEmpty(entry.example)) {
            exampleSlot.addView(MogUi.makeExampleBadge(ctx, entry.example, resourcesProvider));
            exampleSlot.setVisibility(View.VISIBLE);
        } else {
            exampleSlot.setVisibility(View.GONE);
        }

        boolean changed = entry.availableOnAndroid && MogramSettings.isChanged(entry.key);
        resetButton.setVisibility(changed ? View.VISIBLE : View.GONE);
        resetButton.setOnClickListener(v -> {
            MogramSettings.reset(entry.key);
            if (onChanged != null) {
                onChanged.run();
            }
        });

        switchView.setVisibility(View.GONE);
        valueView.setVisibility(View.GONE);
        colorSwatch.setVisibility(View.GONE);
        chevronView.setVisibility(View.GONE);
        seekBar.setVisibility(View.GONE);
        seekBar.setOnSeekBarChangeListener(null);

        switch (entry.kind) {
            case BOOL: {
                switchView.setVisibility(View.VISIBLE);
                switchView.setChecked(MogramSettings.getBool(entry.key), false);
                break;
            }
            case CHOICE: {
                int idx = MogramSettings.getInt(entry.key);
                if (idx >= 0 && idx < entry.choiceRes.length) {
                    valueView.setText(MogUi.str(ctx, entry.choiceRes[idx]));
                }
                valueView.setVisibility(View.VISIBLE);
                chevronView.setVisibility(View.VISIBLE);
                break;
            }
            case COLOR: {
                String hex = MogramSettings.getString(entry.key);
                int swatchColor = MogUi.parseColorSafe(hex, MogUi.accentColor(resourcesProvider));
                colorSwatch.setBackground(MogUi.roundRect(swatchColor, 12));
                colorSwatch.setVisibility(View.VISIBLE);
                valueView.setText(TextUtils.isEmpty(hex) ? MogUi.str(ctx, "MogColorByTheme") : hex.toUpperCase(Locale.US));
                valueView.setVisibility(View.VISIBLE);
                break;
            }
            case STRING: {
                String val = MogramSettings.getString(entry.key);
                valueView.setText(TextUtils.isEmpty(val) ? "-" : val);
                valueView.setVisibility(View.VISIBLE);
                chevronView.setVisibility(View.VISIBLE);
                break;
            }
            case INT: {
                final int min = entry.minValue;
                final int max = Math.max(min + 1, entry.maxValue);
                final int val = MogramSettings.getInt(entry.key);
                valueView.setText(String.valueOf(val));
                valueView.setVisibility(View.VISIBLE);
                seekBar.setVisibility(View.VISIBLE);
                seekBar.setEnabled(enabled);
                seekBar.setOnSeekBarChangeListener(null);
                seekBar.setMax(max - min);
                seekBar.setProgress(Math.max(0, Math.min(max - min, val - min)));
                seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                    private boolean dragging;

                    private void save(int next) {
                        if (!enabled || currentEntry != entry || next == MogramSettings.getInt(entry.key)) return;
                        MogramSettings.setInt(entry.key, next);
                        if (onChanged != null) onChanged.run();
                    }

                    @Override
                    public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                        valueView.setText(String.valueOf(min + progress));
                        if (fromUser && !dragging) save(min + progress);
                    }
                    @Override public void onStartTrackingTouch(SeekBar bar) { dragging = true; }
                    @Override public void onStopTrackingTouch(SeekBar bar) {
                        dragging = false;
                        save(min + bar.getProgress());
                    }
                });
                break;
            }
            case ACTION: {
                String val = overrideActionValue != null
                    ? overrideActionValue
                    : MogUi.str(ctx, entry.defaultValue instanceof String ? (String) entry.defaultValue : "");
                if (!TextUtils.isEmpty(val) && (overrideActionValue != null || !val.equals(MogUi.str(ctx, "MogOpen")))) {
                    valueView.setText(val);
                    valueView.setVisibility(View.VISIBLE);
                }
                chevronView.setVisibility(View.VISIBLE);
                break;
            }
        }

        setOnClickListener(enabled ? onRowClick : null);
        setClickable(enabled && onRowClick != null);
        updateColors();
    }

    private CharSequence highlightQuery(String text, String query) {
        if (TextUtils.isEmpty(text) || TextUtils.isEmpty(query)) {
            return text;
        }
        String lowerText = text.toLowerCase(Locale.ROOT);
        String lowerQuery = query.trim().toLowerCase(Locale.ROOT);
        int idx = lowerText.indexOf(lowerQuery);
        if (idx < 0) {
            return text;
        }
        SpannableString span = new SpannableString(text);
        int accent = MogUi.accentColor(resourcesProvider);
        span.setSpan(new BackgroundColorSpan(Theme.multAlpha(accent, 0.25f)), idx, idx + lowerQuery.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return span;
    }
}
