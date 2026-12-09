package com.music.bitchord.data.listentogether

import android.content.Context
import android.util.Log
import com.music.bitchord.BuildConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * "Send to laptop": hands the song this phone is playing over to wavr running
 * on a computer, through the Listen Together relay.
 *
 * The desktop (its Receive screen) hosts a private two-seat party and shows a
 * code. This joins that party as the second member, sends ordinary control
 * frames (setTrack, seek, play) for the current song and position, and waits
 * for the desktop's answer, a relay frame:
 *   - handoff.ack   — the laptop is audibly playing; the caller pauses here, or
 *   - handoff.error — it could not; this phone keeps playing.
 *
 * The phone keeps its song until the ack arrives. A laptop that never answers
 * (closed, an asleep relay, a wrong code) changes nothing here.
 *
 * Deliberately separate from [ListenTogether]: joining through it would put
 * this phone's own playback under the party's control, which is the opposite
 * of a handoff. This is one short-lived socket, gone the moment the laptop
 * answers.
 */
object HandoffToDesktop {

    enum class Phase { IDLE, WORKING, WAITING, DONE, FAILED }

    data class State(
        val phase: Phase = Phase.IDLE,
        val detail: String = "",
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    /** Longer than the laptop's own 25s window of trying, plus debounce and transit. */
    private const val ACK_TIMEOUT_MS = 35_000L

    private const val TAG = "HandoffToDesktop"
    private const val PREFS = "handoff_to_desktop"
    private const val KEY_DEVICE_ID = "device_id"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val http = HttpClient(OkHttp) {
        engine {
            config {
                // A handoff socket can sit quiet for the whole ack window; same
                // reasoning as ListenTogether's own client.
                readTimeout(0, TimeUnit.MILLISECONDS)
                connectTimeout(15, TimeUnit.SECONDS)
                pingInterval(20, TimeUnit.SECONDS)
                retryOnConnectionFailure(true)
            }
        }
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout)
        install(WebSockets)
        expectSuccess = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** Back to idle after an outcome, so the row can send again. */
    fun reset() {
        if (_state.value.phase == Phase.DONE || _state.value.phase == Phase.FAILED) {
            _state.value = State()
        }
    }

    fun start(context: Context, code: String, track: PartyTrack, positionMs: Long) {
        val phase = _state.value.phase
        if (phase == Phase.WORKING || phase == Phase.WAITING) return
        job?.cancel()
        val appContext = context.applicationContext
        _state.value = State(Phase.WORKING, "Joining the laptop ...")
        job = scope.launch { run(appContext, code.trim().uppercase(), track, positionMs) }
    }

    private val defaultServer: String =
        BuildConfig.LISTEN_TOGETHER_SERVER.trim().trimEnd('/')
    private val fallbackServer: String =
        BuildConfig.LISTEN_TOGETHER_FALLBACK_SERVER.trim().trimEnd('/')

    private fun identity(context: Context): JoinRequest {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val deviceId = prefs.getString(KEY_DEVICE_ID, null)
            ?: UUID.randomUUID().toString().also { prefs.edit().putString(KEY_DEVICE_ID, it).apply() }
        val name = ListenTogether.nickname().trim().take(80).ifBlank { "This phone" }
        return JoinRequest(
            userId = "handoff-$deviceId",
            deviceId = deviceId,
            displayName = name,
            avatarUrl = null,
        )
    }

    private fun wsBase(server: String): String =
        server.replaceFirst(Regex("^http"), "ws")

    private suspend fun run(context: Context, code: String, track: PartyTrack, positionMs: Long) {
        // The party lives on one server — whichever the desktop created it on.
        // Its default is ours, so that is tried first; the legacy fallback
        // covers a desktop that had to fall back itself.
        val servers = listOf(defaultServer, fallbackServer)
            .filter { it.isNotBlank() }
            .distinct()
        var membership: PartyMembership? = null
        var server = ""
        var problem = "No party with that code."
        for (candidate in servers) {
            try {
                val response = http.post("$candidate/api/parties/$code/join") {
                    contentType(ContentType.Application.Json)
                    setBody(identity(context))
                }
                if (response.status.isSuccess()) {
                    membership = json.decodeFromString(
                        PartyMembership.serializer(),
                        response.bodyAsText(),
                    )
                    server = candidate
                    break
                }
                problem = when (response.status.value) {
                    404 -> "No party with that code."
                    409 -> "That party is full."
                    else -> "The party server said ${response.status.value}."
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Log.w(TAG, "join failed: ${failure.message}")
                problem = "Couldn't reach the party server."
            }
        }
        val joined = membership
        if (joined == null) {
            _state.value = State(Phase.FAILED, problem)
            return
        }

        var outcome = State(Phase.FAILED, "The laptop didn't answer in time.")
        try {
            http.webSocket(
                urlString = "${wsBase(server)}/ws/parties/$code",
                request = { header("Authorization", "Bearer ${joined.token}") },
            ) {
                val answered = withTimeoutOrNull(ACK_TIMEOUT_MS) {
                    for (frame in incoming) {
                        if (frame !is Frame.Text) continue
                        val obj = runCatching {
                            json.parseToJsonElement(frame.readText()) as? JsonObject
                        }.getOrNull() ?: continue
                        when (obj["type"]?.toString()?.trim('"')) {
                            "welcome" -> {
                                send(Frame.Text(control("setTrack") {
                                    put("track", json.encodeToJsonElement(PartyTrack.serializer(), track))
                                    put("positionMs", positionMs)
                                    put("isPlaying", true)
                                }))
                                delay(150)
                                send(Frame.Text(control("seek") { put("positionMs", positionMs) }))
                                delay(150)
                                send(Frame.Text(control("play") { put("positionMs", positionMs) }))
                                _state.value = State(Phase.WAITING, "Waiting for the laptop to take over ...")
                            }
                            "relay" -> {
                                when (obj["name"]?.toString()?.trim('"')) {
                                    "handoff.ack" -> {
                                        outcome = State(Phase.DONE, "Playing on your laptop.")
                                        return@withTimeoutOrNull true
                                    }
                                    "handoff.error" -> {
                                        val reason = (obj["data"] as? JsonObject)
                                            ?.get("reason")?.toString()?.trim('"')
                                            ?.take(120)
                                        outcome = State(
                                            Phase.FAILED,
                                            if (reason.isNullOrBlank()) "The laptop couldn't take over."
                                            else "The laptop couldn't take over: $reason",
                                        )
                                        return@withTimeoutOrNull true
                                    }
                                }
                            }
                            "error" -> {
                                val message = obj["message"]?.toString()?.trim('"')?.take(120)
                                outcome = State(
                                    Phase.FAILED,
                                    if (message.isNullOrBlank()) "The party server refused that." else message,
                                )
                                return@withTimeoutOrNull true
                            }
                        }
                    }
                    false
                }
                if (answered == null) {
                    outcome = State(Phase.FAILED, "The laptop didn't answer in time.")
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "socket failed: ${failure.message}")
            outcome = State(Phase.FAILED, "Couldn't reach the party server.")
        }

        // The seat is the laptop's again either way: a finished handoff leaves
        // one listener, a failed one leaves a party a retry can reuse.
        runCatching {
            http.post("$server/api/parties/$code/leave") {
                header("Authorization", "Bearer ${joined.token}")
            }
        }
        _state.value = outcome
    }

    private fun control(action: String, body: kotlinx.serialization.json.JsonObjectBuilder.() -> Unit): String =
        buildJsonObject {
            put("type", "control")
            put("action", action)
            body()
        }.toString()
}
