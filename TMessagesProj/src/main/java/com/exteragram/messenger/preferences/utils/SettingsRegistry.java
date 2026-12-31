// Mogram: у настроек плагинов нет общего поиска, поэтому здесь только то, что зовёт движок.
package com.exteragram.messenger.preferences.utils;

import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.Components.UItem;

public final class SettingsRegistry {
    public static final String SHRUG_MAN = "¯\\_(ツ)_/¯";
    public static final String deeplinkPrefix = "mogSettings";
    public static final String deeplinkPluginIdQueryKey = "p";
    public static final String deeplinkSettingQueryKey = "s";

    private static final SettingsRegistry INSTANCE = new SettingsRegistry();

    public static SettingsRegistry getInstance() {
        return INSTANCE;
    }

    public static void markAsNewFeature(Object item) {
    }

    public void onSettingNotFound(BaseFragment fragment) {
    }

    public String getFirstSettingLink(Class<?> screen, UItem item) {
        return null;
    }
}
