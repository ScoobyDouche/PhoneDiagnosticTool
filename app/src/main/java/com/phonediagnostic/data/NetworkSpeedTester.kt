package com.phonediagnostic.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URL
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.coroutineContext

data class NetworkSpeedResult(
    val downloadMbps: Double?,
    val uploadMbps: Double?,
    /** Megabytes actually transferred, both directions, so data use is visible. */
    val dataUsedMb: Double,
    val metered: Boolean,
    val server: String,
    /** Median connect time with the line idle, ms. */
    val idleLatencyMs: Long? = null,
    /** Median connect time while the download saturates the line, ms. */
    val loadedLatencyMs: Long? = null
) {
    /** Extra delay the download added: the bufferbloat figure. */
    val bufferbloatMs: Long?
        get() = if (idleLatencyMs != null && loadedLatencyMs != null) {
            (loadedLatencyMs - idleLatencyMs).coerceAtLeast(0)
        } else null

    val bufferbloatGrade: Char? get() = bufferbloatMs?.let { NetworkSpeedTester.grade(it) }
}

/** Progress while a speed test runs, for a live readout. */
data class NetworkSpeedProgress(
    val phase: Phase,
    val currentMbps: Double
) {
    enum class Phase { LATENCY, DOWNLOAD, UPLOAD }
}

/**
 * Download and upload throughput, by default against Cloudflare's public
 * speed-test endpoints (the ones speed.cloudflare.com uses), or against a
 * self-hosted server that speaks the same two endpoints.
 *
 * Also measures bufferbloat: how much the connect time to the same server
 * rises while the download fills the line.
 *
 * Privacy: the only thing sent is a request for N bytes, or N bytes of filler.
 * No identifiers, cookies or device details are included, and nothing is
 * written to reports or the log. The server sees the phone's public IP, as it
 * would for any connection. Every connection is recorded in
 * [NetworkActivityLog]. Runs only when the user taps the button.
 *
 * Data use is capped: each phase stops at its time limit or its byte budget,
 * whichever comes first, and the budget is much smaller on metered networks.
 */
object NetworkSpeedTester {

    const val DEFAULT_SERVER = "https://speed.cloudflare.com"
    /** Kept for the UI text. */
    const val SERVER = "speed.cloudflare.com"

    private const val STREAMS = 4
    private const val PHASE_MS = 8_000L
    /** Bytes in the first part of each phase are ignored: TCP is still ramping up. */
    private const val WARMUP_MS = 1_500L
    private const val BUF = 64 * 1024
    private const val TIMEOUT_MS = 5_000
    private const val PING_SAMPLES = 5
    private const val PING_GAP_MS = 400L

    /** Budgets per phase (all streams together). */
    const val DOWN_BUDGET_MB_UNMETERED = 200
    const val UP_BUDGET_MB_UNMETERED = 60
    const val DOWN_BUDGET_MB_METERED = 25
    const val UP_BUDGET_MB_METERED = 10

    private const val MB = 1024L * 1024L

    fun budgetsMb(metered: Boolean): Pair<Int, Int> =
        if (metered) DOWN_BUDGET_MB_METERED to UP_BUDGET_MB_METERED
        else DOWN_BUDGET_MB_UNMETERED to UP_BUDGET_MB_UNMETERED

    /** Megabits per second from bytes over nanoseconds; null when nothing was timed. */
    fun mbps(bytes: Long, nanos: Long): Double? =
        if (bytes <= 0 || nanos <= 0) null else bytes * 8.0 / (nanos / 1_000_000_000.0) / 1_000_000.0

    /** Bufferbloat grade in the style common speed tests use. */
    fun grade(extraMs: Long): Char = when {
        extraMs < 5 -> 'A'
        extraMs < 30 -> 'B'
        extraMs < 60 -> 'C'
        extraMs < 200 -> 'D'
        else -> 'F'
    }

