package com.music.bitchord.platform

expect fun LogSeams.tag(name: String): String
expect fun LogSeams.d(tag: String, msg: String)
expect fun LogSeams.w(tag: String, msg: String)
