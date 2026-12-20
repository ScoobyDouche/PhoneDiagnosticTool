package com.phonediagnostic.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One outbound connection the app made. */
data class NetworkActivity(
    val timestampMs: Long,
    val purpose: Purpose,
    val host: String,
    val bytesSent: Long,
    val bytesReceived: Long,
    val ok: Boolean,
    val note: String? = null
) {
    enum class Purpose { LATENCY, SPEED_TEST, UPDATE_CHECK }
}

/**
 * Every network connection this app opens, so the user can check for
 * themselves that nothing else goes out. Held in memory only: it is gone when
 * the app process ends, and is never written to disk or put in reports.
 *
 * Every place that opens a socket must record here; there are three
 * (DeviceInfoCollector's latency probe, NetworkSpeedTester and UpdateChecker).
 */
object NetworkActivityLog {
    private const val MAX = 300
    private val _entries = MutableStateFlow<List<NetworkActivity>>(emptyList())
    val entries: StateFlow<List<NetworkActivity>> = _entries.asStateFlow()

    fun record(entry: NetworkActivity) {
        synchronized(this) {
            _entries.value = (_entries.value + entry).takeLast(MAX)
        }
    }

    fun clear() {
        _entries.value = emptyList()
    }
}
