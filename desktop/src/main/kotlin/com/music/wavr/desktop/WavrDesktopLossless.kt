package com.music.wavr.desktop

import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.sources.lossless.LosslessProvider
import com.music.bitchord.data.sources.lossless.LosslessStore
import com.sun.net.httpserver.HttpServer
import io.ktor.http.Url
import java.awt.Desktop
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive

/**
 * Desktop side of the built-in Tidal/Qobuz sources: where their broker sessions are kept, the
 * browser hand-off that verifies them, and the expiry watcher. The Android twin of [install] and
 * [startExpiryWatcher] lives in `BitChordApplication`; the two must stay in step.
 *
 * Adapted from Laya v1.9.7's `DesktopLossless`, with this repo's differences:
 *  - Sessions are kept by [DesktopLosslessStore] (plain files under
 *    `~/.config/wavr/lossless_sessions`), so [install] points the data-layer store at it
 *    exactly as Android points it at the encrypted Android store. The records are NOT
 *    sealed — Laya seals them with DPAPI; that port is a follow-up.
 *  - There is no `SourceRegistry` on the desktop side of this repo (the registry is
 *    app-module code), so the watcher cannot switch a registry row off the way
 *    Android's does. It doesn't need to: the Settings screen's switches read the
 *    session state directly, so a lost session turns its own switch off, and the
 *    loss is logged here once.
 *  - There is no `DesktopExternalLinks` helper, so the browser is opened with
 *    [java.awt.Desktop] directly.
 */
internal object WavrDesktopLossless {

    private const val TAG = "Wavr"

    /**
     * Points the lossless sessions at the desktop store and re-reads them, in case a
     * session object was created before the store was wired (its record is read at first use).
     * Call once, before anything resolves a track — the first thing in `main()`.
     */
    fun install() {
        LosslessStore.read = DesktopLosslessStore.read
        LosslessStore.write = DesktopLosslessStore.write
        LosslessStore.manifestFile = DesktopLosslessStore.manifestFile
        LosslessProvider.all.forEach { it.session.reload() }
    }

    /**
     * The switch is the only control, as on Android: turning it on always verifies
     * afresh (the old session is dropped first), turning it off drops the session.
     * Returns the provider to verify, or null. Mirrors `LosslessSource.toggled`.
     */
    fun toggled(on: Boolean, provider: LosslessProvider): LosslessProvider? {
        provider.session.forget()
        return provider.takeIf { on }
    }

    /**
     * Renews a held Tidal/Qobuz session in its last hour — no captcha — and logs a
     * session that is lost instead. Mirrors the Android watcher in
     * `BitChordApplication` minus the registry switch-off (see the class doc):
     * the Settings switches derive from the session state, so they follow on
     * their own. The notice is logged; the desktop has no toast surface yet.
     * Call once at startup.
     */
    fun startExpiryWatcher(scope: CoroutineScope) {
        LosslessProvider.all.forEach { provider ->
            scope.launch {
                provider.session.lost.collect {
                    if (provider.session.expired.value) {
                        TrackLog.w(TAG, "${provider.label}: lossless session expired; verify again in Settings")
                    }
                }
            }
            scope.launch {
                while (true) {
                    provider.session.renewOrCheck()
                    // Wake before the stated end, not on a fixed 5-minute
                    // tick (mirrors Android): a short-lived session verified
                    // just after a tick was found expired at the next one.
                    val untilEnd = provider.session.expiresAtMs.value
                        ?.minus(System.currentTimeMillis())
                    delay(
                        if (untilEnd == null) CHECK_EVERY_MS
                        else (untilEnd - 60_000L).coerceIn(15_000L, CHECK_EVERY_MS),
                    )
                }
            }
        }
    }

    fun verified(provider: LosslessProvider): Boolean = provider.session.verified.value

