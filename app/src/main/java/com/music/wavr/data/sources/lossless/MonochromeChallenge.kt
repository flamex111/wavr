package com.music.wavr.data.sources.lossless

import android.app.Activity
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import com.music.wavr.data.TrackLog
import java.lang.ref.WeakReference
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Mints a Monochrome Turnstile token in a WebView.
 *
 * tracks.monochrome.st only streams FLAC to a playback session minted
 * from the quick check on monochrome.st/challenge; without it every
 * track probe is HTTP 401 however the request is dressed.
 *
 * The first attempt runs in a real-sized, near-invisible view: the
 * old 1x1 alpha-0 view gave the widget a 1px clipped viewport it
 * could never pass in, so the token came back empty every time and
 * the provider stamped its 60s backoff for every track. If that
 * attempt still produces nothing (the check wants a tap), a second
 * attempt shows the same page as a small visible sheet at the
 * bottom of the screen so the listener can tap it; it dismisses
 * itself the moment a token lands. Every failure path logs its
 * reason — an empty token with no reason is undiagnosable.
 */
object MonochromeChallenge {

    private const val TAG = "MonochromeChallenge"

    private var activityRef: WeakReference<Activity>? = null

    fun attach(activity: Activity) {
        activityRef = WeakReference(activity)
        MonochromeProvider.challengeToken = { token() }
    }

    private suspend fun token(): String? {
        val activity = activityRef?.get() ?: run {
            TrackLog.w(TAG, "Monochrome challenge: no activity attached")
            return null
        }
        if (activity.isFinishing || activity.isDestroyed) {
            TrackLog.w(TAG, "Monochrome challenge: activity finishing/destroyed")
            return null
        }
        attempt(activity, visible = false, budgetMs = 25_000L)?.let { return it }
        if (activity.isFinishing || activity.isDestroyed) return null
        // No visible attempt (1.11.69). This used to fall through to one: a
        // MATCH_PARENT x 220dp WebView with a white background added straight
        // to the activity's decor view, pinned to the bottom of the screen.
        // That is the white band Kris reported over the home screen, and
        // because it is the last child of the decor it swallowed every tap in
        // that band for its 30s budget. The band is also there, unpainted,
        // while its page loads, which is why touch died before the white
        // appeared.
        //
        // Nothing needs it. Monochrome is an optional lossless upgrade and the
        // other sources are already serving the track when this runs - the log
        // says "other sources serve" on the same lines. A provider that wants
        // a tap now gets a null token and its usual backoff instead of a sheet
        // over the listener's screen. [attempt] keeps its visible branch for a
        // caller that asks for one on purpose from Settings; nothing calls it
        // today, and nothing here will wire one in.
        TrackLog.w(
            TAG,
            "Monochrome challenge: hidden attempt empty; no visible sheet for a " +
                "background upgrade, leaving the provider to its backoff",
        )
        return null
    }

