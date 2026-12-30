// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.media.audiofx.BassBoost;
import android.media.audiofx.Equalizer;
import android.media.audiofx.PresetReverb;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import org.telegram.messenger.FileLog;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;

/**
 * Audio Equalizer, BassBoost & Reverb effect controller attached to ExoPlayer's audioSessionId.
 * Mirrors Desktop player.audio_filter presets + manual bass/equalizer controls.
 */
public final class AudioFilterController {
    public static final String[] FILTER_CHOICE_RES = {
        "MogAudioFilterNone",
        "MogAudioFilterBass",
        "MogAudioFilterHall",
        "MogAudioFilterRoom",
        "MogAudioFilterEcho",
        "MogAudioFilterUnderwater",
        "MogAudioFilterPhone"
    };

    private static int activeSessionId = 0;
    private static Equalizer equalizer;
    private static BassBoost bassBoost;
    private static PresetReverb reverb;

    private AudioFilterController() {
    }

    public static synchronized void attachToSession(int sessionId) {
        if (sessionId <= 0) {
            return;
        }
        if (activeSessionId != sessionId) {
            release();
            activeSessionId = sessionId;
        }
        applyCurrentSettings();
    }

    public static synchronized void release() {
        if (equalizer != null) {
            try {
                equalizer.release();
            } catch (Throwable ignored) {
            }
            equalizer = null;
        }
        if (bassBoost != null) {
            try {
                bassBoost.release();
            } catch (Throwable ignored) {
            }
            bassBoost = null;
        }
        if (reverb != null) {
            try {
                reverb.release();
            } catch (Throwable ignored) {
            }
            reverb = null;
        }
        activeSessionId = 0;
    }

    public static synchronized void onSettingChanged() {
        int currentSession = MediaController.getInstance().getAudioSessionId();
        if (currentSession > 0 && currentSession != activeSessionId) {
            attachToSession(currentSession);
            return;
        }
        applyCurrentSettings();
    }

