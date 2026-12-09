package com.music.bitchord.ui.screens

import android.app.Activity
import android.app.NotificationManager
import android.app.UiModeManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import com.music.bitchord.data.settings.AppSettings

/**
 * Asks for the lock-screen player's three permissions without waiting for a tap in Settings.
 * One system page per resume, each asked once only, so it never nags. What stays denied shows
 * as "needs setup" on the Settings row.
 */
object LockScreenPrompt {
    private const val FILE = "lockscreen_prompt"

    fun maybeAsk(activity: Activity) {
        runCatching {
            if (!AppSettings.lockScreenPlayer.value || isTv(activity)) return
            val prefs = activity.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val pkg = Uri.parse("package:${activity.packageName}")
            val steps = listOf(
                Triple("overlay", Settings.canDrawOverlays(activity), Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
                Triple(
                    "fullscreen",
                    Build.VERSION.SDK_INT < 34 ||
                        activity.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true,
                    if (Build.VERSION.SDK_INT >= 34) Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT else "",
                ),
                Triple(
                    "battery",
                    activity.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(activity.packageName) == true,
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
        context.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}
