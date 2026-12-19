package com.music.bitchord.ui.screens

import android.app.Activity
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import com.music.bitchord.data.settings.AppSettings

/**
 * Lock-screen player permissions, asked only after onboarding is done and
 * only when the listener has turned the lock player on themselves
 * (opt-in, off by default). A new install's first open never sees the
 * background/battery system popup over the welcome pages.
 */
object LockScreenPrompt {

    private const val FILE = "lockscreen_prompt"

    fun maybeAsk(activity: Activity) {
        runCatching {
            if (!AppSettings.onboardingComplete.value) return
            if (!AppSettings.lockScreenPlayer.value || isTv(activity)) return
            val prefs = activity.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val pkg = Uri.parse("package:${activity.packageName}")
            val steps = listOf(
                Triple("overlay", Settings.canDrawOverlays(activity), Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
                Triple(
                    "battery",
                    activity.getSystemService(PowerManager::class.java)
                        ?.isIgnoringBatteryOptimizations(activity.packageName) == true,
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                ),
            )
            val next = steps.firstOrNull { (key, granted, action) ->
                !granted && action.isNotEmpty() && !prefs.getBoolean(key, false)
            } ?: return
            prefs.edit().putBoolean(next.first, true).apply()
            activity.startActivity(Intent(next.third, pkg))
        }
    }

    private fun isTv(context: Context): Boolean =
        context.getSystemService(UiModeManager::class.java)?.currentModeType ==
            Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}
