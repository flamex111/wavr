package com.music.bitchord.ui.screens

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.IosSwitch

// Ported from Laya (github.com/impin2rex/Laya, GPL-3.0): the Settings row and permission setup for the lock-screen player.

/** What the lock-screen player is allowed, as the setup dialog shows it. */
private data class LockScreenGrants(
    val overlay: Boolean,
    /** Always true before Android 14, where the manifest entry is the grant. */
    val fullScreen: Boolean,
    val battery: Boolean,
) {
    val all get() = overlay && fullScreen && battery

    companion object {
        fun of(context: Context) = LockScreenGrants(
            overlay = Settings.canDrawOverlays(context),
            fullScreen = Build.VERSION.SDK_INT < 34 ||
                context.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true,
            battery = context.getSystemService(PowerManager::class.java)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true,
        )
    }
}

@Composable
internal fun LockScreenPlayerRow() {
    val context = LocalContext.current
    val enabled by AppSettings.lockScreenPlayer.collectAsState()
    var setupOpen by remember { mutableStateOf(false) }
    // Read again on every return to the app, which is how a grant made in
    // system Settings shows up here.
    var grants by remember { mutableStateOf(LockScreenGrants.of(context)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) grants = LockScreenGrants.of(context)
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // On only with every permission granted: turning it on without them opens
    // the setup dialog instead, and one taken back later in system Settings
    // turns it off again.
    LaunchedEffect(enabled, grants) {
        if (enabled && !grants.all) AppSettings.setLockScreenPlayer(false)
    }
    SettingsRow(
        icon = Icons.Rounded.Lock,
        title = stringResource(R.string.lock_screen_player),
        subtitle = stringResource(
            if (grants.all) R.string.lock_screen_player_subtitle else R.string.lock_screen_player_needs_setup,
        ),
        trailing = {
            IosSwitch(
                checked = enabled && grants.all,
                onCheckedChange = { on ->
                    if (!on) AppSettings.setLockScreenPlayer(false)
                    else if (grants.all) AppSettings.setLockScreenPlayer(true)
                    else setupOpen = true
                },
            )
        },
        onClick = { setupOpen = true },
    )
    if (setupOpen) {
        AlertDialog(
            onDismissRequest = { setupOpen = false },
            title = { Text(stringResource(R.string.lock_screen_setup)) },
            text = { LockScreenSetup(grants) },
            confirmButton = { TextButton(onClick = { setupOpen = false }) { Text("OK") } },
        )
    }
}

@Composable
private fun LockScreenSetup(grants: LockScreenGrants) {
    val context = LocalContext.current
    fun open(action: String) {
        runCatching { context.startActivity(Intent(action, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { openAppDetails(context) }
    }
    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.lock_screen_setup_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        SetupRow(R.string.lock_screen_setup_overlay, R.string.lock_screen_setup_overlay_subtitle, granted = grants.overlay) {
            open(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        }
        if (Build.VERSION.SDK_INT >= 34) {
            SetupRow(R.string.lock_screen_setup_full_screen, R.string.lock_screen_setup_full_screen_subtitle, granted = grants.fullScreen) {
                open(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT)
            }
        }
        SetupRow(R.string.lock_screen_setup_battery, R.string.lock_screen_setup_battery_subtitle, granted = grants.battery) {
            open(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
        }
        // Nothing reports these back, so there is no tick to show.
        SetupRow(R.string.lock_screen_setup_manufacturer, R.string.lock_screen_setup_manufacturer_subtitle, granted = null) {
            openAppDetails(context)
        }
        val lyricsInteractive by AppSettings.lockScreenLyricsInteractive.collectAsState()
        OptionRow(R.string.lock_screen_lyrics_interactive, R.string.lock_screen_lyrics_interactive_subtitle, lyricsInteractive, AppSettings::setLockScreenLyricsInteractive)
        val progress by AppSettings.lockScreenProgress.collectAsState()
        OptionRow(R.string.lock_screen_progress, R.string.lock_screen_progress_subtitle, progress, AppSettings::setLockScreenProgress)
    }
}

@Composable
private fun OptionRow(title: Int, subtitle: Int, checked: Boolean, onChange: (Boolean) -> Unit) {
    SettingsRow(
        title = stringResource(title),
        subtitle = stringResource(subtitle),
        trailing = { IosSwitch(checked = checked, onCheckedChange = onChange) },
        onClick = { onChange(!checked) },
    )
}

/** [granted] null: a row with no state to read, only somewhere to go. */
@Composable
private fun SetupRow(title: Int, subtitle: Int, granted: Boolean?, onGrant: () -> Unit) {
    SettingsRow(
        title = stringResource(title),
        subtitle = stringResource(subtitle),
        trailing = {
            if (granted == true) {
                Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            } else {
                TextButton(onClick = onGrant) {
                    Text(stringResource(if (granted == null) R.string.lock_screen_setup_open else R.string.lock_screen_setup_grant))
                }
            }
        },
        onClick = if (granted == true) null else onGrant,
    )
}

private fun openAppDetails(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
