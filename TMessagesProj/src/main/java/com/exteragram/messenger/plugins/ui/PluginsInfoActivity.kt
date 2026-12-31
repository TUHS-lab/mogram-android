/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.plugins.ui

import android.text.Html
import android.text.Spannable
import android.text.SpannableString
import android.view.View
import androidx.core.content.edit
import com.exteragram.messenger.plugins.PluginsController
import com.exteragram.messenger.plugins.PythonPluginsEngine
import com.exteragram.messenger.plugins.ui.components.UnknownSourcesBottomSheet
import com.exteragram.messenger.pluginsCompactView
import com.exteragram.messenger.pluginsDevMode
import com.exteragram.messenger.pluginsDisableArtOpts
import com.exteragram.messenger.pluginsEngine
import com.exteragram.messenger.pluginsSafeMode
import com.exteragram.messenger.pluginsUnknownSources
import com.exteragram.messenger.preferences.BasePreferencesActivity
import com.exteragram.messenger.preferences.utils.SettingsRegistry
import com.exteragram.messenger.utils.text.LocaleUtils
import org.telegram.messenger.LocaleController
import org.telegram.messenger.LocaleController.getString
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.Cells.TextCheckCell
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.UItem
import org.telegram.ui.Components.UniversalAdapter

class PluginsInfoActivity : BasePreferencesActivity(),
    NotificationCenter.NotificationCenterDelegate {
    enum class PreferenceItem {
        DEVELOPER_MODE,
        COMPACT_VIEW,
        SAFE_MODE,
        DOCUMENTATION,
        PLUGINS_DISABLE_ART_OPTS,
        SDK_HEADER,
        UNKNOWN_SOURCES;

        fun getId(): Int = ordinal + 1
    }

    override fun didReceivedNotification(id: Int, account: Int, vararg args: Any?) {}

    override fun getTitle(): String = getString(R.string.PluginsEngine)

    override fun fillItems(items: ArrayList<UItem>, adapter: UniversalAdapter) {
        items.add(UItem.asHeader(getString(R.string.Settings)))
        items.add(
            UItem.asCheck(
                PreferenceItem.DEVELOPER_MODE.getId(),
                getString(R.string.PluginsDevMode),
                R.drawable.msg_settings
            )
                .setChecked(pluginsDevMode)
                .setEnabled(pluginsEngine && !pluginsSafeMode)
                .setSearchable(this)
                .setLinkAlias("pluginsDeveloperMode", this),
        )
        items.add(
            UItem.asCheck(
                PreferenceItem.COMPACT_VIEW.getId(),
                getString(R.string.PluginsCompactView),
                R.drawable.msg_topics
            )
                .setChecked(pluginsCompactView)
                .setEnabled(pluginsEngine)
                .setSearchable(this)
                .setLinkAlias("pluginsCompactView", this),
        )
        items.add(
            UItem.asCheck(
                PreferenceItem.PLUGINS_DISABLE_ART_OPTS.getId(),
                getString(R.string.PluginsDisableArt),
                R.drawable.msg_link2
            )
                .setChecked(pluginsDisableArtOpts)
                .setEnabled(pluginsEngine)
                .setSearchable(this)
                .setValue(getString(R.string.PluginsDisableArtInfo))
                .setMultiline(true)
                .setLinkAlias("pluginsDisableArtOpts", this),
        )
        items.add(
            UItem.asCheck(
                PreferenceItem.UNKNOWN_SOURCES.getId(),
                getString(R.string.PluginsUnknownSources),
                R.drawable.msg_download
            )
                .setChecked(pluginsUnknownSources)
                .setEnabled(pluginsEngine)
                .setSearchable(this)
                .setValue(getString(R.string.PluginsUnknownSourcesInfo2))
                .setMultiline(true)
                .setLinkAlias("pluginsUnknownSources", this),
        )
        items.add(
            UItem.asCheck(
                PreferenceItem.SAFE_MODE.getId(),
                getString(R.string.PluginsSafeMode),
                R.drawable.msg_secret
            )
                .setChecked(pluginsSafeMode)
                .setSearchable(this)
                .setLinkAlias("pluginsSafeMode", this),
        )
        items.add(UItem.asShadow(getString(R.string.PluginsSafeModeInfo2)))

        items.add(UItem.asShadow(null))

        items.add(UItem.asHeader(getString(R.string.Links)))
        items.add(
            UItem.asButton(
                PreferenceItem.DOCUMENTATION.getId(),
                R.drawable.menu_intro,
                getString(R.string.PluginsDocumentation)
            )
                .setSearchable(this)
                .setLinkAlias("pluginsDocumentation", this),
        )
        val htmlParsed: Spannable = SpannableString(
            Html.fromHtml(
                getString(R.string.PluginsPoweredBy),
                Html.FROM_HTML_MODE_LEGACY
            )
        )
        items.add(UItem.asShadow(LocaleUtils.formatWithHtmlURLs(htmlParsed)))
    }

    override fun onClick(item: UItem, view: View, position: Int, x: Float, y: Float) {
        if (!item.enabled || item.id <= 0 || item.id > PreferenceItem.entries.size) return
        val clickedItem = PreferenceItem.entries[item.id - 1]

        if (view is TextCheckCell && (pluginsEngine || clickedItem == PreferenceItem.SAFE_MODE )) {
            when (clickedItem) {
                PreferenceItem.DEVELOPER_MODE -> toggleBooleanSettingAndRefresh(item) { value ->
                    pluginsDevMode = value
                    PluginsController.getInstance().checkDevServers()
                    BulletinFactory.of(this@PluginsInfoActivity)
                        .createSimpleBulletin(
                            if (pluginsDevMode) R.raw.contact_check else R.raw.error,
                            getString(if (pluginsDevMode) R.string.PluginsDevServerLaunched else R.string.PluginsDevServerStopped),
                        )
                        .show()
                }

                PreferenceItem.COMPACT_VIEW -> toggleBooleanSettingAndRefresh(item) { value ->
                    pluginsCompactView = value
                    NotificationCenter.getGlobalInstance()
                        .postNotificationName(NotificationCenter.reloadInterface)
                }

                PreferenceItem.UNKNOWN_SOURCES -> {
                    if (pluginsUnknownSources) {
                        toggleBooleanSettingAndRefresh(item) { pluginsUnknownSources = it }
                    } else {
                        UnknownSourcesBottomSheet(this) {
                            toggleBooleanSettingAndRefresh(item) { pluginsUnknownSources = it }
                        }.show()
                    }
                }

                PreferenceItem.SAFE_MODE -> {
                    val prefs = PluginsController.getInstance().preferences
                    toggleBooleanSettingAndRefresh(item) { value ->
                        pluginsSafeMode = value
                        prefs.edit {
                            if (value) {
                                putString("crashed_plugin_id", "manual!")
                            } else {
                                remove("crashed_plugin_id")
                            }
                        }
                        PluginsController.getInstance().restart(value)
                    }
                }

                PreferenceItem.PLUGINS_DISABLE_ART_OPTS -> toggleBooleanSettingAndRefresh(item) { value ->
                    pluginsDisableArtOpts = value
                    PluginsController.applyArtOpts()
                    showRestartBulletin()
                }

                else -> Unit
            }
        } else if (clickedItem == PreferenceItem.DOCUMENTATION) {
            Browser.openUrl(parentActivity, "https://plugins.exteragram.app/")
        }
    }
}
