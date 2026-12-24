/*
 * Adapted from TeamBitChord/BitChord v1.12 lock screen player
 * (https://github.com/TeamBitChord/BitChord), GPL-3.0.
 * Modified for wavr: package and branding only, behaviour unchanged.
 */

package com.music.wavr.data.model

import com.music.wavr.data.sources.SourceTrackKeys

/** Device, remote-file and downloaded source tracks retain the device's like store. */
fun Song.usesDeviceLikes(): Boolean = localUri != null &&
    (videoId.startsWith("content://") || videoId.startsWith("file://") ||
        videoId.startsWith("webdav:") || videoId.startsWith("smb:") ||
        SourceTrackKeys.parse(videoId) != null)

/**
 * Which like store [this] song's heart reads and writes. An in-app YouTube
 * download keeps the account's rating while there is an account; signed out
 * there is none, so any song with a local copy falls back to the device's
 * own Liked playlist, as it always did.
 */
fun Song.usesDeviceLikes(signedIn: Boolean): Boolean =
    usesDeviceLikes() || (!signedIn && localUri != null)
