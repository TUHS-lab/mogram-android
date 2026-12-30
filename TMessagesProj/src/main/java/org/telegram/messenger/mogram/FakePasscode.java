// This file is part of Mogram, https://github.com/TUHS-lab/mogram-android
// SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.TextUtils;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.SharedConfig;
import org.telegram.messenger.UserConfig;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Decoy/fake lock-screen passcodes with salted SHA-256 hashes and silent protective actions
 * (clear cache, clear proxies, logout selected accounts). Matches Desktop mogram_fake_passcode.cpp.
 */
public final class FakePasscode {
    private static final String PREF_NAME = "mogram_fp";
    private static final String KEY_ENTRIES = "entries";
    public static final int MAX_ENTRIES = 8;

    public static final class Entry {
        public String id = "";
        public String name = "";
        public String saltBase64 = "";
        public String hashBase64 = "";
        public boolean unlocks = true;
        public boolean clearCache = false;
        public boolean clearProxies = false;
        public final List<Integer> logoutAccounts = new ArrayList<>();
    }

    private FakePasscode() {
    }

    private static SharedPreferences prefs() {
        return ApplicationLoader.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
    }

    public static synchronized List<Entry> list() {
        List<Entry> out = new ArrayList<>();
        String raw = prefs().getString(KEY_ENTRIES, "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                Entry e = new Entry();
                e.id = o.optString("id", "");
                e.name = o.optString("name", "");
                e.saltBase64 = o.optString("salt", "");
                e.hashBase64 = o.optString("hash", "");
                e.unlocks = o.optBoolean("unlocks", true);
                e.clearCache = o.optBoolean("clearCache", false);
                e.clearProxies = o.optBoolean("clearProxies", false);
                JSONArray accs = o.optJSONArray("logout");
                if (accs != null) {
                    for (int j = 0; j < accs.length(); j++) {
                        e.logoutAccounts.add(accs.optInt(j));
                    }
                }
                out.add(e);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private static synchronized void saveAll(List<Entry> entries) {
        JSONArray arr = new JSONArray();
        for (Entry e : entries) {
            try {
                JSONObject o = new JSONObject();
                o.put("id", e.id);
                o.put("name", e.name);
                o.put("salt", e.saltBase64);
                o.put("hash", e.hashBase64);
                o.put("unlocks", e.unlocks);
                o.put("clearCache", e.clearCache);
                o.put("clearProxies", e.clearProxies);
                JSONArray accs = new JSONArray();
                for (int acc : e.logoutAccounts) {
                    accs.put(acc);
                }
                o.put("logout", accs);
                arr.put(o);
            } catch (Throwable ignored) {
            }
        }
        prefs().edit().putString(KEY_ENTRIES, arr.toString()).apply();
    }

    public static boolean add(String name, String passcode, boolean unlocks, boolean clearCache, boolean clearProxies, List<Integer> logoutAccounts) {
        if (TextUtils.isEmpty(passcode) || SharedConfig.checkPasscode(passcode)) {
            return false;
        }
        List<Entry> current = list();
        if (current.size() >= MAX_ENTRIES) {
            return false;
        }
        for (Entry existing : current) {
            if (matchesHash(passcode, existing)) {
                return false;
            }
        }
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        Entry e = new Entry();
        e.id = UUID.randomUUID().toString();
        e.name = TextUtils.isEmpty(name) ? ("Decoy " + (current.size() + 1)) : name.trim();
        e.saltBase64 = Base64.encodeToString(salt, Base64.NO_WRAP);
        e.hashBase64 = hash(salt, passcode);
        e.unlocks = unlocks;
        e.clearCache = clearCache;
        e.clearProxies = clearProxies;
        if (logoutAccounts != null) {
            e.logoutAccounts.addAll(logoutAccounts);
        }
        current.add(e);
        saveAll(current);
        return true;
    }

    public static void update(Entry updated) {
        List<Entry> current = list();
        for (int i = 0; i < current.size(); i++) {
            if (current.get(i).id.equals(updated.id)) {
                current.set(i, updated);
                break;
            }
        }
        saveAll(current);
    }

    public static void remove(String id) {
        List<Entry> current = list();
        current.removeIf(e -> e.id.equals(id));
        saveAll(current);
    }

    /**
     * Checks if candidate matches a fake passcode. Executes configured actions immediately.
     * Returns matched Entry, or null if not a fake passcode.
     */
    public static Entry checkAndExecute(String candidate) {
        if (TextUtils.isEmpty(candidate)) {
            return null;
        }
        for (Entry e : list()) {
            if (matchesHash(candidate, e)) {
                executeActions(e);
                return e;
            }
        }
        return null;
    }

    public static void executeActions(Entry e) {
        if (e == null) {
            return;
        }
        if (e.clearCache) {
            new Thread(() -> {
                try {
                    int[] dirs = {
                        FileLoader.MEDIA_DIR_CACHE,
                        FileLoader.MEDIA_DIR_IMAGE,
                        FileLoader.MEDIA_DIR_VIDEO,
                        FileLoader.MEDIA_DIR_AUDIO,
                        FileLoader.MEDIA_DIR_DOCUMENT
                    };
                    for (int t : dirs) {
                        File d = FileLoader.getDirectory(t);
                        deleteChildren(d);
                    }
                } catch (Throwable ignored) {
                }
            }).start();
        }
        if (e.clearProxies) {
            AndroidUtilities.runOnUIThread(() -> {
                try {
                    if (SharedConfig.currentProxy != null) {
                        SharedConfig.deleteProxy(SharedConfig.currentProxy);
                    }
                    for (SharedConfig.ProxyInfo p : new ArrayList<>(SharedConfig.proxyList)) {
                        SharedConfig.deleteProxy(p);
                    }
                } catch (Throwable ignored) {
                }
            });
        }
        if (!e.logoutAccounts.isEmpty()) {
            AndroidUtilities.runOnUIThread(() -> {
                for (int acc : e.logoutAccounts) {
                    if (acc >= 0 && acc < UserConfig.MAX_ACCOUNT_COUNT && UserConfig.getInstance(acc).isClientActivated()) {
                        try {
                            MessagesController.getInstance(acc).performLogout(1);
                        } catch (Throwable ex) {
                            FileLog.e(ex);
                        }
                    }
                }
            });
        }
    }

    private static void deleteChildren(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (f.isDirectory()) {
                deleteChildren(f);
            }
            f.delete();
        }
    }

    private static boolean matchesHash(String passcode, Entry e) {
        try {
            byte[] salt = Base64.decode(e.saltBase64, Base64.NO_WRAP);
            return MessageDigest.isEqual(
                hash(salt, passcode).getBytes(StandardCharsets.US_ASCII),
                e.hashBase64.getBytes(StandardCharsets.US_ASCII)
            );
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String hash(byte[] salt, String passcode) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(salt);
            md.update(passcode.getBytes(StandardCharsets.UTF_8));
            byte[] digest = md.digest();
            for (int i = 0; i < 1000; i++) {
                md.reset();
                md.update(digest);
                digest = md.digest();
            }
            return Base64.encodeToString(digest, Base64.NO_WRAP);
        } catch (Throwable e) {
            return "";
        }
    }
}