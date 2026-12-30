// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import androidx.core.view.OneShotPreDrawListener;
import org.telegram.messenger.*;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.ChatMessageCell;
import java.util.List;

final class ShotPreview extends ImageView {
    final MogShot shot = new MogShot();
    int tool = 3;
    private Bitmap source;
    private float scale;
    private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF drag = new RectF();
    private final Matrix inverse = new Matrix();
    private final float[] point = new float[2];
    private boolean drawing;
    Runnable changed;
    private LinearLayout stage;
    private Runnable capture;

    ShotPreview(Context context) {
        super(context);
        setScaleType(ScaleType.FIT_CENTER);
        setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray));
        setPadding(dp(12), dp(12), dp(12), dp(12));
        brush.setColor(0x99ffffff);
    }

    private static boolean joined(MessageObject a, MessageObject b) {
        return a.getSenderId() == b.getSenderId() && a.isOutOwner() == b.isOutOwner()
                && a.dateKeyInt == b.dateKeyInt
                && Math.abs((long)a.messageOwner.date - b.messageOwner.date) < 900;
    }

    void prepare(FrameLayout host, int account, List<MessageObject> list, Theme.ResourcesProvider provider) {
        stage = new LinearLayout(getContext());
        stage.setOrientation(LinearLayout.VERTICAL);
        stage.setAlpha(0);
        stage.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        host.addView(stage, 0, new FrameLayout.LayoutParams(Math.min(dp(480), AndroidUtilities.displaySize.x), -2));
        for (int i = 0; i < list.size(); i++) {
            MessageObject msg = list.get(i);
            if (i > 0 && list.get(i-1).dateKeyInt != msg.dateKeyInt) {
                TextView date = new TextView(getContext());
                date.setText(LocaleController.formatDateChat(msg.messageOwner.date));
                date.setTextSize(12);
                date.setTypeface(AndroidUtilities.bold());
                date.setGravity(Gravity.CENTER);
                date.setTextColor(Theme.getColor(Theme.key_chat_serviceText, provider));
                date.setBackground(Theme.createRoundRectDrawable(dp(12),Theme.getColor(Theme.key_chat_serviceBackground, provider)));
                date.setPadding(dp(10),0,dp(10),0);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2,dp(24));
                lp.gravity = Gravity.CENTER_HORIZONTAL;
                lp.topMargin = lp.bottomMargin = dp(6);
                stage.addView(date,lp);
            }
            ChatMessageCell cell = new ChatMessageCell(getContext(), account, false, null, provider) {
                @Override public boolean isDrawSelectionBackground() { return false; }
            };
            cell.setDelegate(new ChatMessageCell.ChatMessageCellDelegate() {
                @Override public boolean canPerformActions() { return false; }
            });
            cell.isChat = msg.getDialogId() < 0;
            cell.setFullyDraw(true);
            stage.addView(cell, new LinearLayout.LayoutParams(-1,-2));
            cell.setMessageObject(msg, null, i+1 < list.size() && joined(msg,list.get(i+1)),
                    i > 0 && joined(list.get(i-1),msg), false);
        }
        LinearLayout layout = stage;
        capture = () -> {
            if (stage != layout || !layout.isAttachedToWindow()) return;
            try {
                int w = stage.getWidth(), h = stage.getHeight();
                if (w > 0 && h > 0) {
                    float ratio = Math.min(4f / AndroidUtilities.density,
                            Math.min(5200f/h, (float)Math.sqrt(5200000.0/w/h)));
                    scale = ratio * AndroidUtilities.density;
                    source = Bitmap.createBitmap(Math.max(1,Math.round(w*ratio)), Math.max(1,Math.round(h*ratio)),Bitmap.Config.ARGB_8888);
                    source.setDensity(Bitmap.DENSITY_NONE);
                    Canvas c = new Canvas(source);
                    c.scale(ratio,ratio);
                    for (int i = 0; i < stage.getChildCount(); i++) {
                        View child = stage.getChildAt(i);
                        c.save();
                        c.translate(child.getLeft(),child.getTop());
                        if (!(child instanceof ChatMessageCell)) {
                            child.draw(c);
                            c.restore();
                            continue;
                        }
                        ChatMessageCell cell = (ChatMessageCell)child;
                        cell.draw(c);
                        ImageReceiver avatar = cell.getAvatarImage();
                        if (avatar != null && !cell.drawPinnedBottom()) {
                            avatar.setImageY(cell.getHeight()-avatar.getImageHeight()-dp(4));
                            avatar.draw(c);
                        }
                        c.restore();
                    }
                }
            } catch (RuntimeException | OutOfMemoryError error) {
                FileLog.e(error);
                source = null;
            } finally {
                host.removeView(stage);
                stage = null;
            }
            if (changed != null) changed.run();
        };
        OneShotPreDrawListener.add(layout, () -> {
            if (stage == layout) layout.postDelayed(capture, 320);
        });
    }

    void release() {
        changed = null;
        if (stage != null) {
            stage.removeCallbacks(capture);
            if (stage.getParent() instanceof ViewGroup) {
                ((ViewGroup) stage.getParent()).removeView(stage);
            }
        }
        capture = null;
        source = null;
        stage = null;
        setImageDrawable(null);
    }

    Bitmap render() {
        try {
            return source == null ? null : shot.compose(getResources(), source, scale);
        } catch (RuntimeException | OutOfMemoryError e) {
            FileLog.e(e);
            return null;
        }
    }

    @Override public boolean onTouchEvent(MotionEvent event) {
        if (getDrawable() == null || shot.content.isEmpty() || !getImageMatrix().invert(inverse)) return false;
        point[0] = event.getX() - getPaddingLeft();
        point[1] = event.getY() - getPaddingTop();
        inverse.mapPoints(point);
        Rect b = shot.content;
        float x = Math.max(b.left, Math.min(b.right, point[0]));
        float y = Math.max(b.top, Math.min(b.bottom, point[1]));
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            getParent().requestDisallowInterceptTouchEvent(true);
            drawing = true;
            drag.set(x,y,x,y);
        } else if (drawing) {
            drag.right = x;
            drag.bottom = y;
            if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) drawing = false;
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                drawing = false;
                drag.sort();
                if (drag.width() >= 2 && drag.height() >= 2 && shot.marks.size() < 64) {
                    drag.offset(-b.left,-b.top);
                    shot.marks.add(new MogShot.Mark(new RectF(drag.left/b.width(),drag.top/b.height(),
                            drag.right/b.width(),drag.bottom/b.height()),tool));
                    changed.run();
                }
            }
        }
        invalidate();
        return true;
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (drawing) {
            c.save();
            c.translate(getPaddingLeft(),getPaddingTop());
            c.concat(getImageMatrix());
            RectF area = new RectF(drag);
            area.sort();
            c.drawRect(area,brush);
            c.restore();
        }
    }
}
