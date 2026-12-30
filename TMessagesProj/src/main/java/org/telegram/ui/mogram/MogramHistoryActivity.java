// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.messenger.mogram.MogHistoryDatabase;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.ActionBarMenuItem;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.BulletinFactory;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Browser for saved deleted and edited messages stored in MogHistoryDatabase.
 */
public final class MogramHistoryActivity extends BaseFragment {
    private static final int MENU_CLEAR = 1;
    private static final int MENU_SEARCH = 2;

    private int activeKind = MogHistoryDatabase.KIND_DELETED;
    private final long filterDialogId;
    private String searchQuery = "";
    private final List<MogHistoryDatabase.Snapshot> items = new ArrayList<>();

    private TextView tabDeleted;
    private TextView tabEdited;
    private RecyclerListView listView;
    private HistoryAdapter adapter;
    private TextView emptyView;

    public MogramHistoryActivity() {
        this(0L);
    }

    public MogramHistoryActivity(long filterDialogId) {
        this.filterDialogId = filterDialogId;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(MogUi.str(context, "MogHistoryBrowserTitle"));

        ActionBarMenu menu = actionBar.createMenu();
        ActionBarMenuItem search = menu.addItem(MENU_SEARCH, R.drawable.outline_header_search)
            .setIsSearchField(true)
            .setActionBarMenuItemSearchListener(new ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                @Override
                public void onSearchCollapse() {
                    searchQuery = "";
                    reload();
                }

                @Override
                public void onTextChanged(EditText editText) {
                    searchQuery = editText.getText() != null ? editText.getText().toString().trim() : "";
                    reload();
                }
            });
        search.setSearchFieldHint(LocaleController.getString(R.string.Search));
        menu.addItem(MENU_CLEAR, R.drawable.msg_delete);

        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_CLEAR) {
                    confirmClearAll(context);
                }
            }
        });

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray, resourceProvider));

        LinearLayout tabsRow = new LinearLayout(context);
        tabsRow.setOrientation(LinearLayout.HORIZONTAL);
        tabsRow.setPadding(dp(12), dp(8), dp(12), dp(8));
        tabsRow.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider));

        tabDeleted = makeTab(context, MogUi.str(context, "MogHistoryTabDeleted"), () -> {
            activeKind = MogHistoryDatabase.KIND_DELETED;
            updateTabStyles();
            reload();
        });
        tabEdited = makeTab(context, MogUi.str(context, "MogHistoryTabEdited"), () -> {
            activeKind = MogHistoryDatabase.KIND_EDITED;
            updateTabStyles();
            reload();
        });
        tabsRow.addView(tabDeleted, LayoutHelper.createLinear(0, 34, 1f, 0, 0, 6, 0));
        tabsRow.addView(tabEdited, LayoutHelper.createLinear(0, 34, 1f, 6, 0, 0, 0));
        root.addView(tabsRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        FrameLayout body = new FrameLayout(context);
        listView = new RecyclerListView(context, resourceProvider);
        listView.setLayoutManager(new LinearLayoutManager(context));
        adapter = new HistoryAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((v, pos) -> {
            if (pos >= 0 && pos < items.size()) {
                showSnapshotActions(items.get(pos));
            }
        });
        body.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        emptyView = new TextView(context);
        emptyView.setText(MogUi.str(context, "MogHistoryEmpty"));
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
        emptyView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider));
        emptyView.setGravity(Gravity.CENTER);
        body.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        root.addView(body, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));
        updateTabStyles();
        reload();

        fragmentView = root;
        return fragmentView;
    }

    private TextView makeTab(Context ctx, String text, Runnable onClick) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
        tv.setTypeface(AndroidUtilities.bold());
        tv.setGravity(Gravity.CENTER);
        tv.setOnClickListener(v -> onClick.run());
        return tv;
    }

    private void updateTabStyles() {
        int accent = Theme.getColor(Theme.key_featuredStickers_addButton, resourceProvider);
        int bgOff = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider), 0.14f);
        int fg = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider);

        boolean delSel = activeKind == MogHistoryDatabase.KIND_DELETED;
        tabDeleted.setBackground(MogUi.roundRect(delSel ? accent : bgOff, 17));
        tabDeleted.setTextColor(delSel ? 0xffffffff : fg);

        boolean edSel = activeKind == MogHistoryDatabase.KIND_EDITED;
        tabEdited.setBackground(MogUi.roundRect(edSel ? accent : bgOff, 17));
        tabEdited.setTextColor(edSel ? 0xffffffff : fg);
    }

    private void reload() {
        MogHistoryDatabase.getInstance(currentAccount).loadByKind(activeKind, filterDialogId, searchQuery, 200, 0, result -> {
            items.clear();
            if (result != null) {
                items.addAll(result);
            }
            if (adapter != null) {
                adapter.notifyDataSetChanged();
            }
            if (emptyView != null) {
                emptyView.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
            }
        });
    }

    private void confirmClearAll(Context ctx) {
        AlertDialog.Builder b = new AlertDialog.Builder(ctx, resourceProvider);
        b.setTitle(MogUi.str(ctx, "MogHistoryClearTitle"));
        b.setMessage(MogUi.str(ctx, "MogHistoryClearConfirm"));
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.setPositiveButton(MogUi.str(ctx, "MogDeleteConfirm"), (d, w) ->
            MogHistoryDatabase.getInstance(currentAccount).clearAll(this::reload)
        );
        b.show();
    }

    private void showSnapshotActions(MogHistoryDatabase.Snapshot s) {
        Context ctx = getParentActivity();
        if (ctx == null) return;
        String media = localizedMedia(s.mediaDesc);
        String copyText = !TextUtils.isEmpty(s.text) ? s.text : media;
        AlertDialog.Builder b = new AlertDialog.Builder(ctx, resourceProvider);
        b.setTitle(formatPeerTitle(s));
        String body = (media.isEmpty() ? "" : media + "\n") + s.text;
        b.setMessage(body.trim());
        b.setPositiveButton(LocaleController.getString(R.string.Copy), (d, w) -> {
            AndroidUtilities.addToClipboard(copyText);
            BulletinFactory.of(this).createCopyBulletin(LocaleController.getString(R.string.TextCopied)).show();
        });
        b.setNeutralButton(MogUi.str(ctx, "MogDeleteConfirm"), (d, w) ->
            MogHistoryDatabase.getInstance(currentAccount).deleteSnapshot(s, this::reload)
        );
        java.io.File saved = MogHistoryDatabase.getInstance(currentAccount).savedFile(s);
        if (saved != null) {
            b.setNegativeButton(MogUi.str(ctx, "MogHistoryOpenFile"), (d, w) -> openSaved(saved));
        } else {
            b.setNegativeButton(LocaleController.getString(R.string.Close), null);
        }
        b.show();
    }

    private void openSaved(java.io.File file) {
        android.app.Activity activity = getParentActivity();
        if (activity == null) return;
        String mime = file.getName().endsWith(".mp4") ? "video/mp4" : "audio/ogg";
        // Просмотрщик не видит личную папку клиента, поэтому открываем копию из кэша.
        java.io.File copy = new java.io.File(org.telegram.messenger.FileLoader.getDirectory(org.telegram.messenger.FileLoader.MEDIA_DIR_CACHE), file.getName());
        try {
            AndroidUtilities.copyFile(file, copy);
            AndroidUtilities.openForView(copy, copy.getName(), mime, activity, resourceProvider, false);
        } catch (java.io.IOException e) {
            org.telegram.messenger.FileLog.e(e);
        }
    }

    private static String localizedMedia(String value) {
        switch (value) {
            case "[Photo]":
                return LocaleController.getString(R.string.AttachPhoto);
            case "[Location]":
                return LocaleController.getString(R.string.AttachLocation);
            case "[Contact]":
                return LocaleController.getString(R.string.AttachContact);
            case "[Poll]":
                return LocaleController.getString(R.string.Poll);
            case "[Media]":
            case "[WebPage]":
                return LocaleController.getString(R.string.MogQuoteAttachment);
            default:
                return value;
        }
    }

    private String formatPeerTitle(MogHistoryDatabase.Snapshot s) {
        MessagesController mc = MessagesController.getInstance(currentAccount);
        String peerName = "";
        if (s.dialogId > 0) {
            TLRPC.User u = mc.getUser(s.dialogId);
            if (u != null) peerName = UserObject.getUserName(u);
        } else if (s.dialogId < 0) {
            TLRPC.Chat c = mc.getChat(-s.dialogId);
            if (c != null) peerName = c.title;
        }
        if (TextUtils.isEmpty(peerName)) {
            peerName = "ID " + s.dialogId;
        }
        if (s.fromId > 0 && s.fromId != s.dialogId) {
            TLRPC.User sender = mc.getUser(s.fromId);
            if (sender != null) {
                peerName = UserObject.getUserName(sender) + " (" + peerName + ")";
            }
        }
        return peerName;
    }

    private final class HistoryAdapter extends RecyclerListView.SelectionAdapter {
        private final SimpleDateFormat fmt = new SimpleDateFormat("dd.MM HH:mm", Locale.getDefault());

        @Override
        public boolean isEnabled(RecyclerView.ViewHolder holder) {
            return true;
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LinearLayout card = new LinearLayout(parent.getContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(16), dp(10), dp(16), dp(10));
            card.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider));
            card.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

            LinearLayout top = new LinearLayout(parent.getContext());
            top.setOrientation(LinearLayout.HORIZONTAL);
            TextView title = new TextView(parent.getContext());
            title.setId(101);
            title.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            title.setTypeface(AndroidUtilities.bold());
            title.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
            title.setSingleLine(true);
            title.setEllipsize(TextUtils.TruncateAt.END);
            top.addView(title, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            TextView time = new TextView(parent.getContext());
            time.setId(102);
            time.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            time.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider));
            top.addView(time, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 8, 0, 0, 0));
            card.addView(top);

            TextView body = new TextView(parent.getContext());
            body.setId(103);
            body.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            body.setMaxLines(3);
            body.setEllipsize(TextUtils.TruncateAt.END);
            body.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
            card.addView(body, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 4, 0, 0));

            return new RecyclerListView.Holder(card);
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            MogHistoryDatabase.Snapshot s = items.get(position);
            ViewGroup card = (ViewGroup) holder.itemView;
            TextView title = card.findViewById(101);
            TextView time = card.findViewById(102);
            TextView body = card.findViewById(103);

            title.setText(formatPeerTitle(s));
            time.setText(fmt.format(new Date(s.eventDate * 1000L)));
            StringBuilder txt = new StringBuilder();
            if (!TextUtils.isEmpty(s.mediaDesc)) {
                txt.append(localizedMedia(s.mediaDesc)).append(" ");
            }
            if (!TextUtils.isEmpty(s.text)) {
                txt.append(s.text);
            }
            body.setText(txt.toString().trim());
        }
    }
}
