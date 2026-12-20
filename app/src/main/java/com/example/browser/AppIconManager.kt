package com.example.browser

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.annotation.DrawableRes
import com.example.R
import com.example.data.prefs.BrowserIconEffect

object AppIconManager {

    private const val ALIAS_PACKAGE_PREFIX = "com.example"

    fun aliasClassNameFor(effect: BrowserIconEffect): String = when (effect) {
        BrowserIconEffect.NORMAL -> "$ALIAS_PACKAGE_PREFIX.AppIconNormal"
        BrowserIconEffect.FIRE -> "$ALIAS_PACKAGE_PREFIX.AppIconFire"
        BrowserIconEffect.RAIN -> "$ALIAS_PACKAGE_PREFIX.AppIconRain"
        BrowserIconEffect.SNOW -> "$ALIAS_PACKAGE_PREFIX.AppIconSnow"
        BrowserIconEffect.LIGHTNING -> "$ALIAS_PACKAGE_PREFIX.AppIconLightning"
        BrowserIconEffect.SPARKLE -> "$ALIAS_PACKAGE_PREFIX.AppIconSparkle"
    }

    @DrawableRes
    fun mipmapResFor(effect: BrowserIconEffect): Int = when (effect) {
        BrowserIconEffect.NORMAL -> R.mipmap.ic_launcher_round
        BrowserIconEffect.FIRE -> R.mipmap.ic_launcher_fire_round
        BrowserIconEffect.RAIN -> R.mipmap.ic_launcher_rain_round
        BrowserIconEffect.SNOW -> R.mipmap.ic_launcher_snow_round
        BrowserIconEffect.LIGHTNING -> R.mipmap.ic_launcher_lightning_round
        BrowserIconEffect.SPARKLE -> R.mipmap.ic_launcher_sparkle_round
    }

    fun applyLauncherAppIcon(context: Context, effect: BrowserIconEffect): Boolean {
        return runCatching {
            val pm = context.packageManager
            val packageName = context.packageName
            val targetClassName = aliasClassNameFor(effect)
            val targetComponent = ComponentName(packageName, targetClassName)

            val allEffects = BrowserIconEffect.entries
            val targetState = pm.getComponentEnabledSetting(targetComponent)
            val isTargetAlreadyActive = if (effect == BrowserIconEffect.NORMAL) {
                (targetState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED ||
                    targetState == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) &&
                    allEffects.filter { it != effect }.all { other ->
                        val s = pm.getComponentEnabledSetting(ComponentName(packageName, aliasClassNameFor(other)))
                        s == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                            s == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                    }
            } else {
                targetState == PackageManager.COMPONENT_ENABLED_STATE_ENABLED &&
                    allEffects.filter { it != effect }.all { other ->
                        pm.getComponentEnabledSetting(ComponentName(packageName, aliasClassNameFor(other))) ==
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    }
            }

            if (isTargetAlreadyActive) {
                return@runCatching true
            }

            // Always enable the new launcher alias BEFORE disabling previous ones
            pm.setComponentEnabledSetting(
                targetComponent,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )

            allEffects.forEach { other ->
                if (other != effect) {
                    pm.setComponentEnabledSetting(
                        ComponentName(packageName, aliasClassNameFor(other)),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
            true
        }.getOrDefault(false)
    }
}
