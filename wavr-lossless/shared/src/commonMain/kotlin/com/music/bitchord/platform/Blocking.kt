package com.music.bitchord.platform

expect fun runBlocking(body: () -> Unit)
expect fun delay(millis: Long)
