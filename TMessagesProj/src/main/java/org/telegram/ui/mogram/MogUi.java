// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.Utilities;
import org.telegram.messenger.mogram.PackIcons;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;

import java.util.Locale;

/**
 * Shared Material 3 UI helpers matching Desktop design.md.
 */
public final class MogUi {
    // Critically damped response, normalized so the end of each transition is exact.
    public static final android.view.animation.Interpolator OPEN = spring(7.5);
    public static final android.view.animation.Interpolator CLOSE = spring(6.0);

    private static android.view.animation.Interpolator spring(double speed) {
        double end = 1 - (1 + speed) * Math.exp(-speed);
        return t -> {
            if (t <= 0f || t >= 1f) return t <= 0f ? 0f : 1f;
            double x = speed * t;
            return (float) ((1 - (1 + x) * Math.exp(-x)) / end);
        };
    }

    public static boolean motionEnabled() {
        return android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled();
    }
    public static final int OUTER_SIDE_DP = 14;
    public static final int CARD_RADIUS_DP = 22;
    public static final int DIALOG_RADIUS_DP = 28;
    public static final int BUTTON_RADIUS_DP = 16;
    public static final int INNER_BUTTON_RADIUS_DP = 14;
    public static final int CHIP_RADIUS_DP = 8;

    public static final int PILL_ACTIVE = 0;
    public static final int PILL_LIGHT = 1;
    public static final int PILL_ATTENTION = 2;

    private static final int[] COLOR_PRESETS = new int[]{
        0xff0a84ff, 0xff34c759, 0xffff375f, 0xffff9f0a,
        0xffbf5af2, 0xff64d2ff, 0xff5e5ce6, 0xffff453a,
        0xff2a64c8, 0xff282828, 0xff8e8e93, 0xffffffff
    };

    private static Runnable pendingRestartRunnable;

    private MogUi() {
    }

    public static String str(Context context, String resKey) {
        if (TextUtils.isEmpty(resKey)) {
            return "";
        }
        // The build stores translations in locale packs and strips unused R.string entries.
        String value = LocaleController.nullable(LocaleController.getString(resKey));
        if (value != null) {
            return value;
        }
        org.telegram.messenger.FileLog.e("Missing Mogram translation: " + resKey);
        return "";
    }

    static void pressFeedback(View view) {
        tactile(view);
    }

