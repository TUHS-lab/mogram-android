// This file is part of Mogram. SPDX-License-Identifier: GPL-3.0-or-later
package org.telegram.messenger.mogram;

import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.DispatchQueue;
import java.util.Locale;
import java.util.function.Consumer;

public final class MogPlugins {
    public interface Engine {
        String call(String source, String command, String arg, String locale, String settings);
    }
    public static Engine engine;
    private static class Worker {
        static final DispatchQueue queue = new DispatchQueue("MogPython");
    }

    private static SharedPreferences prefs(int account) {
        long user = org.telegram.messenger.UserConfig.getInstance(account).getClientUserId();
        return ApplicationLoader.applicationContext.getSharedPreferences("mog_plugins_" + user, 0);
    }

    public static JSONArray all(int account) {
        try {
            return new JSONArray(prefs(account).getString("installed", "[]"));
        } catch (Exception invalid) {
            return new JSONArray();
        }
    }

    public static void save(int account, JSONArray plugins) {
        prefs(account).edit().putString("installed", plugins.toString()).apply();
    }

    public static void inspect(String source, Consumer<JSONObject> callback) {
        Worker.queue.postRunnable(() -> {
            try {
                JSONObject info = new JSONObject(engine.call(source, "", "", "", "{}"));
                info.put("source", source);
                AndroidUtilities.runOnUIThread(() -> callback.accept(info));
            } catch (Exception bad) {
                AndroidUtilities.runOnUIThread(() -> callback.accept(null));
            }
        });
    }

    public static void run(int account, String cmd, String args, java.util.function.BiConsumer<String, String> callback) {
        if (engine == null) {
            callback.accept(null, "MogPluginNoRuntime");
            return;
        }
        JSONArray plugins = all(account);
        for (int i = 0; i < plugins.length(); i++) {
            JSONObject plugin = plugins.optJSONObject(i);
            JSONArray names = plugin.optJSONArray("commands");
            if (names == null) continue;
            for (int k = 0; k < names.length(); k++) {
                if (!cmd.equals(names.optString(k))) continue;
                if (!plugin.optBoolean("enabled")) {
                    callback.accept(null, "MogPluginOff");
                    return;
                }
                SharedPreferences store = prefs(account);
                String key = "data:" + plugin.optString("id");
                Worker.queue.postRunnable(() -> {
                    try {
                        JSONObject output = new JSONObject(engine.call(plugin.getString("source"), cmd, args,
                                Locale.getDefault().getLanguage(), store.getString(key, "{}")));
                        String result = output.getString("result");
                        store.edit().putString(key, output.getString("settings")).apply();
                        AndroidUtilities.runOnUIThread(() -> callback.accept(result, result.isEmpty() ? "MogPluginEmpty" : null));
                    } catch (Exception failure) {
                        AndroidUtilities.runOnUIThread(() -> callback.accept(null, "MogPluginFailed"));
                    }
                });
                return;
            }
        }
        callback.accept(null, "MogPluginMissing");
    }
}
