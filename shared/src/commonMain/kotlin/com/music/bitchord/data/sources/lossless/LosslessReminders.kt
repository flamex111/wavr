package com.music.bitchord.data.sources.lossless

/** Session expiry reminder wiring — platforms call watchExpiry at startup via LosslessSource.watchExpiry. */
fun remindersOf(provider: LosslessProvider): Unit = Unit
