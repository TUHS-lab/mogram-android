package org.telegram.ui.mogram;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioManager;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.SeekBar;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.Components.PlayPauseDrawable;

import java.util.Locale;

import static org.telegram.messenger.AndroidUtilities.dp;

/** A transient controller for the existing Telegram player. No second decoder or audio focus. */
final class MogMusicIsland {
    private final MediaController media = MediaController.getInstance();
    private final MogSongMeter anchor;
    private final Runnable openHub, onClose;
    private final PopupWindow window;
    private final LinearLayout panel;
    private final ImageView cover, play;
    private final PlayPauseDrawable glyph = new PlayPauseDrawable(30);
    private final TextView title, artist, elapsed, remaining;
    private final View spectrum;
    private final SeekBar seek;
    private final Runnable tick = this::refresh;
    private MessageObject track, dragTrack;
    private Bitmap art;
    private SeekBar volumeBar;
    private Boolean playing;
    private long duration, shownPosition = -1, shownLength = -1;
    private boolean closed, dragging;

    MogMusicIsland(MogSongMeter anchor, Runnable openHub, Runnable onClose) {
        this.anchor = anchor;
        this.openHub = openHub;
        this.onClose = onClose;
        Context c = anchor.getContext();
        panel = new LinearLayout(c);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(14), dp(16), dp(8));
        GradientDrawable bg = MogUi.roundRect(0xff262628, 30);
        bg.setStroke(dp(1), 0x20ffffff);
        panel.setBackground(bg);
        window = new PopupWindow(panel, ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setOutsideTouchable(true);
        window.setAnimationStyle(0);
        window.setElevation(dp(12));
        window.setOnDismissListener(this::dispose);

        LinearLayout header = row(c);
        cover = new ImageView(c);
        cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
        cover.setBackground(MogUi.roundRect(0xff303033, 12));
        cover.setClipToOutline(true);
        header.addView(cover, size(44, 44));
        LinearLayout labels = new LinearLayout(c);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPadding(dp(10), 0, dp(4), 0);
        title = label(c, 16, true);
        artist = label(c, 13, false);
        labels.addView(title);
        labels.addView(artist);
        header.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        spectrum = new View(c) {
            @Override protected void onDraw(Canvas canvas) {
                anchor.drawLevels(canvas, getWidth(), getHeight());
            }
        };
        header.addView(spectrum, size(52, 40));
        ImageView dismiss = new ImageView(c);
        dismiss.setImageResource(R.drawable.ic_close_white);
        dismiss.setColorFilter(0xffc7c7cc);
        dismiss.setScaleType(ImageView.ScaleType.CENTER);
        dismiss.setContentDescription(LocaleController.getString(R.string.Close));
        dismiss.setBackground(buttonSurface(0x18ffffff, 20));
        dismiss.setOnClickListener(v -> close());
        header.addView(dismiss, size(40, 40));
        header.setOnClickListener(v -> {
            close();
            if (anchor.isShown()) openHub.run();
        });
        header.setContentDescription(MogUi.str(c, "MogOpenMusicHub"));

        LinearLayout timeline = row(c);
        elapsed = clock(c);
        remaining = clock(c);
        timeline.addView(elapsed);
        seek = new SeekBar(c);
        seek.setMax(10000);
        seek.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        seek.setPadding(dp(12), 0, dp(12), 0);
        seek.setProgressTintList(ColorStateList.valueOf(0xfff5f5f7));
        seek.setProgressBackgroundTintList(ColorStateList.valueOf(0x42ffffff));
        seek.setThumbTintList(ColorStateList.valueOf(0xfff5f5f7));
        GradientDrawable thumb = MogUi.roundRect(0xfff5f5f7, 2);
        thumb.setSize(dp(3), dp(12));
        seek.setThumb(thumb);
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) {
                dragging = true;
                dragTrack = track;
            }
            @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                if (!user || track == null || track != media.getPlayingMessageObject()) return;
                if (dragging) {
                    if (dragTrack == track) updateTimes(duration * value / bar.getMax());
                } else {
                    media.seekToProgress(track, value / (float) bar.getMax());
                }
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                if (!closed && dragTrack != null && dragTrack == media.getPlayingMessageObject()) {
                    media.seekToProgress(dragTrack, bar.getProgress() / (float) bar.getMax());
                }
                dragTrack = null;
                refresh();
            }
        });
        timeline.addView(seek, new LinearLayout.LayoutParams(0, dp(44), 1));
        timeline.addView(remaining);

        LinearLayout controls = row(c);
        ImageView prev = MogramPlayerActivity.skipButton(c, false, v -> skip(false));
        ImageView next = MogramPlayerActivity.skipButton(c, true, v -> skip(true));
        play = new ImageView(c);
        play.setImageDrawable(glyph);
        play.setColorFilter(0xfff5f5f7);
        play.setScaleType(ImageView.ScaleType.CENTER);
        play.setBackground(buttonSurface(0x00000000, 24));
        play.setOnClickListener(v -> {
            if (track == null || track != media.getPlayingMessageObject() || media.isDownloadingCurrentMessage()) return;
            if (media.isMessagePaused()) media.playMessage(track);
            else media.pauseMessage(track);
            refresh();
        });
        prev.setBackground(buttonSurface(0x00000000, 24));
        next.setBackground(buttonSurface(0x00000000, 24));
        MogUi.tactile(prev);
        MogUi.tactile(next);
        MogUi.tactile(play);
        MogUi.tactile(dismiss);
        ImageView shuffle = action(c, R.drawable.player_new_shuffle, R.string.ShuffleList);
        shuffle.setAlpha(SharedConfig.shuffleMusic ? 1f : .55f);
        shuffle.setOnClickListener(v -> {
            media.setPlaybackOrderType(SharedConfig.shuffleMusic ? 0 : 2);
            shuffle.setAlpha(SharedConfig.shuffleMusic ? 1f : .55f);
        });
        ImageView repeat = action(c, repeatIcon(), R.string.RepeatList);
        repeat.setAlpha(SharedConfig.repeatMode == 0 ? .55f : 1f);
        repeat.setOnClickListener(v -> {
            SharedConfig.setRepeatMode((SharedConfig.repeatMode + 1) % 3);
            repeat.setImageResource(repeatIcon());
            repeat.setAlpha(SharedConfig.repeatMode == 0 ? .55f : 1f);
        });
        for (ImageView control : new ImageView[]{shuffle, prev, play, next, repeat}) {
            controls.addView(control, new LinearLayout.LayoutParams(0, dp(48), 1f));
        }

        LinearLayout options = row(c);
        AudioManager audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (audio != null) {
            SeekBar volume = new SeekBar(c);
            volume.setMax(audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
            volume.setProgress(audio.getStreamVolume(AudioManager.STREAM_MUSIC));
            volume.setContentDescription(MogUi.str(c, "MogMusicVolume"));
            volumeBar = volume;
            volume.setProgressTintList(ColorStateList.valueOf(anchor.accent()));
            volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int value, boolean user) {
                    if (user) audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, 0);
                }
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
            });
            options.addView(volume, new LinearLayout.LayoutParams(0, dp(40), 1f));
        }
        addHubAction(options, R.drawable.msg_photo_settings, MogUi.str(c, "MogMusicEqShort"), "audio");
        addHubAction(options, R.drawable.outline_caption_24, MogUi.str(c, "MogMusicTabLyrics"), "lyrics");
        addHubAction(options, R.drawable.msg_list, MogUi.str(c, "MogMusicTabQueue"), "queue");
    }

    private static int repeatIcon() {
        return SharedConfig.repeatMode == 2 ? R.drawable.player_new_repeatone : R.drawable.player_new_repeatall;
    }

    private ImageView action(Context c, int icon, int label) {
        ImageView view = new ImageView(c);
        view.setImageResource(icon);
        view.setColorFilter(0xfff5f5f7);
        view.setScaleType(ImageView.ScaleType.CENTER);
        if (label != 0) view.setContentDescription(LocaleController.getString(label));
        view.setBackground(buttonSurface(0x00000000, 20));
        MogUi.tactile(view);
        return view;
    }

    private void addHubAction(LinearLayout row, int icon, String label, String destination) {
        ImageView view = action(row.getContext(), icon, 0);
        view.setContentDescription(label);
        view.setOnClickListener(v -> {
            close();
            MogramPlayerActivity.open(org.telegram.ui.LaunchActivity.getSafeLastFragment(), destination);
        });
        row.addView(view, size(42, 40));
    }

    private static RippleDrawable buttonSurface(int color, int radius) {
        return new RippleDrawable(ColorStateList.valueOf(0x44888888), MogUi.roundRect(color, radius), null);
    }

    private static LinearLayout.LayoutParams size(int w, int h) {
        return new LinearLayout.LayoutParams(dp(w), dp(h));
    }

    private LinearLayout row(Context c) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        row.setOrientation(LinearLayout.HORIZONTAL);
        panel.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private static TextView label(Context c, int sp, boolean bold) {
        TextView view = new TextView(c);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(bold ? 0xfffafafa : 0xffb5b5bc);
        view.setTypeface(bold ? AndroidUtilities.bold() : AndroidUtilities.mogRegular());
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    private static TextView clock(Context c) {
        TextView view = label(c, 11, false);
        view.setTextDirection(View.TEXT_DIRECTION_LTR);
        view.setFontFeatureSettings("tnum, lnum");
        return view;
    }

    void show() {
        Rect visible = new Rect();
        anchor.getWindowVisibleDisplayFrame(visible);
        int[] location = new int[2];
        anchor.getLocationOnScreen(location);
        int width = Math.min(dp(370), visible.width() - dp(20));
        int gap = dp(6);
        MessageObject initial = media.getPlayingMessageObject();
        if (initial == null || !initial.isMusic()) {
            dispose();
            return;
        }
        title.setText(initial.getMusicTitle());
        artist.setText(initial.getMusicAuthor());
        panel.measure(View.MeasureSpec.makeMeasureSpec(Math.max(0, width), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        if (width < dp(264) || location[1] + anchor.getHeight() + gap + panel.getMeasuredHeight() > visible.bottom) {
            dispose();
            openHub.run();
            return;
        }
        int x = Math.max(visible.left + dp(10), Math.min(location[0] - dp(24), visible.right - dp(10) - width));
        window.setWidth(width);
        panel.setPivotX(location[0] + anchor.getWidth() * .5f - x);
        panel.setPivotY(0);
        try {
            window.showAsDropDown(anchor, x - location[0], gap, Gravity.LEFT);
        } catch (WindowManager.BadTokenException detached) {
            dispose();
            return;
        }
        refresh();
        if (closed) return;
        panel.setAlpha(0f);
        panel.setScaleX(.81f);
        panel.setScaleY(.68f);
        panel.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(290)
                .setInterpolator(MogUi.OPEN).start();
    }

    void redrawMeter() {
        if (!closed) spectrum.postInvalidateOnAnimation();
    }

    private void skip(boolean next) {
        if (track == null || track != media.getPlayingMessageObject()) return;
        if (next) media.playNextMessage();
        else media.playPreviousMessage();
        refresh();
    }

    void refresh() {
        panel.removeCallbacks(tick);
        if (closed || !window.isShowing()) return;
        MessageObject current = media.getPlayingMessageObject();
        if (!anchor.isShown() || current == null || !current.isMusic()) {
            close();
            return;
        }
        if (track != current) {
            track = current;
            title.setText(current.getMusicTitle());
            artist.setText(current.getMusicAuthor());
            art = null;
            cover.setScaleType(ImageView.ScaleType.CENTER);
            cover.setImageResource(R.drawable.bot_music);
            seek.setContentDescription(current.getMusicTitle());
        }
        // та же обложка, что у мини-эквалайзера (из файла или найденная)
        Bitmap bitmap = anchor.artwork();
        if (bitmap != null && bitmap != art && !bitmap.isRecycled()) {
            art = bitmap;
            cover.setScaleType(ImageView.ScaleType.CENTER_CROP);
            cover.setImageBitmap(bitmap);
        }
        if (volumeBar != null) volumeBar.setProgressTintList(ColorStateList.valueOf(anchor.accent()));
        boolean active = !media.isMessagePaused();
        if (playing == null || playing != active) {
            glyph.setPause(active, playing != null);
            play.setContentDescription(LocaleController.getString(active ? R.string.AccActionPause : R.string.AccActionPlay));
            playing = active;
        }
        duration = media.getDuration();
        if (duration <= 0) duration = Math.max(0, (long) (current.getDuration() * 1000.0));
        seek.setEnabled(duration > 0 && !media.isDownloadingCurrentMessage());
        if (!dragging) {
            long position = media.getProgressMs(current);
            if (position < 0) position = Math.round(duration * (double) current.audioProgress);
            position = Math.max(0, Math.min(duration, position));
            seek.setProgress(duration == 0 ? 0 : (int) (position * seek.getMax() / duration));
            updateTimes(position);
        }
        if (active && !dragging) panel.postDelayed(tick, 100);
    }

    private void updateTimes(long ms) {
        long seconds = ms / 1000;
        long length = duration / 1000;
        if (seconds == shownPosition && length == shownLength) return;
        shownPosition = seconds;
        shownLength = length;
        elapsed.setText(format(seconds));
        remaining.setText("−" + format(Math.max(0, length - seconds)));
    }

    private static String format(long seconds) {
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    void close() {
        if (window.isShowing()) window.dismiss();
        dispose();
    }

    private void dispose() {
        if (closed) return;
        closed = true;
        panel.removeCallbacks(tick);
        panel.animate().cancel();
        cover.setImageDrawable(null);
        onClose.run();
    }
}
