package com.music.bitchord.playback

import android.app.Application
import android.app.KeyguardManager
import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import androidx.core.content.ContextCompat
import com.music.bitchord.LockScreenActivity
import com.music.bitchord.data.settings.AppSettings

/**
 * Puts the lock-screen player up as the screen comes on over a locked keyguard
 * with music playing. On screen-on rather than screen-off, so a phone put down
 * and never woken has nothing started for it. Ported from Laya (GPL-3.0); it
 * lives in the Application, which is alive whenever the playback service is.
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
                    if (!AppSettings.lockScreenPlayer.value || isTv(context) || !android.provider.Settings.canDrawOverlays(context)) return
                    val audio = context.getSystemService(AudioManager::class.java)
                    if (audio?.isMusicActive != true) return
                    val locked = context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
                    if (locked) LockScreenActivity.show(context)
                }
            },
            IntentFilter(Intent.ACTION_SCREEN_ON),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun isTv(context: Context): Boolean =
        context.getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
}
