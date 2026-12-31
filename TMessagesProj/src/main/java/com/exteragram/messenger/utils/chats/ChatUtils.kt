// Mogram: путь к файлу сообщения для установки плагина.
package com.exteragram.messenger.utils.chats

import java.io.File
import org.telegram.messenger.FileLoader
import org.telegram.messenger.MessageObject

class ChatUtils private constructor() {
    fun getPathToMessage(message: MessageObject?): String? {
        if (message?.messageOwner == null) return null
        val attached = message.messageOwner.attachPath
        if (!attached.isNullOrEmpty() && File(attached).exists()) return attached
        val loader = FileLoader.getInstance(message.currentAccount)
        val file = loader.getPathToMessage(message.messageOwner)
        if (file != null && file.exists()) return file.path
        val document = loader.getPathToAttach(message.document, true)
        return if (document != null && document.exists()) document.path else null
    }

    companion object {
        private val shared = ChatUtils()
        @JvmStatic fun getInstance() = shared
    }
}
