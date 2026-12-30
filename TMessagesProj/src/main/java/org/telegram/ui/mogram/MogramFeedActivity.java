// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.ui.mogram;

import static org.telegram.messenger.AndroidUtilities.dp;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ChatObject;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.mogram.MogramFeedStore;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ChatActivity;
import org.telegram.ui.Components.AvatarDrawable;
import org.telegram.ui.Components.BackupImageView;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.RecyclerListView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Aggregated Channels Feed reader matching Desktop mogram_feed.cpp.
 */
public final class MogramFeedActivity extends BaseFragment {
    private static final int MENU_ADD_CATEGORY = 1;
    private static final int MENU_SOURCES = 2;
    private static final int MENU_REFRESH = 3;

    private static final class FeedPost {
        final long dialogId;
        final int msgId;
        final int date;
        final String channelTitle;
        final String text;
        final int views;

        FeedPost(long dialogId, int msgId, int date, String channelTitle, String text, int views) {
            this.dialogId = dialogId;
            this.msgId = msgId;
            this.date = date;
            this.channelTitle = channelTitle;
            this.text = text;
            this.views = views;
        }
    }

    private List<MogramFeedStore.Category> categories = new ArrayList<>();
    private int selectedIdx = 0;
    private final List<FeedPost> posts = new ArrayList<>();
    private int feedGuid;

    private void cancelFeed() {
        if (feedGuid != 0) getConnectionsManager().cancelRequestsForGuid(feedGuid);
        feedGuid = 0;
    }

    @Override
    public void onFragmentDestroy() {
        cancelFeed();
        super.onFragmentDestroy();
    }

