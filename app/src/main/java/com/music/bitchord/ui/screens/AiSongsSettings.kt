package com.music.bitchord.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.components.IosSwitch

// Ported from Laya (github.com/impin2rex/Laya, GPL-3.0). The list is AiSList (aisloplist.com, CC BY-NC 4.0).

@Composable
internal fun HideAiSongsRow() {
    val on by AppSettings.hideAiSongs.collectAsState()
    SettingsRow(
        icon = Icons.Rounded.Close,
        title = "Hide AI songs",
        subtitle = "Keeps songs from AI channels (AiSList) out of search, quick picks and radio, and marks the rest with an AI badge. Topic channels can't be caught",
        trailing = { IosSwitch(checked = on, onCheckedChange = AppSettings::setHideAiSongs) },
        onClick = { AppSettings.setHideAiSongs(!on) },
    )
}