    /**
     * Runs the captcha in the listener's own browser — Cloudflare's check never passes in an
     * embedded WebView/WebKit, nor in a browser driven over DevTools. The zarz page only
     * redirects to app schemes, but a page it was opened from gets the grant by `postMessage`
     * (`zarz_grant`). So this serves a one-shot page on loopback that opens the captcha as a
     * popup, receives that message and hands the grant back here. Throws on timeout.
     *
     * The UI hook: the desktop Settings screen calls this from a coroutine with the
     * provider returned by [toggled] when a Tidal/Qobuz row is switched on, and shows
     * `session.verified` / `session.expired` as the row's status, exactly as the
     * Android sources screen does.
     */
    suspend fun verify(provider: LosslessProvider) {
        val grant = CompletableDeferred<String>()
        // Only the page this call served knows it; any other request to the port is ignored.
        val token = java.util.UUID.randomUUID().toString().replace("-", "")
        val server = HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        val origin = "http://127.0.0.1:${server.address.port}"
        var challenge = ""
        server.createContext("/") { exchange ->
            val params = Url("$origin${exchange.requestURI.rawPath}?${exchange.requestURI.rawQuery.orEmpty()}").parameters
            val (status, html) = when {
                params["t"] != token -> 404 to "Not found"
                exchange.requestURI.path == "/grant" -> {
                    params["grant"]?.takeIf { it.startsWith("gr_") }?.let(grant::complete)
                    200 to "ok"
                }
                else -> 200 to verifyPage(provider.label, challenge, token)
            }
            val bytes = html.toByteArray()
            exchange.responseHeaders.add("Content-Type", "text/html; charset=utf-8")
            exchange.responseHeaders.add("Cache-Control", "no-store")
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            // A callback the gateway won't accept leaves the page on its postMessage path.
            challenge = provider.session.verificationUrl("$origin/session-grant")
            if (challenge.isEmpty()) return
            openInBrowser("$origin/?t=$token")
            TrackLog.w(TAG, "${provider.label}: verification opened in the browser; waiting for it to finish")
            val received = withTimeout(VERIFY_TIMEOUT_MS) { grant.await() }
            provider.session.completeGrant(received)
            TrackLog.w(TAG, "${provider.label}: verified")
        } finally {
            server.stop(1)
        }
    }

    /** The listener's default browser, which is the whole point: the check trusts a real one. */
    private fun openInBrowser(url: String) {
        check(Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
            "No desktop browser available to open the verification page"
        }
        Desktop.getDesktop().browse(URI(url))
    }

    private fun verifyPage(label: String, challenge: String, token: String): String {
        val target = JsonPrimitive(challenge).toString()
        return """<!doctype html><html><head><meta charset="utf-8"><title>Verify $label · Wavr</title>
<style>body{margin:0;min-height:100vh;display:grid;place-items:center;background:#111;color:#eee;font:16px system-ui,sans-serif}
main{text-align:center;max-width:420px;padding:24px}button{font:inherit;padding:12px 22px;border:0;border-radius:999px;background:#7ee08a;color:#000;cursor:pointer}
p{color:#aaa}</style></head><body><main><h1>Verify $label</h1>
<p id="s">A Cloudflare check opens in a small window. Complete it there and Wavr finishes by itself.</p>
<button id="b">Open the check</button></main><script>
var s=document.getElementById('s'),b=document.getElementById('b'),done=false;
function openCheck(){ if(!window.open($target,'zarz','width=520,height=760')){ s.textContent='Your browser blocked the window. Press the button to open it.'; } }
b.onclick=openCheck; openCheck();
window.addEventListener('message',function(e){
  if(done||e.origin!=='https://api.zarz.moe'||!e.data||e.data.type!=='zarz_grant')return;
  done=true; b.hidden=true;
  fetch('/grant?t=$token&grant='+encodeURIComponent(e.data.grant)).then(function(){
    s.textContent='$label is verified. You can close this tab and return to Wavr.';
  });
});
</script></body></html>"""
    }

    /** How often a held session's end date is compared with the clock — Android's interval. */
    private const val CHECK_EVERY_MS = 5 * 60_000L

    private const val VERIFY_TIMEOUT_MS = 10 * 60_000L
}