    private LinearLayout chipsRow;
    private RecyclerListView listView;
    private PostAdapter adapter;
    private TextView emptyView;

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(MogUi.str(context, "MogFeedTitle"));
        ActionBarMenu menu = actionBar.createMenu();
        menu.addItem(MENU_REFRESH, R.drawable.msg_retry);
        menu.addItem(MENU_SOURCES, R.drawable.msg_channel);
        menu.addItem(MENU_ADD_CATEGORY, R.drawable.msg_add);

        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                } else if (id == MENU_REFRESH) {
                    loadFeed();
                } else if (id == MENU_SOURCES) {
                    editSourcesDialog();
                } else if (id == MENU_ADD_CATEGORY) {
                    addCategoryDialog();
                }
            }
        });

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundGray, resourceProvider));

        HorizontalScrollView chipsScroll = new HorizontalScrollView(context);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        chipsScroll.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider));
        chipsRow = new LinearLayout(context);
        chipsRow.setOrientation(LinearLayout.HORIZONTAL);
        chipsRow.setPadding(dp(12), dp(8), dp(12), dp(8));
        chipsScroll.addView(chipsRow);
        root.addView(chipsScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

        FrameLayout content = new FrameLayout(context);
        listView = new RecyclerListView(context);
        listView.setLayoutManager(new LinearLayoutManager(context));
        adapter = new PostAdapter();
        listView.setAdapter(adapter);
        listView.setOnItemClickListener((v, position) -> {
            if (position >= 0 && position < posts.size()) {
                FeedPost post = posts.get(position);
                Bundle args = new Bundle();
                args.putLong("chat_id", -post.dialogId);
                args.putInt("message_id", post.msgId);
                presentFragment(new ChatActivity(args));
            }
        });
        content.addView(listView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        emptyView = new TextView(context);
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(dp(32), dp(32), dp(32), dp(32));
        emptyView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
        emptyView.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider));
        content.addView(emptyView, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT));

        root.addView(content, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 0, 1f));

        ensureDefaultCategory(context);
        rebuildChips(context);
        loadFeed();

        fragmentView = root;
        return root;
    }

    private void ensureDefaultCategory(Context ctx) {
        categories = MogramFeedStore.load(currentAccount);
        if (categories.isEmpty()) {
            MogramFeedStore.Category def = new MogramFeedStore.Category(UUID.randomUUID().toString(), MogUi.str(ctx, "MogFeedAllChannels"));
            MessagesController mc = MessagesController.getInstance(currentAccount);
            for (TLRPC.Dialog d : mc.getDialogs(0)) {
                if (d.id < 0) {
                    TLRPC.Chat chat = mc.getChat(-d.id);
                    if (chat != null && ChatObject.isChannelAndNotMegaGroup(chat)) {
                        def.sources.add(d.id);
                        if (def.sources.size() >= 15) {
                            break;
                        }
                    }
                }
            }
            categories.add(def);
            MogramFeedStore.save(currentAccount, categories);
        }
        selectedIdx = MogramFeedStore.getSelectedIndex(currentAccount, categories.size());
    }

    private void rebuildChips(Context ctx) {
        chipsRow.removeAllViews();
        int accent = MogUi.accentColor(resourceProvider);
        int bgOff = Theme.multAlpha(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider), 0.14f);
        int black = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider);

        for (int i = 0; i < categories.size(); i++) {
            final int idx = i;
            MogramFeedStore.Category cat = categories.get(i);
            TextView chip = new TextView(ctx);
            chip.setText(cat.name + " (" + cat.sources.size() + ")");
            chip.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);
            chip.setTypeface(AndroidUtilities.bold());
            boolean sel = (idx == selectedIdx);
            chip.setTextColor(sel ? 0xffffffff : black);
            chip.setPadding(dp(12), dp(7), dp(12), dp(7));
            chip.setBackground(MogUi.roundRect(sel ? accent : bgOff, 16));
            chip.setOnClickListener(v -> {
                selectedIdx = idx;
                MogramFeedStore.setSelectedIndex(currentAccount, idx);
                rebuildChips(ctx);
                loadFeed();
            });
            chip.setOnLongClickListener(v -> {
                if (categories.size() > 1) {
                    confirmDeleteCategory(idx);
                }
                return true;
            });
            chipsRow.addView(chip, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 0, 0, 8, 0));
        }
    }

    private void loadFeed() {
        cancelFeed();
        posts.clear();
        adapter.notifyDataSetChanged();
        if (selectedIdx < 0 || selectedIdx >= categories.size()) {
            updateEmptyState();
            return;
        }
        List<Long> sources = categories.get(selectedIdx).sources;
        if (sources.isEmpty()) {
            updateEmptyState();
            return;
        }
        emptyView.setVisibility(View.VISIBLE);
        emptyView.setText(LocaleController.getString(R.string.Loading));
        feedGuid = ConnectionsManager.generateClassGuid();
        new FeedLoad(feedGuid, new ArrayList<>(sources)).start();
    }

    // Only the active category can publish a result. Bound the number of outstanding requests.
    private final class FeedLoad {
        private final int guid;
        private final List<Long> sources;
        private final List<FeedPost> result = new ArrayList<>();
        private int cursor, outstanding;

        FeedLoad(int guid, List<Long> sources) {
            this.guid = guid;
            this.sources = sources;
        }

        void start() {
            if (guid != feedGuid) return;
            MessagesController mc = getMessagesController();
            while (cursor < sources.size() && outstanding < 4) {
                long did = sources.get(cursor++);
                TLRPC.TL_messages_getHistory req = new TLRPC.TL_messages_getHistory();
                req.peer = mc.getInputPeer(did);
                if (req.peer == null) continue;
                req.limit = 15;
                outstanding++;
                int token = getConnectionsManager().sendRequest(req, (res, err) ->
                        AndroidUtilities.runOnUIThread(() -> {
                            if (guid != feedGuid) return;
                            if (res instanceof TLRPC.messages_Messages) {
                                append(did, (TLRPC.messages_Messages) res);
                            }
                            outstanding--;
                            start();
                        }));
                getConnectionsManager().bindRequestToGuid(token, guid);
            }
            if (outstanding == 0) {
                feedGuid = 0;
                Collections.sort(result, (a, b) -> Integer.compare(b.date, a.date));
                posts.addAll(result);
                adapter.notifyDataSetChanged();
                if (!posts.isEmpty()) listView.postOnAnimation(() -> {
                    if (feedGuid == 0 && listView.isShown()) MogUi.enterRows(listView);
                });
                updateEmptyState();
            }
        }

        private void append(long did, TLRPC.messages_Messages msgs) {
            MessagesController mc = getMessagesController();
            mc.putUsers(msgs.users, false);
            mc.putChats(msgs.chats, false);
            TLRPC.Chat chat = mc.getChat(-did);
            String title = chat != null ? chat.title : String.valueOf(did);
            for (TLRPC.Message m : msgs.messages) {
                if (m instanceof TLRPC.TL_messageService) continue;
                String body = m.message != null ? m.message.trim() : "";
                if (body.isEmpty() && m.media != null) {
                    body = "[" + MogUi.str(getContext(), "MogFeedMedia") + "]";
                }
                if (!body.isEmpty()) result.add(new FeedPost(did, m.id, m.date, title, body, m.views));
            }
        }
    }

    private void updateEmptyState() {
        if (emptyView == null || getContext() == null) {
            return;
        }
        if (posts.isEmpty()) {
            emptyView.setVisibility(View.VISIBLE);
            emptyView.setText(MogUi.str(getContext(), "MogFeedEmpty"));
        } else {
            emptyView.setVisibility(View.GONE);
        }
    }

    private void addCategoryDialog() {
        Activity act = getParentActivity();
        if (act == null || categories.size() >= MogramFeedStore.MAX_CATEGORIES) {
            return;
        }
        EditText input = new EditText(act);
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHint(MogUi.str(act, "MogFeedCategoryName"));
        input.setPadding(dp(16), dp(12), dp(16), dp(12));

        AlertDialog.Builder b = new AlertDialog.Builder(act, resourceProvider);
        b.setTitle(MogUi.str(act, "MogFeedNewCategory"));
        b.setView(input);
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.setPositiveButton(LocaleController.getString(R.string.Save), (d, w) -> {
            String name = input.getText().toString().trim();
            if (!name.isEmpty()) {
                categories.add(new MogramFeedStore.Category(UUID.randomUUID().toString(), name));
                selectedIdx = categories.size() - 1;
                MogramFeedStore.save(currentAccount, categories);
                MogramFeedStore.setSelectedIndex(currentAccount, selectedIdx);
                rebuildChips(act);
                editSourcesDialog();
            }
        });
        b.show();
    }

    private void confirmDeleteCategory(int idx) {
        Activity act = getParentActivity();
        if (act == null) {
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(act, resourceProvider);
        b.setTitle(categories.get(idx).name);
        b.setMessage(MogUi.str(act, "MogFeedDeleteCategory"));
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.setPositiveButton(LocaleController.getString(R.string.Delete), (d, w) -> {
            categories.remove(idx);
            selectedIdx = Math.max(0, Math.min(selectedIdx, categories.size() - 1));
            MogramFeedStore.save(currentAccount, categories);
            MogramFeedStore.setSelectedIndex(currentAccount, selectedIdx);
            rebuildChips(act);
            loadFeed();
        });
        b.show();
    }

    private void editSourcesDialog() {
        Activity act = getParentActivity();
        if (act == null || selectedIdx < 0 || selectedIdx >= categories.size()) {
            return;
        }
        MogramFeedStore.Category cat = categories.get(selectedIdx);
        MessagesController mc = MessagesController.getInstance(currentAccount);
        List<TLRPC.Chat> channels = new ArrayList<>();
        List<Long> dialogIds = new ArrayList<>();
        for (TLRPC.Dialog d : mc.getDialogs(0)) {
            if (d.id < 0) {
                TLRPC.Chat ch = mc.getChat(-d.id);
                if (ch != null && ChatObject.isChannelAndNotMegaGroup(ch)) {
                    channels.add(ch);
                    dialogIds.add(d.id);
                }
            }
        }
        if (channels.isEmpty()) {
            return;
        }
        String[] titles = new String[channels.size()];
        boolean[] checked = new boolean[channels.size()];
        Set<Long> cur = new HashSet<>(cat.sources);
        for (int i = 0; i < channels.size(); i++) {
            titles[i] = channels.get(i).title;
            checked[i] = cur.contains(dialogIds.get(i));
        }

        android.app.AlertDialog.Builder b = new android.app.AlertDialog.Builder(act);
        b.setTitle(MogUi.str(act, "MogFeedPickSources"));
        b.setMultiChoiceItems(titles, checked, (dialog, which, isChecked) -> checked[which] = isChecked);
        b.setNegativeButton(LocaleController.getString(R.string.Cancel), null);
        b.setPositiveButton(LocaleController.getString(R.string.Save), (dialog, which) -> {
            cat.sources.clear();
            for (int i = 0; i < dialogIds.size() && cat.sources.size() < MogramFeedStore.MAX_SOURCES; i++) {
                if (checked[i]) {
                    cat.sources.add(dialogIds.get(i));
                }
            }
            MogramFeedStore.save(currentAccount, categories);
            rebuildChips(act);
            loadFeed();
        });
        b.show();
    }

    private final class PostAdapter extends RecyclerView.Adapter<PostAdapter.Holder> {
        private final SimpleDateFormat df = new SimpleDateFormat("dd.MM · HH:mm", Locale.getDefault());

        final class Holder extends RecyclerView.ViewHolder {
            final BackupImageView avatar;
            final TextView title;
            final TextView date;
            final TextView body;

            Holder(View itemView, BackupImageView avatar, TextView title, TextView date, TextView body) {
                super(itemView);
                this.avatar = avatar;
                this.title = title;
                this.date = date;
                this.body = body;
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            Context ctx = parent.getContext();
            LinearLayout card = new LinearLayout(ctx);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(14), dp(12), dp(14), dp(12));
            card.setBackground(MogUi.roundRect(Theme.getColor(Theme.key_windowBackgroundWhite, resourceProvider), 18));
            RecyclerView.LayoutParams lp = new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.setMargins(dp(12), dp(6), dp(12), dp(6));
            card.setLayoutParams(lp);

            LinearLayout header = new LinearLayout(ctx);
            header.setOrientation(LinearLayout.HORIZONTAL);
            header.setGravity(Gravity.CENTER_VERTICAL);

            BackupImageView av = new BackupImageView(ctx);
            av.setRoundRadius(dp(18));
            header.addView(av, LayoutHelper.createLinear(36, 36, 0, 0, 10, 0));

            TextView titleTv = new TextView(ctx);
            titleTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15);
            titleTv.setTypeface(AndroidUtilities.bold());
            titleTv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
            titleTv.setSingleLine(true);
            titleTv.setEllipsize(TextUtils.TruncateAt.END);
            header.addView(titleTv, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f));

            TextView dateTv = new TextView(ctx);
            dateTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
            dateTv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText, resourceProvider));
            header.addView(dateTv, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, 8, 0, 0, 0));

            card.addView(header, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 0, 8));

            TextView bodyTv = new TextView(ctx);
            bodyTv.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14);
            bodyTv.setMaxLines(7);
            bodyTv.setEllipsize(TextUtils.TruncateAt.END);
            bodyTv.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText, resourceProvider));
            card.addView(bodyTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));

            return new Holder(card, av, titleTv, dateTv, bodyTv);
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int position) {
            FeedPost p = posts.get(position);
            TLRPC.Chat chat = MessagesController.getInstance(currentAccount).getChat(-p.dialogId);
            AvatarDrawable ad = new AvatarDrawable();
            if (chat != null) {
                ad.setInfo(currentAccount, chat);
                h.avatar.setForUserOrChat(chat, ad);
            } else {
                ad.setInfo(p.dialogId, p.channelTitle, null);
                h.avatar.setImageDrawable(ad);
            }
            h.title.setText(p.channelTitle);
            String meta = df.format(new Date(p.date * 1000L));
            if (p.views > 0) {
                meta += " · " + LocaleController.formatShortNumber(p.views, null);
            }
            h.date.setText(meta);
            h.body.setText(p.text);
        }

        @Override
        public int getItemCount() {
            return posts.size();
        }
    }
}
