import sys
import os
root = sys.argv[1] if len(sys.argv) > 1 else "."
n = 0

# ---- 1) HandoffToDesktop.kt: the phone half of "Send to laptop".
NEW = root + "/app/src/main/java/com/music/bitchord/data/listentogether/HandoffToDesktop.kt"
here = os.path.dirname(os.path.abspath(__file__))
src = os.path.join(here, "wavr_ui72_HandoffToDesktop.kt")
open(NEW, "w").write(open(src).read())
n += 1
print("ui72 HandoffToDesktop.kt written")

# ---- 2) ListenTogetherScreen.kt: a "Send to laptop" group under the party block.
F = root + "/app/src/main/java/com/music/bitchord/ui/screens/ListenTogetherScreen.kt"
s = open(F).read()

a = "import com.music.bitchord.ui.icons.SfIcons\n"
b = a + """import com.music.bitchord.data.listentogether.HandoffToDesktop
import com.music.bitchord.playback.rememberMediaController
import com.music.bitchord.playback.rememberPlayerState
import com.music.bitchord.playback.toPartyTrack
"""
if "HandoffToDesktop" in s:
    print("screen imports already")
elif a not in s:
    print("screen import anchor missing", F)
else:
    s = s.replace(a, b, 1); n += 1

a = """        // Only when nothing is covering it. A sheet is a drawer over the bottom"""
b = """        // Send to laptop: hand the current song to wavr on a computer, whose
        // Receive screen shows the code. The phone keeps playing until the
        // laptop says (handoff.ack) that the song is playing there, so a
        // laptop that never answers never costs the listener their song.
        run {
            val handoffController = rememberMediaController()
            val handoffPlayer = rememberPlayerState(handoffController)
            val handoff by HandoffToDesktop.state.collectAsStateWithLifecycle()
            var handoffCode by remember { mutableStateOf("") }
            val handoffSong = handoffPlayer.song
            val handoffShareable = handoffSong != null &&
                !handoffSong.videoId.startsWith("content://") &&
                !handoffSong.videoId.startsWith("file://")
            val handoffBusy = handoff.phase == HandoffToDesktop.Phase.WORKING ||
                handoff.phase == HandoffToDesktop.Phase.WAITING
            LaunchedEffect(handoff.phase) {
                if (handoff.phase == HandoffToDesktop.Phase.DONE) {
                    handoffController?.pause()
                }
            }
            SettingsGroup(
                header = "Send to laptop",
                footer = "On the laptop: wavr > Receive > Start listening, then type the code it shows. Your phone keeps playing until the laptop is playing the song.",
            ) {
                Column(Modifier.padding(horizontal = ROW_INSET, vertical = 12.dp)) {
                    PartyCodeField(
                        code = handoffCode,
                        onCodeChange = { typed ->
                            handoffCode = typed.filter(Char::isLetterOrDigit)
                                .uppercase()
                                .take(ListenTogether.CODE_LENGTH)
                            if (handoff.phase == HandoffToDesktop.Phase.DONE ||
                                handoff.phase == HandoffToDesktop.Phase.FAILED
                            ) {
                                HandoffToDesktop.reset()
                            }
                        },
                        enabled = !handoffBusy,
                        onSubmit = {},
                    )
                }
                SettingsRow(
                    icon = SfIcons.Phone,
                    title = if (handoffBusy) "Sending ..." else "Send this song",
                    subtitle = when (handoff.phase) {
                        HandoffToDesktop.Phase.IDLE -> when {
                            handoffSong == null -> "Play something first."
                            !handoffShareable -> "This track only exists on this phone."
                            else -> null
                        }
                        HandoffToDesktop.Phase.WORKING,
                        HandoffToDesktop.Phase.WAITING -> handoff.detail
                        HandoffToDesktop.Phase.DONE -> "Playing on your laptop."
                        HandoffToDesktop.Phase.FAILED -> handoff.detail + " Your phone kept playing."
                    },
                    enabled = !handoffBusy && handoffShareable &&
                        handoffCode.length == ListenTogether.CODE_LENGTH,
                    onClick = {
                        val song = handoffSong ?: return@SettingsRow
                        HandoffToDesktop.start(
                            context = context,
                            code = handoffCode,
                            track = song.toPartyTrack(handoffController?.duration ?: 0L),
                            positionMs = handoffController?.currentPosition
                                ?: handoffPlayer.position.positionMs,
                        )
                    },
                )
            }
        }

        // Only when nothing is covering it. A sheet is a drawer over the bottom"""
if "Send to laptop" in s:
    print("screen group already")
elif a not in s:
    print("screen group anchor missing", F)
else:
    s = s.replace(a, b, 1); n += 1

open(F, "w").write(s)
print("ui72 screen done, edits", n)
