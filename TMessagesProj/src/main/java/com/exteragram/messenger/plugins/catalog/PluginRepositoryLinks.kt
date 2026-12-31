// Mogram: каталога репозиториев нет, ссылка открывает канал.
package com.exteragram.messenger.plugins.catalog

import org.telegram.messenger.MessagesController
import org.telegram.messenger.browser.Browser
import org.telegram.ui.ActionBar.BaseFragment

object PluginRepositoryLinks {
    fun open(fragment: BaseFragment, username: String) =
        MessagesController.getInstance(fragment.currentAccount).openByUserName(username, fragment, 1)

    fun openGit(fragment: BaseFragment, url: String) = Browser.openUrl(fragment.parentActivity, url)
}
