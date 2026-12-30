// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.text.TextUtils;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.FileProvider;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.ImageReceiver;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.SendMessagesHelper;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.messenger.mogram.QuoteRenderer;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.TLObject;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.SimpleTextView;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Quote image builder & customizer matching Desktop mogram_quote.cpp.
 */
public final class MogramQuoteActivity extends BaseFragment {
    private final long dialogId;
    private final List<MessageObject> sourceMessages;

    private final QuoteRenderer.Options opts = new QuoteRenderer.Options();
    private ImageView previewView;
    private Bitmap renderedBitmap;
    private Bitmap profileShot;
    private List<QuoteRenderer.Line> cachedLines;
    private boolean writing;
    private ShotPreview nativeView;

    static MogramQuoteActivity sample(int account, Context context) {
        ArrayList<MessageObject> list = new ArrayList<>();
        long self = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        for (int i = 0; i < 2; i++) {
            TLRPC.TL_message m = new TLRPC.TL_message();
            m.id = i + 1;
            m.date = (int)(System.currentTimeMillis()/1000) - 60 + i;
            m.peer_id = new TLRPC.TL_peerUser();
            m.peer_id.user_id = self;
            m.from_id = m.peer_id;
            m.out = true;
            m.media = new TLRPC.TL_messageMediaEmpty();
            m.message = MogUi.str(context, i == 0 ? "MogShotFirst" : "MogShotSecond");
            list.add(new MessageObject(account,m,true,false));
        }
        return new MogramQuoteActivity(0, list);
    }

    public static boolean canCapture(Activity activity) {
        return activity != null && !activity.isFinishing()
                && (activity.getWindow().getAttributes().flags & android.view.WindowManager.LayoutParams.FLAG_SECURE) == 0
                && !org.telegram.messenger.mogram.StreamerMode.isCaptureHidden();
    }

    public static void previewProfile(BaseFragment owner, TLObject peer, ImageReceiver avatar,
                                      String name, String username, String about, SimpleTextView profileTitle) {
        Activity activity = owner.getParentActivity();
        if (!canCapture(activity)) return;
        ImageReceiver.BitmapHolder photo = avatar.getBitmapSafe();
        try {
            MogramQuoteActivity preview = new MogramQuoteActivity(0, Collections.emptyList());
            preview.profileShot = drawProfileCard(owner, peer, photo, name, username, about, profileTitle);
            owner.presentFragment(preview);
        } catch (RuntimeException error) {
            FileLog.e(error);
            android.widget.Toast.makeText(activity, MogUi.str(activity, "MogShotBlocked"), android.widget.Toast.LENGTH_SHORT).show();
        } finally {
            if (photo != null) photo.release();
        }
    }

