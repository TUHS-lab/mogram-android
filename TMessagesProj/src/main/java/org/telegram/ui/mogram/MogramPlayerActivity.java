// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.widget.ImageView;
import org.telegram.ui.Components.PlayPauseDrawable;
import org.telegram.ui.Components.RLottieImageView;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MediaController;
import org.telegram.messenger.MessageObject;
import org.telegram.messenger.NotificationCenter;
import org.telegram.messenger.R;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.audioinfo.AudioInfo;
import org.telegram.messenger.mogram.LrcParser;
import org.telegram.messenger.mogram.LyricsRepository;
import org.telegram.messenger.mogram.MogramSettings;
import org.telegram.messenger.mogram.SoundCloudClient;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.VideoPlayer;
import androidx.media3.common.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Mogram Music Hub: Vinyl spinning cover disc, synchronized LRC lyrics,
 * cover-tinted backdrop, Equalizer/BassBoost presets, queue & SoundCloud streaming.
 */
public class MogramPlayerActivity extends BaseFragment implements NotificationCenter.NotificationCenterDelegate {
    public static void open(BaseFragment host) {
        open(host, "");
    }

    static void open(BaseFragment host, String destination) {
        if (host == null || host.getParentLayout() == null) {
            host = org.telegram.ui.LaunchActivity.getSafeLastFragment();
        }
        if (host == null || host.getParentLayout() == null || host instanceof MogramPlayerActivity
                || host.getParentLayout().getLastFragment() instanceof MogramPlayerActivity) return;
        MogramPlayerActivity player = new MogramPlayerActivity();
        player.destination = destination;
        player.setCurrentAccount(host.getCurrentAccount());
        host.presentFragment(player);
    }

    private String destination = "";

    private MessageObject currentSong() {
        MessageObject msg = MediaController.getInstance().getPlayingMessageObject();
        return msg != null && msg.currentAccount == currentAccount && msg.isMusic() ? msg : null;
    }

    private static final int TAB_PLAYER = 0;
    private static final int TAB_LYRICS = 1;
    private static final int TAB_QUEUE = 2;
    private static final int TAB_SOUNDCLOUD = 3;

    private FrameLayout rootLayout;
    private static final int CANVAS = 0xff19191b;
    private int backdrop = CANVAS;
    private android.animation.ValueAnimator colorFade;
    private VinylCoverView vinylView;
    private ExpressiveSeekView seekView;
    private TextView titleView;
    private TextView artistView;
    private TextView timeLeftView;
    private TextView timeRightView;
    private ImageView playPauseBtn;
    private PlayPauseDrawable transportIcon;
    private Boolean displayedPlaying;
    private TextView filterBtn;
    private TextView eqBtn;

    private FrameLayout contentPager;
    private LinearLayout playerTabView;
    private MogSongMeter playerMeter;
    private ImageView lyricArt;
    private TextView lyricTitle, lyricArtist;
    private LinearLayout lyricsPage;
    private boolean widePlayer;
    private android.animation.ValueAnimator lyricMotion;
    private long manualScrollUntil;
    private ScrollView lyricsScroll;
    private LinearLayout lyricsContainer;
    private android.widget.ListView queueScroll;
    private QueueAdapter queueAdapter;
    private LinearLayout transport;
    private View audioOptions;
    private TextView findMusic, savedMusic;
    private MessagesController.SavedMusicList library;
    private ImageView orderButton, repeatButton;
    private View prevBtn, nextBtn;
    private boolean hasTrack;
    private LinearLayout scTabView;
    private LinearLayout scResultsContainer;
    private EditText scSearchInput;
    private TextView scAuthBtn;

    private final TextView[] tabButtons = new TextView[4];
    private LinearLayout playerTabs;
    private float tabIndicatorPosition;
    private android.animation.ValueAnimator tabIndicatorMotion;
    private int currentTab = TAB_PLAYER;

    private String lastTrackKey = "";
    private LrcParser.Lyrics currentLyrics = LrcParser.Lyrics.empty();
    private int activeLyricIndex = -1;
    private final List<KaraokeLineView> lyricViews = new ArrayList<>();

    private List<SoundCloudClient.Track> cloudQueue = java.util.Collections.emptyList();
    private TextView radioButton;
    private int radioRequest;
    private VideoPlayer scPlayer;
    private SoundCloudClient.Track scCurrentTrack;
    private boolean scPrepared = false;
    private boolean scPlaying = false;

    private boolean foreground;
    private long shownSecond = -1, shownRemaining = -1;
    private int streamRequest, resultsRequest;
    private android.widget.HorizontalScrollView tabStrip;
    private int highlighted = -1;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean karaokeScheduled;
    private final Runnable karaokeFrame = new Runnable() {
        @Override public void run() {
            karaokeScheduled = false;
            if (!foreground || currentTab != TAB_LYRICS && !dualPane() || !currentLyrics.synced) return;
            long position = scCurrentTrack != null
                    ? (scPrepared && scPlayer != null ? scPlayer.getCurrentPosition() : -1)
                    : MediaController.getInstance().getProgressMs(currentSong());
            if (position >= 0) updateLyricsPosition(position);
            if (scCurrentTrack != null ? scPlaying : currentSong() != null && !MediaController.getInstance().isMessagePaused()) {
                scheduleKaraokeFrame();
            }
        }
    };

    private void scheduleKaraokeFrame() {
        if (!karaokeScheduled && foreground && lyricsPage != null && lyricsPage.isShown() && currentLyrics.synced) {
            karaokeScheduled = true;
            lyricsPage.postOnAnimation(karaokeFrame);
        }
    }

