package com.kmail.thekami.data.prefs

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED
import android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED
import android.content.pm.PackageManager.DONT_KILL_APP
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.kmail.thekami.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class AppIcon(
    val alias: String,
    @DrawableRes val artwork: Int,
    @StringRes val title: Int,
) {
    Green("LauncherGreen", R.mipmap.kmail_icon_green, R.string.app_icon_green),
    Yellow("LauncherYellow", R.mipmap.kmail_icon_yellow, R.string.app_icon_yellow),
    Midnight("LauncherMidnight", R.mipmap.kmail_icon_midnight, R.string.app_icon_midnight),
    Sky("LauncherSky", R.mipmap.kmail_icon_sky, R.string.app_icon_sky),
    Stars("LauncherStars", R.mipmap.kmail_icon_stars, R.string.app_icon_stars),
    Tree("LauncherTree", R.mipmap.kmail_icon_tree, R.string.app_icon_tree),
    Miniq("LauncherMiniq", R.mipmap.kmail_icon_miniq, R.string.app_icon_miniq),
}

/** The launcher component state is persistent; don't keep a second preference that can drift. */
internal class AppIconPicker private constructor(context: Context) {
    private val pm = context.packageManager
    private val packageName = context.packageName
    private val _selected = MutableStateFlow(readSelection())
    val selected = _selected.asStateFlow()

    @Synchronized
    fun select(icon: AppIcon): Boolean {
        val order = listOf(icon) + AppIcon.entries.filterNot { it == icon }
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                // Apply atomically where supported, so the launcher never sees both entries.
                pm.setComponentEnabledSettings(order.map {
                    PackageManager.ComponentEnabledSetting(component(it), stateFor(it, icon), DONT_KILL_APP)
                })
            } else {
                // If interrupted, leave at least one launcher entry enabled.
                order.forEach {
                    pm.setComponentEnabledSetting(component(it), stateFor(it, icon), DONT_KILL_APP)
                }
            }
            _selected.value = icon
            true
        } catch (_: SecurityException) {
            _selected.value = readSelection()
            false
        } catch (_: IllegalArgumentException) {
            _selected.value = readSelection()
            false
        }
    }

    private fun stateFor(icon: AppIcon, selected: AppIcon): Int =
        if (icon == selected) COMPONENT_ENABLED_STATE_ENABLED else COMPONENT_ENABLED_STATE_DISABLED

    private fun component(icon: AppIcon) = ComponentName(packageName, "com.kmail.thekami.${icon.alias}")

    private fun readSelection(): AppIcon = AppIcon.entries.firstOrNull {
        pm.getComponentEnabledSetting(component(it)) == COMPONENT_ENABLED_STATE_ENABLED
    } ?: AppIcon.Green // The only alias enabled by default in the manifest.

    companion object {
        @Volatile private var instance: AppIconPicker? = null

        fun get(context: Context): AppIconPicker = instance ?: synchronized(this) {
            instance ?: AppIconPicker(context.applicationContext).also { instance = it }
        }
    }
}