    static void tactile(View button) {
        if (!motionEnabled()) return;
        android.animation.StateListAnimator states = new android.animation.StateListAnimator();
        for (int pass=0; pass<2; pass++) {
            boolean pressed = pass==0;
            float size=pressed ? .94f : 1f;
            android.animation.ObjectAnimator scale=android.animation.ObjectAnimator.ofPropertyValuesHolder(
                    button,android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X,size),
                    android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y,size));
            scale.setDuration(pressed ? 95 : 190);
            scale.setInterpolator(pressed ? CLOSE : OPEN);
            states.addState(pressed ? new int[]{android.R.attr.state_pressed} : new int[]{}, scale);
        }
        button.setStateListAnimator(states);
        states.jumpToCurrentState();
    }

    static void enterRows(android.view.ViewGroup list) {
        if (list == null || (android.os.Build.VERSION.SDK_INT >= 26 && !android.animation.ValueAnimator.areAnimatorsEnabled())) return;
        for (int i = 0; i < Math.min(9, list.getChildCount()); i++) {
            View row = list.getChildAt(i);
            if (row.getVisibility() != View.VISIBLE || row.getAnimation() != null) continue;
            android.view.animation.AnimationSet reveal = new android.view.animation.AnimationSet(true);
            reveal.addAnimation(new android.view.animation.TranslateAnimation(0, 0, dp(12), 0));
            reveal.addAnimation(new android.view.animation.ScaleAnimation(.986f,1f,.986f,1f,
                    android.view.animation.Animation.RELATIVE_TO_SELF,.5f,
                    android.view.animation.Animation.RELATIVE_TO_SELF,.5f));
            reveal.addAnimation(new android.view.animation.AlphaAnimation(.68f, 1f));
            reveal.setInterpolator(OPEN);
            reveal.setStartOffset(10L * i);
            reveal.setDuration(305);
            row.startAnimation(reveal);
        }
    }

    public static int accentColor(Theme.ResourcesProvider rp) {
        int c = Theme.getColor(Theme.key_chats_actionBackground, rp);
        return Color.alpha(c) == 0 ? 0xff0a84ff : c;
    }

    public static GradientDrawable roundRect(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    public static TextView makePillButton(Context context, String text, int style, Theme.ResourcesProvider rp) {
        TextView btn = new TextView(context);
        tactile(btn);
        btn.setIncludeFontPadding(false);
        btn.setText(text);
        btn.setGravity(Gravity.CENTER);
        btn.setTypeface(AndroidUtilities.bold());
        btn.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        btn.setPadding(dp(16), dp(10), dp(16), dp(10));
        btn.setMinimumHeight(dp(44));

        int bg;
        int fg;
        if (style == PILL_ACTIVE) {
            bg = accentColor(rp);
            fg = 0xffffffff;
        } else if (style == PILL_ATTENTION) {
            bg = Theme.multAlpha(0xffff453a, 0.14f);
            fg = 0xffff453a;
        } else {
            bg = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp), 0.16f);
            fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp);
        }
        btn.setTextColor(fg);
        int pressed = style == PILL_ACTIVE ? Theme.multAlpha(0xffffffff, 0.22f) : Theme.multAlpha(fg, 0.15f);
        btn.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(BUTTON_RADIUS_DP), bg, pressed));
        return btn;
    }

    /**
     * Renders dual pill badge "before -> after" matching PC MakeExample().
     */
    public static LinearLayout makeExampleBadge(Context context, String example, Theme.ResourcesProvider rp) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        String left = example;
        String right = "";
        int arrow = example.indexOf("->");
        if (arrow >= 0) {
            left = example.substring(0, arrow).trim();
            right = example.substring(arrow + 2).trim();
        } else {
            int uni = example.indexOf("→");
            if (uni >= 0) {
                left = example.substring(0, uni).trim();
                right = example.substring(uni + 1).trim();
            }
        }

        int pillBg = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp), 0.18f);
        int textMuted = Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp);
        int accent = accentColor(rp);

        row.addView(makeChip(context, left, pillBg, Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp)),
            LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 24));

        if (!TextUtils.isEmpty(right)) {
            TextView arrowView = new TextView(context);
            arrowView.setText("→");
            arrowView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            arrowView.setTextColor(textMuted);
            arrowView.setPadding(dp(6), 0, dp(6), 0);
            row.addView(arrowView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));

            row.addView(makeChip(context, right, accent, 0xffffffff),
                LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 24));
        }
        return row;
    }

    private static TextView makeChip(Context context, String text, int bgColor, int textColor) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setTextColor(textColor);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(dp(8), 0, dp(8), 0);
        tv.setBackground(roundRect(bgColor, CHIP_RADIUS_DP));
        return tv;
    }

    public static void showColorPickerDialog(
            Context context,
            Theme.ResourcesProvider rp,
            String title,
            String currentHex,
            Utilities.Callback<String> onSelected) {
        if (context == null || onSelected == null) {
            return;
        }
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(20), dp(16), dp(20), dp(8));

        LinearLayout previewRow = new LinearLayout(context);
        previewRow.setOrientation(LinearLayout.HORIZONTAL);
        previewRow.setGravity(Gravity.CENTER_VERTICAL);

        View swatch = new View(context);
        int initialColor = parseColorSafe(currentHex, accentColor(rp));
        swatch.setBackground(roundRect(initialColor, 12));
        previewRow.addView(swatch, LayoutHelper.createLinear(40, 40, 0, 0, 12, 0));

        EditText hexInput = new EditText(context);
        hexInput.setSingleLine(true);
        hexInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        hexInput.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        hexInput.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
        hexInput.setHint("#0A84FF");
        hexInput.setBackground(roundRect(Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp), 0.14f), INNER_BUTTON_RADIUS_DP));
        hexInput.setPadding(dp(12), dp(10), dp(12), dp(10));
        if (!TextUtils.isEmpty(currentHex)) {
            hexInput.setText(currentHex.toUpperCase(Locale.US));
        }
        previewRow.addView(hexInput, LayoutHelper.createLinear(0, 44, 1f));
        content.addView(previewRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 14));

        hexInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                int parsed = parseColorSafe(s.toString(), accentColor(rp));
                swatch.setBackground(roundRect(parsed, 12));
            }
        });

        // 2 rows of 6 color preset swatches
        for (int r = 0; r < 2; r++) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER);
            for (int c = 0; c < 6; c++) {
                final int color = COLOR_PRESETS[r * 6 + c];
                View circle = new View(context);
                GradientDrawable d = new GradientDrawable();
                d.setColor(color);
                d.setCornerRadius(dp(16));
                d.setStroke(dp(1), Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp), 0.4f));
                circle.setBackground(d);
                circle.setOnClickListener(v -> {
                    String formatted = String.format(Locale.US, "#%06x", (color & 0x00ffffff));
                    hexInput.setText(formatted.toUpperCase(Locale.US));
                });
                row.addView(circle, LayoutHelper.createLinear(34, 34, 6, 4, 6, 4));
            }
            content.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(context, rp);
        builder.setTitle(title);
        builder.setView(content);
        builder.setNeutralButton(str(context, "MogColorByTheme"), (d, w) -> onSelected.run(""));
        builder.setNegativeButton(LocaleController.getString(org.telegram.messenger.R.string.Cancel), null);
        builder.setPositiveButton(LocaleController.getString(org.telegram.messenger.R.string.Save), (d, w) -> {
            String raw = hexInput.getText().toString().trim();
            if (raw.isEmpty()) {
                onSelected.run("");
                return;
            }
            if (!raw.startsWith("#")) {
                raw = "#" + raw;
            }
            try {
                int c = Color.parseColor(raw);
                onSelected.run(String.format(Locale.US, "#%06x", (c & 0x00ffffff)));
            } catch (IllegalArgumentException ignored) {
            }
        });
        builder.show();
    }

    public static int parseColorSafe(String hex, int fallback) {
        if (TextUtils.isEmpty(hex)) {
            return fallback;
        }
        try {
            String normalized = hex.startsWith("#") ? hex : "#" + hex;
            return Color.parseColor(normalized);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    public static void showSupportDialog(BaseFragment fragment) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        Context context = fragment.getParentActivity();
        Theme.ResourcesProvider rp = fragment.getResourceProvider();
        PackIcons.getInstance().ensure(fragment.getCurrentAccount());

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22), dp(18), dp(22), dp(18));

        FrameLayout heartWrap = new FrameLayout(context);
        BackupImageView heartImg = new BackupImageView(context);
        heartImg.setAspectFit(true);
        heartWrap.addView(heartImg, LayoutHelper.createFrame(64, 64, Gravity.CENTER));
        if (!PackIcons.getInstance().bindOwnHeart(heartImg)) {
            TextView fallbackHeart = new TextView(context);
            fallbackHeart.setText("♥");
            fallbackHeart.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 44);
            fallbackHeart.setTextColor(0xffff3b5c);
            fallbackHeart.setGravity(Gravity.CENTER);
            heartWrap.addView(fallbackHeart, LayoutHelper.createFrame(64, 64, Gravity.CENTER));
        }
        root.addView(heartWrap, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 72));

        TextView title = new TextView(context);
        title.setText(str(context, "MogSupportTitle"));
        title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 19);
        title.setTypeface(AndroidUtilities.bold());
        title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        title.setGravity(Gravity.CENTER);
        root.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 6, 0, 12));

        addSupportStep(context, rp, root, "💰", str(context, "MogSupportStep1Title"), str(context, "MogSupportStep1Desc"));
        addSupportStep(context, rp, root, "📤", str(context, "MogSupportStep2Title"), str(context, "MogSupportStep2Desc"));
        addSupportStep(context, rp, root, "🎁", str(context, "MogSupportStep3Title"), str(context, "MogSupportStep3Desc"));

        AlertDialog.Builder builder = new AlertDialog.Builder(context, rp);
        builder.setView(root);
        builder.setPositiveButton(str(context, "MogClose"), null);
        builder.show();
    }

    private static void addSupportStep(Context context, Theme.ResourcesProvider rp, LinearLayout parent, String alt, String head, String body) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.TOP);

        BackupImageView iconView = new BackupImageView(context);
        iconView.setAspectFit(true);
        if (PackIcons.getInstance().bindAlt(iconView, alt)) {
            row.addView(iconView, LayoutHelper.createLinear(28, 28, 0, 2, 12, 0));
        } else {
            TextView emoji = new TextView(context);
            emoji.setText(alt);
            emoji.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18);
            emoji.setGravity(Gravity.CENTER);
            row.addView(emoji, LayoutHelper.createLinear(28, 28, 0, 2, 12, 0));
        }

        LinearLayout texts = new LinearLayout(context);
        texts.setOrientation(LinearLayout.VERTICAL);

        TextView h = new TextView(context);
        h.setText(head);
        h.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        h.setTypeface(AndroidUtilities.bold());
        h.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, rp));
        texts.addView(h, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        TextView b = new TextView(context);
        b.setText(body);
        b.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        b.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, rp));
        texts.addView(b, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

        row.addView(texts, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));
        parent.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 10, 0, 4));
    }

    public static void scheduleRestartPrompt(BaseFragment fragment) {
        if (fragment == null || fragment.getParentActivity() == null) {
            return;
        }
        if (pendingRestartRunnable != null) {
            AndroidUtilities.cancelRunOnUIThread(pendingRestartRunnable);
        }
        pendingRestartRunnable = () -> {
            pendingRestartRunnable = null;
            if (fragment.getParentActivity() == null || fragment.getParentActivity().isFinishing() || fragment.getParentLayout() == null) {
                return;
            }
            Context ctx = fragment.getParentActivity();
            AlertDialog.Builder builder = new AlertDialog.Builder(ctx, fragment.getResourceProvider());
            builder.setTitle(str(ctx, "MogRestartTitle"));
            builder.setMessage(str(ctx, "MogRestartDesc"));
            builder.setNegativeButton(LocaleController.getString(org.telegram.messenger.R.string.Cancel), null);
            builder.setPositiveButton(str(ctx, "MogRestartNow"), (d, w) -> {
                if (Build.VERSION.SDK_INT >= 11 && fragment.getParentActivity() != null) {
                    fragment.getParentActivity().recreate();
                }
            });
            fragment.showDialog(builder.create());
        };
        AndroidUtilities.runOnUIThread(pendingRestartRunnable, 900);
    }
}
