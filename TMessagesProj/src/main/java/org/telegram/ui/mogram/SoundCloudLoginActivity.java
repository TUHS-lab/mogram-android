// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.FrameLayout;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.SoundCloudClient;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;

/**
 * In-app SoundCloud sign-in via WebView that extracts the session oauth_token cookie
 * locally without external browser extensions.
 */
public class SoundCloudLoginActivity extends BaseFragment {
    private WebView webView;
    private boolean tokenCaptured = false;
    private final Runnable onLoggedIn;

    public SoundCloudLoginActivity() {
        this(null);
    }

    public SoundCloudLoginActivity(Runnable onLoggedIn) {
        this.onLoggedIn = onLoggedIn;
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(org.telegram.messenger.R.drawable.ic_ab_back);
        actionBar.setTitle(MogUi.str(context, "MogSoundCloudLogin"));
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == 1) {
                    showManualTokenDialog(context);
                }
            }
        });
        actionBar.createMenu().addItem(1, org.telegram.messenger.R.drawable.ic_ab_other);

        FrameLayout root = new FrameLayout(context);
        webView = new WebView(context);
        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);

        webView.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                checkCookies();
                return false;
            }

            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                checkCookies();
            }
        });

        root.addView(webView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));
        fragmentView = root;
        webView.loadUrl("https://soundcloud.com/signin");
        return fragmentView;
    }

    private void checkCookies() {
        if (tokenCaptured) return;
        String cookies = CookieManager.getInstance().getCookie("https://soundcloud.com");
        if (TextUtils.isEmpty(cookies)) return;
        for (String part : cookies.split(";")) {
            String trimmed = part.trim();
            if (trimmed.startsWith("oauth_token=")) {
                String token = trimmed.substring("oauth_token=".length()).trim();
                if (SoundCloudClient.isValidToken(token)) {
                    tokenCaptured = true;
                    SoundCloudClient.verifyAndSaveToken(token, (user, err) -> {
                        if (getParentActivity() == null) return;
                        if (err != null) {
                            tokenCaptured = false;
                            BulletinFactory.of(this).createSimpleBulletin(
                                R.raw.error, err).show();
                            return;
                        }
                        if (onLoggedIn != null) onLoggedIn.run();
                        BulletinFactory.of(this).createSimpleBulletin(
                            R.raw.contact_check,
                            MogUi.str(getContext(), "MogSoundCloudConnected") + ": " + user).show();
                        finishFragment();
                    });
                    return;
                }
            }
        }
    }

    private void showManualTokenDialog(Context ctx) {
        final org.telegram.ui.Components.EditTextBoldCursor edit = new org.telegram.ui.Components.EditTextBoldCursor(ctx);
        edit.setHint(MogUi.str(ctx, "MogSoundCloudTokenHint"));
        edit.setSingleLine(false);
        FrameLayout box = new FrameLayout(ctx);
        box.setPadding(AndroidUtilities.dp(20), AndroidUtilities.dp(8), AndroidUtilities.dp(20), 0);
        box.addView(edit, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        new AlertDialog.Builder(ctx, resourceProvider)
            .setTitle(MogUi.str(ctx, "MogSoundCloudTokenTitle"))
            .setView(box)
            .setPositiveButton(LocaleController.getString(R.string.OK), (d, w) -> {
                String val = edit.getText() == null ? "" : edit.getText().toString().trim();
                SoundCloudClient.verifyAndSaveToken(val, (user, err) -> {
                    if (err != null) {
                        BulletinFactory.of(this).createSimpleBulletin(R.raw.error, err).show();
                    } else {
                        if (onLoggedIn != null) onLoggedIn.run();
                        finishFragment();
                    }
                });
            })
            .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
            .show();
    }

    @Override
    public void onFragmentDestroy() {
        super.onFragmentDestroy();
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
    }
}