    private static Bitmap drawProfileCard(BaseFragment owner, TLObject peer, ImageReceiver.BitmapHolder photo,
                                          String name, String username, String about, SimpleTextView profileTitle) {
        final int width = 320;
        final int inset = 24;
        final int textWidth = width - 2 * inset;
        final Theme.ResourcesProvider colors = owner.getResourceProvider();
        final Bitmap original = photo == null ? null : photo.bitmap;
        Bitmap image = original;
        if (image != null && !image.isRecycled() && android.os.Build.VERSION.SDK_INT >= 26
                && image.getConfig() == Bitmap.Config.HARDWARE) {
            image = image.copy(Bitmap.Config.ARGB_8888, false);
        }
        final boolean hasPhoto = image != null && !image.isRecycled();
        final boolean hasHandle = !TextUtils.isEmpty(username);
        final int titleTop = width - 10 - 30 - (hasHandle ? 26 : 0);
        final String bio = about == null ? "" : about.trim();
        TextPaint bioPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        bioPaint.setColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, colors));
        bioPaint.setTextSize(13);
        bioPaint.setTypeface(AndroidUtilities.mogRegular());
        StaticLayout bioLayout = bio.isEmpty() ? null : StaticLayout.Builder
                .obtain(bio, 0, bio.length(), bioPaint, textWidth)
                .setIncludePad(false).setMaxLines(18).setEllipsize(TextUtils.TruncateAt.END).build();
        final int height = width + (bioLayout == null ? 0 : bioLayout.getHeight() + 32);
        Bitmap result = Bitmap.createBitmap(3 * width, 3 * height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        canvas.scale(3, 3);
        Path clip = new Path();
        clip.addRoundRect(0, 0, width, height, 24, 24, Path.Direction.CW);
        canvas.clipPath(clip);
        canvas.drawColor(Theme.getColor(Theme.key_windowBackgroundWhite, colors));
        Paint cover = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (hasPhoto) {
            final int size = Math.min(image.getWidth(), image.getHeight());
            final int x = (image.getWidth() - size) / 2;
            final int y = (image.getHeight() - size) / 2;
            canvas.save();
            canvas.rotate(photo.orientation, width / 2f, width / 2f);
            canvas.drawBitmap(image, new Rect(x, y, x + size, y + size), new Rect(0, 0, width, width), cover);
            canvas.restore();
            if (image != original) image.recycle();
            cover.setShader(new LinearGradient(0, titleTop - 44, 0, width,
                    new int[]{0x00000000, 0xa6101014, 0xeb101014}, new float[]{0f, .52f, 1f}, Shader.TileMode.CLAMP));
            canvas.drawRect(0, titleTop - 44, width, width, cover);
        } else {
            cover.setColor(Theme.getColor(Theme.key_windowBackgroundGray, colors));
            canvas.drawRect(0, 0, width, width, cover);
            AvatarDrawable fallback = new AvatarDrawable();
            fallback.setInfo(owner.getCurrentAccount(), peer);
            int left = (width - 96) / 2;
            int top = (titleTop - 96) / 2;
            fallback.setBounds(left, top, left + 96, top + 96);
            fallback.draw(canvas);
        }
        TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        text.setTypeface(AndroidUtilities.bold());
        text.setTextSize(22);
        text.setColor(hasPhoto ? Color.WHITE : Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, colors));
        final Drawable left = profileTitle == null ? null : profileTitle.getLeftDrawable();
        final Drawable status = profileTitle == null ? null : profileTitle.getRightDrawable();
        final float leftMark = profileMarkWidth(left);
        final float rightMark = profileMarkWidth(status);
        final int titleLeft = inset + (leftMark > 0 ? Math.round(leftMark) + 6 : 0);
        final int titleWidth = width - inset - titleLeft - (rightMark > 0 ? Math.round(rightMark) + 4 : 0);
        final float nameEnd = drawProfileLine(canvas, name, text, titleLeft, titleTop, titleWidth, 30);
        drawProfileMark(canvas, left, inset, titleTop + 15);
        drawProfileMark(canvas, status, titleLeft + nameEnd + 4, titleTop + 15);
        if (hasHandle) {
            text.setTypeface(AndroidUtilities.mogRegular());
            text.setTextSize(15);
            text.setColor(hasPhoto ? 0xd7ffffff : bioPaint.getColor());
            drawProfileLine(canvas, "@" + username, text, inset, titleTop + 34, textWidth, 22);
        }
        if (bioLayout != null) {
            canvas.save();
            canvas.translate(inset, width + 16);
            bioLayout.draw(canvas);
            canvas.restore();
        }
        return result;
    }

    private static float drawProfileLine(Canvas canvas, String line, TextPaint text, int x, int y, int width, int height) {
        if (TextUtils.isEmpty(line)) return 0;
        StaticLayout layout = StaticLayout.Builder.obtain(line, 0, line.length(), text, width)
                .setIncludePad(false).setMaxLines(1).setEllipsize(TextUtils.TruncateAt.END).build();
        canvas.save();
        canvas.translate(x, y + (height - layout.getHeight()) / 2f);
        layout.draw(canvas);
        canvas.restore();
        return layout.getLineRight(0);
    }

    private static float profileMarkWidth(Drawable mark) {
        if (mark == null || mark.getBounds().isEmpty()) return 0;
        Rect bounds = mark.getBounds();
        return Math.min(42f, 20f * bounds.width() / bounds.height());
    }

    private static void drawProfileMark(Canvas canvas, Drawable mark, float x, float centerY) {
        final float width = profileMarkWidth(mark);
        if (width <= 0) return;
        Rect bounds = mark.getBounds();
        float scale = width / bounds.width();
        canvas.save();
        canvas.translate(x - bounds.left * scale, centerY - bounds.exactCenterY() * scale);
        canvas.scale(scale, scale);
        mark.draw(canvas);
        canvas.restore();
    }

    public MogramQuoteActivity(long dialogId, List<MessageObject> messages) {
        this.dialogId = dialogId;
        List<MessageObject> sorted = new ArrayList<>(messages != null ? messages : Collections.emptyList());
        Collections.sort(sorted, (a, b) -> {
            int da = a.messageOwner != null ? a.messageOwner.date : 0;
            int db = b.messageOwner != null ? b.messageOwner.date : 0;
            if (da != db) {
                return Integer.compare(da, db);
            }
            return Integer.compare(a.getId(), b.getId());
        });
        this.sourceMessages = sorted;

        opts.dark = MogramSettings.getInt("quote.theme") == 0;
        opts.namesMask = MogramSettings.getInt("quote.names");
        opts.avatarsMask = MogramSettings.getInt("quote.avatars");
        opts.showTime = MogramSettings.get("quote.time", true);
        opts.gradientIndex = Math.max(0, Math.min(MogramSettings.getInt("quote.gradient"), QuoteRenderer.GRADIENTS.length - 1));
        opts.watermark = MogramSettings.getBool("quote.watermark");
        opts.widthPx = MogramSettings.getInt("quote.width");
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(MogUi.str(context, profileShot != null ? "MogProfileShot" : "MogMessageShot"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray, resourceProvider));

        boolean nativeMode = profileShot == null && opts.namesMask == 0 && opts.avatarsMask == 0 && opts.showTime;
        if (nativeMode) {
            android.widget.FrameLayout host = new android.widget.FrameLayout(context);
            nativeView = new ShotPreview(context);
            nativeView.shot.card = opts.dark ? 0 : 1;
            nativeView.shot.gradient = opts.gradientIndex;
            nativeView.shot.watermark = opts.watermark;
            previewView = nativeView;
            host.addView(nativeView, new android.widget.FrameLayout.LayoutParams(-1,-1));
            nativeView.prepare(host, currentAccount, sourceMessages, resourceProvider);
            root.addView(host, LayoutHelper.createLinear(-1,0,1f));
        } else {
            ScrollView scroll = new ScrollView(context);
            scroll.setFillViewport(profileShot != null);
            LinearLayout previewBox = new LinearLayout(context);
            previewBox.setGravity(Gravity.CENTER);
            previewBox.setPadding(dp(16), dp(16), dp(16), dp(16));

            previewView = new ImageView(context);
            previewView.setAdjustViewBounds(true);
            previewView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            previewBox.addView(previewView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
            scroll.addView(previewBox);
            root.addView(scroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        }

        LinearLayout panel = new LinearLayout(context);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider));
        panel.setPadding(dp(14), dp(10), dp(14), dp(14));

        HorizontalScrollView chipsScroll = new HorizontalScrollView(context);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chipsRow = new LinearLayout(context);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        if (nativeMode) {
            LinearLayout tools = new LinearLayout(context);
            HorizontalScrollView bar = new HorizontalScrollView(context);
            bar.setHorizontalScrollBarEnabled(false);
            bar.addView(tools);
            panel.addView(bar, LayoutHelper.createLinear(-1,-2,0,0,0,8));
            nativeView.changed = () -> {
                updateShot(context, tools, chipsRow);
                renderPreview(context);
            };
            updateShot(context, tools, chipsRow);
        } else if (profileShot == null) buildControlChips(context, chipsRow);
        else chipsScroll.setVisibility(View.GONE);
        chipsScroll.addView(chipsRow);
        panel.addView(chipsScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 10));

        LinearLayout actionsRow = new LinearLayout(context);
        actionsRow.setOrientation(LinearLayout.HORIZONTAL);

        TextView btnSend = MogUi.makePillButton(context, MogUi.str(context, "MogQuoteSend"), MogUi.PILL_ACTIVE, resourceProvider);
        if (dialogId == 0 || profileShot != null) btnSend.setVisibility(View.GONE);
        btnSend.setOnClickListener(v -> sendToChat());
        actionsRow.addView(btnSend, LayoutHelper.createLinear(0, 44, 1f, 0, 0, 8, 0));

        TextView btnSave = MogUi.makePillButton(context, MogUi.str(context, "MogQuoteSave"), MogUi.PILL_LIGHT, resourceProvider);
        btnSave.setOnClickListener(v -> saveToGallery());
        actionsRow.addView(btnSave, LayoutHelper.createLinear(0, 44, 1f, 0, 0, 8, 0));

        TextView btnShare = MogUi.makePillButton(context, MogUi.str(context, "MogQuoteShare"), MogUi.PILL_LIGHT, resourceProvider);
        btnShare.setOnClickListener(v -> shareImage());
        actionsRow.addView(btnShare, LayoutHelper.createLinear(0, 44, 1f));

        panel.addView(actionsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        root.addView(panel, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        if (!nativeMode) renderPreview(context);
        fragmentView = root;
        return root;
    }

    private void updateShot(Context ctx, LinearLayout tools, LinearLayout row) {
        tools.removeAllViews();
        row.removeAllViews();
        MogShot s = nativeView.shot;
        s.save();
        Runnable refresh = nativeView.changed;
        for (int i = 3; i >= 1; i--) {
            int mode = i;
            addChip(ctx, tools, maskLabel(ctx, i), () -> {
                nativeView.tool = mode;
                updateShot(ctx, tools, row);
            });
            if (mode == nativeView.tool) {
                TextView selected = (TextView)tools.getChildAt(tools.getChildCount()-1);
                int accent = Theme.getColor(Theme.key_windowBackgroundWhiteBlueText, resourceProvider);
                selected.setTextColor(accent);
                selected.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(16),
                        Theme.multAlpha(accent,.14f),Theme.multAlpha(accent,.25f)));
            }
        }
        addChip(ctx, tools, MogUi.str(ctx,"MogShotUndo"), () -> {
            if (!s.marks.isEmpty()) {
                s.marks.remove(s.marks.size()-1);
                refresh.run();
            }
        });
        tools.getChildAt(3).setAlpha(s.marks.isEmpty() ? .45f : 1f);
        addChip(ctx,row,MogUi.str(ctx,s.gradient < 0 ? "MogShotCustom" : s.gradient == 0 ? "MogShotClear" :
                QuoteRenderer.GRADIENTS[s.gradient].titleRes), () -> {
            s.gradient = (s.gradient+1)%QuoteRenderer.GRADIENTS.length;
            MogramSettings.setInt("quote.gradient",s.gradient);
            refresh.run();
        });
        addChip(ctx,row,MogUi.str(ctx,s.card == 0 ? "MogQuoteDark" : s.card == 1 ? "MogQuoteLight" : "MogShotNoCard"), () -> {
            s.card = (s.card+1)%3;
            refresh.run();
        });
        addChip(ctx,row,MogUi.str(ctx,"MogShotFrame") + (s.frame ? " ✓" : ""), () -> {s.frame = !s.frame; refresh.run();});
        addChip(ctx,row,s.quality+"×", () -> {s.quality = s.quality == 4 ? 2 : s.quality+1; refresh.run();});
        addChip(ctx,row,MogUi.str(ctx,"MogShotShadow") + (s.shadow ? " ✓" : ""), () -> {s.shadow = !s.shadow; refresh.run();});
        addChip(ctx,row,MogUi.str(ctx,"MogShotMargin")+" "+s.padding, () -> {
            s.padding = (s.padding+10)%130;
            refresh.run();
        });
        addChip(ctx,row,"Mogram" + (s.watermark ? " ✓" : ""), () -> {
            s.watermark = !s.watermark;
            MogramSettings.setBool("quote.watermark",s.watermark);
            refresh.run();
        });
        addChip(ctx,row,MogUi.str(ctx,"MogShotCustom"), () -> {
            android.widget.EditText input = new android.widget.EditText(ctx);
            input.setSingleLine();
            input.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
            input.setText(String.format(Locale.ROOT,"#%06X #%06X",s.gradient < 0 ? s.customA & 0xffffff : 0x232526,
                    s.gradient < 0 ? s.customB & 0xffffff : 0x414345));
            org.telegram.ui.ActionBar.AlertDialog.Builder b = new org.telegram.ui.ActionBar.AlertDialog.Builder(ctx,resourceProvider);
            b.setTitle(MogUi.str(ctx,"MogShotCustom"));
            b.setView(input);
            b.setPositiveButton(LocaleController.getString(R.string.OK),(dialog,which) -> {
                String value = input.getText().toString().trim();
                if (!value.matches("#[a-fA-F0-9]{6} +#[a-fA-F0-9]{6}")) {
                    android.widget.Toast.makeText(ctx,"#232526 #414345",0).show();
                    return;
                }
                String[] hex = value.split(" +");
                s.customA = android.graphics.Color.parseColor(hex[0]);
                s.customB = android.graphics.Color.parseColor(hex[1]);
                s.gradient = -1;
                refresh.run();
            });
            showDialog(b.create());
        });
    }

    private void buildControlChips(Context ctx, LinearLayout row) {
        row.removeAllViews();
        addChip(ctx, row, MogUi.str(ctx, opts.dark ? "MogQuoteDark" : "MogQuoteLight"), () -> {
            opts.dark = !opts.dark;
            MogramSettings.setInt("quote.theme", opts.dark ? 0 : 1);
            buildControlChips(ctx, row);
            renderPreview(ctx);
        });
        addChip(ctx, row, MogUi.str(ctx, "MogQuoteNames") + ": " + maskLabel(ctx, opts.namesMask), () -> {
            opts.namesMask = (opts.namesMask + 1) % 4;
            MogramSettings.setInt("quote.names", opts.namesMask);
            buildControlChips(ctx, row);
            renderPreview(ctx);
        });
        addChip(ctx, row, MogUi.str(ctx, "MogQuoteAvatars") + ": " + maskLabel(ctx, opts.avatarsMask), () -> {
            opts.avatarsMask = (opts.avatarsMask + 1) % 4;
            MogramSettings.setInt("quote.avatars", opts.avatarsMask);
            buildControlChips(ctx, row);
            renderPreview(ctx);
        });
        addChip(ctx, row, MogUi.str(ctx, QuoteRenderer.GRADIENTS[opts.gradientIndex].titleRes), () -> {
            opts.gradientIndex = (opts.gradientIndex + 1) % QuoteRenderer.GRADIENTS.length;
            MogramSettings.setInt("quote.gradient", opts.gradientIndex);
            buildControlChips(ctx, row);
            renderPreview(ctx);
        });
        addChip(ctx, row, MogUi.str(ctx, "MogQuoteTime") + ": " + (opts.showTime ? "ON" : "OFF"), () -> {
            opts.showTime = !opts.showTime;
            MogramSettings.setBool("quote.time", opts.showTime);
            buildControlChips(ctx, row);
            renderPreview(ctx);
        });
        addChip(ctx, row, MogUi.str(ctx, "MogQuoteWatermark") + ": " + (opts.watermark ? "ON" : "OFF"), () -> {
            opts.watermark = !opts.watermark;
            MogramSettings.setBool("quote.watermark", opts.watermark);
            buildControlChips(ctx, row);
            renderPreview(ctx);
        });
    }

    private String maskLabel(Context ctx, int mask) {
        switch (mask) {
            case QuoteRenderer.MASK_BLUR: return MogUi.str(ctx, "MogMaskBlur");
            case QuoteRenderer.MASK_PIXELATE: return MogUi.str(ctx, "MogMaskPixel");
            case QuoteRenderer.MASK_FILL: return MogUi.str(ctx, "MogMaskFill");
            default: return MogUi.str(ctx, "MogMaskNone");
        }
    }

    private void addChip(Context ctx, LinearLayout row, String label, Runnable onClick) {
        TextView chip = new TextView(ctx);
        chip.setText(label);
        chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        chip.setTypeface(AndroidUtilities.bold());
        int fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider);
        int bg = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider), 0.16f);
        chip.setTextColor(fg);
        chip.setPadding(dp(12), dp(7), dp(12), dp(7));
        chip.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(16), bg, Theme.multAlpha(fg, 0.15f)));
        chip.setOnClickListener(v -> onClick.run());
        row.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
    }

    private void renderPreview(Context ctx) {
        renderedBitmap = nativeView == null ? profileShot : nativeView.render();
        if (renderedBitmap == null && !sourceMessages.isEmpty()) {
            if (cachedLines == null) cachedLines = collectLines(ctx);
            renderedBitmap = QuoteRenderer.render(cachedLines, opts);
        }
        previewView.setImageBitmap(renderedBitmap);
        if (renderedBitmap == null) {
            android.widget.Toast.makeText(ctx, MogUi.str(ctx, "MogShotLimit"), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private List<QuoteRenderer.Line> collectLines(Context ctx) {
        MessagesController mc = MessagesController.getInstance(currentAccount);
        SimpleDateFormat fmt = new SimpleDateFormat("HH:mm", Locale.getDefault());
        List<QuoteRenderer.Line> out = new ArrayList<>();
        long lastSender = 0;

        for (MessageObject msg : sourceMessages) {
            long senderId = msg.getFromChatId();
            if (senderId == 0) {
                senderId = dialogId;
            }
            String senderName = "";
            Bitmap avatar = null;
            if (senderId > 0) {
                TLRPC.User u = mc.getUser(senderId);
                senderName = u != null ? UserObject.getUserName(u) : String.valueOf(senderId);
                if (senderId != lastSender) avatar = loadAvatar(u, null, senderId, senderName);
            } else {
                TLRPC.Chat ch = mc.getChat(-senderId);
                senderName = ch != null ? ch.title : String.valueOf(senderId);
                if (senderId != lastSender) avatar = loadAvatar(null, ch, senderId, senderName);
            }

            QuoteRenderer.Line line = new QuoteRenderer.Line();
            line.name = senderName;
            line.nameColor = QuoteRenderer.nameColor(senderId);
            line.out = msg.isOutOwner();
            line.first = (senderId != lastSender);
            lastSender = senderId;
            line.avatar = line.first ? avatar : null;

            CharSequence txt = msg.messageText;
            if (!TextUtils.isEmpty(msg.caption)) {
                txt = msg.caption;
            }
            line.text = !TextUtils.isEmpty(txt) ? txt.toString() : MogUi.str(ctx, "MogQuoteAttachment");
            int sec = msg.messageOwner != null ? msg.messageOwner.date : 0;
            line.time = fmt.format(new Date(sec * 1000L));
            out.add(line);
        }
        return out;
    }

    private Bitmap loadAvatar(TLRPC.User user, TLRPC.Chat chat, long senderId, String title) {
        try {
            TLRPC.FileLocation loc = null;
            if (user != null && user.photo != null) {
                loc = user.photo.photo_small;
            } else if (chat != null && chat.photo != null) {
                loc = chat.photo.photo_small;
            }
            if (loc != null) {
                File f = FileLoader.getInstance(currentAccount).getPathToAttach(loc, true);
                if (f != null && f.exists()) {
                    Bitmap raw = BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (raw != null) {
                        Bitmap circ = QuoteRenderer.makeCircleAvatar(raw, 80);
                        raw.recycle();
                        return circ;
                    }
                }
            }
            AvatarDrawable ad = new AvatarDrawable();
            if (user != null) {
                ad.setInfo(currentAccount, user);
            } else if (chat != null) {
                ad.setInfo(currentAccount, chat);
            } else {
                ad.setInfo(senderId, title, null);
            }
            Bitmap b = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            ad.setBounds(0, 0, 80, 80);
            ad.draw(c);
            Bitmap circ = QuoteRenderer.makeCircleAvatar(b, 80);
            b.recycle();
            return circ;
        } catch (Throwable ignore) {
            return null;
        }
    }

    private void export(java.util.function.Consumer<File> action) {
        Activity activity = getParentActivity();
        if (writing || !canCapture(activity)) return;
        if (renderedBitmap == null) {
            showExportError();
            return;
        }
        Bitmap image = renderedBitmap;
        File dir = new File(activity.getCacheDir(), "quotes");
        writing = true;
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            File output = null;
            try {
                dir.mkdirs();
                File[] files = dir.listFiles();
                if (files != null) {
                    long expiry = System.currentTimeMillis() - 86400000L;
                    for (File old : files) {
                        if (old.getName().startsWith("quote_") && old.lastModified() < expiry) old.delete();
                    }
                }
                output = File.createTempFile("quote_", ".png", dir);
                try (FileOutputStream stream = new FileOutputStream(output)) {
                    if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw new java.io.IOException();
                }
            } catch (Exception failure) {
                if (output != null) output.delete();
                output = null;
            }
            File result = output;
            AndroidUtilities.runOnUIThread(() -> {
                writing = false;
                if (isFinished || getParentActivity() != activity || !canCapture(activity) || renderedBitmap != image) {
                    if (result != null) result.delete();
                    return;
                }
                if (result != null) action.accept(result);
                else showExportError();
            });
        });
    }

    private void showExportError() {
        if (getParentActivity() != null) android.widget.Toast.makeText(getParentActivity(),
                MogUi.str(getParentActivity(), "MogShotError"), android.widget.Toast.LENGTH_LONG).show();
    }

    private void sendToChat() {
        if (profileShot == null && dialogId != 0) export(this::sendPng);
    }

    private void sendPng(File png) {
        SendMessagesHelper.prepareSendingPhoto(
            getAccountInstance(),
            png.getAbsolutePath(),
            null,
            dialogId,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            0,
            null,
            true,
            0,
            0,
            null
        );
        finishFragment();
    }

    @Override
    public boolean isSwipeBackEnabled(android.view.MotionEvent event) {
        return nativeView == null;
    }

    private void saveToGallery() { export(this::saveToGallery); }

    private void saveToGallery(File png) {
        Activity act = getParentActivity();
        if (act == null || png == null) {
            return;
        }
        // MediaController rejects app-private cache paths. Only copy the PNG created by export().
        android.content.ContentResolver resolver = act.getContentResolver();
        writing = true;
        org.telegram.messenger.Utilities.globalQueue.postRunnable(() -> {
            Uri uri = null;
            boolean success = false;
            try {
                android.content.ContentValues meta = new android.content.ContentValues();
                meta.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, png.getName());
                meta.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/png");
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    meta.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Mogram");
                    meta.put(android.provider.MediaStore.Images.Media.IS_PENDING, 1);
                }
                uri = resolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, meta);
                if (uri == null) throw new java.io.IOException();
                try (java.io.InputStream in = new java.io.FileInputStream(png);
                     java.io.OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null) throw new java.io.IOException();
                    byte[] data = new byte[32768];
                    int n;
                    while ((n = in.read(data)) != -1) out.write(data,0,n);
                }
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    meta.clear();
                    meta.put(android.provider.MediaStore.Images.Media.IS_PENDING, 0);
                    if (resolver.update(uri,meta,null,null) != 1) throw new java.io.IOException();
                }
                success = true;
            } catch (Exception error) {
                if (uri != null) {
                    try { resolver.delete(uri,null,null); } catch (Exception ignored) {}
                }
            } finally {
                png.delete();
            }
            boolean saved = success;
            AndroidUtilities.runOnUIThread(() -> {
                writing = false;
                if (isFinished || getParentActivity() != act) return;
                if (!saved) { showExportError(); return; }
                BulletinFactory.of(this).createSimpleBulletin(R.raw.done, MogUi.str(act, "MogShotSaved")).show();
            });
        });
    }

    private void shareImage() { export(this::shareImage); }

    private void shareImage(File png) {
        Activity act = getParentActivity();
        if (act == null || png == null) {
            return;
        }
        try {
            Uri uri = FileProvider.getUriForFile(act, act.getPackageName() + ".provider", png);
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("image/png");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            act.startActivity(Intent.createChooser(intent, MogUi.str(act, "MogQuoteShare")));
        } catch (Throwable e) {
            showExportError();
        }
    }

    @Override
    public void onFragmentDestroy() {
        if (nativeView != null) nativeView.release();
        if (previewView != null) previewView.setImageDrawable(null);
        cachedLines = null;
        profileShot = null;
        renderedBitmap = null;
        super.onFragmentDestroy();
    }
}
