// Mogram: запуск движка плагинов вместе с приложением и отметка о падении для безопасного режима.
package com.exteragram.messenger.plugins;

import android.util.Log;

import com.exteragram.messenger.ExteraConfig;

import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;

public final class PluginsStartup {
    private static boolean started;

    private PluginsStartup() {}

    public static void start() {
        if (started) return;
        started = true;
        try {
            PluginsController.applyArtOpts();
            watchCrashes();
            PluginsController.getInstance().init(ExteraConfig.getPluginsSafeMode(), () -> {
                PluginsController.getInstance().executeOnAppEvent(PluginsConstants.APP_START);
                if (!ApplicationLoader.mainInterfacePaused) {
                    PluginsController.getInstance().executeOnAppEvent(PluginsConstants.APP_RESUME);
                }
            });
        } catch (Throwable t) {
            FileLog.e(t);
        }
    }

    // Если в стеке падения есть идентификатор плагина, при следующем запуске он будет выключен.
    private static void watchCrashes() {
        final Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
            try {
                if (ExteraConfig.getPluginsEngine()) {
                    String trace = Log.getStackTraceString(error);
                    android.content.SharedPreferences.Editor editor = PluginsController.getInstance().getPreferences().edit();
                    editor.putBoolean("had_crash", true);
                    for (String id : PluginsController.getInstance().getPlugins().keySet()) {
                        if (trace.contains(id)) {
                            editor.putString("crashed_plugin_id", id);
                        }
                    }
                    editor.commit();
                }
            } catch (Throwable ignore) {
            }
            if (previous != null) {
                previous.uncaughtException(thread, error);
            }
        });
    }
}
