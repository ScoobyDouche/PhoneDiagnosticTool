package com.phonediagnostic.data

import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.os.BatteryManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Quick CPU score: a fixed mix of integer, floating-point and memory work run
 * for a fixed time on one thread, then on every core. The score is work units
 * per second divided by 1000, so it only compares phones running this app;
 * it is not comparable with other benchmarks. Short on purpose: [LoadTester]
 * is the sustained test.
 */
object CpuBenchmark {
    private const val RUN_MS = 2_000L

    data class Result(val singleCore: Long, val multiCore: Long, val threads: Int) {
        /** How well work scales across cores; 1.0 would be one core's worth. */
        val scaling: Double get() = if (singleCore > 0) multiCore.toDouble() / singleCore else 0.0
    }

    @Volatile
    private var sink: Long = 0

    /** One unit of mixed work. Exposed for tests: the result is deterministic. */
    fun unit(seed: Long, scratch: IntArray): Long {
        var x = seed or 1L
        var acc = 0L
        var f = 1.0
        for (i in 0 until 256) {
            // xorshift: branchy-free integer work
            x = x xor (x shl 13); x = x xor (x ushr 7); x = x xor (x shl 17)
            acc += x and 0xFFFF
            // floating point
            f = sqrt(f * 1.000_001 + (x and 0xFF).toDouble())
            // memory: dependent reads/writes over a small table (fits in L1/L2)
            val idx = (x and (scratch.size - 1).toLong()).toInt()
            scratch[idx] = scratch[idx] + i
            acc += scratch[(idx + i) and (scratch.size - 1)]
        }
        return acc + f.toLong()
    }

    private fun runThread(deadlineNs: Long, seed: Long): Long {
        val scratch = IntArray(4096)
        var units = 0L
        var acc = 0L
        while (System.nanoTime() < deadlineNs) {
            for (k in 0 until 64) acc += unit(seed + units + k, scratch)
            units += 64
        }
        sink = sink xor acc
        return units
    }

    suspend fun run(): Result = withContext(Dispatchers.Default) {
        // Warm-up, so the JIT has compiled the loop before anything is timed.
        runThread(System.nanoTime() + 300_000_000L, 1)
        val single = runThread(System.nanoTime() + RUN_MS * 1_000_000, 7) * 1000 / RUN_MS
        val threads = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val multi = coroutineScope {
            val deadline = System.nanoTime() + RUN_MS * 1_000_000
            (0 until threads).map { t ->
                async(Dispatchers.Default) { runThread(deadline, 100L + t) }
            }.awaitAll().sum() * 1000 / RUN_MS
        }
        Result(singleCore = single / 1000, multiCore = multi / 1000, threads = threads)
    }
}

/**
 * Charging test: samples battery current and voltage once a second while the
 * phone charges, to show what the charger and cable actually deliver. A bad
 * cable or worn port shows up as low or wildly fluctuating power.
 */
object ChargingTester {
    const val DURATION_SEC = 60

    data class Sample(val milliamps: Int, val millivolts: Int) {
        val watts: Double get() = abs(milliamps) * millivolts / 1_000_000.0
    }

    data class Result(
        val samples: List<Sample>,
        val avgWatts: Double,
        val minWatts: Double,
        val maxWatts: Double,
        val stoppedCharging: Boolean
    ) {
        /** Spread relative to the average; a loose cable makes this large. */
        val variation: Double get() = if (avgWatts > 0) (maxWatts - minWatts) / avgWatts else 0.0
    }

    fun summarise(samples: List<Sample>, stoppedCharging: Boolean): Result? {
        val watts = samples.map { it.watts }.filter { it > 0 }
        if (watts.isEmpty()) return null
        return Result(samples, watts.average(), watts.min(), watts.max(), stoppedCharging)
    }

    private fun sticky(context: Context): Intent? =
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

    fun isCharging(context: Context): Boolean {
        val status = sticky(context)?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
    }

    suspend fun run(context: Context, onSample: (Sample, Int) -> Unit): Result? = withContext(Dispatchers.Default) {
        val bm = context.getSystemService(BatteryManager::class.java)
        val samples = mutableListOf<Sample>()
        var stopped = false
        for (second in 1..DURATION_SEC) {
            if (!isActive) break
            if (!isCharging(context)) {
                stopped = true
                break
            }
            val raw = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: Int.MIN_VALUE
            val mv = sticky(context)?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
            if (raw != Int.MIN_VALUE && raw != 0 && mv > 0) {
                val s = Sample(milliamps = raw / 1000, millivolts = mv)
                samples.add(s)
                onSample(s, second)
            }
            delay(1000)
        }
        summarise(samples, stopped)
    }
}

/**
 * Which apps were in use over the last 24 hours, from Usage Access. Android
 * does not let ordinary apps read per-app battery use, but screen-on time per
 * app is the main driver of it and points at the same culprits. Read on
 * demand, shown on screen only.
 */
object AppActivity {
    data class Entry(val packageName: String, val label: String, val foregroundMs: Long, val lastUsedMs: Long)

    fun top(context: Context, limit: Int = 15): List<Entry>? {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val now = System.currentTimeMillis()
        val stats = runCatching {
            usm.queryAndAggregateUsageStats(now - 24 * 3_600_000L, now)
        }.getOrNull() ?: return null
        if (stats.isEmpty()) return null
        val pm = context.packageManager
        return stats.values
            .filter { it.totalTimeInForeground > 60_000 && it.packageName != context.packageName }
            .sortedByDescending { it.totalTimeInForeground }
            .take(limit)
            .map { s ->
                val label = runCatching {
                    val ai: ApplicationInfo = pm.getApplicationInfo(s.packageName, 0)
                    pm.getApplicationLabel(ai).toString()
                }.getOrDefault(s.packageName)
                Entry(s.packageName, label, s.totalTimeInForeground, s.lastTimeUsed)
            }
    }
}