    private static void ensureEffects() {
        if (activeSessionId <= 0) {
            return;
        }
        if (equalizer == null) {
            try {
                equalizer = new Equalizer(0, activeSessionId);
            } catch (Throwable e) {
                FileLog.e(e);
            }
        }
        if (bassBoost == null) {
            try {
                bassBoost = new BassBoost(0, activeSessionId);
            } catch (Throwable ignored) {
            }
        }
        if (reverb == null) {
            try {
                reverb = new PresetReverb(0, activeSessionId);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void applyCurrentSettings() {
        if (activeSessionId <= 0) {
            return;
        }
        int filter = MogramSettings.getInt("player.audio_filter");
        int manualBass = Math.max(0, Math.min(1000, MogramSettings.getInt("player.bass_boost")));
        String customBands = MogramSettings.getString("player.eq_bands");

        boolean needEffects = filter > 0 || manualBass > 0 || (customBands != null && !customBands.isEmpty());
        if (!needEffects && equalizer == null && bassBoost == null && reverb == null) {
            return;
        }
        ensureEffects();

        if (bassBoost != null) {
            try {
                short strength = (short) (filter == 1 ? Math.max(700, manualBass) : manualBass);
                boolean enableBass = strength > 0;
                bassBoost.setEnabled(enableBass);
                if (enableBass && bassBoost.getStrengthSupported()) {
                    bassBoost.setStrength(strength);
                }
            } catch (Throwable ignored) {
            }
        }

        if (reverb != null) {
            try {
                short preset = PresetReverb.PRESET_NONE;
                if (filter == 2) preset = PresetReverb.PRESET_LARGEHALL;
                else if (filter == 3) preset = PresetReverb.PRESET_MEDIUMROOM;
                else if (filter == 4) preset = PresetReverb.PRESET_PLATE;
                reverb.setEnabled(preset != PresetReverb.PRESET_NONE);
                reverb.setPreset(preset);
            } catch (Throwable ignored) {
            }
        }

        if (equalizer != null) {
            try {
                short bands = equalizer.getNumberOfBands();
                short[] range = equalizer.getBandLevelRange();
                short minLvl = range != null && range.length == 2 ? range[0] : -1500;
                short maxLvl = range != null && range.length == 2 ? range[1] : 1500;
                boolean customValid = false;
                String[] parts = customBands != null && !customBands.isEmpty() ? customBands.split(",") : new String[0];
                if (filter == 0 && parts.length > 0) {
                    customValid = true;
                }
                equalizer.setEnabled(filter > 0 || customValid);
                for (short i = 0; i < bands; i++) {
                    int freqKhz = equalizer.getCenterFreq(i) / 1000000;
                    int targetMb = 0;
                    if (filter == 1) {
                        targetMb = (i == 0) ? 750 : (i == 1 ? 450 : 0);
                    } else if (filter == 5) { // Underwater: strong low-pass
                        targetMb = (i == 0) ? 500 : (i == 1 ? 150 : -1100);
                    } else if (filter == 6) { // Phone: narrow bandpass around 1-3kHz
                        targetMb = (freqKhz >= 1 && freqKhz <= 3) ? 600 : -1200;
                    } else if (customValid && i < parts.length) {
                        try {
                            targetMb = Integer.parseInt(parts[i].trim());
                        } catch (NumberFormatException ignored) {
                        }
                    }
                    short clamped = (short) Math.max(minLvl, Math.min(maxLvl, targetMb));
                    equalizer.setBandLevel(i, clamped);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    public static void showEqualizerDialog(Context ctx, Theme.ResourcesProvider rp, Runnable onChanged) {
        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(12), dp(20), dp(8));

        TextView bassLabel = new TextView(ctx);
        int curBass = Math.max(0, Math.min(1000, MogramSettings.getInt("player.bass_boost")));
        bassLabel.setText(MogUi.str(ctx, "MogMusicBassBoost") + ": " + (curBass / 10) + "%");
        bassLabel.setTextColor(Theme.getColor(Theme.key_dialogTextBlack, rp));
        bassLabel.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        root.addView(bassLabel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 4));

        SeekBar bassSeek = new SeekBar(ctx);
        bassSeek.setMax(1000);
        bassSeek.setProgress(curBass);
        bassSeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                bassLabel.setText(MogUi.str(ctx, "MogMusicBassBoost") + ": " + (progress / 10) + "%");
                if (fromUser) {
                    MogramSettings.setInt("player.bass_boost", progress);
                    onSettingChanged();
                    if (onChanged != null) onChanged.run();
                }
            }
            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) {}
        });
        root.addView(bassSeek, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 12));

        // 5-band manual equalizer preview (stored in mB [-1200..1200])
        final String[] bandLabels = {"60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz"};
        final int[] bandVals = new int[5];
        String saved = MogramSettings.getString("player.eq_bands");
        if (saved != null && !saved.isEmpty()) {
            String[] split = saved.split(",");
            for (int i = 0; i < Math.min(5, split.length); i++) {
                try {
                    bandVals[i] = Math.max(-1200, Math.min(1200, Integer.parseInt(split[i].trim())));
                } catch (NumberFormatException ignored) {
                }
            }
        }

        for (int b = 0; b < 5; b++) {
            final int bandIdx = b;
            TextView lbl = new TextView(ctx);
            lbl.setText(bandLabels[b] + ": " + formatDb(bandVals[b]));
            lbl.setTextColor(Theme.getColor(Theme.key_dialogTextGray2, rp));
            lbl.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            lbl.setGravity(Gravity.LEFT);
            root.addView(lbl, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 2, 0, 0));

            SeekBar sb = new SeekBar(ctx);
            sb.setMax(2400);
            sb.setProgress(bandVals[b] + 1200);
            sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    bandVals[bandIdx] = progress - 1200;
                    lbl.setText(bandLabels[bandIdx] + ": " + formatDb(bandVals[bandIdx]));
                    if (fromUser) {
                        saveBands(bandVals);
                        if (MogramSettings.getInt("player.audio_filter") != 0) {
                            MogramSettings.setInt("player.audio_filter", 0);
                        }
                        onSettingChanged();
                        if (onChanged != null) onChanged.run();
                    }
                }
                @Override public void onStartTrackingTouch(SeekBar seekBar) {}
                @Override public void onStopTrackingTouch(SeekBar seekBar) {}
            });
            root.addView(sb, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 6));
        }

        new AlertDialog.Builder(ctx, rp)
            .setTitle(MogUi.str(ctx, "MogMusicEqTitle"))
            .setView(root)
            .setNeutralButton(LocaleController.getString(R.string.MogReset), (d, w) -> {
                MogramSettings.setInt("player.bass_boost", 0);
                MogramSettings.setString("player.eq_bands", "");
                MogramSettings.setInt("player.audio_filter", 0);
                onSettingChanged();
                if (onChanged != null) onChanged.run();
            })
            .setPositiveButton(LocaleController.getString(R.string.OK), null)
            .show();
    }

    private static void saveBands(int[] vals) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < vals.length; i++) {
            if (i > 0) sb.append(',');
            sb.append(vals[i]);
        }
        MogramSettings.setString("player.eq_bands", sb.toString());
    }

    private static String formatDb(int mb) {
        float db = mb / 100f;
        return (db > 0 ? "+" : "") + String.format(java.util.Locale.US, "%.1f dB", db);
    }
}