package com.music.bitchord.playback

import androidx.media3.common.Player
import com.music.bitchord.data.listentogether.ListenTogether
import com.music.bitchord.data.listentogether.PartyTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Wavr Connect: play on Windows, control from phone (Spotify Connect style).
 *
 * Reuses the Listen Together relay: desktop hosts a private two-seat party and
 * shows a code; phone joins with that code, hands over queue + position, and
 * pauses itself once desktop acks it is audibly playing. After that the phone
 * is a remote: play/pause/next/previous/seek/volume go over the same socket.
 * [ListenTogether.connectMode] keeps PartySync from also playing on the phone.
 */
object WavrConnect {
    data class State(
        val connected: Boolean = false,
        val connecting: Boolean = false,
        val deviceName: String? = null,
        val status: String = "Not connected",
        val title: String? = null,
        val artist: String? = null,
        val isPlaying: Boolean = false,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var playerProvider: (() -> Player?)? = null
    private var observeJob: Job? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun registerPlayer(provider: () -> Player?) { playerProvider = provider }

    fun connect(code: String) {
        if (_state.value.connecting || _state.value.connected) return
        _state.value = State(connecting = true, status = "Connecting…")
        scope.launch {
            ListenTogether.setConnectMode(true)
            val joined = ListenTogether.joinParty(code)
            if (joined.isFailure) {
                ListenTogether.setConnectMode(false)
                _state.value = State(status = joined.exceptionOrNull()?.message ?: "Couldn't connect. Check the code.")
                return@launch
            }
            // Wait for the socket + desktop member.
            val live = withTimeoutOrNull(15_000) {
                ListenTogether.state.first { it.inParty && it.members.any { m -> m.connected && m.memberId != it.you?.memberId } }
            }
            if (live == null) {
                _state.value = State(status = "Desktop not seen. Is Wavr open on Windows with Connect listening?")
                disconnect()
                return@launch
            }
            val desktop = live.members.first { it.connected && it.memberId != live.you?.memberId }
            _state.value = State(connecting = true, deviceName = desktop.displayName, status = "Handing over playback…")
            observe()
            handOver()
        }
    }

    private suspend fun handOver() {
        val exo = playerProvider?.invoke()
        val current = exo?.currentMediaItem?.toSong()
        if (exo == null || current == null || current.videoId.startsWith("content://") || current.videoId.startsWith("file://")) {
            _state.value = _state.value.copy(connecting = false, connected = true, status = "Connected. Play a song here, then tap Transfer.")
            return
        }
        val items = (0 until exo.mediaItemCount).map { exo.getMediaItemAt(it).toSong() }
            .filterNot { it.videoId.startsWith("content://") || it.videoId.startsWith("file://") }
        val index = items.indexOfFirst { it.videoId == current.videoId }.coerceAtLeast(0)
        val queue = items.drop(index).take(50).map { it.toPartyTrack(0L) }
        val position = exo.currentPosition.coerceAtLeast(0L)
        ListenTogether.setQueue(queue, 0)
        ListenTogether.setTrack(queue.first(), position, isPlaying = true)
        ListenTogether.play(position)
        val ack = withTimeoutOrNull(30_000) {
            ListenTogether.relay.first { it.name == "handoff.ack" || it.name == "handoff.error" }
        }
        when (ack?.name) {
            "handoff.ack" -> {
                exo.pause()
                _state.value = _state.value.copy(
                    connecting = false, connected = true,
                    status = "Playing on ${_state.value.deviceName ?: "Windows"}",
                    title = current.title, artist = current.artist, isPlaying = true,
                )
            }
            "handoff.error" -> _state.value = _state.value.copy(
                connecting = false, connected = true,
                status = "Windows couldn't start: " + (ack.data?.get("reason")?.jsonPrimitive?.content ?: "unknown"),
            )
            else -> _state.value = _state.value.copy(
                connecting = false, connected = true,
                status = "No answer from Windows. Song kept playing here.",
            )
        }
    }

    fun transfer() {
        if (!_state.value.connected) return
        _state.value = _state.value.copy(status = "Handing over playback…")
        scope.launch { handOver() }
    }

    private fun observe() {
        observeJob?.cancel()
        observeJob = scope.launch {
            ListenTogether.state.collect { party ->
                if (!_state.value.connected && !_state.value.connecting) return@collect
                val track = party.playback.track
                _state.value = _state.value.copy(
                    title = track?.title ?: _state.value.title,
                    artist = track?.artist ?: _state.value.artist,
                    isPlaying = party.playback.isPlaying,
                )
            }
        }
    }

    fun playPause() {
        if (_state.value.isPlaying) ListenTogether.pause() else ListenTogether.play()
    }
    fun next() = ListenTogether.next()
    fun previous() = ListenTogether.previous()
    fun seek(positionMs: Long) = ListenTogether.seek(positionMs)
    fun setVolume(percent: Int) {
        ListenTogether.sendRelay("connect.volume", buildJsonObject { put("percent", percent.coerceIn(0, 100)) })
    }

    fun disconnect() {
        observeJob?.cancel()
        scope.launch {
            runCatching { ListenTogether.leaveParty() }
            ListenTogether.setConnectMode(false)
            _state.value = State()
        }
    }
}
