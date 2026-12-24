package com.music.wavr.playback

import android.app.Application
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import androidx.core.content.ContextCompat
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.ui.lockscreen.LockScreenController

/*
 * Adapted from TeamBitChord/BitChord v1.12 lock screen player
 * (https://github.com/TeamBitChord/BitChord), GPL-3.0.
 * Modified for wavr: package and branding only, behaviour unchanged.
 */

/**
 * Feeds screen off/on to [LockScreenController], which decides whether the
 * lock screen player comes up. Lives in the Application, which is alive
 * whenever the playback service is.
 */
object LockScreenHost {
    private var installed = false

    fun install(app: Application) {
        if (installed) return
        installed = true
        ContextCompat.registerReceiver(
            app,
            object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (isTv(context)) return
                    val audio = context.getSystemService(AudioManager::class.java)
                    val playing = audio?.isMusicActive == true ||
                        AppSettings.lockScreenWhenPaused.value
                    when (intent.action) {
                        Intent.ACTION_SCREEN_OFF -> LockScreenController.onScreenOff(context, playing)
                        Intent.ACTION_SCREEN_ON -> LockScreenController.onScreenOn(context, playing)
                    }
                }
            },
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun isTv(context: Context): Boolean =
        context.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}
