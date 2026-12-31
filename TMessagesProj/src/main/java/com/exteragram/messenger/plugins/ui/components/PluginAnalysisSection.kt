// Mogram: раздела с результатом анализа нет.
package com.exteragram.messenger.plugins.ui.components

import com.exteragram.messenger.plugins.analyzer.PluginAnalyzer
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.UItem

class PluginAnalysisSection(provider: Theme.ResourcesProvider?, onChanged: () -> Unit, openReport: () -> Unit) {
    val isVisible = false
    val isIncomplete = false
    val hasReport = false
    val maxSeverity = 0

    fun setDisabled() {}
    fun setRunning() {}
    fun setResult(result: PluginAnalyzer.Result) {}
    fun fill(items: ArrayList<UItem>) {}
    fun openReport(fragment: BaseFragment?, confirm: String?, acknowledge: (() -> Unit)?) {}
}
