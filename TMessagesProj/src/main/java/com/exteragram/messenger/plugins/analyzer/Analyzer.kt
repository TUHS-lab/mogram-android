// Mogram: статический анализатор exteraGram не переносили (он скачивает чужой нативный код).
package com.exteragram.messenger.plugins.analyzer

import java.io.File

object PluginAnalyzer {
    class Request(val filePath: String, val name: String, val previousPath: String?, val useCache: Boolean)
    class Result(val snapshot: File?, val sha256: String?)
    interface Task { fun cancel() }

    fun analyze(request: Request, done: (Result) -> Unit): Task {
        done(Result(null, null))
        return object : Task { override fun cancel() {} }
    }

    fun installCopy(snapshot: File?, path: String, sha256: String): File? = File(path)
}

object AnalyzerReport { const val SEVERITY_CRITICAL = 3 }
