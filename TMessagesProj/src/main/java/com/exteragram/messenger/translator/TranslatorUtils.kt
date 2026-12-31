// Mogram: перевод описаний плагинов не переносили, кнопка перевода не показывается.
package com.exteragram.messenger.translator

object TranslatorUtils {
    interface TranslateCallback {
        fun onSuccess(translatedText: String?)
        fun onFailed()
    }

    @JvmStatic fun isRestrictedLanguage(language: String?) = true
    @JvmStatic fun getResolvedTargetLanguageCode() = "en"
    @JvmStatic fun translate(text: String, from: String?, to: String?, callback: TranslateCallback) = callback.onFailed()
}
