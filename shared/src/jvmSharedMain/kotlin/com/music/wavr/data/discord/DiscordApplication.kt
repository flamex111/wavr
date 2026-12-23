package com.music.wavr.data.discord

/**
 * wavr's Discord application, shared by the phone and desktop presence.
 *
 * Discord reads more off this id than the code suggests: some surfaces title
 * the activity with the application's registered name, and an activity with
 * no `large_image` shows the application's icon. Both come from the
 * developer portal entry, so the name and icon there should say wavr, and
 * the portal entry needs the Social Layer presence scope plus the
 * `wavr-auth://discord/callback` redirect for the gateway login.
 */
object DiscordApplication {
    const val ID = "1579825880635670591"
}
