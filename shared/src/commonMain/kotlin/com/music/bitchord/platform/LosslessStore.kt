package com.music.bitchord.platform

expect object LosslessStore {
    var read: (key: String) -> String?
    var write: (key: String, value: String?) -> Unit
    var manifestFile: (name: String, mpd: String) -> String?
}
