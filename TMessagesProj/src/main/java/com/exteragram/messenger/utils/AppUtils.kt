// Mogram: нужная движку плагинов часть AppUtils из exteraGram (GPL-3).
package com.exteragram.messenger.utils

import org.telegram.messenger.FileLog

object AppUtils {
    @JvmStatic fun log(message: String?) = FileLog.d("[plugins] $message")
    @JvmStatic fun log(error: Throwable?) { if (error != null) FileLog.e(error) }
    @JvmStatic fun log(message: String?, error: Throwable?) { log(message); log(error) }
    @JvmStatic fun stackTraceToString(error: Throwable): String = android.util.Log.getStackTraceString(error)

    @JvmStatic fun compareVersions(operator: String, left: String?, right: String?): Boolean {
        val result = compare(left, right)
        return when (operator) {
            ">=" -> result >= 0
            "<=" -> result <= 0
            "==" -> result == 0
            ">" -> result > 0
            "<" -> result < 0
            else -> false
        }
    }

    private fun compare(first: String?, second: String?): Int {
        val a = first.orEmpty().split('.', '-')
        val b = second.orEmpty().split('.', '-')
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrNull(i)?.toIntOrNull() ?: 0
            val y = b.getOrNull(i)?.toIntOrNull() ?: 0
            if (x != y) return x.compareTo(y)
        }
        return 0
    }
}
