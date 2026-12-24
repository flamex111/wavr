package com.music.wavr.data.discord

import android.app.Activity
import android.os.Bundle
import android.widget.Toast
import kotlin.concurrent.thread

/** Lands the Discord OAuth callback (wavr-auth://discord/callback). */
class DiscordAuthActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = intent?.data
        if (uri == null) {
            finish()
            return
        }
        thread {
            val ok = DiscordGatewayPresence.handleCallback(applicationContext, uri)
            runOnUiThread {
                Toast.makeText(
                    this,
                    when {
                        ok -> "Discord connected to wavr"
                        uri.getQueryParameter("error") == "access_denied" ->
                            "Discord login was cancelled"
                        else -> DiscordGatewayPresence.lastError.value
                            ?: "Discord login did not finish"
                    },
                    Toast.LENGTH_LONG,
                ).show()
                finish()
            }
        }
    }
}
