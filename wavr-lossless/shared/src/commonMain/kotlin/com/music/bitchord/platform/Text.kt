package com.music.bitchord.platform

expect fun String.take(n: Int): String
expect fun String?.ifBlank(default: () -> String): String
