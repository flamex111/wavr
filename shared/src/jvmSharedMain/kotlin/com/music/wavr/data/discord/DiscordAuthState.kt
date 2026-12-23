package com.music.wavr.data.discord

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether Discord has refused the stored token outright.
 *
 * A rejected token is not a dropped socket: the gateway answers the identify
 * with close code 4004 and will do so for every attempt until a different token
 * is pasted. That used to be invisible — no card, a reconnect every second, and
 * nothing on screen — so it is recorded here, where the Discord screen can say
 * it and offer the token field again. Cleared when the token changes.
 */
object DiscordAuthState {
    private val _rejected = MutableStateFlow(false)

    /** True once the gateway has answered 4004 for the stored token. */
    val rejected: StateFlow<Boolean> = _rejected.asStateFlow()

    fun markRejected() {
        _rejected.value = true
    }

    fun clear() {
        _rejected.value = false
    }
}