    /**
     * A usable base URL from what the user typed: https only (the app allows
     * no clear-text traffic), no query, trailing slash removed. Null if invalid.
     */
    fun normaliseServer(input: String): String? {
        val trimmed = input.trim().trimEnd('/')
        if (trimmed.isEmpty()) return DEFAULT_SERVER
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() != "https" || uri.host.isNullOrBlank()) return null
        if (uri.rawQuery != null || uri.rawFragment != null || uri.rawUserInfo != null) return null
        return trimmed
    }

    fun median(values: List<Long>): Long? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        return sorted[sorted.size / 2]
    }

    suspend fun run(
        metered: Boolean,
        server: String = DEFAULT_SERVER,
        onProgress: (NetworkSpeedProgress) -> Unit = {}
    ): NetworkSpeedResult = withContext(Dispatchers.IO) {
        val base = normaliseServer(server) ?: throw IllegalArgumentException("Invalid server address")
        val uri = URI(base)
        val host = uri.host
        val port = if (uri.port > 0) uri.port else 443
        val (downMb, upMb) = budgetsMb(metered)

        onProgress(NetworkSpeedProgress(NetworkSpeedProgress.Phase.LATENCY, 0.0))
        val idle = median(pings(host, port, PING_SAMPLES))
        coroutineContext.ensureActive()

        val loadedSamples = mutableListOf<Long>()
        val down = coroutineScope {
            val pinger = async {
                delay(WARMUP_MS)
                val got = mutableListOf<Long>()
                val end = System.nanoTime() + (PHASE_MS - WARMUP_MS - 500) * 1_000_000
                while (isActive && System.nanoTime() < end) {
                    ping(host, port)?.let { got.add(it) }
                    delay(PING_GAP_MS)
                }
                got
            }
            val result = phase(downMb * MB, NetworkSpeedProgress.Phase.DOWNLOAD, onProgress) { budget, counter, deadline ->
                downloadStream("$base/__down?bytes=", budget, counter, deadline)
            }
            loadedSamples.addAll(pinger.await())
            result
        }
        record(host, NetworkActivity.Purpose.SPEED_TEST, 0, down.bytes, down.mbps != null, "download")
        coroutineContext.ensureActive()
        val up = phase(upMb * MB, NetworkSpeedProgress.Phase.UPLOAD, onProgress) { budget, counter, deadline ->
            uploadStream("$base/__up", budget, counter, deadline)
        }
        record(host, NetworkActivity.Purpose.SPEED_TEST, up.bytes, 0, up.mbps != null, "upload")
        if (down.mbps == null && up.mbps == null) {
            throw IllegalStateException(down.error ?: up.error ?: "No data transferred")
        }
        NetworkSpeedResult(
            downloadMbps = down.mbps,
            uploadMbps = up.mbps,
            dataUsedMb = (down.bytes + up.bytes) / MB.toDouble(),
            metered = metered,
            server = host,
            idleLatencyMs = idle,
            loadedLatencyMs = median(loadedSamples)
        )
    }

    private fun record(host: String, purpose: NetworkActivity.Purpose, sent: Long, received: Long, ok: Boolean, note: String) {
        NetworkActivityLog.record(
            NetworkActivity(System.currentTimeMillis(), purpose, host, sent, received, ok, note)
        )
    }

    private suspend fun pings(host: String, port: Int, count: Int): List<Long> {
        val out = mutableListOf<Long>()
        repeat(count) {
            ping(host, port)?.let { out.add(it) }
            delay(PING_GAP_MS / 2)
        }
        return out
    }

    /** One TCP connect, in ms. Nothing is sent. Logged like every other connection. */
    private fun ping(host: String, port: Int): Long? {
        val ms = runCatching {
            Socket().use { s ->
                val start = System.nanoTime()
                s.connect(InetSocketAddress(host, port), TIMEOUT_MS)
                (System.nanoTime() - start) / 1_000_000
            }
        }.getOrNull()
        NetworkActivityLog.record(
            NetworkActivity(System.currentTimeMillis(), NetworkActivity.Purpose.SPEED_TEST, "$host:$port", 0, 0, ms != null, "latency")
        )
        return ms
    }

    private class PhaseResult(val mbps: Double?, val bytes: Long, val error: String?)

    private suspend fun phase(
        budgetBytes: Long,
        kind: NetworkSpeedProgress.Phase,
        onProgress: (NetworkSpeedProgress) -> Unit,
        stream: (budget: AtomicLong, counter: AtomicLong, deadlineNs: Long) -> Unit
    ): PhaseResult = coroutineScope {
        val counter = AtomicLong(0)
        val remaining = AtomicLong(budgetBytes)
        val start = System.nanoTime()
        val deadline = start + PHASE_MS * 1_000_000
        var error: String? = null
        val jobs = List(STREAMS) {
            launch(Dispatchers.IO) {
                try {
                    stream(remaining, counter, deadline)
                } catch (e: Exception) {
                    error = e.message ?: e.javaClass.simpleName
                }
            }
        }
        // Sample the counter so the warm-up can be cut out and the UI can show a live figure.
        var warmBytes = -1L
        var warmAt = 0L
        var lastBytes = 0L
        var lastAt = start
        while (jobs.any { it.isActive }) {
            delay(250)
            val now = System.nanoTime()
            val bytes = counter.get()
            if (warmBytes < 0 && now - start >= WARMUP_MS * 1_000_000) {
                warmBytes = bytes
                warmAt = now
            }
            mbps(bytes - lastBytes, now - lastAt)?.let { onProgress(NetworkSpeedProgress(kind, it)) }
            lastBytes = bytes
            lastAt = now
        }
        val end = System.nanoTime()
        val total = counter.get()
        // A fast link can exhaust the budget before warm-up ends; fall back to the whole run.
        val speed = if (warmBytes in 0 until total && end > warmAt) {
            mbps(total - warmBytes, end - warmAt)
        } else {
            mbps(total, end - start)
        }
        PhaseResult(speed, total, error)
    }

    /** Takes up to [want] bytes from the shared budget; 0 when it is spent. */
    private fun claim(budget: AtomicLong, want: Long): Long {
        while (true) {
            val left = budget.get()
            if (left <= 0) return 0
            val take = minOf(left, want)
            if (budget.compareAndSet(left, left - take)) return take
        }
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            useCaches = false
            instanceFollowRedirects = false
            // Generic agent: nothing about the device or app version.
            setRequestProperty("User-Agent", "speedtest")
            setRequestProperty("Accept-Encoding", "identity")
        }

    private fun downloadStream(url: String, budget: AtomicLong, counter: AtomicLong, deadlineNs: Long) {
        val buf = ByteArray(BUF)
        while (System.nanoTime() < deadlineNs) {
            val size = claim(budget, 10 * MB)
            if (size == 0L) return
            val conn = open(url + size)
            try {
                if (conn.responseCode != 200) throw IllegalStateException("HTTP ${conn.responseCode}")
                conn.inputStream.use { input ->
                    while (System.nanoTime() < deadlineNs) {
                        val n = input.read(buf)
                        if (n < 0) break
                        counter.addAndGet(n.toLong())
                    }
                }
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun uploadStream(url: String, budget: AtomicLong, counter: AtomicLong, deadlineNs: Long) {
        // Varied filler: zeroes could be compressed somewhere along the path.
        val buf = ByteArray(BUF) { (it * 31 + 7).toByte() }
        while (System.nanoTime() < deadlineNs) {
            val size = claim(budget, 4 * MB)
            if (size == 0L) return
            val conn = open(url)
            try {
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.setFixedLengthStreamingMode(size)
                conn.setRequestProperty("Content-Type", "application/octet-stream")
                var sent = 0L
                val out = conn.outputStream
                while (sent < size) {
                    val n = minOf(BUF.toLong(), size - sent).toInt()
                    out.write(buf, 0, n)
                    sent += n
                    counter.addAndGet(n.toLong())
                    // Past the deadline: abandon the body. Closing a fixed-length
                    // stream early would throw; disconnect (finally) drops it instead.
                    if (System.nanoTime() >= deadlineNs) return
                }
                out.close()
                conn.responseCode
            } finally {
                conn.disconnect()
            }
        }
    }
}

/**
 * Memory copy bandwidth: repeatedly copies one large array into another for a
 * fixed time. Counts both the read and the write, as memory benchmarks do.
 * Entirely on-device.
 */
object RamSpeedTester {
    private const val BLOCK_MB = 32
    private const val RUN_MS = 1_500L

    data class Result(val copyGBps: Double, val blockMb: Int)

    suspend fun run(): Result = withContext(Dispatchers.Default) {
        val rt = Runtime.getRuntime()
        val free = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())
        val block = if (free > 3L * BLOCK_MB * 1024 * 1024) BLOCK_MB else 8
        val bytes = block * 1024 * 1024
        val src = ByteArray(bytes) { (it * 13).toByte() }
        val dst = ByteArray(bytes)
        // Warm-up so the copy loop is compiled before timing.
        repeat(3) { System.arraycopy(src, 0, dst, 0, bytes) }
        var copies = 0L
        val start = System.nanoTime()
        val end = start + RUN_MS * 1_000_000
        while (System.nanoTime() < end && isActive) {
            System.arraycopy(src, 0, dst, 0, bytes)
            copies++
        }
        val secs = (System.nanoTime() - start) / 1e9
        Result(copyGBps = copies * bytes * 2.0 / secs / 1e9, blockMb = block)
    }
}
