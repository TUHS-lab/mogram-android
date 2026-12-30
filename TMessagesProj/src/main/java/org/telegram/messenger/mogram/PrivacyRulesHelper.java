// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ContactsController;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_account;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Helper to fetch, inspect and update Telegram user privacy rules cleanly.
 */
public final class PrivacyRulesHelper {
    public static final int OPT_EVERYBODY = 0;
    public static final int OPT_NOBODY = 1;
    public static final int OPT_CONTACTS = 2;

    public interface RuleCallback {
        void onRules(ArrayList<TLRPC.PrivacyRule> rules);
    }

    public interface CompleteCallback {
        void onDone(boolean ok);
    }

    private PrivacyRulesHelper() {
    }

    public static TLRPC.InputPrivacyKey inputKeyFor(int type) {
        switch (type) {
            case ContactsController.PRIVACY_RULES_TYPE_PHONE:
                return new TLRPC.TL_inputPrivacyKeyPhoneNumber();
            case ContactsController.PRIVACY_RULES_TYPE_ADDED_BY_PHONE:
                return new TLRPC.TL_inputPrivacyKeyAddedByPhone();
            case ContactsController.PRIVACY_RULES_TYPE_LASTSEEN:
                return new TLRPC.TL_inputPrivacyKeyStatusTimestamp();
            case ContactsController.PRIVACY_RULES_TYPE_INVITE:
                return new TLRPC.TL_inputPrivacyKeyChatInvite();
            case ContactsController.PRIVACY_RULES_TYPE_P2P:
                return new TLRPC.TL_inputPrivacyKeyPhoneP2P();
            case ContactsController.PRIVACY_RULES_TYPE_CALLS:
                return new TLRPC.TL_inputPrivacyKeyPhoneCall();
            case ContactsController.PRIVACY_RULES_TYPE_PHOTO:
                return new TLRPC.TL_inputPrivacyKeyProfilePhoto();
            case ContactsController.PRIVACY_RULES_TYPE_BIO:
                return new TLRPC.TL_inputPrivacyKeyAbout();
            case ContactsController.PRIVACY_RULES_TYPE_BIRTHDAY:
                return new TLRPC.TL_inputPrivacyKeyBirthday();
            case ContactsController.PRIVACY_RULES_TYPE_FORWARDS:
                return new TLRPC.TL_inputPrivacyKeyForwards();
            case ContactsController.PRIVACY_RULES_TYPE_VOICE_MESSAGES:
                return new TLRPC.TL_inputPrivacyKeyVoiceMessages();
            default:
                return new TLRPC.TL_inputPrivacyKeyStatusTimestamp();
        }
    }

    public static int baseOption(List<TLRPC.PrivacyRule> rules) {
        if (rules == null) {
            return OPT_NOBODY;
        }
        for (TLRPC.PrivacyRule rule : rules) {
            if (rule instanceof TLRPC.TL_privacyValueAllowAll) {
                return OPT_EVERYBODY;
            } else if (rule instanceof TLRPC.TL_privacyValueAllowContacts) {
                return OPT_CONTACTS;
            } else if (rule instanceof TLRPC.TL_privacyValueDisallowAll) {
                return OPT_NOBODY;
            }
        }
        return OPT_NOBODY;
    }