    private void stopKaraokeFrame() {
        if (lyricsPage != null) lyricsPage.removeCallbacks(karaokeFrame);
        karaokeScheduled = false;
    }
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            if (!foreground || scPlayer == null || !scPlaying) return;
            updateProgressUi();
            handler.postDelayed(this, currentTab == TAB_LYRICS || dualPane() ? 50L : 125L);
        }
    };

    @Override
    public boolean onFragmentCreate() {
        super.onFragmentCreate();
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingDidStart);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.musicListLoaded);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.moreMusicDidLoad);
        NotificationCenter.getInstance(currentAccount).addObserver(this, NotificationCenter.musicDidLoad);
        return true;
    }

    @Override
    public void onResume() {
        super.onResume();
        foreground = true;
        handler.removeCallbacks(ticker);
        if (titleView != null) {
            refreshTrackMetadata();
            updateProgressUi();
            if (currentTab == TAB_QUEUE) rebuildQueueList();
        }
        handler.post(ticker);
    }

    @Override
    public void onPause() {
        foreground = false;
        stopKaraokeFrame();
        if (playerMeter != null) playerMeter.setPlaying(false);
        if (lyricMotion != null) lyricMotion.cancel();
        if (colorFade != null) colorFade.end();
        if (tabIndicatorMotion != null) tabIndicatorMotion.end();
        if (vinylView != null) {
            vinylView.animate().cancel();
            vinylView.setScaleX(1f);
            vinylView.setScaleY(1f);
            vinylView.setSpinning(false);
        }
        if (contentPager != null) {
            for (int i = 0; i < contentPager.getChildCount(); i++) {
                View child = contentPager.getChildAt(i);
                child.animate().cancel();
                child.setTranslationX(0f);
                child.setScaleX(1f);
                child.setScaleY(1f);
                child.setAlpha(1f);
            }
        }
        if (seekView != null) seekView.wavy = false;
        handler.removeCallbacks(ticker);
        super.onPause();
    }

    @Override
    public void onFragmentDestroy() {
        foreground = false;
        stopKaraokeFrame();
        if (playerMeter != null) playerMeter.setPlaying(false);
        if (lyricMotion != null) lyricMotion.cancel();
        if (tabIndicatorMotion != null) tabIndicatorMotion.cancel();
        handler.removeCallbacks(ticker);
        releaseSoundCloudPlayer();
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidStart);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingPlayStateChanged);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingProgressDidChanged);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.messagePlayingDidReset);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.musicListLoaded);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.moreMusicDidLoad);
        NotificationCenter.getInstance(currentAccount).removeObserver(this, NotificationCenter.musicDidLoad);
        ++resultsRequest;
        lastTrackKey = "";
        super.onFragmentDestroy();
    }

    @Override
    public void didReceivedNotification(int id, int account, Object... args) {
        if (id == NotificationCenter.musicListLoaded || id == NotificationCenter.moreMusicDidLoad
                || id == NotificationCenter.musicDidLoad) {
            if (foreground && currentTab == TAB_QUEUE) rebuildQueueList();
            return;
        }
        if (id == NotificationCenter.messagePlayingDidStart && scCurrentTrack != null) {
            releaseSoundCloudPlayer();
        }
        if (scCurrentTrack == null && foreground && titleView != null) {
            if (id == NotificationCenter.messagePlayingProgressDidChanged) {
                updateProgressUi();
                return;
            }
            refreshTrackMetadata();
            updateProgressUi();
            if (currentTab == TAB_QUEUE) {
                rebuildQueueList();
            }
        }
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(MogUi.str(context, "MogMusicHubTitle"));
        actionBar.setCastShadows(false);
        actionBar.setBackgroundColor(backdrop);
        actionBar.setItemsColor(0xffffffff, false);
        actionBar.setTitleColor(0xffffffff);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == 1) {
                    AudioFilterController.showEqualizerDialog(getParentActivity(), resourceProvider, () -> updateFilterLabel(context));
                }
            }
        });
        actionBar.createMenu().addItem(1, R.drawable.msg_photo_settings);

        rootLayout = new FrameLayout(context);
        rootLayout.setBackgroundColor(backdrop);

        LinearLayout mainCol = new LinearLayout(context);
        mainCol.setOrientation(LinearLayout.VERTICAL);
        mainCol.setPadding(dp(16), dp(8), dp(16), dp(16));
        rootLayout.addView(mainCol, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        // Tab strip
        tabIndicatorPosition = TAB_PLAYER;
        LinearLayout tabs = playerTabs = new LinearLayout(context) {
            private final Paint indicatorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void dispatchDraw(Canvas canvas) {
                if (tabButtons[0] != null && tabButtons[0].getWidth() > 0) {
                    float position = Math.max(0, Math.min(tabButtons.length - 1, tabIndicatorPosition));
                    int from = (int) position;
                    int to = Math.min(from + 1, tabButtons.length - 1);
                    View first = tabButtons[from], second = tabButtons[to];
                    float fraction = position - from;
                    indicatorPaint.setColor(0x33ffffff);
                    canvas.drawRoundRect(
                            AndroidUtilities.lerp(first.getLeft(), second.getLeft(), fraction),
                            first.getTop(),
                            AndroidUtilities.lerp(first.getRight(), second.getRight(), fraction),
                            first.getBottom(), dp(18), dp(18), indicatorPaint);
                }
                super.dispatchDraw(canvas);
            }
        };
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setGravity(Gravity.CENTER);
        tabs.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabStrip = new android.widget.HorizontalScrollView(context);
        tabStrip.setFillViewport(true);
        tabStrip.setHorizontalScrollBarEnabled(false);
        tabStrip.setBackground(MogUi.roundRect(0x50000000, 22));
        int[] icons = {R.drawable.msg_voice_headphones, R.drawable.outline_caption_24,
                R.drawable.msg_list, R.drawable.mog_soundcloud};
        String[] tabKeys = {"MogMusicTabPlayer", "MogMusicTabLyrics", "MogMusicTabQueue", "SoundCloud"};
        for (int i = 0; i < 4; i++) {
            final int idx = i;
            TextView tv = new TextView(context);
            tv.setText(i == 3 ? "SoundCloud" : MogUi.str(context, tabKeys[i]));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            tv.setTypeface(AndroidUtilities.bold());
            tv.setGravity(Gravity.CENTER);
            tv.setSingleLine(true);
            tv.setMinHeight(dp(56));
            tv.setMinWidth(dp(66));
            tv.setIncludeFontPadding(false);
            tv.setPadding(dp(6), dp(7), dp(6), dp(6));
            tv.setCompoundDrawables(null, glyph(context, icons[i], 22, 0xffdedee2), null, null);
            tv.setCompoundDrawablePadding(dp(3));
            MogUi.pressFeedback(tv);
            tv.setOnClickListener(v -> selectTab(idx));
            tabButtons[i] = tv;
            tabs.addView(tv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 1f));
        }
        tabStrip.addView(tabs, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        mainCol.addView(tabStrip, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

        widePlayer = false;
        contentPager = new FrameLayout(context);
        mainCol.addView(contentPager, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        buildPlayerTab(context);
        buildLyricsTab(context);
        buildQueueTab(context);
        buildSoundCloudTab(context);

        contentPager.addView(playerTabView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        contentPager.addView(lyricsPage, LayoutHelper.createFrame(-1,-1));
        contentPager.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            boolean wide = r-l >= dp(680) && b-t >= dp(310);
            if (wide != widePlayer || (wide && r-l != or-ol)) {
                widePlayer = wide;
                layoutPlayer();
                updateProgressUi();
            }
        });
        contentPager.addView(queueScroll, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        contentPager.addView(scTabView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        shownSecond = shownRemaining = -1;
        lastTrackKey = "";
        transport = new LinearLayout(context);
        transport.setOrientation(LinearLayout.VERTICAL);
        mainCol.addView(transport, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        buildTransportControls(context, transport);

        selectTab(TAB_PLAYER);
        refreshTrackMetadata();
        if ("lyrics".equals(destination)) selectTab(TAB_LYRICS);
        else if ("queue".equals(destination)) selectTab(TAB_QUEUE);
        else if ("audio".equals(destination)) {
            mainCol.post(() -> {
                if (getParentActivity() != null) {
                    AudioFilterController.showEqualizerDialog(getParentActivity(), resourceProvider, () -> updateFilterLabel(context));
                }
            });
        }
        destination = "";
        updateProgressUi();
        fragmentView = rootLayout;
        return fragmentView;
    }

    private void buildPlayerTab(Context context) {
        playerTabView = new LinearLayout(context);
        playerTabView.setOrientation(LinearLayout.VERTICAL);
        playerTabView.setGravity(Gravity.CENTER);
        playerTabView.setPadding(0, 0, 0, dp(10));

        vinylView = new VinylCoverView(context);
        vinylView.setOnClickListener(v -> selectTab(hasTrack ? TAB_LYRICS : TAB_SOUNDCLOUD));
        playerTabView.addView(vinylView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f,
                Gravity.CENTER_HORIZONTAL, 0, 8, 0, 12));

        playerMeter = new MogSongMeter(context);
        playerMeter.setSource(bands -> scCurrentTrack != null
                ? scPlayer != null && scPlayer.sampleSongSpectrum(bands)
                : MediaController.getInstance().sampleSongSpectrum(bands));
        playerTabView.addView(playerMeter, LayoutHelper.createLinear(68, 24, Gravity.CENTER_HORIZONTAL,0,0,0,5));
        titleView = new TextView(context);
        titleView.setTextColor(0xffffffff);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
        titleView.setLetterSpacing(-0.02f);
        titleView.setTypeface(AndroidUtilities.bold());
        titleView.setGravity(Gravity.CENTER);
        titleView.setIncludeFontPadding(false);
        titleView.setMaxLines(2);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        playerTabView.addView(titleView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 4, 12, 4));

        artistView = new TextView(context);
        artistView.setTypeface(AndroidUtilities.mogRegular());
        artistView.setTextColor(0xb3ffffff);
        artistView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        artistView.setGravity(Gravity.CENTER);
        artistView.setIncludeFontPadding(false);
        artistView.setSingleLine(true);
        artistView.setEllipsize(TextUtils.TruncateAt.END);
        playerTabView.addView(artistView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 12, 0, 12, 10));

        LinearLayout dspRow = new LinearLayout(context);
        dspRow.setOrientation(LinearLayout.HORIZONTAL);
        dspRow.setGravity(Gravity.CENTER);
        filterBtn = makeDarkChip(context, "", v -> showFilterPicker(context));
        eqBtn = makeDarkChip(context, MogUi.str(context, "MogMusicEqShort"), v ->
            AudioFilterController.showEqualizerDialog(getParentActivity(), resourceProvider, () -> updateFilterLabel(context)));
        leadingIcon(filterBtn, R.drawable.msg_photo_settings, 0xffffffff);
        leadingIcon(eqBtn, R.drawable.msg_voice_headphones, 0xffffffff);
        dspRow.addView(filterBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 32, 0, 0, 8, 0));
        dspRow.addView(eqBtn, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 32));
        updateFilterLabel(context);
        audioOptions = dspRow;
        findMusic = makeDarkChip(context, MogUi.str(context, "MogFindMusic"), v -> {
            selectTab(TAB_SOUNDCLOUD);
            scSearchInput.requestFocus();
            AndroidUtilities.showKeyboard(scSearchInput);
        });
        findMusic.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        findMusic.setPadding(dp(22), 0, dp(22), 0);
        findMusic.setTextColor(0xfff5f5f7);
        findMusic.setBackground(MogUi.roundRect(0x20ffffff, 24));
        savedMusic = makeDarkChip(context, LocaleController.getString(R.string.StoryMusicProfileMusic), v -> {
            if (library == null) {
                library = new MessagesController.SavedMusicList(currentAccount, getUserConfig().getClientUserId());
            }
            if (library.list.isEmpty()) library.load();
            selectTab(TAB_QUEUE);
        });
        savedMusic.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        leadingIcon(findMusic, R.drawable.mog_soundcloud, 0xfff5f5f7);
        leadingIcon(savedMusic, R.drawable.msg_voice_headphones, 0xff19191b);
        savedMusic.setTextColor(0xff19191b);
        savedMusic.setBackground(MogUi.roundRect(0xfff5f5f7, 24));
        savedMusic.setPadding(dp(22), 0, dp(22), 0);
        playerTabView.addView(savedMusic, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 12, 16, 0));
        playerTabView.addView(findMusic, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 16, 8, 16, 0));
        playerTabView.addView(dspRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        radioButton = makeDarkChip(context, MogUi.str(context, "MogTrackRadio"), v -> startTrackRadio());
        leadingIcon(radioButton, R.drawable.mog_soundcloud, 0xfff5f5f7);
        playerTabView.addView(radioButton, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, 40,
                Gravity.CENTER_HORIZONTAL, 0, 6, 0, 0));
    }

    private boolean dualPane() {
        return widePlayer && hasTrack && (currentTab == TAB_LYRICS || currentTab == TAB_PLAYER);
    }

    private void layoutPlayer() {
        boolean dual = dualPane();
        int split = dual ? Math.round(contentPager.getWidth()*.44f) : 0;
        FrameLayout.LayoutParams left = (FrameLayout.LayoutParams)playerTabView.getLayoutParams();
        FrameLayout.LayoutParams right = (FrameLayout.LayoutParams)lyricsPage.getLayoutParams();
        int w = dual ? split : -1;
        if (w!=left.width || right.leftMargin!=split) {
            left.width=w;
            right.leftMargin=split;
            playerTabView.setLayoutParams(left);
            lyricsPage.setLayoutParams(right);
        }
        playerTabView.setVisibility(dual || currentTab == TAB_PLAYER ? View.VISIBLE : View.GONE);
        lyricsPage.setVisibility(dual || currentTab == TAB_LYRICS ? View.VISIBLE : View.GONE);
        lyricsPage.getChildAt(0).setVisibility(dual || !hasTrack ? View.GONE : View.VISIBLE);
    }

    private void buildLyricsTab(Context context) {
        lyricsPage = new LinearLayout(context);
        lyricsPage.setOrientation(LinearLayout.VERTICAL);
        LinearLayout info = new LinearLayout(context);
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setOnClickListener(v -> selectTab(TAB_PLAYER));
        MogUi.tactile(info);
        lyricArt = new ImageView(context);
        lyricArt.setScaleType(ImageView.ScaleType.CENTER_CROP);
        lyricArt.setBackground(MogUi.roundRect(0x20ffffff,11));
        lyricArt.setClipToOutline(true);
        info.addView(lyricArt,LayoutHelper.createLinear(44,44,0,0,12,0));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        lyricTitle = new TextView(context);
        lyricArtist = new TextView(context);
        for (TextView label : new TextView[]{lyricTitle,lyricArtist}) {
            label.setSingleLine(true);
            label.setEllipsize(TextUtils.TruncateAt.END);
            label.setTypeface(label==lyricTitle ? AndroidUtilities.bold() : AndroidUtilities.mogRegular());
            label.setTextSize(TypedValue.COMPLEX_UNIT_DIP,label==lyricTitle ? 16 : 14);
            label.setTextColor(label==lyricTitle ? 0xffffffff : 0xb3ffffff);
            labels.addView(label,LayoutHelper.createLinear(-1,-2));
        }
        info.addView(labels,LayoutHelper.createLinear(0,-2,1f));
        lyricsPage.addView(info,LayoutHelper.createLinear(-1,58,12,0,12,4));
        lyricsScroll = new ScrollView(context);
        lyricsPage.addView(lyricsScroll,LayoutHelper.createLinear(-1,0,1f));
        lyricsContainer = new LinearLayout(context);
        lyricsContainer.setOrientation(LinearLayout.VERTICAL);
        lyricsContainer.setPadding(dp(8), dp(12), dp(8), dp(24));
        lyricsScroll.setVerticalScrollBarEnabled(false);
        lyricsScroll.setVerticalFadingEdgeEnabled(true);
        lyricsScroll.setFadingEdgeLength(dp(20));
        lyricsScroll.setOnTouchListener((v,e) -> {
            if (lyricMotion != null) lyricMotion.cancel();
            manualScrollUntil = SystemClock.uptimeMillis() + 3000;
            return false;
        });
        lyricsScroll.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob) -> {
            if (b-t != ob-ot && b > t) {
                lyricsContainer.setPadding(dp(8),dp(10),dp(8),(b-t)*3/4);
                highlightActiveLyric();
            }
        });
        lyricsScroll.addView(lyricsContainer);
    }

    private void buildQueueTab(Context context) {
        queueScroll = new android.widget.ListView(context);
        queueScroll.setDivider(null);
        queueScroll.setDividerHeight(dp(6));
        queueAdapter = new QueueAdapter();
        queueScroll.setAdapter(queueAdapter);
        queueScroll.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView view, int state) {}
            @Override public void onScroll(android.widget.AbsListView view, int first, int visible, int total) {
                if (scCurrentTrack != null || !foreground || currentTab != TAB_QUEUE || visible == 0 || total < 10) return;
                if (library != null) {
                    if (first + visible >= total - 4) library.load();
                } else if (currentSong() != null && (SharedConfig.playOrderReversed
                        ? first < 4 : first + visible >= total - 4)) {
                    MediaController.getInstance().loadMoreMusic();
                }
            }
        });
        queueScroll.setOnItemClickListener((parent, view, position, id) -> {
            if (scCurrentTrack != null) {
                if (position >= 0 && position < cloudQueue.size()) {
                    if (cloudQueue.get(position) != scCurrentTrack) playSoundCloudTrack(cloudQueue.get(position));
                    selectTab(TAB_PLAYER);
                }
                return;
            }
            MessageObject item = queueAdapter.getItem(position);
            if (item == null) return;
            releaseSoundCloudPlayer();
            MediaController.getInstance().playMogMusic(item, library);
            library = null;
            refreshTrackMetadata();
            selectTab(TAB_PLAYER);
        });
    }

    private static android.graphics.drawable.Drawable glyph(Context context, int id, int size, int color) {
        android.graphics.drawable.Drawable icon = context.getDrawable(id).mutate();
        icon.setColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN);
        icon.setBounds(0, 0, dp(size), dp(size));
        return icon;
    }

    private static void leadingIcon(TextView button, int id, int color) {
        button.setCompoundDrawablesRelative(glyph(button.getContext(), id, 20, color), null, null, null);
        button.setCompoundDrawablePadding(dp(7));
    }

    private void buildSoundCloudTab(Context context) {
        scTabView = new LinearLayout(context);
        scTabView.setOrientation(LinearLayout.VERTICAL);

        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setPadding(0, dp(4), 0, dp(8));

        scSearchInput = new EditText(context);
        scSearchInput.setHint(MogUi.str(context, "MogSoundCloudSearchHint"));
        scSearchInput.setTypeface(AndroidUtilities.mogRegular());
        scSearchInput.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        scSearchInput.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        scSearchInput.setHintTextColor(0x88ffffff);
        scSearchInput.setTextColor(0xffffffff);
        scSearchInput.setSingleLine(true);
        scSearchInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        scSearchInput.setBackground(MogUi.roundRect(0x14ffffff, 24));
        scSearchInput.setPadding(dp(18), 0, dp(12), 0);
        scSearchInput.setOnEditorActionListener((v, actionId, event) -> {
            runSoundCloudSearch(context);
            return true;
        });
        bar.addView(scSearchInput, LayoutHelper.createLinear(0, 48, 1f, 0, 0, 8, 0));
        ImageView search = new ImageView(context);
        search.setPadding(dp(12), dp(12), dp(12), dp(12));
        search.setImageDrawable(glyph(context, R.drawable.msg_search, 24, 0xff19191b));
        search.setContentDescription(LocaleController.getString(R.string.Search));
        search.setBackground(MogUi.roundRect(0xfff5f5f7, 24));
        search.setOnClickListener(v -> runSoundCloudSearch(context));
        MogUi.pressFeedback(search);
        bar.addView(search, LayoutHelper.createLinear(48, 48));
        scTabView.addView(bar, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        LinearLayout account = new LinearLayout(context);
        account.setOrientation(LinearLayout.VERTICAL);
        account.setBackground(MogUi.roundRect(0x10ffffff, 20));
        scAuthBtn = cloudAction(context, R.drawable.msg_openprofile, v -> {
            if (SoundCloudClient.isSignedIn()) {
                presentFragment(new MogramCategoryActivity("music", "soundcloud"));
            } else {
                presentFragment(new SoundCloudLoginActivity(() -> updateScAuthButton(context)));
            }
        });
        updateScAuthButton(context);
        account.addView(scAuthBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52));
        View divider = new View(context);
        divider.setBackgroundColor(0x12ffffff);
        account.addView(divider, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 1, 50, 0, 14, 0));
        TextView likes = cloudAction(context, R.drawable.msg_fave, v -> loadSoundCloudLikes(context));
        likes.setText(MogUi.str(context, "MogLikedTracks"));
        account.addView(likes, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 52));
        scTabView.addView(account, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 10));

        ScrollView scScroll = new ScrollView(context);
        scResultsContainer = new LinearLayout(context);
        scResultsContainer.setOrientation(LinearLayout.VERTICAL);
        scScroll.addView(scResultsContainer);
        scTabView.addView(scScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
    }

    private TextView cloudAction(Context context, int icon, View.OnClickListener click) {
        TextView row = makeDarkChip(context, "", click);
        row.setBackground(null);
        row.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        row.setTypeface(AndroidUtilities.mogRegular());
        row.setPadding(dp(16), 0, dp(14), 0);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.setSingleLine(true);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setCompoundDrawablePadding(dp(12));
        android.graphics.drawable.Drawable arrow = glyph(context, R.drawable.msg_arrowright, 18, 0x94ffffff);
        arrow.setAutoMirrored(true);
        row.setCompoundDrawablesRelative(glyph(context, icon, 22, 0xfff5f5f7), null, arrow, null);
        return row;
    }

    private void buildTransportControls(Context context, LinearLayout mainCol) {
        seekView = new ExpressiveSeekView(context);
        seekView.setListener(fraction -> seekPlayback(fraction));

        LinearLayout timeRow = new LinearLayout(context);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setGravity(Gravity.CENTER_VERTICAL);
        timeRow.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        timeLeftView = new TextView(context);
        timeLeftView.setTypeface(AndroidUtilities.mogRegular());
        timeLeftView.setFontFeatureSettings("tnum, lnum");
        timeLeftView.setTextColor(0x99ffffff);
        timeLeftView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        timeLeftView.setSingleLine(true);
        timeRightView = new TextView(context);
        timeRightView.setTypeface(AndroidUtilities.mogRegular());
        timeRightView.setFontFeatureSettings("tnum, lnum");
        timeRightView.setTextColor(0x99ffffff);
        timeRightView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        timeRightView.setSingleLine(true);
        timeRightView.setGravity(Gravity.RIGHT);
        timeLeftView.setMinWidth(dp(46));
        timeRightView.setMinWidth(dp(46));
        timeRow.addView(timeLeftView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        timeRow.addView(seekView, LayoutHelper.createLinear(0, 36, 1f));
        timeRow.addView(timeRightView, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT));
        mainCol.addView(timeRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 36, 4, 6, 4, 8));

        LinearLayout controls = new LinearLayout(context);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER);

        prevBtn = skipButton(context, false, v -> {
            if (scCurrentTrack != null) skipCloud(-1);
            else if (currentSong() != null) MediaController.getInstance().playPreviousMessage();
        });
        displayedPlaying = null;
        playPauseBtn = new ImageView(context);
        playPauseBtn.setScaleType(ImageView.ScaleType.CENTER);
        transportIcon = new PlayPauseDrawable(30);
        playPauseBtn.setImageDrawable(transportIcon);
        playPauseBtn.setColorFilter(0xffffffff);
        playPauseBtn.setBackground(MogUi.roundRect(0x1affffff, 28));
        playPauseBtn.setOnClickListener(v -> togglePlayPause());
        nextBtn = skipButton(context, true, v -> {
            if (scCurrentTrack != null) skipCloud(1);
            else if (currentSong() != null) MediaController.getInstance().playNextMessage();
        });
        prevBtn.setBackground(null);
        nextBtn.setBackground(null);

        MogUi.pressFeedback(prevBtn);
        MogUi.pressFeedback(nextBtn);
        MogUi.pressFeedback(playPauseBtn);
        orderButton = modeButton(context);
        MogUi.tactile(orderButton);
        orderButton.setOnClickListener(v -> changeOrder(SharedConfig.shuffleMusic ? 0 : 2));
        orderButton.setOnLongClickListener(v -> {
            changeOrder(SharedConfig.playOrderReversed ? 0 : 1);
            return true;
        });
        repeatButton = modeButton(context);
        MogUi.tactile(repeatButton);
        repeatButton.setOnClickListener(v -> {
            SharedConfig.setRepeatMode((SharedConfig.repeatMode + 1) % 3);
            updateModes();
        });
        controls.addView(orderButton, LayoutHelper.createLinear(0, 48, 1f));
        controls.addView(prevBtn, LayoutHelper.createLinear(48, 48, 0, 0, 12, 0));
        controls.addView(playPauseBtn, LayoutHelper.createLinear(56, 56));
        controls.addView(nextBtn, LayoutHelper.createLinear(48, 48, 12, 0, 0, 0));
        controls.addView(repeatButton, LayoutHelper.createLinear(0, 48, 1f));
        mainCol.addView(controls, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
    }

    private ImageView modeButton(Context context) {
        ImageView button = new ImageView(context);
        button.setScaleType(ImageView.ScaleType.CENTER);
        MogUi.pressFeedback(button);
        return button;
    }

    private void changeOrder(int mode) {
        if (currentSong() == null || MediaController.getInstance().getPlaylist().isEmpty()) return;
        MediaController.getInstance().setPlaybackOrderType(mode);
        updateModes();
        if (currentTab == TAB_QUEUE) rebuildQueueList();
    }

    private void updateModes() {
        boolean cloud = scCurrentTrack != null;
        int index = cloud ? cloudQueue.indexOf(scCurrentTrack) : -1;
        prevBtn.setEnabled(!cloud || index > 0);
        nextBtn.setEnabled(!cloud || index >= 0 && index + 1 < cloudQueue.size());
        prevBtn.setAlpha(prevBtn.isEnabled() ? 1f : .35f);
        nextBtn.setAlpha(nextBtn.isEnabled() ? 1f : .35f);
        orderButton.setVisibility(cloud ? View.INVISIBLE : View.VISIBLE);
        repeatButton.setVisibility(cloud ? View.INVISIBLE : View.VISIBLE);
        boolean reverse = SharedConfig.playOrderReversed;
        boolean ordered = reverse || SharedConfig.shuffleMusic;
        orderButton.setImageResource(reverse ? R.drawable.player_new_order : R.drawable.player_new_shuffle);
        orderButton.setSelected(ordered);
        orderButton.setColorFilter(ordered ? 0xffffffff : 0x99ffffff);
        orderButton.setContentDescription(LocaleController.getString(reverse ? R.string.ReverseOrder : R.string.ShuffleList));
        int repeat = SharedConfig.repeatMode;
        repeatButton.setImageResource(repeat == 2 ? R.drawable.player_new_repeatone : R.drawable.player_new_repeatall);
        repeatButton.setSelected(repeat != 0);
        repeatButton.setColorFilter(repeat != 0 ? 0xffffffff : 0x99ffffff);
        repeatButton.setContentDescription(LocaleController.getString(repeat == 2 ? R.string.RepeatSong : R.string.RepeatList));
    }

    private void selectTab(int idx) {
        int direction = Integer.compare(idx, currentTab) * (LocaleController.isRTL ? -1 : 1);
        boolean changing = currentTab != idx;
        if (idx != TAB_SOUNDCLOUD && scSearchInput.hasFocus()) {
            AndroidUtilities.hideKeyboard(scSearchInput);
            scSearchInput.clearFocus();
        }
        currentTab = idx;
        layoutPlayer();
        queueScroll.setVisibility(idx == TAB_QUEUE ? View.VISIBLE : View.GONE);
        scTabView.setVisibility(idx == TAB_SOUNDCLOUD ? View.VISIBLE : View.GONE);

        for (int i = 0; i < 4; i++) {
            boolean active = i == idx;
            tabButtons[i].setTextColor(active ? 0xfff5f5f7 : 0xccffffff);
            tabButtons[i].setSelected(active);
            tabButtons[i].getCompoundDrawables()[1].setColorFilter(
                    active ? 0xfff5f5f7 : 0xffceced2, android.graphics.PorterDuff.Mode.SRC_IN);
            if (active && changing) {
                tabStrip.smoothScrollTo(tabButtons[i].getLeft() - (tabStrip.getWidth() - tabButtons[i].getWidth()) / 2, 0);
            }
        }
        if (tabIndicatorMotion != null) {
            tabIndicatorMotion.cancel();
            tabIndicatorMotion = null;
        }
        if (changing && MogUi.motionEnabled() && playerTabs.isLaidOut()) {
            tabIndicatorMotion = android.animation.ValueAnimator.ofFloat(tabIndicatorPosition, idx);
            tabIndicatorMotion.setDuration(270);
            tabIndicatorMotion.setInterpolator(MogUi.OPEN);
            tabIndicatorMotion.addUpdateListener(animator -> {
                tabIndicatorPosition = (Float) animator.getAnimatedValue();
                playerTabs.invalidate();
            });
            tabIndicatorMotion.start();
        } else {
            tabIndicatorPosition = idx;
            playerTabs.invalidate();
        }
        if (changing && (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled())) {
            View page = idx == TAB_PLAYER ? playerTabView : idx == TAB_LYRICS ? lyricsPage
                    : idx == TAB_QUEUE ? queueScroll : scTabView;
            page.animate().cancel();
            page.setScaleX(.976f);
            page.setScaleY(.976f);
            page.setAlpha(.72f);
            page.setTranslationX(direction * dp(21));
            page.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f).setDuration(315)
                    .setInterpolator(MogUi.OPEN).start();
        }
        updateProgressUi();
        if (idx == TAB_LYRICS) {
            highlightActiveLyric();
        }
        if (idx == TAB_QUEUE) {
            rebuildQueueList();
            int focus = scCurrentTrack != null ? cloudQueue.indexOf(scCurrentTrack) : queueAdapter.items.indexOf(currentSong());
            queueScroll.setSelection(Math.max(0, focus - 1));
        }
    }

    private void refreshTrackMetadata() {
        Context ctx = getContext();
        String title = "";
        String artist = "";
        String directArtUrl = "";
        Bitmap localCover = null;
        long durationMs = 0;

        if (scCurrentTrack != null) {
            title = scCurrentTrack.title;
            artist = scCurrentTrack.artist;
            directArtUrl = scCurrentTrack.artworkUrl;
            durationMs = scCurrentTrack.durationMs;
        } else {
            MessageObject msg = currentSong();
            if (msg != null) {
                title = msg.getMusicTitle();
                artist = msg.getMusicAuthor();
                durationMs = Math.max(0L, Math.round(msg.getDuration() * 1000.0));
                AudioInfo info = MediaController.getInstance().getAudioInfo();
                if (info != null) {
                    localCover = info.getCover();
                }
            }
        }

        hasTrack = scCurrentTrack != null || currentSong() != null;
        if (radioButton != null) radioButton.setVisibility(hasTrack ? View.VISIBLE : View.GONE);
        transport.setVisibility(hasTrack ? View.VISIBLE : View.GONE);
        audioOptions.setVisibility(hasTrack ? View.VISIBLE : View.GONE);
        findMusic.setVisibility(hasTrack ? View.GONE : View.VISIBLE);
        savedMusic.setVisibility(hasTrack ? View.GONE : View.VISIBLE);
        updateModes();
        if (TextUtils.isEmpty(title)) {
            title = ctx != null ? MogUi.str(ctx, "MogMusicNothingPlaying") : "Nothing playing";
            artist = "SoundCloud / Telegram";
        }
        layoutPlayer();
        lyricTitle.setText(title);
        lyricArtist.setText(artist);
        titleView.setText(title);
        artistView.setText(artist);

        MessageObject song = currentSong();
        String source = scCurrentTrack != null ? "sc:" + scCurrentTrack.id
                : song != null ? song.getDialogId() + ":" + song.getId() : "idle";
        String trackKey = source + "|" + title + "|" + artist + "|" + durationMs;
        if (trackKey.equals(lastTrackKey)) {
            return;
        }
        lastTrackKey = trackKey;
        if (lyricMotion != null) lyricMotion.cancel();
        manualScrollUntil = 0;
        lyricsScroll.scrollTo(0,0);

        if (!hasTrack) {
            applyCoverAndPalette(null);
            activeLyricIndex = highlighted = -1;
            currentLyrics = null;
            renderLyrics();
            return;
        }
        if (localCover != null && !localCover.isRecycled()) {
            applyCoverAndPalette(localCover);
        } else {
            applyCoverAndPalette(null);
            final String expectedKey = trackKey;
            MotionCoverController.resolveCover(directArtUrl, title, artist, (bmp, top, bot) -> {
                if (!expectedKey.equals(lastTrackKey) || getParentActivity() == null) return;
                applyCoverAndPalette(bmp, new int[]{top, bot});
            });
        }

        if (foreground && currentTab == TAB_PLAYER && MogUi.motionEnabled()) {
            vinylView.animate().cancel();
            vinylView.setScaleX(.94f);
            vinylView.setScaleY(.94f);
            vinylView.animate().scaleX(1f).scaleY(1f).setDuration(350).setInterpolator(MogUi.OPEN).start();
        }
        activeLyricIndex = highlighted = -1;
        currentLyrics = null;
        renderLyricsLoading();
        final String expectedKey = trackKey;
        LyricsRepository.fetch(title, artist, durationMs, lyrics -> {
            if (!expectedKey.equals(lastTrackKey) || getParentActivity() == null) return;
            currentLyrics = lyrics;
            renderLyrics();
            if (foreground && (currentTab == TAB_LYRICS || dualPane())) updateProgressUi();
        });
    }

    private void applyCoverAndPalette(Bitmap bmp) {
        applyCoverAndPalette(bmp, null);
    }

    private void applyCoverAndPalette(Bitmap bmp, int[] palette) {
        if (vinylView != null) {
            vinylView.setCover(bmp);
        }
        if (rootLayout == null) return;
        if (playerMeter != null) playerMeter.setArtwork(bmp, palette);
        boolean tint = bmp != null && !bmp.isRecycled() && MogramSettings.get("player.cover_colors", true)
                && MogramSettings.get("player.dynamic_background", true);
        if (bmp != null && !bmp.isRecycled()) lyricArt.setImageBitmap(bmp);
        else lyricArt.setImageResource(R.drawable.bot_music);
        // Mogram: use the same opaque tint for the header, tabs and transport.
        // Never stretch the artwork across the page, even during cover transitions.
        int target = CANVAS;
        if (tint) {
            int[] colors = palette != null ? palette : MotionCoverController.extractColors(bmp);
            int mix = androidx.core.graphics.ColorUtils.blendARGB(colors[0], colors[1], .45f);
            target = androidx.core.graphics.ColorUtils.blendARGB(CANVAS, mix, .58f);
        }
        if (colorFade != null) colorFade.cancel();
        if (target == backdrop) return;
        if (foreground && rootLayout.isLaidOut() && MogUi.motionEnabled()) {
            colorFade = android.animation.ValueAnimator.ofArgb(backdrop, target);
            colorFade.setDuration(330);
            colorFade.setInterpolator(MogUi.OPEN);
            colorFade.addUpdateListener(a -> paintBackdrop((int) a.getAnimatedValue()));
            colorFade.start();
        } else {
            paintBackdrop(target);
        }
    }

    // Mogram: нижняя системная полоса того же цвета, что и плеер
    @Override
    public int getNavigationBarColor() {
        return backdrop;
    }

    private void paintBackdrop(int color) {
        backdrop = color;
        if (parentLayout != null) {
            parentLayout.getView().invalidate();
        }
        rootLayout.setBackgroundColor(color);
        actionBar.setBackgroundColor(color);
    }

    private void updateProgressUi() {
        long posMs = 0;
        long durMs = 0;
        boolean playing = false;

        if (scCurrentTrack != null) {
            playing = scPlaying;
            durMs = scPrepared ? Math.max(0, scPlayer.getDuration()) : Math.max(0, scCurrentTrack.durationMs);
            posMs = scPrepared ? Math.max(0, scPlayer.getCurrentPosition()) : 0;
        } else {
            MessageObject msg = currentSong();
            if (msg != null) {
                playing = !MediaController.getInstance().isMessagePaused();
                durMs = Math.max(0L, Math.round(msg.getDuration() * 1000.0));
                long live = MediaController.getInstance().getProgressMs(msg);
                if (live >= 0) {
                    posMs = live;
                } else if (msg.audioProgressSec > 0 || msg.audioProgress > 0f) {
                    posMs = msg.audioProgress > 0f && durMs > 0
                        ? Math.round(msg.audioProgress * durMs)
                        : msg.audioProgressSec * 1000L;
                }
            }
        }

        boolean animate = foreground && playing && (android.os.Build.VERSION.SDK_INT < 26
                || android.animation.ValueAnimator.areAnimatorsEnabled());
        if (vinylView != null) {
            vinylView.setSpinning(animate && (currentTab == TAB_PLAYER || dualPane()) && MogramSettings.get("player.vinyl", true));
        }
        float frac = durMs > 0 ? Math.max(0f, Math.min(1f, posMs / (float) durMs)) : 0f;
        if (playerMeter != null) {
            playerMeter.setVisibility(hasTrack ? View.VISIBLE : View.GONE);
            playerMeter.setPlaying(animate && (currentTab == TAB_PLAYER || dualPane()));
        }
        if (seekView != null) {
            seekView.updateState(frac, animate && MogramSettings.get("player.expressive_seek", true));
        }
        if (playPauseBtn != null && (displayedPlaying == null || displayedPlaying != playing)) {
            transportIcon.setPause(playing, displayedPlaying != null);
            displayedPlaying = playing;
            playPauseBtn.setContentDescription(LocaleController.getString(
                    playing ? R.string.AccActionPause : R.string.AccActionPlay));
        }
        if (timeLeftView != null && shownSecond != posMs / 1000) {
            shownSecond = posMs / 1000;
            timeLeftView.setText(formatMs(posMs));
        }
        final long remainingMs = Math.max(0, durMs - posMs);
        if (timeRightView != null && shownRemaining != remainingMs / 1000) {
            shownRemaining = remainingMs / 1000;
            timeRightView.setText("−" + formatMs(remainingMs));
        }

        if ((currentTab == TAB_LYRICS || dualPane()) && currentLyrics != null && currentLyrics.synced && !currentLyrics.lines.isEmpty()) {
            updateLyricsPosition(posMs);
            if (playing) scheduleKaraokeFrame();
        }
    }

    private void updateLyricsPosition(long positionMs) {
        // строка переключается чуть заранее: вывод звука и отрисовка дают отставание
        int next = LrcParser.findActiveLineIndex(currentLyrics.lines, positionMs + 300);
        if (next != activeLyricIndex) {
            activeLyricIndex = next;
            highlightActiveLyric();
        }
        if (next >= 0 && next < lyricViews.size()) {
            LrcParser.Line line = currentLyrics.lines.get(next);
            // поющаяся строка горит целиком, без подсветки по словам
            lyricViews.get(next).setFill(line.text.length());
        }
    }

    private void togglePlayPause() {
        if (scCurrentTrack != null && !scPrepared) return;
        if (scCurrentTrack != null && scPlayer != null && scPrepared) {
            if (scPlayer.isPlaying()) {
                scPlayer.pause();
            } else {
                if (scPlayer.getDuration() > 0 && scPlayer.getCurrentPosition() >= scPlayer.getDuration()) {
                    scPlayer.seekTo(0);
                }
                scPlayer.play();
            }
            updateProgressUi();
            return;
        }
        MessageObject msg = currentSong();
        if (msg == null) return;
        if (MediaController.getInstance().isMessagePaused()) {
            MediaController.getInstance().playMessage(msg);
        } else {
            MediaController.getInstance().pauseMessage(msg);
        }
        updateProgressUi();
    }

    private void seekPlayback(float fraction) {
        if (scCurrentTrack != null && !scPrepared) return;
        if (scCurrentTrack != null && scPlayer != null && scPrepared) {
            long dur = scPlayer.getDuration();
            if (dur > 0) {
                scPlayer.seekTo(Math.round(dur * (double) fraction));
            }
            updateProgressUi();
            return;
        }
        MessageObject msg = currentSong();
        if (msg != null) {
            MediaController.getInstance().seekToProgress(msg, fraction);
            updateProgressUi();
        }
    }

    private void renderLyricsLoading() {
        if (lyricsContainer == null) return;
        lyricsContainer.removeAllViews();
        lyricViews.clear();
        Context ctx = getContext();
        if (ctx == null) return;
        TextView tv = new TextView(ctx);
        tv.setText(MogUi.str(ctx, "MogMusicLyricsLoading"));
        tv.setTextColor(0x99ffffff);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(0, dp(32), 0, 0);
        lyricsContainer.addView(tv);
    }

    private void renderLyrics() {
        if (lyricsContainer == null) return;
        lyricsContainer.removeAllViews();
        lyricViews.clear();
        Context ctx = getContext();
        if (ctx == null) return;

        if (currentLyrics == null || !currentLyrics.found || currentLyrics.lines.isEmpty()) {
            TextView tv = new TextView(ctx);
            tv.setText(MogUi.str(ctx, hasTrack ? "MogMusicLyricsEmpty" : "MogMusicNothingPlaying"));
            tv.setTextColor(0xcfffffff);
            tv.setTypeface(AndroidUtilities.bold());
            tv.setCompoundDrawables(null,glyph(ctx,R.drawable.outline_caption_24,34,0x99ffffff),null,null);
            tv.setCompoundDrawablePadding(dp(12));
            tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 17);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(0, dp(32), 0, 0);
            lyricsContainer.addView(tv);
            return;
        }

        for (int i = 0; i < currentLyrics.lines.size(); i++) {
            final LrcParser.Line line = currentLyrics.lines.get(i);
            KaraokeLineView tv = new KaraokeLineView(ctx);
            tv.setText(TextUtils.isEmpty(line.text) ? "···" : line.text);
            tv.setTextColor(currentLyrics.synced ? 0x99ffffff : 0xffffffff);
            tv.setAlpha(currentLyrics.synced ? .43f : .91f);
            tv.setTypeface(AndroidUtilities.bold());
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
            tv.setLineSpacing(dp(2),1f);
            tv.setPadding(dp(6),dp(10),dp(6),dp(10));
            tv.setPivotX(LocaleController.isRTL ? AndroidUtilities.displaySize.x - dp(60) : 0);
            tv.setScaleX(.92f);
            tv.setScaleY(.92f);
            if (currentLyrics.synced) {
                tv.setOnClickListener(v -> {
                    long timeMs = LrcParser.seekTimeAt(line, tv.tapOffset);
                    if (scCurrentTrack != null && scPlayer != null && scPrepared) {
                        scPlayer.seekTo(timeMs);
                    } else if (scCurrentTrack == null) {
                        MessageObject msg = currentSong();
                        if (msg != null) {
                            MediaController.getInstance().seekToProgressMs(msg, timeMs);
                        }
                    }
                    updateProgressUi();
                });
            }
            lyricViews.add(tv);
            lyricsContainer.addView(tv);
        }
        highlightActiveLyric();
        if (MogramSettings.getInt("lyrics.subtitle") == 1) {
            addLyricsTranslation(ctx);
        }
    }

    // Подстрочник: перевод под каждой строкой. Текст песни уходит в сервис перевода, поэтому по умолчанию выключено.
    private void addLyricsTranslation(Context ctx) {
        final LrcParser.Lyrics lyrics = currentLyrics;
        StringBuilder text = new StringBuilder();
        for (LrcParser.Line line : lyrics.lines) {
            text.append(TextUtils.isEmpty(line.text) ? "···" : line.text.replace('\n', ' ')).append('\n');
        }
        String to = LocaleController.getInstance().getCurrentLocale().getLanguage();
        org.telegram.ui.Components.TranslateAlert2.alternativeTranslate(text.toString().trim(), null, to,
                (result, failed) -> AndroidUtilities.runOnUIThread(() -> {
            if (result == null || lyrics != currentLyrics || lyricsContainer == null) return;
            String[] rows = result.split("\n");
            if (rows.length != lyricViews.size()) return;
            for (int i = rows.length - 1; i >= 0; i--) {
                if (rows[i].trim().isEmpty() || rows[i].equals(lyrics.lines.get(i).text)) continue;
                int at = lyricsContainer.indexOfChild(lyricViews.get(i));
                if (at < 0) continue;
                TextView sub = new TextView(ctx);
                sub.setText(rows[i].trim());
                sub.setTextColor(0x80ffffff);
                sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                sub.setPadding(dp(6), 0, dp(6), dp(8));
                lyricsContainer.addView(sub, at + 1);
            }
        }));
    }

    private void highlightActiveLyric() {
        int previous = highlighted;
        highlighted = activeLyricIndex;
        for (int pass = 0; pass < 2; pass++) {
            int i = pass == 0 ? previous : highlighted;
            if (i < 0 || i >= lyricViews.size() || (pass == 0 && previous == highlighted)) continue;
            KaraokeLineView tv = lyricViews.get(i);
            boolean active = i == activeLyricIndex;
            if (!active) tv.setFill(0);
            float size = active ? 1f : .92f;
            tv.animate().cancel();
            if (foreground && (currentTab == TAB_LYRICS || dualPane()) && MogUi.motionEnabled()) {
                tv.animate().alpha(active ? 1f : .43f).scaleX(size).scaleY(size)
                        .setDuration(320).setInterpolator(MogUi.OPEN).start();
            } else {
                tv.setAlpha(active ? 1f : .43f);
                tv.setScaleX(size);
                tv.setScaleY(size);
            }
            if (active && (currentTab == TAB_LYRICS || dualPane()) && lyricsScroll != null) {
                ScrollView scroll = lyricsScroll;
                tv.post(() -> {
                    if (!foreground || (currentTab != TAB_LYRICS && !dualPane()) || scroll != lyricsScroll
                            || tv.getParent() != lyricsContainer || highlighted < 0
                            || highlighted >= lyricViews.size() || lyricViews.get(highlighted) != tv) return;
                    if (SystemClock.uptimeMillis() < manualScrollUntil) return;
                    int goal = Math.max(0, tv.getTop() + tv.getHeight()/2 - scroll.getHeight()/4);
                    if (lyricMotion != null) lyricMotion.cancel();
                    if (!MogUi.motionEnabled() || Math.abs(goal-scroll.getScrollY()) > scroll.getHeight()) {
                        scroll.scrollTo(0,goal);
                    } else {
                        lyricMotion = android.animation.ValueAnimator.ofInt(scroll.getScrollY(),goal);
                        lyricMotion.setDuration(440);
                        lyricMotion.setInterpolator(MogUi.OPEN);
                        lyricMotion.addUpdateListener(a -> scroll.scrollTo(0,(int)a.getAnimatedValue()));
                        lyricMotion.start();
                    }
                });
            }
        }
    }

    private static final class KaraokeLineView extends TextView {
        private final Path selected = new Path();
        private final Path partial = new Path();
        private final android.graphics.RectF glyph = new android.graphics.RectF();
        private float fill;
        private int tapOffset = -1;

        KaraokeLineView(Context context) { super(context); }

        @Override public boolean onTouchEvent(MotionEvent event) {
            android.text.Layout layout = getLayout();
            if (layout != null && event.getActionMasked() == MotionEvent.ACTION_UP) {
                int row = layout.getLineForVertical((int) event.getY() - getTotalPaddingTop());
                tapOffset = layout.getOffsetForHorizontal(row, event.getX() - getTotalPaddingLeft());
            } else if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                    || event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
                tapOffset = -1;
            }
            return super.onTouchEvent(event);
        }

        @Override public boolean performClick() {
            boolean handled = super.performClick();
            tapOffset = -1;
            return handled;
        }

        void setFill(float value) {
            if (Math.abs(value - fill) < .02f && value != 0) return;
            if (value == fill) return;
            fill = value;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            android.text.Layout layout = getLayout();
            if (layout == null || fill <= 0) return;
            int whole = Math.min(getText().length(), (int) fill);
            layout.getSelectionPath(0, whole, selected);
            float fraction = fill - whole;
            if (fraction > 0 && whole < getText().length()) {
                layout.getSelectionPath(whole, whole + 1, partial);
                partial.computeBounds(glyph, true);
                if (layout.isRtlCharAt(whole)) glyph.left = glyph.right - glyph.width() * fraction;
                else glyph.right = glyph.left + glyph.width() * fraction;
                selected.addRect(glyph, Path.Direction.CW);
            }
            canvas.save();
            canvas.translate(getTotalPaddingLeft(), getTotalPaddingTop());
            canvas.clipPath(selected);
            int color = layout.getPaint().getColor();
            layout.getPaint().setColor(0xffffffff);
            layout.draw(canvas);
            layout.getPaint().setColor(color);
            canvas.restore();
        }
    }

    private void rebuildQueueList() {
        if (queueAdapter == null) return;
        if (scCurrentTrack != null) {
            queueAdapter.notifyDataSetChanged();
            return;
        }
        MediaController media = MediaController.getInstance();
        List<MessageObject> list = library != null ? library.list : media.mogMusicQueue();
        ArrayList<MessageObject> copy = new ArrayList<>(list.size());
        for (MessageObject item : list) {
            if (item != null && item.currentAccount == currentAccount && item.isMusic()) copy.add(item);
        }
        if (library == null && !SharedConfig.playOrderReversed) java.util.Collections.reverse(copy);
        queueAdapter.items = copy;
        queueAdapter.notifyDataSetChanged();
    }

    private final class QueueAdapter extends android.widget.BaseAdapter {
        List<MessageObject> items = java.util.Collections.emptyList();
        @Override public int getCount() { return scCurrentTrack != null ? cloudQueue.size() : Math.max(1, items.size()); }
        @Override public MessageObject getItem(int i) { return i >= 0 && i < items.size() ? items.get(i) : null; }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return scCurrentTrack == null && items.isEmpty() ? 0 : 1; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return scCurrentTrack != null || getItem(i) != null; }

        @Override public View getView(int i, View recycled, android.view.ViewGroup parent) {
            Context ctx = parent.getContext();
            SoundCloudClient.Track cloud = scCurrentTrack != null && i < cloudQueue.size() ? cloudQueue.get(i) : null;
            MessageObject item = getItem(i);
            if (cloud == null && item == null) {
                TextView empty = recycled == null ? new TextView(ctx) : (TextView) recycled;
                empty.setText(library != null && library.loading ? LocaleController.getString(R.string.Loading)
                        : MogUi.str(ctx, library != null ? "MogSavedMusicEmpty" : "MogMusicQueueEmpty"));
                empty.setTextColor(0xcfffffff);
                empty.setTypeface(AndroidUtilities.bold());
                empty.setTextSize(TypedValue.COMPLEX_UNIT_DIP,17);
                empty.setCompoundDrawables(null,glyph(ctx,R.drawable.msg_list,34,0x99ffffff),null,null);
                empty.setCompoundDrawablePadding(dp(12));
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(0, Math.max(dp(32),queueScroll.getHeight()/3),0,0);
                return empty;
            }
            MessageObject now = currentSong();
            boolean active = cloud != null ? cloud == scCurrentTrack : now != null && item.currentAccount == now.currentAccount
                    && item.getDialogId() == now.getDialogId() && item.getId() == now.getId();
            LinearLayout row = recycled == null ? makeTrackRow(ctx, "", "", "", false, null) : (LinearLayout) recycled;
            if (recycled == null) {
                row.setClickable(false);
                row.setLayoutParams(new android.widget.AbsListView.LayoutParams(-1, -2));
            }
            TextView title = (TextView) row.getChildAt(0);
            TextView artist = (TextView) row.getChildAt(1);
            title.setText(cloud != null ? cloud.title : item.getMusicTitle());
            title.setTypeface(active ? AndroidUtilities.bold() : AndroidUtilities.mogRegular());
            artist.setText(TextUtils.join("  •  ", new String[]{cloud != null ? cloud.artist : item.getMusicAuthor(), formatMs(cloud != null ? cloud.durationMs : Math.round(item.getDuration() * 1000.0))}));
            row.setBackground(MogUi.roundRect(active ? 0x33ffffff : 0x12ffffff, 14));
            return row;
        }
    }

    private void runSoundCloudSearch(Context context) {
        String q = scSearchInput.getText() == null ? "" : scSearchInput.getText().toString().trim();
        if (q.isEmpty()) {
            scSearchInput.requestFocus();
            AndroidUtilities.showKeyboard(scSearchInput);
            return;
        }
        AndroidUtilities.hideKeyboard(scSearchInput);
        int request = ++resultsRequest;
        scResultsContainer.removeAllViews();
        TextView loading = new TextView(context);
        loading.setText(LocaleController.getString(R.string.Loading));
        loading.setTextColor(0x99ffffff);
        loading.setPadding(dp(8), dp(16), dp(8), dp(8));
        scResultsContainer.addView(loading);
        SoundCloudClient.searchTracks(q, (tracks, err) -> {
            if (request != resultsRequest || getParentActivity() == null) return;
            renderSoundCloudTracks(context, tracks, err);
        });
    }

    private void loadSoundCloudLikes(Context context) {
        if (!SoundCloudClient.isSignedIn()) {
            presentFragment(new SoundCloudLoginActivity(() -> loadSoundCloudLikes(context)));
            return;
        }
        int request = ++resultsRequest;
        scResultsContainer.removeAllViews();
        TextView loading = new TextView(context);
        loading.setText(LocaleController.getString(R.string.Loading));
        loading.setTextColor(0x99ffffff);
        loading.setPadding(dp(8), dp(16), dp(8), dp(8));
        scResultsContainer.addView(loading);
        SoundCloudClient.loadMyLikes((tracks, err) -> {
            if (request != resultsRequest || getParentActivity() == null) return;
            renderSoundCloudTracks(context, tracks, err);
        });
    }

    private void renderSoundCloudTracks(Context context, List<SoundCloudClient.Track> tracks, String err) {
        scResultsContainer.removeAllViews();
        if (err != null) {
            TextView tv = new TextView(context);
            tv.setText(err);
            tv.setTextColor(0xffff8a80);
            tv.setPadding(dp(8), dp(16), dp(8), dp(8));
            scResultsContainer.addView(tv);
            return;
        }
        if (tracks == null || tracks.isEmpty()) {
            TextView tv = new TextView(context);
            tv.setText(MogUi.str(context, "MogSearchNoResults"));
            tv.setTextColor(0x99ffffff);
            tv.setPadding(dp(8), dp(16), dp(8), dp(8));
            scResultsContainer.addView(tv);
            return;
        }
        for (SoundCloudClient.Track track : tracks) {
            boolean active = scCurrentTrack != null && track.id.equals(scCurrentTrack.id);
            scResultsContainer.addView(makeTrackRow(context, track.title, track.artist, formatMs(track.durationMs), active, v -> {
                cloudQueue = new ArrayList<>(tracks);
                library = null;
                playSoundCloudTrack(track);
                selectTab(TAB_PLAYER);
            }));
        }
    }

    private void startTrackRadio() {
        final SoundCloudClient.Track cloud = scCurrentTrack;
        final MessageObject local = currentSong();
        if (cloud == null && local == null) return;
        final int request = ++radioRequest;
        radioButton.setEnabled(false);
        final SoundCloudClient.Callback<List<SoundCloudClient.Track>> onRelated = (tracks, error) -> {
            if (request != radioRequest || getParentActivity() == null) return;
            radioButton.setEnabled(true);
            if (scCurrentTrack != cloud || cloud == null && currentSong() != local) return;
            if (tracks.isEmpty()) {
                android.widget.Toast.makeText(getParentActivity(), MogUi.str(getParentActivity(), "MogTrackRadioEmpty"),
                        android.widget.Toast.LENGTH_SHORT).show();
                return;
            }
            ArrayList<SoundCloudClient.Track> queue = new ArrayList<>();
            java.util.HashSet<String> ids = new java.util.HashSet<>();
            if (cloud != null) {
                queue.add(cloud);
                ids.add(cloud.id);
            }
            for (SoundCloudClient.Track track : tracks) {
                if (ids.add(track.id)) queue.add(track);
            }
            if (queue.size() <= (cloud == null ? 0 : 1)) return;
            cloudQueue = queue;
            library = null;
            if (cloud == null) playSoundCloudTrack(queue.get(0));
            selectTab(TAB_QUEUE);
        };
        if (cloud != null) {
            SoundCloudClient.relatedTracks(cloud, onRelated);
        } else {
            String title = local.getMusicTitle();
            SoundCloudClient.searchTracks(title + " " + local.getMusicAuthor(), (tracks, error) -> {
                if (request != radioRequest || getParentActivity() == null) return;
                for (SoundCloudClient.Track track : tracks) {
                    if (track.title.equalsIgnoreCase(title)) {
                        SoundCloudClient.relatedTracks(track, onRelated);
                        return;
                    }
                }
                onRelated.onResult(java.util.Collections.emptyList(), error);
            });
        }
    }

    private boolean skipCloud(int direction) {
        int current = cloudQueue.indexOf(scCurrentTrack);
        int next = current + direction;
        if (current < 0 || next < 0 || next >= cloudQueue.size()) return false;
        playSoundCloudTrack(cloudQueue.get(next));
        return true;
    }

    private void streamFailed() {
        releaseSoundCloudPlayer();
        refreshTrackMetadata();
        updateProgressUi();
        if (currentTab == TAB_QUEUE) rebuildQueueList();
        if (foreground && getContext() != null) {
            android.widget.Toast.makeText(getContext(), MogUi.str(getContext(), "MogStreamFailed"),
                    android.widget.Toast.LENGTH_SHORT).show();
        }
    }

    private void playSoundCloudTrack(SoundCloudClient.Track track) {
        MessageObject tgMsg = MediaController.getInstance().getPlayingMessageObject();
        if (tgMsg != null && !MediaController.getInstance().isMessagePaused()) {
            MediaController.getInstance().pauseMessage(tgMsg);
        }
        releaseSoundCloudStreamOnly();
        final int request = ++streamRequest;
        scCurrentTrack = track;
        rebuildQueueList();
        lastTrackKey = "";
        refreshTrackMetadata();
        updateProgressUi();
        SoundCloudClient.resolveStreamUrl(track, (streamUrl, err) -> {
            if (request != streamRequest || getParentActivity() == null) return;
            if (err != null || TextUtils.isEmpty(streamUrl)) {
                streamFailed();
                return;
            }
            startSoundCloudStream(streamUrl);
        });
    }

    private void startSoundCloudStream(String streamUrl) {
        releaseSoundCloudStreamOnly();
        try {
            VideoPlayer stream = new VideoPlayer();
            scPlayer = stream;
            stream.enableSongSpectrum();
            stream.handleAudioFocus(true);
            stream.setDelegate(new VideoPlayer.VideoPlayerDelegate() {
                @Override public void onStateChanged(boolean readyToPlay, int state) {
                    if (scPlayer != stream) return;
                    if (state == Player.STATE_READY && !scPrepared) {
                        scPrepared = true;
                        AudioFilterController.attachToSession(stream.getAudioSessionId());
                    }
                    scPlaying = readyToPlay && state == Player.STATE_READY;
                    handler.removeCallbacks(ticker);
                    if (scPlaying) handler.post(ticker);
                    if (state == Player.STATE_ENDED && readyToPlay) {
                        if (MogramSettings.get("player.autoplay_next", true) && skipCloud(1)) return;
                        stream.pause();
                    }
                    updateProgressUi();
                }

                @Override public void onError(VideoPlayer player, Exception error) {
                    if (scPlayer == player) streamFailed();
                }

                @Override public void onVideoSizeChanged(int w, int h, int rotation, float ratio) {}
                @Override public void onRenderedFirstFrame() {}
            });
            Uri uri = Uri.parse(streamUrl);
            String path = uri.getPath();
            stream.preparePlayer(uri, path != null && path.toLowerCase(Locale.ROOT).contains(".m3u8") ? "hls" : "other");
            stream.setStreamType(android.media.AudioManager.STREAM_MUSIC);
            stream.play();
        } catch (Exception ignored) {
            streamFailed();
        }
    }

    private void releaseSoundCloudPlayer() {
        releaseSoundCloudStreamOnly();
        ++streamRequest;
        scCurrentTrack = null;
        cloudQueue = java.util.Collections.emptyList();
        if (queueAdapter != null) queueAdapter.notifyDataSetChanged();
        lastTrackKey = "";
    }

    private void releaseSoundCloudStreamOnly() {
        scPrepared = false;
        scPlaying = false;
        VideoPlayer previous = scPlayer;
        scPlayer = null;
        if (previous != null) previous.releasePlayer(false);
    }

    private void showFilterPicker(Context ctx) {
        CharSequence[] items = new CharSequence[AudioFilterController.FILTER_CHOICE_RES.length];
        for (int i = 0; i < items.length; i++) {
            items[i] = MogUi.str(ctx, AudioFilterController.FILTER_CHOICE_RES[i]);
        }
        new AlertDialog.Builder(ctx, resourceProvider)
            .setTitle(MogUi.str(ctx, "MogAudioFilter"))
            .setItems(items, (d, which) -> {
                MogramSettings.setInt("player.audio_filter", which);
                AudioFilterController.onSettingChanged();
                updateFilterLabel(ctx);
            })
            .show();
    }

    private void updateFilterLabel(Context ctx) {
        if (filterBtn == null || ctx == null) return;
        int idx = Math.max(0, Math.min(AudioFilterController.FILTER_CHOICE_RES.length - 1, MogramSettings.getInt("player.audio_filter")));
        filterBtn.setText(MogUi.str(ctx, AudioFilterController.FILTER_CHOICE_RES[idx]));
    }

    private void updateScAuthButton(Context ctx) {
        if (scAuthBtn == null || ctx == null) return;
        if (SoundCloudClient.isSignedIn()) {
            String user = SoundCloudClient.getUsername();
            scAuthBtn.setText(TextUtils.isEmpty(user) ? MogUi.str(ctx, "MogSoundCloudLogin") : user);
        } else {
            scAuthBtn.setText(MogUi.str(ctx, "MogSoundCloudLogin"));
        }
    }

    private LinearLayout makeTrackRow(Context ctx, String title, String artist, String dur, boolean active, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(MogUi.roundRect(active ? 0x33ffffff : 0x12ffffff, 12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(6);
        row.setLayoutParams(lp);
        row.setOnClickListener(click);

        TextView t = new TextView(ctx);
        t.setText(TextUtils.isEmpty(title) ? "Unknown track" : title);
        t.setTextColor(0xffffffff);
        t.setTypeface(active ? AndroidUtilities.bold() : AndroidUtilities.mogRegular());
        t.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(t);

        TextView sub = new TextView(ctx);
        sub.setText((TextUtils.isEmpty(artist) ? "" : artist + "  •  ") + dur);
        sub.setTextColor(0x99ffffff);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        sub.setSingleLine(true);
        row.addView(sub);
        return row;
    }

    private static TextView makeDarkChip(Context ctx, String text, View.OnClickListener onClick) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(0xffffffff);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(12), dp(6), dp(12), dp(6));
        tv.setBackground(MogUi.roundRect(0x28ffffff, 16));
        MogUi.pressFeedback(tv);
        tv.setOnClickListener(onClick);
        return tv;
    }

    static ImageView skipButton(Context context, boolean next, View.OnClickListener action) {
        RLottieImageView icon = new RLottieImageView(context);
        icon.setScaleType(ImageView.ScaleType.CENTER);
        icon.setAnimation(R.raw.player_prev, 20, 20);
        for (String layer : new String[]{"Triangle 3", "Triangle 4", "Rectangle 4"}) {
            icon.setLayerColor(layer, 0xffffffff);
        }
        icon.setRotation(next ? 180f : 0f);
        icon.setBackground(MogUi.roundRect(0x22ffffff, 24));
        icon.setContentDescription(LocaleController.getString(next ? R.string.Next : R.string.AccDescrPrevious));
        icon.setOnClickListener(v -> {
            icon.playAnimation();
            action.onClick(v);
        });
        return icon;
    }

    private static String formatMs(long ms) {
        long sec = Math.max(0L, ms / 1000L);
        return String.format(Locale.US, "%d:%02d", sec / 60L, sec % 60L);
    }

    private static final class VinylCoverView extends View {
        private Bitmap cover;
        private BitmapShader coverShader;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint groovePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Matrix shaderMatrix = new Matrix();
        private float angleDeg = 0f;
        private boolean spinning = false;
        private long lastTickMs = 0L;

        VinylCoverView(Context ctx) {
            super(ctx);
            groovePaint.setStyle(Paint.Style.STROKE);
            groovePaint.setStrokeWidth(Math.max(1f, dp(1) * 0.5f));
            note = ctx.getDrawable(R.drawable.msg_voice_headphones).mutate();
            note.setColorFilter(0xbfffffff, android.graphics.PorterDuff.Mode.SRC_IN);
        }

        private RadialGradient disc;
        private android.graphics.SweepGradient reflection;
        private final android.graphics.drawable.Drawable note;

        private static float radius(int w, int h) {
            return Math.min(dp(344), Math.min(w, h)) * 0.47f;
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            super.onSizeChanged(w, h, oldW, oldH);
            reflection = new android.graphics.SweepGradient(w / 2f, h / 2f,
                    new int[]{0x00ffffff, 0x28ffffff, 0x00ffffff, 0x00ffffff, 0x1bffffff, 0x00ffffff},
                    new float[]{0f, .16f, .29f, .54f, .66f, 1f});
            disc = new RadialGradient(w / 2f, h / 2f, Math.max(1f, radius(w, h)),
                    new int[]{0xff303033, 0xff19191c, 0xff09090b}, null, Shader.TileMode.CLAMP);
        }

        void setCover(Bitmap bmp) {
            cover = bmp;
            coverShader = bmp != null ? new BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) : null;
            invalidate();
        }

        void setSpinning(boolean s) {
            if (spinning == s) return;
            spinning = s;
            lastTickMs = SystemClock.uptimeMillis();
            if (spinning) invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth();
            int h = getHeight();
            float r = radius(w, h);
            float cx = w / 2f;
            float cy = h / 2f;

            if (spinning) {
                long now = SystemClock.uptimeMillis();
                float dt = Math.min(100L, Math.max(0L, now - lastTickMs)) / 1000f;
                lastTickMs = now;
                angleDeg = (angleDeg + dt * 28f) % 360f;
                postInvalidateOnAnimation();
            }

            canvas.save();
            canvas.rotate(angleDeg, cx, cy);

            // Outer vinyl disc
            paint.setShader(disc);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setShader(null);

            paint.setShader(reflection);
            canvas.drawCircle(cx, cy, r, paint);
            paint.setShader(null);
            groovePaint.setColor(0x38ffffff);
            canvas.drawCircle(cx, cy, r, groovePaint);
            for (float gr = r * 0.96f; gr > r * 0.79f; gr -= dp(3)) {
                groovePaint.setColor(0x22ffffff);
                canvas.drawCircle(cx, cy, gr, groovePaint);
            }

            // Center label artwork
            float artR = r * 0.77f;
            if (coverShader != null && cover != null && !cover.isRecycled()) {
                float s = (artR * 2f) / Math.min(cover.getWidth(), cover.getHeight());
                shaderMatrix.reset();
                shaderMatrix.postScale(s, s);
                shaderMatrix.postTranslate(cx - (cover.getWidth() * s) / 2f, cy - (cover.getHeight() * s) / 2f);
                coverShader.setLocalMatrix(shaderMatrix);
                paint.setShader(coverShader);
                canvas.drawCircle(cx, cy, artR, paint);
                paint.setShader(null);
            } else {
                paint.setColor(0xff303033);
                canvas.drawCircle(cx, cy, artR, paint);
                canvas.restore();
                int half = Math.round(artR * .32f);
                note.setBounds((int) cx - half, (int) cy - half, (int) cx + half, (int) cy + half);
                note.draw(canvas);
                return;
            }

            // Center spindle hole
            paint.setColor(0xff101116);
            canvas.drawCircle(cx, cy, dp(5), paint);
            groovePaint.setColor(0x55ffffff);
            canvas.drawCircle(cx, cy, dp(5), groovePaint);

            canvas.restore();
        }
    }

    private static final class ExpressiveSeekView extends View {
        interface OnSeekListener {
            void onSeek(float fraction);
        }

        private float progress = 0f;
        private boolean dragging;
        private float playback;
        private boolean wavy = false;
        private long waveStart;
        private OnSeekListener listener;
        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path wavePath = new Path();

        ExpressiveSeekView(Context ctx) {
            super(ctx);
            trackPaint.setColor(0x38ffffff);
            trackPaint.setStrokeWidth(dp(3));
            trackPaint.setStrokeCap(Paint.Cap.ROUND);
            activePaint.setColor(0xffffffff);
            activePaint.setStyle(Paint.Style.STROKE);
            activePaint.setStrokeWidth(dp(3));
            activePaint.setStrokeCap(Paint.Cap.ROUND);
        }

        void setListener(OnSeekListener l) {
            listener = l;
        }

        void updateState(float p, boolean useWave) {
            playback = Math.max(0f, Math.min(1f, p));
            if (wavy == useWave && (dragging || progress == playback)) return;
            if (!dragging) progress = playback;
            wavy = useWave;
            invalidate();
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            if (action == MotionEvent.ACTION_DOWN) {
                dragging = true;
                getParent().requestDisallowInterceptTouchEvent(true);
            }
            if (!dragging) return false;
            float inset = dp(6);
            float fraction = (event.getX() - inset) / Math.max(1f, getWidth() - 2 * inset);
            progress = action == MotionEvent.ACTION_CANCEL ? playback : Math.max(0f, Math.min(1f, fraction));
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                dragging = false;
                getParent().requestDisallowInterceptTouchEvent(false);
                if (action == MotionEvent.ACTION_UP && listener != null) listener.onSeek(progress);
            }
            invalidate();
            return true;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float cy = getHeight() / 2f;
            float left = dp(6);
            float right = getWidth() - dp(6);
            float len = Math.max(1f, right - left);
            float thumbX = left + len * progress;

            canvas.drawLine(thumbX, cy, right, cy, trackPaint);

            if (wavy) {
                long now = SystemClock.uptimeMillis();
                if (waveStart == 0) waveStart = now;
                float phase = ((now - waveStart) % 1200L) * (6.283185f / 1200f);
                wavePath.rewind();
                wavePath.moveTo(left, cy);
                float amp = dp(3);
                // Rotate a unit vector by one sample instead of evaluating sin for every point.
                float flat = dp(5), ramp = dp(14);
                double step = amp * Math.PI * 2 / dp(32);
                double ds = Math.sin(step), dc = Math.cos(step);
                double sin = -Math.sin(phase), cos = Math.cos(phase);
                for (float x = left; x <= thumbX; x += amp) {
                    float edge = Math.min(x - left, thumbX - x);
                    float u = Math.max(0f, Math.min(1f, (edge - flat) / ramp));
                    float y = cy + (float) sin * amp * u * u * (3f - 2f * u);
                    wavePath.lineTo(x, y);
                    double next = sin * dc + cos * ds;
                    cos = cos * dc - sin * ds;
                    sin = next;
                }
                wavePath.lineTo(thumbX, cy);
                canvas.drawPath(wavePath, activePaint);
                postInvalidateOnAnimation();
            } else {
                canvas.drawLine(left, cy, thumbX, cy, activePaint);
            }

            activePaint.setStyle(Paint.Style.FILL);
            canvas.drawRoundRect(thumbX - dp(1.5f), cy - dp(5), thumbX + dp(1.5f), cy + dp(5),
                    dp(1.5f), dp(1.5f), activePaint);
            activePaint.setStyle(Paint.Style.STROKE);
        }
    }
}
