package com.sumon.calendar

import android.app.LocaleManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.LocaleList
import com.sumon.calendar.data.settings.AppSettings
import com.sumon.calendar.data.settings.LauncherName

/**
 * Applies the launcher name and icon: the manifest declares one
 * activity-alias per combination (name × plain icon) and exactly one of them
 * stays enabled.
 */
object LauncherAppearance {

    private const val PACKAGE_PREFIX = "com.sumon.calendar.Launcher"

    fun aliasName(name: LauncherName, plain: Boolean): String =
        PACKAGE_PREFIX + name.name + if (plain) "Plain" else ""

    /** Makes the aliases match the stored choice; safe to call on every start. */
    fun apply(context: Context) {
        val settings = AppSettings(context)
        apply(context, settings.launcherName, settings.plainLauncherIcon)
    }

    fun apply(context: Context, name: LauncherName, plain: Boolean) {
        val manager = context.packageManager
        val wanted = aliasName(name, plain)
        LauncherName.entries.forEach { candidate ->
            listOf(false, true).forEach { isPlain ->
                val alias = aliasName(candidate, isPlain)
                val state = if (alias == wanted) {
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                } else {
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                // PackageManager broadcasts every real change to the launchers, so leave
                // the aliases that already have the wanted state alone.
                val current = runCatching { manager.getComponentEnabledSetting(ComponentName(context, alias)) }
                    .getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                val alreadyRight = if (alias == wanted) {
                    current != PackageManager.COMPONENT_ENABLED_STATE_DISABLED &&
                        current != PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                } else {
                    current == PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                }
                if (alreadyRight) return@forEach
                runCatching {
                    manager.setComponentEnabledSetting(
                        ComponentName(context, alias),
                        state,
                        // Never kill the app here: the caller may be in the middle of a flow.
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
        }
    }
}

/** Per-app language (Android 13+). Older systems follow the device language. */
object AppLanguage {

    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** BCP-47 tags the app offers besides the system language. */
    val offeredTags: List<String> = listOf("en")

    /** Applies the stored language; null follows the system. */
    fun apply(context: Context, tag: String?) {
        if (!isSupported) return
        val manager = context.getSystemService(LocaleManager::class.java) ?: return
        runCatching {
            manager.applicationLocales = if (tag.isNullOrBlank()) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(tag)
            }
        }
    }

    /** The tag currently in effect, or null when the app follows the system. */
    fun current(context: Context): String? {
        if (!isSupported) return null
        val manager = context.getSystemService(LocaleManager::class.java) ?: return null
        return runCatching { manager.applicationLocales.toLanguageTags().takeIf { it.isNotBlank() } }.getOrNull()
    }
}
