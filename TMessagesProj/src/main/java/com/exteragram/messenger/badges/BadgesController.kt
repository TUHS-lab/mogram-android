// Mogram: доверенных каналов нет, любой плагин считается сторонним.
package com.exteragram.messenger.badges

object BadgesController {
    @JvmStatic fun isTrusted(channelId: Long) = false
    @JvmStatic fun isExtera(channelId: Long) = false
}
