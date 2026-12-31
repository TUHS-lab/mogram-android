// Mogram: перевод настроек плагина не переносили, тексты показываются как есть.
package com.exteragram.messenger.plugins.ui

class PluginSettingsTranslation private constructor() {
    fun interface Listener {
        fun onTranslationChanged(failed: Boolean)
    }

    val enabled = false
    val isLoading = false
    val isTranslatable = false

    fun addListener(listener: Listener) {}
    fun removeListener(listener: Listener) {}
    fun resetFailed() {}
    fun setEnabled(enabled: Boolean) {}
    fun text(original: String?): String? = original
    fun check(texts: Collection<String>) {}

    companion object {
        private val none = PluginSettingsTranslation()
        @JvmStatic fun of(pluginId: String?) = none
    }
}
