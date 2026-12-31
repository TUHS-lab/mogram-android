// Mogram: общий HTTP клиент для установки библиотек плагинов.
package com.exteragram.messenger.utils.network

import okhttp3.OkHttpClient

object ExteraHttpClient {
    val client: OkHttpClient by lazy { OkHttpClient() }
}
