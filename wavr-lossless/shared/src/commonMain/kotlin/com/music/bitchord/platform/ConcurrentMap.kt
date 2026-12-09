package com.music.bitchord.platform

expect class ConcurrentMap<K, V> {
    fun put(key: K, value: V)
    fun get(key: K): V?
    fun remove(key: K): V?
}
