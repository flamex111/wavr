package com.music.bitchord.data.sources

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class SourceConfig(
    val id: String,
    val kind: SourceKind,
    val label: String,
    val server: String? = null,
    val enabled: Boolean = true,
    val rank: Int = kind.rank,
)

interface ConfigBacked {
    val config: SourceConfig
}

object SourceRegistry {
    private val _configs = MutableStateFlow(emptyList<SourceConfig>())
    val configs: StateFlow<List<SourceConfig>> get() = _configs

    fun load(configs: List<SourceConfig>) {
        _configs.value = configs.sortedBy { it.rank }
    }

    fun add(config: SourceConfig) {
        _configs.value = (_configs.value + config).sortedBy { it.rank }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        _configs.value = _configs.value.map { if (it.id == id) it.copy(enabled = enabled) else it }
    }

    fun active(): List<SourceConfig> = _configs.value.filter { it.enabled }

    fun trackKey(configId: String, trackId: String): String = "$configId:$trackId"

    interface Host {
        fun acceptTransport(url: String, transport: String): Boolean
    }

    var host: Host? = null
}