    private suspend fun attempt(activity: Activity, visible: Boolean, budgetMs: Long): String? =
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            var webView: WebView? = null
            var done = false
            fun finish(value: String?, reason: String) {
                if (done) return
                done = true
                handler.removeCallbacksAndMessages(null)
                webView?.let {
                    it.stopLoading()
                    (it.parent as? ViewGroup)?.removeView(it)
                    it.destroy()
                }
                webView = null
                if (value == null) {
                    TrackLog.w(TAG, "Monochrome challenge ${if (visible) "visible" else "hidden"} attempt empty: $reason")
                } else {
                    TrackLog.d(TAG, "Monochrome challenge token minted (${if (visible) "visible" else "hidden"})")
                }
                if (cont.isActive) cont.resume(value)
            }
            cont.invokeOnCancellation {
                handler.post { finish(null, "cancelled") }
            }
            handler.post {
                if (done) return@post
                val view = WebView(activity)
                webView = view
                view.settings.javaScriptEnabled = true
                view.settings.domStorageEnabled = true
                view.settings.userAgentString = view.settings.userAgentString
                    ?.replace("; wv", "")
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
                val density = activity.resources.displayMetrics.density
                view.alpha = if (visible) 1f else 0.01f
                if (!visible) {
                    // Touch-unresponsive bug: the near-invisible sheet
                    // sat over the tab bar/mini player eating every tap
                    // for the whole mint (and forever if the page hung
                    // and the JS timeout callback never fired). Hidden
                    // attempt must be touch-transparent.
                    view.isClickable = false
                    view.isFocusable = false
                    view.setOnTouchListener { _, _ -> false }
                }
                if (visible) view.setBackgroundColor(Color.WHITE)
                val params = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    (220 * density).toInt(),
                    Gravity.BOTTOM,
                )
                activity.window.decorView.let { decor ->
                    (decor as? ViewGroup)?.addView(view, params)
                }
                var pageFinishedAt = 0L
                view.webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(message: ConsoleMessage?): Boolean {
                        val text = message?.message().orEmpty()
                        if (text.contains("turnstile", ignoreCase = true) ||
                            text.contains("cloudflare", ignoreCase = true)
                        ) {
                            TrackLog.w(TAG, "Monochrome challenge console: ${text.take(160)}")
                        }
                        return true
                    }
                }
                view.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(v: WebView?, url: String?) {
                        if (pageFinishedAt == 0L) pageFinishedAt = System.currentTimeMillis()
                    }

                    override fun onReceivedError(
                        v: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        if (request?.isForMainFrame == true) {
                            finish(null, "page error ${error?.errorCode} ${error?.description}")
                        }
                    }

                    override fun onReceivedHttpError(
                        v: WebView?,
                        request: WebResourceRequest?,
                        errorResponse: WebResourceResponse?,
                    ) {
                        if (request?.isForMainFrame == true) {
                            finish(null, "page HTTP ${errorResponse?.statusCode}")
                        }
                    }
                }
                view.loadUrl("https://monochrome.st/challenge")
                // Hard deadline independent of evaluateJavascript
                // callbacks: a hung page must never leave this view
                // attached (touch dead until restart).
                handler.postDelayed(
                    { finish(null, "hard timeout") },
                    budgetMs + 5_000L,
                )
                val startedAt = System.currentTimeMillis()
                lateinit var poll: Runnable
                poll = Runnable {
                    if (done) return@Runnable
                    val clockStart = if (pageFinishedAt > 0L) pageFinishedAt else startedAt
                    if (System.currentTimeMillis() - clockStart > budgetMs) {
                        view.evaluateJavascript(
                            "(function(){return document.readyState+'|'+location.href+'|'+document.visibilityState+'|'+innerWidth+'x'+innerHeight+'|turnstile='+(!!window.turnstile)+'|iframes='+document.querySelectorAll('iframe').length+'|input='+(!!document.querySelector('[name=\"cf-turnstile-response\"]'))})()",
                        ) { raw ->
                            finish(null, "timeout state=${raw?.trim()?.trim('\"')}")
                        }
                        return@Runnable
                    }
                    view.evaluateJavascript(
                        "(function(){var i=document.querySelector('[name=\"cf-turnstile-response\"]');" +
                            "if(i&&i.value)return i.value;" +
                            "try{if(window.turnstile&&turnstile.getResponse)return turnstile.getResponse()||''}catch(e){}" +
                            "var j=document.querySelector('input[name*=\"turnstile\"]');" +
                            "return (j&&j.value)||''})()",
                    ) { raw ->
                        val value = raw?.trim()?.trim('"')?.takeIf {
                            it.isNotBlank() && it != "null"
                        }
                        if (value != null) finish(value, "ok")
                        else if (!done) handler.postDelayed(poll, 500L)
                    }
                }
                handler.postDelayed(poll, 500L)
            }
        }
}