    public static void fetch(int account, int type, RuleCallback callback) {
        TL_account.getPrivacy req = new TL_account.getPrivacy();
        req.key = inputKeyFor(type);
        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (error == null && response instanceof TL_account.privacyRules) {
                TL_account.privacyRules pr = (TL_account.privacyRules) response;
                MessagesController.getInstance(account).putUsers(pr.users, false);
                MessagesController.getInstance(account).putChats(pr.chats, false);
                ContactsController.getInstance(account).setPrivacyRules(pr.rules, type);
                callback.onRules(pr.rules);
            } else {
                callback.onRules(ContactsController.getInstance(account).getPrivacyRules(type));
            }
        }));
    }

    public static ArrayList<TLRPC.InputPrivacyRule> convertRules(
            int account,
            List<TLRPC.PrivacyRule> existing,
            int targetOption,
            long ensureAllowUserId) {
        MessagesController mc = MessagesController.getInstance(account);
        TLRPC.TL_inputPrivacyValueAllowUsers allowUsers = new TLRPC.TL_inputPrivacyValueAllowUsers();
        TLRPC.TL_inputPrivacyValueAllowChatParticipants allowChats = new TLRPC.TL_inputPrivacyValueAllowChatParticipants();
        TLRPC.TL_inputPrivacyValueDisallowUsers disallowUsers = new TLRPC.TL_inputPrivacyValueDisallowUsers();
        TLRPC.TL_inputPrivacyValueDisallowChatParticipants disallowChats = new TLRPC.TL_inputPrivacyValueDisallowChatParticipants();
        boolean allowPremium = false;
        boolean allowBots = false;
        boolean disallowBots = false;

        boolean hasEnsureUser = false;
        if (existing != null) {
            for (TLRPC.PrivacyRule r : existing) {
                if (r instanceof TLRPC.TL_privacyValueAllowUsers) {
                    for (long uid : ((TLRPC.TL_privacyValueAllowUsers) r).users) {
                        if (uid == ensureAllowUserId) {
                            hasEnsureUser = true;
                        }
                        addUser(mc, allowUsers.users, uid);
                    }
                } else if (r instanceof TLRPC.TL_privacyValueAllowChatParticipants) {
                    allowChats.chats.addAll(((TLRPC.TL_privacyValueAllowChatParticipants) r).chats);
                } else if (r instanceof TLRPC.TL_privacyValueDisallowUsers) {
                    for (long uid : ((TLRPC.TL_privacyValueDisallowUsers) r).users) {
                        if (ensureAllowUserId != 0 && uid == ensureAllowUserId) {
                            continue;
                        }
                        addUser(mc, disallowUsers.users, uid);
                    }
                } else if (r instanceof TLRPC.TL_privacyValueDisallowChatParticipants) {
                    disallowChats.chats.addAll(((TLRPC.TL_privacyValueDisallowChatParticipants) r).chats);
                } else if (r instanceof TLRPC.TL_privacyValueAllowPremium) {
                    allowPremium = true;
                } else if (r instanceof TLRPC.TL_privacyValueAllowBots) {
                    allowBots = true;
                } else if (r instanceof TLRPC.TL_privacyValueDisallowBots) {
                    disallowBots = true;
                }
            }
        }
        if (ensureAllowUserId != 0 && !hasEnsureUser) {
            addUser(mc, allowUsers.users, ensureAllowUserId);
        }

        ArrayList<TLRPC.InputPrivacyRule> out = new ArrayList<>();
        if (targetOption != OPT_EVERYBODY) {
            if (!allowUsers.users.isEmpty()) {
                out.add(allowUsers);
            }
            if (!allowChats.chats.isEmpty()) {
                out.add(allowChats);
            }
        }
        if (targetOption != OPT_NOBODY) {
            if (!disallowUsers.users.isEmpty()) {
                out.add(disallowUsers);
            }
            if (!disallowChats.chats.isEmpty()) {
                out.add(disallowChats);
            }
        }
        if (targetOption == OPT_EVERYBODY) {
            out.add(new TLRPC.TL_inputPrivacyValueAllowAll());
        } else if (targetOption == OPT_CONTACTS) {
            out.add(new TLRPC.TL_inputPrivacyValueAllowContacts());
        } else {
            out.add(new TLRPC.TL_inputPrivacyValueDisallowAll());
        }
        if (targetOption != OPT_EVERYBODY && allowPremium) {
            out.add(new TLRPC.TL_inputPrivacyValueAllowPremium());
        }
        if (allowBots) {
            out.add(new TLRPC.TL_inputPrivacyValueAllowBots());
        }
        if (disallowBots) {
            out.add(new TLRPC.TL_inputPrivacyValueDisallowBots());
        }
        return out;
    }

    public static void save(
            int account,
            int type,
            ArrayList<TLRPC.InputPrivacyRule> inputRules,
            CompleteCallback callback) {
        TL_account.setPrivacy req = new TL_account.setPrivacy();
        req.key = inputKeyFor(type);
        req.rules.addAll(inputRules);
        ConnectionsManager.getInstance(account).sendRequest(req, (response, error) -> AndroidUtilities.runOnUIThread(() -> {
            if (error == null && response instanceof TL_account.privacyRules) {
                TL_account.privacyRules pr = (TL_account.privacyRules) response;
                MessagesController.getInstance(account).putUsers(pr.users, false);
                MessagesController.getInstance(account).putChats(pr.chats, false);
                ContactsController.getInstance(account).setPrivacyRules(pr.rules, type);
                if (callback != null) {
                    callback.onDone(true);
                }
            } else if (callback != null) {
                callback.onDone(false);
            }
        }), ConnectionsManager.RequestFlagFailOnServerErrors);
    }

    public static String serializeRules(List<TLRPC.PrivacyRule> rules) {
        if (rules == null || rules.isEmpty()) {
            return "";
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("opt", baseOption(rules));
        List<Long> au = new ArrayList<>();
        List<Long> ac = new ArrayList<>();
        List<Long> du = new ArrayList<>();
        List<Long> dc = new ArrayList<>();
        boolean ap = false;
        boolean ab = false;
        boolean db = false;
        for (TLRPC.PrivacyRule r : rules) {
            if (r instanceof TLRPC.TL_privacyValueAllowUsers) {
                au.addAll(((TLRPC.TL_privacyValueAllowUsers) r).users);
            } else if (r instanceof TLRPC.TL_privacyValueAllowChatParticipants) {
                ac.addAll(((TLRPC.TL_privacyValueAllowChatParticipants) r).chats);
            } else if (r instanceof TLRPC.TL_privacyValueDisallowUsers) {
                du.addAll(((TLRPC.TL_privacyValueDisallowUsers) r).users);
            } else if (r instanceof TLRPC.TL_privacyValueDisallowChatParticipants) {
                dc.addAll(((TLRPC.TL_privacyValueDisallowChatParticipants) r).chats);
            } else if (r instanceof TLRPC.TL_privacyValueAllowPremium) {
                ap = true;
            } else if (r instanceof TLRPC.TL_privacyValueAllowBots) {
                ab = true;
            } else if (r instanceof TLRPC.TL_privacyValueDisallowBots) {
                db = true;
            }
        }
        root.put("au", au);
        root.put("ac", ac);
        root.put("du", du);
        root.put("dc", dc);
        root.put("ap", ap);
        root.put("ab", ab);
        root.put("db", db);
        return MogramJson.stringify(root, false);
    }

    public static ArrayList<TLRPC.InputPrivacyRule> deserializeInputRules(int account, String rawJson) {
        if (rawJson == null || rawJson.isEmpty()) {
            return null;
        }
        try {
            Map<String, Object> obj = MogramJson.parseObject(rawJson);
            int opt = obj.get("opt") instanceof Number ? ((Number) obj.get("opt")).intValue() : OPT_NOBODY;
            ArrayList<TLRPC.PrivacyRule> synth = new ArrayList<>();
            if (opt == OPT_EVERYBODY) {
                synth.add(new TLRPC.TL_privacyValueAllowAll());
            } else if (opt == OPT_CONTACTS) {
                synth.add(new TLRPC.TL_privacyValueAllowContacts());
            } else {
                synth.add(new TLRPC.TL_privacyValueDisallowAll());
            }
            TLRPC.TL_privacyValueAllowUsers au = new TLRPC.TL_privacyValueAllowUsers();
            addLongs(obj.get("au"), au.users);
            if (!au.users.isEmpty()) synth.add(au);
            TLRPC.TL_privacyValueAllowChatParticipants ac = new TLRPC.TL_privacyValueAllowChatParticipants();
            addLongs(obj.get("ac"), ac.chats);
            if (!ac.chats.isEmpty()) synth.add(ac);
            TLRPC.TL_privacyValueDisallowUsers du = new TLRPC.TL_privacyValueDisallowUsers();
            addLongs(obj.get("du"), du.users);
            if (!du.users.isEmpty()) synth.add(du);
            TLRPC.TL_privacyValueDisallowChatParticipants dc = new TLRPC.TL_privacyValueDisallowChatParticipants();
            addLongs(obj.get("dc"), dc.chats);
            if (!dc.chats.isEmpty()) synth.add(dc);
            if (Boolean.TRUE.equals(obj.get("ap"))) synth.add(new TLRPC.TL_privacyValueAllowPremium());
            if (Boolean.TRUE.equals(obj.get("ab"))) synth.add(new TLRPC.TL_privacyValueAllowBots());
            if (Boolean.TRUE.equals(obj.get("db"))) synth.add(new TLRPC.TL_privacyValueDisallowBots());
            return convertRules(account, synth, opt, 0);
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void addLongs(Object listObj, ArrayList<Long> target) {
        if (!(listObj instanceof List)) {
            return;
        }
        for (Object item : (List<?>) listObj) {
            if (item instanceof Number) {
                target.add(((Number) item).longValue());
            }
        }
    }

    private static void addUser(MessagesController mc, ArrayList<TLRPC.InputUser> list, long uid) {
        TLRPC.User user = mc.getUser(uid);
        if (user != null) {
            TLRPC.InputUser inputUser = mc.getInputUser(user);
            if (inputUser != null) {
                list.add(inputUser);
            }
        }
    }
}
