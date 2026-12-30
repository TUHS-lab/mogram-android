// This file is part of Mogram. SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import android.graphics.Canvas;
import android.view.View;
import android.widget.FrameLayout;
import org.telegram.messenger.MediaDataController;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.ChatActivityEnterView;
import org.telegram.ui.Components.chat.ChatInputViewsContainer;
import static org.telegram.messenger.AndroidUtilities.dp;

public final class ChatPet extends View {
    private final ChatInputViewsContainer host;
    private final ChatActivityEnterView input;
    private final int account;
    private TLRPC.TL_messages_stickerSet pack;
    private AnimatedEmojiDrawable sprite;
    private int role = -1;
    private boolean reacting;
    private final Runnable rest = () -> { reacting = false; update(); };

    public static void install(ChatInputViewsContainer host, ChatActivityEnterView input, int account) {
        ChatPet pet = new ChatPet(host,input,account);
        host.addView(pet,new FrameLayout.LayoutParams(dp(42),dp(42)));
    }
    private ChatPet(ChatInputViewsContainer parent,ChatActivityEnterView field,int id) {
        super(parent.getContext());
        host=parent;
        input=field;
        account=id;
        setContentDescription("Clawd");
        setVisibility(INVISIBLE);
        setOnClickListener(v -> {
            reacting=true;
            switchTo(24);
            removeCallbacks(rest);
            postDelayed(rest,1750);
            if (MogUi.motionEnabled()) {
                animate().cancel();
                setScaleX(.80f);
                setScaleY(.80f);
                animate().scaleX(1).scaleY(1).setDuration(380)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(2f)).start();
            }
        });
    }
    private final android.view.ViewTreeObserver.OnPreDrawListener tick = () -> { update(); return true; };
    private void update() {
        boolean visible = pack!=null && input.hasMogComposer() && input.isShown() && host.getInputBubbleTop()>getHeight();
        setVisibility(visible ? VISIBLE : INVISIBLE);
        if (!visible) { release(); return; }
        setX(dp(40));
        setY(host.getInputBubbleTop()-getHeight()+dp(6));
        if (!reacting) switchTo(input.getEditField().length()>0 ? 77 : 16);
    }
    private void switchTo(int index) {
        if (role==index || pack==null || index>=pack.documents.size()) return;
        release();
        role=index;
        sprite=AnimatedEmojiDrawable.make(account,AnimatedEmojiDrawable.CACHE_TYPE_KEYBOARD,pack.documents.get(index));
        sprite.addView(this);
        invalidate();
    }
    private void release() {
        if (sprite!=null) sprite.removeView(this);
        sprite=null;
        role=-1;
    }
    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        getViewTreeObserver().addOnPreDrawListener(tick);
        TLRPC.TL_inputStickerSetShortName ref = new TLRPC.TL_inputStickerSetShortName();
        ref.short_name="Clawd_by_PackCreatorBot";
        MediaDataController.getInstance(account).getStickerSet(ref,0,false, set ->
                AndroidUtilities.runOnUIThread(() -> {
                    if (isAttachedToWindow() && set!=null && set.documents.size()>77) {
                        pack=set;
                        update();
                    }
                }));
    }
    @Override protected void onDetachedFromWindow() {
        removeCallbacks(rest);
        reacting=false;
        if (getViewTreeObserver().isAlive()) getViewTreeObserver().removeOnPreDrawListener(tick);
        release();
        super.onDetachedFromWindow();
    }
    @Override protected void onDraw(Canvas canvas) {
        if (sprite!=null) {
            sprite.setBounds(0,0,getWidth(),getHeight());
            sprite.draw(canvas);
        }
    }
}
