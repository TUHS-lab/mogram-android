// Mogram: точка входа для ссылок и файлов плагинов; плагины могут перехватывать handleIntent.
package com.exteragram.messenger.utils

import android.content.Intent

object IntentsController {
    @JvmStatic
    fun getInstance() = this

    fun handleIntent(intent: Intent?): Boolean = false
}
