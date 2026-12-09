package com.music.bitchord.platform

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.okio.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import okio.ByteString

actual fun runBlocking(body: () -> Unit) = kotlinx.coroutines.runBlocking(body)
actual fun delay(millis: Long) = kotlinx.coroutines.delay(millis)

actual class ConcurrentMap<K, V> private constructor(private val map: java.util.concurrent.ConcurrentHashMap<K, V>) {
    fun put(key: K, value: V) = map.put(key, value)
    fun get(key: K): V? = map[key]
    fun remove(key: K): V? = map.remove(key)
    companion object {
        operator fun <K, V> invoke() = ConcurrentMap(java.util.concurrent.ConcurrentHashMap())
    }
}

actual fun LogSeams.tag(name: String): String = name
actual fun LogSeams.d(tag: String, msg: String) = println("[D/$tag] $msg")
actual fun LogSeams.w(tag: String, msg: String) = println("[W/$tag] $msg")

actual fun String.take(n: Int): String = this.take(n)
actual fun String?.ifBlank(default: () -> String): String = this?.takeIf { it.isNotBlank() } ?: default()

actual val Time.now: kotlin.time.Instant = kotlin.time.Clock.System.now()
