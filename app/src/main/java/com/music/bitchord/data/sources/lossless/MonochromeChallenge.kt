package com.music.bitchord.data.sources.lossless

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.webkit.WebView
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebViewClient
import java.lang.ref.WeakReference
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Mints a Monochrome Turnstile token in a hidden WebView.
 *
 * tracks.monochrome.st only streams FLAC to a playback session minted
 * from the quick check on monochrome.st/challenge; without it every
 * track probe is HTTP 401 however the request is dressed. The check
 * is interaction-only, so it usually passes silently in the hidden
 * view; the wait is capped so a check that wants a tap cannot hold
 * the lossless race hostage — it can finish for the next track via
 * the provider's session cache once a later attempt succeeds.
 */
object MonochromeChallenge {

    private var activityRef: WeakReference<Activity>? = null

    fun attach(activity: Activity) {
        activityRef = WeakReference(activity)
        MonochromeProvider.challengeToken = { token() }
    }

    private suspend fun token(): String? {
        val activity = activityRef?.get() ?: return null
        if (activity.isFinishing || activity.isDestroyed) return null
        return suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            var webView: WebView? = null
            var done = false
            fun finish(value: String?) {
                if (done) return
                done = true
                handler.removeCallbacksAndMessages(null)
                webView?.let {
                    it.stopLoading()
                    (it.parent as? ViewGroup)?.removeView(it)
                    it.destroy()
                }
                webView = null
                if (cont.isActive) cont.resume(value)
            }
            cont.invokeOnCancellation {
                handler.post { finish(null) }
            }
            handler.post {
                if (done) return@post
                val view = WebView(activity)
                webView = view
                view.settings.javaScriptEnabled = true
                view.settings.domStorageEnabled = true
                view.settings.userAgentString =
                    "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 " +
                        "(KHTML, like Gecko) Chrome/134.0.0.0 Mobile Safari/537.36"
                CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
                // Attached (1x1, transparent) so Turnstile sees a real
                // window; a detached view may never pass.
                view.alpha = 0f
                activity.window.decorView.let { decor ->
                    (decor as? ViewGroup)?.addView(view, ViewGroup.LayoutParams(1, 1))
                }
                view.webViewClient = WebViewClient()
                view.loadUrl("https://monochrome.st/challenge")
                val startedAt = System.currentTimeMillis()
                lateinit var poll: Runnable
                poll = Runnable {
                    if (done) return@Runnable
                    if (System.currentTimeMillis() - startedAt > 12_000L) {
                        finish(null)
                        return@Runnable
                    }
                    view.evaluateJavascript(
                        "document.querySelector('[name=\"cf-turnstile-response\"]')?.value || ''",
                    ) { raw ->
                        val value = raw?.trim()?.trim('"')?.takeIf {
                            it.isNotBlank() && it != "null"
                        }
                        if (value != null) finish(value)
                        else if (!done) handler.postDelayed(poll, 500L)
                    }
                }
                handler.postDelayed(poll, 500L)
            }
        }
    }
}
