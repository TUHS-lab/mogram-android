// Mogram: настройки движка плагинов exteraGram (GPL-3, (c) exteraGram).
package com.exteragram.messenger

import android.content.Context
import android.content.SharedPreferences
import org.telegram.messenger.ApplicationLoader
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

val preferences: SharedPreferences =
    ApplicationLoader.applicationContext.getSharedPreferences("mogram_plugins", Context.MODE_PRIVATE)
val editor: SharedPreferences.Editor = preferences.edit()

private class BooleanPref(private val default: Boolean) : ReadWriteProperty<Any?, Boolean> {
    override fun getValue(thisRef: Any?, property: KProperty<*>) = preferences.getBoolean(property.name, default)
    override fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) =
        preferences.edit().putBoolean(property.name, value).apply()
}

private class StringSetPref : ReadWriteProperty<Any?, Set<String>> {
    override fun getValue(thisRef: Any?, property: KProperty<*>): Set<String> =
        preferences.getStringSet(property.name, emptySet()) ?: emptySet()
    override fun setValue(thisRef: Any?, property: KProperty<*>, value: Set<String>) =
        preferences.edit().putStringSet(property.name, value).apply()
}

var pluginsEngine by BooleanPref(false)
var pluginsDevMode by BooleanPref(false)
var pluginsSafeMode by BooleanPref(false)
var pluginsCompactView by BooleanPref(false)
var pluginsDisableArtOpts by BooleanPref(false)
var pluginsUnknownSources by BooleanPref(false)
var pinnedPlugins by StringSetPref()

fun getSectionRadiusDp(): Int = 16

fun getAvatarCorners(size: Float): Int = org.telegram.messenger.AndroidUtilities.dp(size / 2f)

object ExteraConfig {
    @JvmStatic fun getPreferences(): SharedPreferences = preferences
    @JvmStatic fun getPluginsDevMode() = pluginsDevMode
    @JvmStatic fun getPluginsSafeMode() = pluginsSafeMode
    @JvmStatic fun getPluginsEngine() = pluginsEngine
}
