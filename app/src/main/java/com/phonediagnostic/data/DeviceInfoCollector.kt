package com.phonediagnostic.data

import android.app.ActivityManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.nfc.NfcAdapter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.telephony.CellSignalStrengthCdma
import android.telephony.CellSignalStrengthGsm
import android.telephony.CellSignalStrengthLte
import android.telephony.CellSignalStrengthNr
import android.telephony.CellSignalStrengthTdscdma
import android.telephony.CellSignalStrengthWcdma
import android.telephony.TelephonyManager
import android.opengl.GLES20
import android.os.BatteryManager
import android.os.PowerManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.os.storage.StorageManager
import android.provider.Settings
import android.hardware.display.DisplayManager
import android.view.Display
import com.phonediagnostic.data.elevated.AccessTier
import com.phonediagnostic.data.elevated.ElevatedShell
import java.util.Locale
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import kotlin.math.abs
import kotlin.math.sqrt

class DeviceInfoCollector(private val context: Context) {

    /**
     * Optional privileged reader. When the user has opted into Shizuku or root,
     * the ViewModel sets this and the gated sysfs reads below fall through to it
     * after the direct read is denied. Null — the default and the value in every
     * background service — keeps collection on its normal no-elevation path.
     */
    @Volatile
    var elevated: ElevatedShell? = null
        set(value) {
            if (field !== value) {
                // A different shell can reach different nodes, and the gauge may
                // now be readable where it was not a moment ago.
                elevatedMisses.clear()
                gaugeCapsCache = null
                gaugeCyclesCache = null
            }
            field = value
        }

    /**
     * Paths the elevated shell could not read, with when it last failed. Every
     * elevated read is a process spawn (`su -c cat …`) or a binder round trip,
     * and most misses are nodes this device simply does not have — retrying
     * two dozen of them on every three-second tick was the single most
     * expensive thing the app did with elevated access on.
     */
    private val elevatedMisses = ConcurrentHashMap<String, Long>()

    private class Timed<T>(val value: T, val atMs: Long)

    /** Fuel-gauge capacity and cycle count move over weeks, not seconds. */
    @Volatile
    private var gaugeCapsCache: Timed<GaugeCaps>? = null

    @Volatile
    private var gaugeCyclesCache: Timed<CycleRead?>? = null

    private val hardwareProbe = HardwareProbe(context) { readSystemProperty(it) }

    /** Where the latency probe connects; set from the user's preference. */
    @Volatile
    var latencyTarget: LatencyTarget = LatencyTarget.GATEWAY

    /** A sysfs read plus where it came from: null source means a direct read. */
    private data class NodeRead(val value: String?, val source: AccessTier?)

    /**
     * Reads a sysfs file directly, then through elevated access if that is
     * denied and available, recording which path produced the value so the UI
     * can mark elevated-sourced readings.
     */
    private fun readNodeSourced(path: String): NodeRead {
        val f = File(path)
        if (runCatching { f.canRead() }.getOrDefault(false)) {
            val direct = runCatching { f.readText().trim() }.getOrNull()
            if (!direct.isNullOrBlank()) return NodeRead(direct, null)
        }
        val e = elevated
        if (e != null) {
            val now = SystemClock.elapsedRealtime()
            val missedAt = elevatedMisses[path]
            if (missedAt == null || now - missedAt > ELEVATED_RETRY_MS) {
                val v = e.readFileOrNull(path)
                if (!v.isNullOrBlank()) {
                    elevatedMisses.remove(path)
                    return NodeRead(v, e.tier)
                }
                elevatedMisses[path] = now
            }
        }
        return NodeRead(null, null)
    }

    /** Convenience for callers that only need the value, not its provenance. */
    private fun readNode(path: String): String? = readNodeSourced(path).value

    companion object {

        /** Power-supply nodes vary by vendor; the fuel gauge is not always "battery". */
        private val BATTERY_SUPPLY_DIRS = listOf(
            "/sys/class/power_supply/battery",
            "/sys/class/power_supply/bms",
            "/sys/class/power_supply/max170xx_battery",
            "/sys/class/power_supply/bat"
        )
        private const val LATENCY_PORT = 53
        private const val EXTRA_MAX_CHARGING_CURRENT = "max_charging_current"
        private const val EXTRA_MAX_CHARGING_VOLTAGE = "max_charging_voltage"
        private const val DEFAULT_CHARGING_MICROVOLTS = 5_000_000
        private const val THERMAL_FORECAST_SEC = 10
        private val UFS_PLATFORM_DIRS = listOf("/sys/devices/platform/soc", "/sys/devices/platform")
        private const val UFS_LIFE_GLOB_COMMAND =
            "cat /sys/devices/platform/*/health_descriptor/life_time_estimation_[ab] " +
                "/sys/devices/platform/soc/*/health_descriptor/life_time_estimation_[ab] 2>/dev/null"
        private const val UFS_EOL_GLOB_COMMAND =
            "cat /sys/devices/platform/*/health_descriptor/eol_info " +
                "/sys/devices/platform/soc/*/health_descriptor/eol_info 2>/dev/null"
        private const val WAKEUP_SOURCES_COMMAND =
            "for d in /sys/class/wakeup/*; do echo \"\$(cat \$d/name) \$(cat \$d/active_time_ms)\"; done 2>/dev/null"
        private const val LATENCY_TIMEOUT_MS = 3000
        private const val SENSOR_SAMPLE_MS = 250L
        private const val PROPERTY_TIMEOUT_MS = 500L
        private const val LATENCY_GAP_MS = 120L
        private const val ELEVATED_RETRY_MS = 5 * 60_000L
        private const val GAUGE_CACHE_MS = 60_000L
        private const val MAX_LIVE_SENSORS = 24
        private const val MAX_CORES = 64

        /**
         * `ro.*` build properties cannot change while the process lives, and
         * reading one may cost a `getprop` fork. Read each key at most once.
         */
        private val propertyCache = ConcurrentHashMap<String, String>()

        /** GPU strings are fixed for the life of the process; the probe is not cheap. */
        @Volatile
        private var cachedGpu: GpuInfo? = null
    }

    /**
     * @param sampleSensors when true, briefly registers sensor listeners to capture
     *   live readings. That wakes every sampled sensor, so callers pass false unless
     *   the readings are actually on screen.
     */
    fun collect(networkProbe: Boolean = false, sampleSensors: Boolean = false): FullDeviceReport {
        // A full collect is what Refresh triggers, so give every gated node a
        // fresh chance rather than waiting out the retry window.
        elevatedMisses.clear()
        return FullDeviceReport(
            overview = collectOverview(),
            cpu = collectCpu(),
            gpu = collectGpu(),
            battery = collectBattery(GaugeRead.FRESH),
            memory = collectMemory(),
            storage = collectStorage(),
            display = collectDisplay(),
            network = collectNetwork(networkProbe),
            sensors = collectSensors(live = sampleSensors),
            cameras = collectCameras(),
            thermals = collectThermals(),
            nfc = collectNfc(),
            bluetooth = collectBluetooth(),
            audio = collectAudio(),
            security = collectSecurity(),
            system = collectSystemState(),
            mediaCodecs = MediaCodecs.collect(),
            thermalState = collectThermalState(),
            hardware = hardwareProbe.collect()
        )
    }

    fun collectLive(
        previous: FullDeviceReport,
        networkProbe: Boolean = false,
        sampleSensors: Boolean = false
    ): FullDeviceReport {
        return previous.copy(
            overview = collectOverview(),
            battery = collectBattery(),
            // Kernel extras come from the last full collect; re-reading them every
            // tick could mean an elevated-shell round trip for ZRAM each time.
            memory = collectMemory(kernelExtras = false).withKernelExtrasFrom(previous.memory),
            network = collectNetworkLight(previous.network, networkProbe),
            cpu = readCpuFrequenciesMhz(previous.cpu.cores).let { clocks ->
                previous.cpu.copy(
                    currentFreqMhz = clocks.mhz,
                    freqCoreIndices = clocks.cores,
                    clockSource = clocks.source?.name ?: previous.cpu.clockSource
                )
            },
            // Keep the previously captured readings when we are not re-sampling.
            sensors = if (sampleSensors) collectSensors(live = true) else previous.sensors,
            thermals = collectThermals(),
            thermalState = collectThermalState(),
            // Wake sources are a full-collect read; the clocks are free to refresh.
            system = previous.system.withClocks(),
            // Cheap, and the user may toggle a radio or plug in headphones mid-session.
            nfc = collectNfc(),
            bluetooth = collectBluetooth(),
            audio = collectAudio()
        )
    }

    /**
     * Battery + memory only. Used by the background monitor and the load test,
     * which sample often and must not pay for cameras, sensors, GPU or storage.
     */
    fun collectSample(): MetricSample {
        val battery = collectBattery(GaugeRead.SKIP)
        val memory = collectMemory(kernelExtras = false)
        return MetricSample(
            timestampMs = System.currentTimeMillis(),
            batteryPct = battery.level,
            batteryTempC = battery.temperature,
            ramUsedMb = memory.usedRamMb,
            ramTotalMb = memory.totalRamMb,
            charging = battery.isCharging
        )
    }

    /** Everything but uptime is fixed until reboot, and this runs on every live tick. */
    private fun collectOverview(): DeviceOverview {
        val uptimeMillis = SystemClock.elapsedRealtime()
        val hours = TimeUnit.MILLISECONDS.toHours(uptimeMillis)
        val minutes = TimeUnit.MILLISECONDS.toMinutes(uptimeMillis) % 60
        return staticOverview.copy(uptime = "${hours}h ${minutes}m")
    }

    private val staticOverview: DeviceOverview by lazy { readStaticOverview() }

    private fun readStaticOverview(): DeviceOverview {
        val kernel = try {
            File("/proc/version").readText().trim().take(120)
        } catch (_: Exception) {
            System.getProperty("os.version").orEmpty()
        }

        return DeviceOverview(
            manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() },
            model = Build.MODEL,
            brand = Build.BRAND.replaceFirstChar { it.uppercase() },
            device = Build.DEVICE,
            product = Build.PRODUCT,
            androidVersion = Build.VERSION.RELEASE,
            apiLevel = Build.VERSION.SDK_INT,
            buildId = Build.ID,
            securityPatch = Build.VERSION.SECURITY_PATCH,
            uptime = "",
            fingerprint = Build.FINGERPRINT.orEmpty(),
            board = Build.BOARD.orEmpty(),
            bootloader = Build.BOOTLOADER.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            host = Build.HOST.orEmpty(),
            tags = Build.TAGS.orEmpty(),
            type = Build.TYPE.orEmpty(),
            kernelVersion = kernel,
            radioVersion = try { Build.getRadioVersion().orEmpty() } catch (_: Exception) { "" }
        )
    }

    private fun collectCpu(): CpuInfo {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val abis = Build.SUPPORTED_ABIS.toList()
        val arch = when {
            abis.any { it.contains("arm64") } -> "ARM64"
            abis.any { it.contains("armeabi") } -> "ARM"
            abis.any { it.contains("x86_64") } -> "x86_64"
            abis.any { it.contains("x86") } -> "x86"
            else -> "Unknown"
        }
        val hardware = Build.HARDWARE.ifBlank { "Unknown" }
        val boardPlatform = readSystemProperty("ro.board.platform")
            .ifBlank { readSystemProperty("ro.mediatek.platform") }
            .ifBlank { readSystemProperty("ro.soc.model") }
            .ifBlank { readSystemProperty("ro.product.board") }
            .ifBlank { hardware }
        val cpuinfo = try { File("/proc/cpuinfo").readText() } catch (_: Exception) { "" }
        val processor = resolveProcessorName(cpuinfo.lines(), hardware, boardPlatform)
        val clocks = readCpuFrequenciesMhz(cores)
        val (minF, maxF, rangeSource) = readCpuFreqRangeMhz()
        val clusters = DeepProbes.cpuClusters(::readNode, cores)
        val online = DeepProbes.onlineCores(::readNode)
        val coreMax = DeepProbes.coreMaxMhz(clusters)
        // cpu0 is normally a little core, so its policy alone understates the
        // peak; take the fastest cluster's.
        val peak = listOfNotNull(maxF, coreMax.values.maxOrNull()).maxOrNull()
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            knownValue(Build.SOC_MANUFACTURER) to knownValue(Build.SOC_MODEL)
        } else {
            "" to ""
        }
        return CpuInfo(
            cores = cores, architecture = arch, supportedAbis = abis,
            hardware = hardware, processor = processor, boardPlatform = boardPlatform,
            currentFreqMhz = clocks.mhz, minFreqMhz = minF, maxFreqMhz = peak,
            clockSource = (clocks.source ?: rangeSource)?.name,
            governors = DeepProbes.cpuGovernors(clusters),
            availableFreqMhz = DeepProbes.availableFreqMhz(clusters),
            onlineCores = online,
            topologyHint = DeepProbes.topologyHint(clusters, cores),
            freqCoreIndices = clocks.cores,
            coreMaxMhz = coreMax,
            coreNames = DeepProbes.cpuCoreNames(cpuinfo),
            features = DeepProbes.cpuFeatures(cpuinfo),
            socManufacturer = soc.first,
            socModel = soc.second
        )
    }

    /** Build fields read "unknown" when the vendor left them unset. */
    private fun knownValue(value: String?): String =
        value.orEmpty().takeUnless { it.isBlank() || it.equals(Build.UNKNOWN, ignoreCase = true) }.orEmpty()

    private fun resolveProcessorName(cpuinfo: List<String>, hardware: String, boardPlatform: String): String {
        fun valueFor(prefix: String): String? {
            val line = cpuinfo.firstOrNull { it.startsWith(prefix) } ?: return null
            return line.substringAfter(":").trim().takeIf { it.isNotBlank() }
        }
        val fromCpuinfo = listOfNotNull(
            valueFor("model name"), valueFor("Model Name"), valueFor("Hardware"), valueFor("Processor")
        ).firstOrNull { c -> c.isNotBlank() && c != "0" && !c.matches(Regex("^\\d+$")) }
        val fromProps = listOf(
            readSystemProperty("ro.soc.model"), readSystemProperty("ro.chipname"), boardPlatform, hardware
        ).firstOrNull { p ->
            p.isNotBlank() && !p.equals("qcom", true) && !p.equals("unknown", true) && p != "0"
        }
        return fromCpuinfo ?: fromProps ?: hardware.ifBlank { boardPlatform }.ifBlank { "Unknown" }
    }

    private fun readSystemProperty(key: String): String =
        propertyCache.getOrPut(key) { readSystemPropertyUncached(key) }

    private fun readSystemPropertyUncached(key: String): String {
        // Fast path: the framework accessor costs no fork. Blocked on some builds,
        // in which case we fall through to getprop.
        runCatching {
            val getter = Class.forName("android.os.SystemProperties")
                .getMethod("get", String::class.java)
            val value = getter.invoke(null, key) as? String
            if (!value.isNullOrBlank()) return value.trim()
        }

        var process: Process? = null
        return try {
            process = Runtime.getRuntime().exec(arrayOf("getprop", key))
            val value = BufferedReader(InputStreamReader(process.inputStream)).use {
                it.readLine()?.trim().orEmpty()
            }
            process.waitFor(PROPERTY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            value
        } catch (_: Exception) {
            ""
        } finally {
            // Without this the pipes stay open and repeated collection exhausts
            // the process file-descriptor limit.
            process?.let { p ->
                runCatching { p.outputStream.close() }
                runCatching { p.errorStream.close() }
                p.destroy()
            }
        }
    }

    /** Current clocks in MHz with the core each belongs to, and the elevated tier used if any. */
    private class CoreClocks(val mhz: List<Int>, val cores: List<Int>, val source: AccessTier?)

    /**
     * Reads each core's current clock. Offline cores have no cpufreq node and
     * are skipped, so the core numbers are returned alongside the readings.
     */
    private fun readCpuFrequenciesMhz(coreCount: Int): CoreClocks {
        val mhz = ArrayList<Int>()
        val cores = ArrayList<Int>()
        var source: AccessTier? = null
        for (i in 0 until coreCount.coerceIn(1, MAX_CORES)) {
            val r = readNodeSourced("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            val khz = r.value?.toLongOrNull() ?: continue
            if (r.source != null) source = r.source
            mhz.add((khz / 1000L).toInt())
            cores.add(i)
        }
        return CoreClocks(mhz, cores, source)
    }

    private fun readCpuFreqRangeMhz(): Triple<Int?, Int?, AccessTier?> {
        var min: Long? = null
        var max: Long? = null
        var source: AccessTier? = null
        for (p in listOf(
            "/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_min_freq",
            "/sys/devices/system/cpu/cpu0/cpufreq/scaling_min_freq",
            "/sys/devices/system/cpu/cpufreq/policy0/cpuinfo_min_freq"
        )) {
            val r = readNodeSourced(p); min = r.value?.toLongOrNull()
            if (min != null) { if (r.source != null) source = r.source; break }
        }
        for (p in listOf(
            "/sys/devices/system/cpu/cpu0/cpufreq/cpuinfo_max_freq",
            "/sys/devices/system/cpu/cpu0/cpufreq/scaling_max_freq",
            "/sys/devices/system/cpu/cpufreq/policy0/cpuinfo_max_freq"
        )) {
            val r = readNodeSourced(p); max = r.value?.toLongOrNull()
            if (max != null) { if (r.source != null) source = r.source; break }
        }
        return Triple(min?.let { (it / 1000L).toInt() }, max?.let { (it / 1000L).toInt() }, source)
    }

    private fun collectGpu(): GpuInfo {
        cachedGpu?.let { return it }
        var renderer = "Unknown"; var vendor = "Unknown"; var version = "Unknown"
        try {
            val egl = EGLContext.getEGL() as EGL10
            val display: EGLDisplay = egl.eglGetDisplay(EGL10.EGL_DEFAULT_DISPLAY)
            egl.eglInitialize(display, IntArray(2))
            val configs = arrayOfNulls<EGLConfig>(1)
            val numConfig = IntArray(1)
            egl.eglChooseConfig(display, intArrayOf(EGL10.EGL_RENDERABLE_TYPE, 4, EGL10.EGL_NONE), configs, 1, numConfig)
            if (numConfig[0] > 0) {
                val ctx = egl.eglCreateContext(display, configs[0], EGL10.EGL_NO_CONTEXT, intArrayOf(0x3098, 2, EGL10.EGL_NONE))
                egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, ctx)
                renderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown"
                vendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown"
                version = GLES20.glGetString(GLES20.GL_VERSION) ?: "Unknown"
                // Unbind before destroying, or the context stays alive on some drivers.
                egl.eglMakeCurrent(
                    display,
                    EGL10.EGL_NO_SURFACE,
                    EGL10.EGL_NO_SURFACE,
                    EGL10.EGL_NO_CONTEXT
                )
                egl.eglDestroyContext(display, ctx)
            }
            egl.eglTerminate(display)
        } catch (_: Exception) {}
        val info = GpuInfo(renderer, vendor, version)
        if (renderer != "Unknown") cachedGpu = info
        return info
    }

    /** How much effort [collectBattery] spends on the fuel gauge's sysfs nodes. */
    enum class GaugeRead {
        /** Level, temperature and current only — for samplers that show nothing else. */
        SKIP,

        /** Capacity and cycle count, re-read at most once a minute. */
        CACHED,

        /** Capacity and cycle count, read now. */
        FRESH
    }

    /** Public so the background monitor can sample it without a full collect. */
    fun collectBattery(gauge: GaugeRead = GaugeRead.CACHED): BatteryInfo {
        val freshGauge = gauge == GaugeRead.FRESH
        val batteryStatus = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryStatus?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryStatus?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100 / scale.toFloat()).toInt() else -1
        val status = when (batteryStatus?.getIntExtra(BatteryManager.EXTRA_STATUS, -1)) {
            BatteryManager.BATTERY_STATUS_CHARGING -> "Charging"
            BatteryManager.BATTERY_STATUS_DISCHARGING -> "Discharging"
            BatteryManager.BATTERY_STATUS_FULL -> "Full"
            BatteryManager.BATTERY_STATUS_NOT_CHARGING -> "Not Charging"
            else -> "Unknown"
        }
        val health = when (batteryStatus?.getIntExtra(BatteryManager.EXTRA_HEALTH, -1)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Overheat"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Dead"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over Voltage"
            BatteryManager.BATTERY_HEALTH_COLD -> "Cold"
            BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> "Failure"
            else -> "Unknown"
        }
        val temperature = (batteryStatus?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val voltage = batteryStatus?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val technology = batteryStatus?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "Unknown"
        val plugged = batteryStatus?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val powerSource = when (plugged) {
            BatteryManager.BATTERY_PLUGGED_AC -> "AC"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            else -> "Battery"
        }
        val isCharging = status == "Charging" || status == "Full"
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val currentNowMa = bm?.let { normalizeBatteryCurrentMa(it.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)) }
        val currentAvgMa = bm?.let { normalizeBatteryCurrentMa(it.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_AVERAGE)) }
        // BATTERY_PROPERTY_CAPACITY reports a percentage, not mAh, so it is not
        // usable as a capacity figure; design capacity comes from build props below.
        val chargeCounter = bm?.let {
            val v = it.getLongProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER)
            if (v == Long.MIN_VALUE || v == 0L) null else v
        }
        // Design capacity from system props when available
        val designMah = listOf(
            readSystemProperty("ro.battery.capacity"),
            readSystemProperty("persist.sys.battery.capacity")
        ).firstNotNullOfOrNull { it.toIntOrNull()?.takeIf { n -> n > 500 } }

        val now = SystemClock.elapsedRealtime()
        val caps = when {
            gauge == GaugeRead.SKIP -> GaugeCaps(null, null, null)
            else -> gaugeCapsCache?.takeIf { !freshGauge && now - it.atMs < GAUGE_CACHE_MS }?.value
                ?: readBatteryGaugeCaps().also { gaugeCapsCache = Timed(it, now) }
        }
        val fullMah = caps.fullMah
        val designGaugeMah = caps.designMah
        // Only claim a health figure when the gauge gives both halves of it and
        // the ratio is physically sensible. A gauge that has not learned yet can
        // report full > design, which is not 112% of a new battery.
        val healthPct = if (fullMah != null && designGaugeMah != null && designGaugeMah > 0) {
            ((fullMah * 100.0) / designGaugeMah).toInt().takeIf { it in 1..100 }
        } else null
        val healthSource = if (healthPct != null) caps.source?.name else null

        // Public since API 34, delivered on the battery-changed broadcast — but
        // several vendors (Samsung among them) never populate it, so when it is
        // absent fall back to the gauge's own cycle node, which elevated access
        // can reach. Only the kernel-standard POWER_SUPPLY_CYCLE_COUNT is used,
        // as its unit is plainly cycles; vendor-scaled nodes are not, to avoid
        // showing a wrong number.
        val broadcastCycles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            batteryStatus?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it > 0 }
        } else null
        val gaugeCycles = if (broadcastCycles == null && gauge != GaugeRead.SKIP) {
            val cached = gaugeCyclesCache?.takeIf { !freshGauge && now - it.atMs < GAUGE_CACHE_MS }
            if (cached != null) {
                cached.value
            } else {
                readBatteryCycleCount().also { gaugeCyclesCache = Timed(it, now) }
            }
        } else null
        val cycleCount = broadcastCycles ?: gaugeCycles?.count
        val cycleSource = if (broadcastCycles == null) gaugeCycles?.source?.name else null

        // Not public API, but sent by AOSP's BatteryService and read by Settings.
        // A charger that reports current without voltage is assumed to be 5 V,
        // as Settings does.
        val chargerWatts = if (plugged != 0) {
            val microAmps = batteryStatus?.getIntExtra(EXTRA_MAX_CHARGING_CURRENT, 0) ?: 0
            val microVolts = (batteryStatus?.getIntExtra(EXTRA_MAX_CHARGING_VOLTAGE, 0) ?: 0)
                .takeIf { it > 0 } ?: DEFAULT_CHARGING_MICROVOLTS
            if (microAmps > 0) {
                ((microAmps / 1_000_000f) * (microVolts / 1_000_000f)).takeIf { it in 0.5f..300f }
            } else null
        } else null

        val tracker = BatteryCapacityTracker.get(context)
        runCatching { tracker.observe(isCharging && status != "Full", batteryPct, chargeCounter) }

        return BatteryInfo(
            measuredCapacity = tracker.latest(),
            capacityHistory = tracker.history(),
            level = batteryPct, status = status, health = health, temperature = temperature,
            voltage = voltage, technology = technology, isCharging = isCharging,
            powerSource = powerSource, currentNowMa = currentNowMa, currentAvgMa = currentAvgMa,
            capacityMah = designMah ?: designGaugeMah, chargeCounterUah = chargeCounter,
            fullChargeMah = fullMah, designChargeMah = designGaugeMah,
            capacityHealthPercent = healthPct, cycleCount = cycleCount,
            healthSource = healthSource, cycleSource = cycleSource,
            chargerMaxWatts = chargerWatts,
            chargeTimeRemainingMs = if (isCharging && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                // -1 when the system has no estimate yet; 0 once full.
                try { bm?.computeChargeTimeRemaining()?.takeIf { it > 0L } } catch (_: Exception) { null }
            } else null,
            powerSaveMode = try {
                (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.isPowerSaveMode == true
            } catch (_: Exception) {
                false
            },
            energyMwh = bm?.getLongProperty(BatteryManager.BATTERY_PROPERTY_ENERGY_COUNTER)
                ?.takeIf { it != Long.MIN_VALUE && it > 0L }
                ?.let { (it / 1_000_000L).toInt() }
                ?.takeIf { it in 1..200_000 }
        )
    }

    /** Full/design capacity in mAh plus the tier that produced them (null = direct). */
    private data class GaugeCaps(val fullMah: Int?, val designMah: Int?, val source: AccessTier?)

    /** A charge-cycle count plus where it came from. */
    private data class CycleRead(val count: Int, val source: AccessTier?)

    // Reading µAh: a few devices report mAh directly, so anything too small to be
    // a µAh figure is treated as already mAh; then bounds-check the result.
    private fun normalizeCapacityMah(raw: Long): Int? {
        if (raw <= 0L) return null
        val mah = if (raw > 100_000L) (raw / 1000L).toInt() else raw.toInt()
        return mah.takeIf { it in 100..30_000 }
    }

    /**
     * Full-charge and design capacity in mAh from the power-supply fuel gauge.
     *
     * Vendors disagree on both the node name and the supply directory, hence the
     * candidate lists. Many devices deny an untrusted app read access here under
     * SELinux — that is what elevated access is for — and some (Samsung) block
     * the discrete nodes but leave the aggregate `uevent` readable, so it is
     * tried as a second source. Returning all-null is still an expected outcome
     * on hardware that locks everything down; the UI says so instead of guessing.
     */
    private fun readBatteryGaugeCaps(): GaugeCaps {
        var source: AccessTier? = null
        fun note(s: AccessTier?) { if (s != null) source = s }

        fun readDiscrete(names: List<String>): Int? {
            for (dir in BATTERY_SUPPLY_DIRS) {
                for (name in names) {
                    val r = readNodeSourced("$dir/$name")
                    val mah = r.value?.toLongOrNull()?.let { normalizeCapacityMah(it) } ?: continue
                    note(r.source)
                    return mah
                }
            }
            return null
        }

        var full = readDiscrete(listOf("charge_full", "energy_full", "battery_full_capacity"))
        var design = readDiscrete(listOf("charge_full_design", "energy_full_design", "battery_design_capacity"))

        // Fill anything still missing from the aggregate uevent dump.
        if (full == null || design == null) {
            val (props, ueSource) = readBatteryUevent()
            if (full == null) {
                full = firstProp(props, "POWER_SUPPLY_CHARGE_FULL", "POWER_SUPPLY_ENERGY_FULL")
                    ?.let { normalizeCapacityMah(it) }?.also { note(ueSource) }
            }
            if (design == null) {
                design = firstProp(props, "POWER_SUPPLY_CHARGE_FULL_DESIGN", "POWER_SUPPLY_ENERGY_FULL_DESIGN")
                    ?.let { normalizeCapacityMah(it) }?.also { note(ueSource) }
            }
        }
        return GaugeCaps(full, design, source)
    }

    /** Kernel-standard charge cycles from the gauge, when the broadcast omits them. */
    private fun readBatteryCycleCount(): CycleRead? {
        for (dir in BATTERY_SUPPLY_DIRS) {
            val r = readNodeSourced("$dir/cycle_count")
            val n = r.value?.toIntOrNull()?.takeIf { it > 0 }
            if (n != null) return CycleRead(n, r.source)
        }
        val (props, ueSource) = readBatteryUevent()
        val n = props["POWER_SUPPLY_CYCLE_COUNT"]?.toIntOrNull()?.takeIf { it > 0 }
        return n?.let { CycleRead(it, ueSource) }
    }

    /** Parses the aggregate `uevent` (KEY=value per line) from the first readable supply dir. */
    private fun readBatteryUevent(): Pair<Map<String, String>, AccessTier?> {
        for (dir in BATTERY_SUPPLY_DIRS) {
            val r = readNodeSourced("$dir/uevent")
            val text = r.value ?: continue
            val props = text.lineSequence().mapNotNull { line ->
                val i = line.indexOf('=')
                if (i <= 0) null else line.substring(0, i).trim() to line.substring(i + 1).trim()
            }.toMap()
            if (props.isNotEmpty()) return props to r.source
        }
        return emptyMap<String, String>() to null
    }

    private fun firstProp(props: Map<String, String>, vararg keys: String): Long? =
        keys.firstNotNullOfOrNull { props[it]?.toLongOrNull()?.takeIf { v -> v > 0L } }

    /**
     * Converts the platform's microamp reading to milliamps.
     *
     * Sign is preserved so the UI can show direction: the common Linux
     * power-supply convention is positive while charging and negative while
     * discharging. [BatteryManager.BATTERY_PROPERTY_CURRENT_NOW] follows that
     * on most devices; a few vendors invert it, which is why the Battery
     * screen also shows the charging status from the sticky broadcast.
     *
     * Returns null for unknown (Int.MIN_VALUE), exactly zero, or sub-mA noise.
     */
    private fun normalizeBatteryCurrentMa(rawUa: Int): Int? {
        if (rawUa == Int.MIN_VALUE || rawUa == 0) return null
        val ma = rawUa / 1000
        // Keep the sign; drop only the pure sub-mA band around zero.
        return if (ma == 0 && abs(rawUa) < 1000) null else ma
    }

    /**
     * Public so the background monitor can sample it without a full collect.
     * Frequent samplers pass [kernelExtras] = false to skip /proc/meminfo and
     * ZRAM, which they never show.
     */
    fun collectMemory(kernelExtras: Boolean = true): MemoryInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalMb = memInfo.totalMem / (1024 * 1024)
        val availableMb = memInfo.availMem / (1024 * 1024)
        val usedMb = (totalMb - availableMb).coerceAtLeast(0)
        val percent = if (totalMb > 0) ((usedMb * 100) / totalMb).toInt() else 0
        val thresholdMb = memInfo.threshold / (1024 * 1024)
        val low = memInfo.lowMemory
        val hint = when {
            low -> "Under memory pressure — system is freeing caches"
            availableMb <= thresholdMb * 2 -> "Available is near the system threshold"
            percent >= 75 -> "Normal when idle — Android keeps apps cached for speed"
            else -> "Healthy headroom"
        }
        val extra = if (kernelExtras) DeepProbes.meminfoExtras(::readNode) else DeepProbes.MemExtras.NONE
        return MemoryInfo(
            totalRamMb = totalMb, availableRamMb = availableMb, usedRamMb = usedMb,
            usagePercent = percent, thresholdMb = thresholdMb, isLowMemory = low, statusHint = hint,
            cachedMb = extra.cachedMb, buffersMb = extra.buffersMb,
            swapTotalMb = extra.swapTotalMb, swapFreeMb = extra.swapFreeMb,
            zramMb = extra.zramMb, kernelActiveMb = extra.activeMb
        )
    }

    private fun MemoryInfo.withKernelExtrasFrom(previous: MemoryInfo) = copy(
        cachedMb = previous.cachedMb,
        buffersMb = previous.buffersMb,
        swapTotalMb = previous.swapTotalMb,
        swapFreeMb = previous.swapFreeMb,
        zramMb = previous.zramMb,
        kernelActiveMb = previous.kernelActiveMb
    )

    private fun collectStorage(): StorageInfo {
        val dataDir = Environment.getDataDirectory()
        val stat = StatFs(dataDir.path)
        val totalBytes = stat.totalBytes
        val freeBytes = stat.availableBytes
        val usedBytes = totalBytes - freeBytes
        val totalGb = totalBytes / (1024.0 * 1024 * 1024)
        val freeGb = freeBytes / (1024.0 * 1024 * 1024)
        val usedGb = usedBytes / (1024.0 * 1024 * 1024)
        val percent = if (totalBytes > 0) ((usedBytes * 100) / totalBytes).toInt() else 0
        val externalState = try { Environment.getExternalStorageState() } catch (_: Exception) { "unknown" }
        val flash = readFlashHealth()
        return StorageInfo(
            totalInternalGb = totalGb, freeInternalGb = freeGb, usedInternalGb = usedGb,
            usagePercent = percent, volumes = collectVolumes(),
            dataDirectory = dataDir.absolutePath, cacheDirectory = context.cacheDir.absolutePath,
            filesDirectory = context.filesDir.absolutePath, externalStorageState = externalState,
            emulatedExternal = Environment.isExternalStorageEmulated(),
            storageType = flash.type, lifeUsed = flash.lifeUsed, preEol = flash.preEol,
            healthSource = flash.source?.name
        )
    }

    private data class FlashHealth(
        val type: String,
        val lifeUsed: String? = null,
        val preEol: String? = null,
        val source: AccessTier? = null
    )

    /** Flash type from the block devices present, plus JEDEC wear where readable. */
    private fun readFlashHealth(): FlashHealth {
        val type = when {
            File("/sys/block/sda").exists() -> "UFS"
            File("/sys/block/mmcblk0").exists() -> "eMMC"
            File("/sys/block/nvme0n1").exists() -> "NVMe"
            else -> ""
        }
        return when (type) {
            "eMMC" -> {
                val life = readNodeSourced("/sys/block/mmcblk0/device/life_time")
                val eol = readNodeSourced("/sys/block/mmcblk0/device/pre_eol_info")
                FlashHealth(
                    type,
                    DeepProbes.storageLifeUsed(life.value),
                    DeepProbes.storagePreEol(eol.value),
                    life.source ?: eol.source
                )
            }
            "UFS" -> readUfsHealth()
            else -> FlashHealth(type)
        }
    }

    /**
     * The UFS controller's sysfs directory is SoC-specific (…/soc/1d84000.ufshc,
     * …/13100000.ufs), so search the platform bus for a health_descriptor.
     */
    private fun readUfsHealth(): FlashHealth {
        val dirs = UFS_PLATFORM_DIRS.flatMap { base ->
            runCatching { File(base).listFiles()?.toList() }.getOrNull().orEmpty()
                .map { File(it, "health_descriptor") }
                .filter { runCatching { it.isDirectory }.getOrDefault(false) }
        }
        for (dir in dirs) {
            val a = readNodeSourced("${dir.path}/life_time_estimation_a")
            val b = readNodeSourced("${dir.path}/life_time_estimation_b")
            val eol = readNodeSourced("${dir.path}/eol_info")
            val life = DeepProbes.storageLifeUsed(listOfNotNull(a.value, b.value).joinToString(" "))
            val preEol = DeepProbes.storagePreEol(eol.value)
            if (life != null || preEol != null) {
                return FlashHealth("UFS", life, preEol, a.source ?: b.source ?: eol.source)
            }
        }
        // Listing the platform bus is usually denied to apps; a shell glob is not.
        val e = elevated ?: return FlashHealth("UFS")
        val life = e.exec(UFS_LIFE_GLOB_COMMAND)
        val eol = e.exec(UFS_EOL_GLOB_COMMAND)?.lineSequence()?.firstOrNull()
        val lifeUsed = DeepProbes.storageLifeUsed(life)
        val preEol = DeepProbes.storagePreEol(eol)
        return if (lifeUsed != null || preEol != null) {
            FlashHealth("UFS", lifeUsed, preEol, e.tier)
        } else {
            FlashHealth("UFS")
        }
    }

    private fun collectSystemState(): SystemState {
        val reason = readNodeSourced("/sys/kernel/wakeup_reasons/last_resume_reason")
        val (wakeLines, wakeTier) = readWakeSourceLines()
        val top = DeepProbes.topWakeSources(wakeLines).map { (name, ms) -> WakeSource(name, ms) }
        return SystemState(
            lastWakeReason = reason.value?.lineSequence()?.firstOrNull()?.takeIf { it.isNotBlank() },
            topWakeSources = top,
            wakeSource = (wakeTier ?: reason.source)?.takeIf { top.isNotEmpty() || reason.value != null }?.name
        ).withClocks()
    }

    private fun SystemState.withClocks(): SystemState {
        val sinceBoot = SystemClock.elapsedRealtime()
        val awake = SystemClock.uptimeMillis()
        return copy(
            sinceBootMs = sinceBoot,
            awakeMs = awake,
            deepSleepPercent = DeepProbes.deepSleepPercent(sinceBoot, awake)
        )
    }

    /** "name active_time_ms" per wakeup source, read directly or through elevated access. */
    private fun readWakeSourceLines(): Pair<String?, AccessTier?> {
        val direct = runCatching {
            File("/sys/class/wakeup").listFiles()?.mapNotNull { dir ->
                val name = runCatching { File(dir, "name").readText().trim() }.getOrNull()
                val ms = runCatching { File(dir, "active_time_ms").readText().trim() }.getOrNull()
                if (name.isNullOrBlank() || ms.isNullOrBlank()) null else "$name $ms"
            }
        }.getOrNull()
        if (!direct.isNullOrEmpty()) return direct.joinToString("\n") to null
        val e = elevated ?: return null to null
        val out = e.exec(WAKEUP_SOURCES_COMMAND)
        return if (out.isNullOrBlank()) null to null else out to e.tier
    }

    private fun collectThermalState(): ThermalState {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return ThermalState()
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return ThermalState()
        return try {
            ThermalState(
                status = DeepProbes.thermalStatusName(pm.currentThermalStatus),
                headroom = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    // NaN when unsupported or when polled more than once a second.
                    pm.getThermalHeadroom(THERMAL_FORECAST_SEC).takeIf { !it.isNaN() && it >= 0f }
                } else null
            )
        } catch (_: Exception) {
            ThermalState()
        }
    }

    private fun collectVolumes(): List<StorageVolumeInfo> {
        val result = ArrayList<StorageVolumeInfo>()
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
        if (sm != null) {
            for (volume in sm.storageVolumes) {
                val desc = try { volume.getDescription(context) } catch (_: Exception) {
                    if (volume.isPrimary) "Internal shared storage" else "Storage"
                }
                val state = volume.state ?: "unknown"
                val path = try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) volume.directory?.absolutePath ?: ""
                    else @Suppress("DEPRECATION") volume.javaClass.getMethod("getPath").invoke(volume) as? String ?: ""
                } catch (_: Exception) { "" }
                var total = 0L; var free = 0L
                if (path.isNotBlank() && state == Environment.MEDIA_MOUNTED) {
                    try { val s = StatFs(path); total = s.totalBytes; free = s.availableBytes } catch (_: Exception) {}
                }
                result.add(StorageVolumeInfo(
                    name = desc, path = path.ifBlank { "(path unavailable)" },
                    description = buildString {
                        append(if (volume.isPrimary) "Primary" else "Secondary")
                        if (volume.isRemovable) append(" · Removable")
                        if (volume.isEmulated) append(" · Emulated")
                    },
                    totalBytes = total, freeBytes = free, usedBytes = (total - free).coerceAtLeast(0),
                    isRemovable = volume.isRemovable, isPrimary = volume.isPrimary, state = state
                ))
            }
        }
        return result
    }

    /**
     * Reads the panel through [DisplayManager] rather than the deprecated
     * `WindowManager.getDefaultDisplay`. The usual replacement, `WindowMetrics`,
     * needs a visual context, and this collector deliberately holds the
     * application context so the background monitor can share one instance.
     *
     * [Display.Mode.physicalWidth] is also a better answer than the old
     * `getRealMetrics`: it reports the panel's own resolution rather than
     * whatever the current window happens to occupy, which is what a
     * diagnostics readout should show.
     */
    @Suppress("DEPRECATION") // HdrCapabilities.supportedHdrTypes; see below.
    private fun collectDisplay(): DisplayInfo {
        val metrics = context.resources.displayMetrics
        val display = try {
            (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
                ?.getDisplay(Display.DEFAULT_DISPLAY)
        } catch (_: Exception) {
            null
        }

        val mode = try { display?.mode } catch (_: Exception) { null }
        // Fall back to the window's metrics when the panel will not describe itself.
        val widthPx = mode?.physicalWidth?.takeIf { it > 0 } ?: metrics.widthPixels
        val heightPx = mode?.physicalHeight?.takeIf { it > 0 } ?: metrics.heightPixels
        val refresh = try { display?.refreshRate ?: 60f } catch (_: Exception) { 60f }

        // xdpi/ydpi are the physical dot pitch, so pairing them with the panel's
        // own pixel count gives the diagonal in inches.
        val xdpi = metrics.xdpi.takeIf { it > 0f } ?: metrics.densityDpi.toFloat()
        val ydpi = metrics.ydpi.takeIf { it > 0f } ?: metrics.densityDpi.toFloat()
        val wIn = widthPx / xdpi.toDouble()
        val hIn = heightPx / ydpi.toDouble()

        // Modes at other resolutions would list rates the user cannot get
        // without also changing resolution, so keep only the current one's.
        val rates = try {
            display?.supportedModes.orEmpty()
                .filter { mode == null || (it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight) }
                .map { it.refreshRate }
                .distinctBy { Math.round(it) }
                .sorted()
        } catch (_: Exception) {
            emptyList()
        }
        // supportedHdrTypes moved to Display.Mode in API 34, but the old
        // accessor still answers for the current mode and covers API 26-33.
        val hdr = try {
            display?.hdrCapabilities?.supportedHdrTypes?.toList().orEmpty()
                .mapNotNull { hdrTypeName(it) }
                .distinct()
        } catch (_: Exception) {
            emptyList()
        }
        val wideGamut = try { display?.isWideColorGamut == true } catch (_: Exception) { false }
        val hdrNits = try {
            display?.hdrCapabilities?.desiredMaxLuminance?.takeIf { it > 0f && it < 20_000f }
        } catch (_: Exception) {
            null
        }
        val modes = try {
            display?.supportedModes.orEmpty()
                .groupBy { it.physicalWidth to it.physicalHeight }
                .entries
                .sortedByDescending { (size, _) -> size.first.toLong() * size.second }
                .map { (size, sameSize) ->
                    val hz = sameSize.map { Math.round(it.refreshRate) }.distinct().sorted()
                    "${size.first}×${size.second} @ ${hz.joinToString("/")} Hz"
                }
        } catch (_: Exception) {
            emptyList()
        }
        val orientation = when (context.resources.configuration.orientation) {
            Configuration.ORIENTATION_PORTRAIT -> "Portrait"
            Configuration.ORIENTATION_LANDSCAPE -> "Landscape"
            else -> ""
        }

        return DisplayInfo(
            widthPx = widthPx,
            heightPx = heightPx,
            densityDpi = metrics.densityDpi,
            density = metrics.density,
            refreshRate = refresh,
            screenSizeInches = sqrt(wIn * wIn + hIn * hIn),
            supportedRefreshRatesHz = rates,
            hdrFormats = hdr,
            wideColorGamut = wideGamut,
            orientation = orientation,
            hdrMaxNits = hdrNits,
            modes = modes
        )
    }

    private fun hdrTypeName(type: Int): String? = when (type) {
        Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION -> "Dolby Vision"
        Display.HdrCapabilities.HDR_TYPE_HDR10 -> "HDR10"
        Display.HdrCapabilities.HDR_TYPE_HLG -> "HLG"
        Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS -> "HDR10+"
        else -> null
    }

    private fun collectNfc(): NfcInfo {
        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC)) return NfcInfo()
        val enabled = try {
            NfcAdapter.getDefaultAdapter(context)?.isEnabled == true
        } catch (_: Exception) {
            false
        }
        return NfcInfo(present = true, enabled = enabled)
    }

    private fun collectBluetooth(): BluetoothInfo {
        val pm = context.packageManager
        if (!pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)) return BluetoothInfo()
        // The global setting rather than BluetoothAdapter.isEnabled: the adapter
        // call needs the BLUETOOTH permission up to Android 11, this needs none.
        // 1 is on, 2 is on-despite-airplane-mode.
        val enabled = try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.BLUETOOTH_ON, 0) != 0
        } catch (_: Exception) {
            false
        }
        return BluetoothInfo(
            present = true,
            enabled = enabled,
            bleSupported = pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
        )
    }

    private fun collectAudio(): AudioInfo {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return AudioInfo()
        fun kinds(flag: Int): List<String> = try {
            am.getDevices(flag).mapNotNull { audioDeviceName(it.type) }.distinct()
        } catch (_: Exception) {
            emptyList()
        }
        return AudioInfo(
            outputDevices = kinds(AudioManager.GET_DEVICES_OUTPUTS),
            inputDevices = kinds(AudioManager.GET_DEVICES_INPUTS)
        )
    }

    /** Null for internal routes (telephony, remote submix, echo reference) users never think of as devices. */
    private fun audioDeviceName(type: Int): String? = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "Built-in mic"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (calls)"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth (media)"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE headset"
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE speaker"
        AudioDeviceInfo.TYPE_HEARING_AID -> "Hearing aid"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB audio"
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI"
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Line"
        AudioDeviceInfo.TYPE_DOCK -> "Dock"
        AudioDeviceInfo.TYPE_FM_TUNER -> "FM tuner"
        else -> null
    }

    /**
     * Radio generation and signal from getSignalStrength(), which needs no
     * permission and carries no cell or location identifiers.
     */
    private fun CellularDetail.withSignal(tm: TelephonyManager): CellularDetail {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return this
        return try {
            val strengths = tm.signalStrength?.cellSignalStrengths.orEmpty()
            val hasNr = strengths.any { it is CellSignalStrengthNr }
            val hasLte = strengths.any { it is CellSignalStrengthLte }
            val generation = when {
                hasNr && hasLte -> "5G (with LTE anchor)"
                hasNr -> "5G (standalone)"
                hasLte -> "4G LTE"
                strengths.any { it is CellSignalStrengthWcdma || it is CellSignalStrengthTdscdma } -> "3G"
                strengths.any { it is CellSignalStrengthGsm } -> "2G"
                strengths.any { it is CellSignalStrengthCdma } -> "CDMA"
                else -> ""
            }
            // The strongest reading stands for the connection.
            val primary = strengths.maxByOrNull { it.level }
            copy(
                generation = generation,
                signalDbm = primary?.dbm?.takeIf { it in -150..-20 },
                signalLevel = primary?.level
            )
        } catch (_: Exception) {
            this
        }
    }

    private fun collectSecurity(): SecurityInfo {
        val locked = when (readSystemProperty("ro.boot.flash.locked")) {
            "1" -> true
            "0" -> false
            else -> when (readSystemProperty("ro.boot.vbmeta.device_state")) {
                "locked" -> true
                "unlocked" -> false
                else -> null
            }
        }
        // DevicePolicyManager is public API and needs no permission, unlike
        // ro.crypto.* which some builds hide from apps.
        val encryption = try {
            val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as? DevicePolicyManager
            when (dpm?.storageEncryptionStatus) {
                DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_PER_USER -> "Encrypted (file-based)"
                DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE,
                DevicePolicyManager.ENCRYPTION_STATUS_ACTIVE_DEFAULT_KEY -> "Encrypted"
                DevicePolicyManager.ENCRYPTION_STATUS_INACTIVE -> "Not encrypted"
                DevicePolicyManager.ENCRYPTION_STATUS_UNSUPPORTED -> "Unsupported"
                else -> ""
            }
        } catch (_: Exception) {
            ""
        }
        val tags = Build.TAGS.orEmpty()
        val debuggable = when {
            tags.contains("debug") || tags.contains("eng") -> true
            tags.contains("release-keys") -> false
            else -> null
        }
        return SecurityInfo(
            verifiedBootState = readSystemProperty("ro.boot.verifiedbootstate"),
            bootloaderLocked = locked,
            encryption = encryption,
            selinux = DeepProbes.selinuxMode(::readNode),
            isDebuggableBuild = debuggable,
            buildTags = tags,
            patchAgeDays = DeepProbes.patchAgeDays(Build.VERSION.SECURITY_PATCH, System.currentTimeMillis()),
            strongBox = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_STRONGBOX_KEYSTORE)
            } else null,
            hardwareKeystore = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.packageManager.hasSystemFeature(PackageManager.FEATURE_HARDWARE_KEYSTORE)
            } else null
        )
    }

    private fun collectThermals(): List<ThermalZone> {
        val zones = ArrayList<ThermalZone>()
        val base = File("/sys/class/thermal")
        if (!base.isDirectory) return zones
        try {
            base.listFiles()?.filter { it.name.startsWith("thermal_zone") }?.sortedBy { it.name }?.forEach { dir ->
                val type = try { File(dir, "type").readText().trim() } catch (_: Exception) { dir.name }
                val tempRaw = try { File(dir, "temp").readText().trim().toLongOrNull() } catch (_: Exception) { null }
                if (tempRaw != null) {
                    // milli-C or deci-C depending on vendor; 0 often means unread/disabled
                    // Magnitude, not value: a sub-zero reading in milli-C is a
                    // large negative number and was being read as whole degrees.
                    val magnitude = abs(tempRaw)
                    val tempC = when {
                        tempRaw == 0L -> null
                        magnitude > 1000 -> tempRaw / 1000f
                        magnitude > 200 -> tempRaw / 10f
                        else -> tempRaw.toFloat()
                    }
                    if (tempC != null && tempC in -40f..150f) {
                        zones.add(
                            ThermalZone(
                                name = dir.name, tempC = tempC, type = type,
                                typeLabel = DeepProbes.thermalTypeLabel(type)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {}
        return zones.sortedByDescending { it.tempC }
    }

    private fun collectSensors(live: Boolean): List<SensorEntry> {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return emptyList()
        val sensors = try { sm.getSensorList(Sensor.TYPE_ALL) } catch (_: Exception) { emptyList() }
        if (sensors.isEmpty()) return emptyList()
        val liveMap = if (live) sampleLiveSensors(sm, sensors) else emptyMap()
        return sensors.map { s ->
            val kind = SensorCatalog.describe(s.type, s.stringType)
            SensorEntry(
                name = s.name ?: "Unknown", type = kind.name, vendor = s.vendor ?: "",
                powerMa = s.power, resolution = s.resolution, maxRange = s.maximumRange,
                minDelayUs = s.minDelay, liveValues = liveMap[s] ?: "",
                maxDelayUs = s.maxDelay, isWakeUp = s.isWakeUpSensor,
                fifoMaxEventCount = s.fifoMaxEventCount,
                reportingMode = DeepProbes.sensorReportingMode(s.reportingMode),
                typeId = s.type, stringType = s.stringType.orEmpty(), unit = kind.unit,
                category = kind.category, version = s.version
            )
        }.sortedWith(compareBy({ it.category }, { it.type }, { it.name }, { it.isWakeUp }))
    }

    /**
     * Briefly listens to every sensor that streams or reports on change, so the
     * list shows a current reading for each. One-shot triggers are left alone
     * (registering would arm them), as are body sensors, which need a
     * permission this app does not hold. Where a wake-up and a non-wake-up
     * variant both exist only the non-wake-up one is sampled.
     */
    private fun sampleLiveSensors(sm: SensorManager, sensors: List<Sensor>): Map<Sensor, String> {
        val interesting = sensors.filter { s ->
            (s.reportingMode == Sensor.REPORTING_MODE_CONTINUOUS ||
                s.reportingMode == Sensor.REPORTING_MODE_ON_CHANGE) &&
                SensorCatalog.canSample(s.type)
        }.sortedBy { it.isWakeUpSensor }
            .distinctBy { it.type to it.name }
            .take(MAX_LIVE_SENSORS)
        if (interesting.isEmpty()) return emptyMap()
        val results = mutableMapOf<Sensor, String>()
        val latch = CountDownLatch(interesting.size)
        val listeners = mutableListOf<SensorEventListener>()
        interesting.forEach { sensor ->
            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent?) {
                    if (event == null) return
                    val raw = event.values ?: return
                    val values = SensorCatalog.formatValues(sensor.type, sensor.stringType, raw)
                    synchronized(results) {
                        if (!results.containsKey(sensor)) {
                            results[sensor] = values
                            latch.countDown()
                        }
                    }
                    try { sm.unregisterListener(this) } catch (_: Exception) {}
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }
            try {
                if (sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)) {
                    listeners.add(listener)
                } else {
                    latch.countDown()
                }
            } catch (_: Exception) {
                latch.countDown()
            }
        }
        try { latch.await(SENSOR_SAMPLE_MS, TimeUnit.MILLISECONDS) } catch (_: Exception) {}
        listeners.forEach { try { sm.unregisterListener(it) } catch (_: Exception) {} }
        return results
    }

    private fun collectCameras(): List<CameraEntry> {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return emptyList()
        val ids = try { cm.cameraIdList } catch (_: Exception) { return emptyList() }
        val result = ArrayList<CameraEntry>()
        for (id in ids) {
            try {
                val chars = cm.getCameraCharacteristics(id)
                val facing = when (chars.get(CameraCharacteristics.LENS_FACING)) {
                    CameraCharacteristics.LENS_FACING_FRONT -> "Front"
                    CameraCharacteristics.LENS_FACING_BACK -> "Back"
                    CameraCharacteristics.LENS_FACING_EXTERNAL -> "External"
                    else -> "Unknown"
                }
                val orientation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0
                val level = when (chars.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL)) {
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY -> "Legacy"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_LIMITED -> "Limited"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_FULL -> "Full"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_3 -> "Level 3"
                    CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL_EXTERNAL -> "External"
                    else -> "Unknown"
                }
                val size = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
                val pixelArray = if (size != null) "${size.width}×${size.height}" else "—"
                val focals = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
                    ?.joinToString(", ") { String.format(Locale.US, "%.2f mm", it) } ?: "—"
                val apertures = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
                    ?.joinToString(", ") { String.format(Locale.US, "f/%.1f", it) } ?: "—"
                val deep = DeepProbes.cameraExtras(chars)
                result.add(
                    CameraEntry(
                        id = id, facing = facing, sensorOrientation = orientation,
                        hardwareLevel = level, pixelArraySize = pixelArray,
                        focalLengths = focals, aperture = apertures,
                        physicalIds = deep.physicalIds, capabilities = deep.capabilities,
                        activeArraySize = deep.activeArraySize, isoRange = deep.isoRange,
                        exposureRange = deep.exposureRange, hasFlash = deep.hasFlash
                    )
                )
            } catch (_: Exception) {}
        }
        return result
    }

    private fun networkMeta(capabilities: NetworkCapabilities?): Triple<Int?, Int?, Pair<Boolean, Boolean>> {
        if (capabilities == null) return Triple(null, null, false to false)
        val down = capabilities.linkDownstreamBandwidthKbps.takeIf { it > 0 }?.let { it / 1000 }
        val up = capabilities.linkUpstreamBandwidthKbps.takeIf { it > 0 }?.let { it / 1000 }
        val validated = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        val metered = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
        return Triple(down, up, validated to metered)
    }

    /** Connection state from the active network: cheap enough for the live tick. */
    private class LinkState(
        val isConnected: Boolean,
        val networkType: String,
        val downMbps: Int?,
        val upMbps: Int?,
        val validated: Boolean,
        val metered: Boolean
    )

    private fun readLinkState(): LinkState {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val capabilities = cm.activeNetwork?.let { cm.getNetworkCapabilities(it) }
        val networkType = when {
            capabilities == null -> "None"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
            else -> "Unknown"
        }
        val (down, up, flags) = networkMeta(capabilities)
        return LinkState(
            isConnected = capabilities != null && networkType != "Unknown",
            networkType = networkType,
            downMbps = down, upMbps = up,
            validated = flags.first, metered = flags.second
        )
    }

    /** Refreshes link state only; the last latency result is kept unless the probe is off. */
    private fun collectNetworkLight(previous: NetworkInfo, networkProbe: Boolean): NetworkInfo {
        val link = readLinkState()
        val updated = previous.copy(
            isConnected = link.isConnected, networkType = link.networkType,
            downstreamMbps = link.downMbps, upstreamMbps = link.upMbps,
            validated = link.validated, metered = link.metered
        )
        return if (networkProbe) updated else updated.copy(latencyMs = null, latencyStatus = "Disabled in Settings")
    }

    private fun collectNetwork(networkProbe: Boolean): NetworkInfo {
        val link = readLinkState()
        val host = latencyHost()
        val (latency, status) = when {
            !networkProbe -> null to "Disabled in Settings"
            !link.isConnected -> null to "No network"
            else -> when (val probe = singleLatency(host)) {
                is LatencyProbe.Ok -> probe.millis to "OK"
                is LatencyProbe.Failed -> null to probe.reason
            }
        }
        return NetworkInfo(
            isConnected = link.isConnected, networkType = link.networkType,
            latencyMs = latency, latencyTarget = latencyTargetLabel(host), latencyStatus = status,
            downstreamMbps = link.downMbps, upstreamMbps = link.upMbps,
            validated = link.validated, metered = link.metered
        )
    }

    private sealed interface LatencyProbe {
        data class Ok(val millis: Long) : LatencyProbe
        data class Failed(val reason: String) : LatencyProbe
    }

    /** The address to probe, or null when the router's address is not known. */
    private fun latencyHost(): String? {
        latencyTarget.host?.let { return it }
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            val routes = cm?.getLinkProperties(cm.activeNetwork)?.routes.orEmpty()
            val gateways = routes.filter { it.isDefaultRoute }.mapNotNull { it.gateway }
            (gateways.firstOrNull { it is Inet4Address } ?: gateways.firstOrNull())
                ?.takeUnless { it.isAnyLocalAddress }
                ?.hostAddress
                ?.substringBefore('%')
        } catch (_: Exception) {
            null
        }
    }

    private fun latencyTargetLabel(host: String?): String = when (latencyTarget) {
        LatencyTarget.GATEWAY -> "Router ${host ?: "(unknown)"}:$LATENCY_PORT"
        else -> "$host:$LATENCY_PORT"
    }

    /** One TCP connect to the latency target. The socket is always closed. */
    private fun singleLatency(host: String?): LatencyProbe {
        if (host == null) return LatencyProbe.Failed("No router address")
        val result = singleLatencyUnlogged(host)
        NetworkActivityLog.record(
            NetworkActivity(
                timestampMs = System.currentTimeMillis(),
                purpose = NetworkActivity.Purpose.LATENCY,
                host = "$host:$LATENCY_PORT",
                bytesSent = 0,
                bytesReceived = 0,
                ok = result is LatencyProbe.Ok,
                note = (result as? LatencyProbe.Failed)?.reason
            )
        )
        return result
    }

    private fun singleLatencyUnlogged(host: String): LatencyProbe {
        return try {
            // `use` matters here: on a failed connect the socket was previously
            // left open, leaking a descriptor on every probe.
            Socket().use { socket ->
                val startNs = System.nanoTime()
                socket.connect(InetSocketAddress(host, LATENCY_PORT), LATENCY_TIMEOUT_MS)
                LatencyProbe.Ok((System.nanoTime() - startNs) / 1_000_000)
            }
        } catch (_: java.net.SocketTimeoutException) {
            LatencyProbe.Failed("Timeout")
        } catch (_: java.net.ConnectException) {
            LatencyProbe.Failed("Connection refused")
        } catch (_: java.net.NoRouteToHostException) {
            LatencyProbe.Failed("No route to host")
        } catch (e: Exception) {
            // The class name only: the message embeds the address being probed,
            // and this string ends up in exported reports.
            LatencyProbe.Failed("Error: ${e.javaClass.simpleName}")
        }
    }

    /**
     * Repeats the latency probe to expose spread and packet loss, which a single
     * sample cannot show. Blocking — call from a background dispatcher.
     */
    fun measureLatencyStats(count: Int = 5): LatencyStats {
        val attempts = count.coerceIn(1, 20)
        val host = latencyHost()
        val samples = ArrayList<Long>(attempts)
        var lastError: String? = null
        var made = 0
        for (index in 0 until attempts) {
            made++
            when (val probe = singleLatency(host)) {
                is LatencyProbe.Ok -> samples.add(probe.millis)
                is LatencyProbe.Failed -> lastError = probe.reason
            }
            if (index < attempts - 1) {
                try {
                    Thread.sleep(LATENCY_GAP_MS)
                } catch (_: InterruptedException) {
                    // Cancelled: stop probing, and do not count what never ran as lost.
                    Thread.currentThread().interrupt()
                    break
                }
            }
        }
        val lost = made - samples.size
        val avg = if (samples.isEmpty()) null else samples.sum() / samples.size
        // Mean absolute deviation from the average — a readable stand-in for jitter.
        val jitter = if (samples.size < 2 || avg == null) {
            null
        } else {
            samples.sumOf { kotlin.math.abs(it - avg) } / samples.size
        }
        return LatencyStats(
            target = latencyTargetLabel(host),
            samplesMs = samples,
            attempts = made,
            minMs = samples.minOrNull(),
            avgMs = avg,
            maxMs = samples.maxOrNull(),
            jitterMs = jitter,
            lossPercent = if (made == 0) 0 else (lost * 100) / made,
            lastError = if (samples.isEmpty()) lastError else null
        )
    }

    /**
     * Everything the Network screen shows beyond the summary card. Collected on
     * demand only — none of this belongs in the live tick.
     */
    fun collectNetworkDetail(): NetworkDetail {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val active = cm?.activeNetwork
        val capabilities = active?.let { cm.getNetworkCapabilities(it) }
        val linkProperties = active?.let { cm.getLinkProperties(it) }

        val dns = linkProperties?.dnsServers?.mapNotNull { it.hostAddress }.orEmpty()
        val privateDns = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            linkProperties?.privateDnsServerName
        } else {
            null
        }
        val privateDnsActive = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            linkProperties?.isPrivateDnsActive ?: false
        } else {
            false
        }

        return NetworkDetail(
            interfaces = collectInterfaces(),
            dnsServers = dns,
            privateDnsServer = privateDns,
            privateDnsActive = privateDnsActive,
            interfaceName = linkProperties?.interfaceName.orEmpty(),
            domains = linkProperties?.domains.orEmpty(),
            wifi = collectWifiDetail(capabilities),
            cellular = collectCellularDetail(capabilities),
            capabilities = describeCapabilities(capabilities),
            validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
            captivePortal = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL) == true,
            ipv6 = bestIpv6Status(cm, capabilities, linkProperties)
        )
    }

    /**
     * A split-tunnel VPN (Tailscale, WireGuard without a full route) is the
     * "active" network while ordinary traffic still leaves over Wi-Fi or
     * mobile data, so with a VPN up the networks underneath count too.
     */
    private fun bestIpv6Status(
        cm: ConnectivityManager?,
        capabilities: NetworkCapabilities?,
        active: android.net.LinkProperties?
    ): Ipv6Status {
        val own = ipv6Status(active)
        if (own == Ipv6Status.WORKING || cm == null ||
            capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) != true
        ) return own
        val others = try {
            @Suppress("DEPRECATION")
            cm.allNetworks.mapNotNull { n ->
                val caps = cm.getNetworkCapabilities(n) ?: return@mapNotNull null
                if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                    !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                ) return@mapNotNull null
                ipv6Status(cm.getLinkProperties(n))
            }
        } catch (_: Exception) {
            emptyList()
        }
        return (others + own).minByOrNull { it.ordinal } ?: own
    }

    private fun ipv6Status(link: android.net.LinkProperties?): Ipv6Status {
        if (link == null) return Ipv6Status.NONE
        val global = link.linkAddresses.any { la ->
            val a = la.address
            // Global unicast only: not link-local, not unique-local (fc00::/7).
            a is Inet6Address && !a.isLinkLocalAddress && !a.isLoopbackAddress &&
                (a.address[0].toInt() and 0xFE) != 0xFC
        }
        val route = link.routes.any { it.isDefaultRoute && it.destination.address is Inet6Address }
        return Ipv6Status.classify(global, route)
    }

    private fun collectInterfaces(): List<NetworkInterfaceInfo> {
        val result = ArrayList<NetworkInterfaceInfo>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return result
            for (nif in interfaces) {
                val addresses = ArrayList<String>()
                for (address in nif.inetAddresses) {
                    if (address.isLoopbackAddress) continue
                    val text = address.hostAddress ?: continue
                    // Strip the scope id IPv6 link-local addresses carry.
                    val clean = text.substringBefore('%')
                    val label = when (address) {
                        is Inet4Address -> "IPv4"
                        is Inet6Address -> if (address.isLinkLocalAddress) "IPv6 link-local" else "IPv6"
                        else -> "IP"
                    }
                    addresses.add("$label  $clean")
                }
                if (addresses.isEmpty()) continue
                result.add(
                    NetworkInterfaceInfo(
                        name = nif.name.orEmpty(),
                        displayName = nif.displayName.orEmpty(),
                        addresses = addresses,
                        isUp = try { nif.isUp } catch (_: Exception) { false },
                        mtu = try { nif.mtu } catch (_: Exception) { 0 }
                    )
                )
            }
        } catch (_: Exception) {
            // No interface visibility — return whatever we gathered.
        }
        return result.sortedBy { it.name }
    }

    @Suppress("DEPRECATION")
    private fun collectWifiDetail(capabilities: NetworkCapabilities?): WifiDetail? {
        if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) != true) return null
        val wm = context.applicationContext
            .getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
        val info = try { wm.connectionInfo } catch (_: Exception) { null } ?: return null

        // Without a location permission the platform redacts the SSID. We do not
        // ask for location, so say so rather than showing the placeholder.
        val rawSsid = info.ssid.orEmpty().trim('"')
        val ssid = when {
            rawSsid.isBlank() -> "Unavailable"
            rawSsid.equals("<unknown ssid>", ignoreCase = true) ->
                "Hidden (needs location permission)"
            else -> rawSsid
        }

        val frequency = info.frequency.takeIf { it > 0 }
        val band = when {
            frequency == null -> "Unknown"
            frequency < 3000 -> "2.4 GHz"
            frequency < 5900 -> "5 GHz"
            else -> "6 GHz"
        }
        val rssi = info.rssi.takeIf { it != Int.MIN_VALUE && it < 0 }
        return WifiDetail(
            ssid = ssid,
            linkSpeedMbps = info.linkSpeed.takeIf { it > 0 },
            rxLinkSpeedMbps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.rxLinkSpeedMbps.takeIf { it > 0 }
            } else {
                null
            },
            txLinkSpeedMbps = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                info.txLinkSpeedMbps.takeIf { it > 0 }
            } else {
                null
            },
            rssiDbm = rssi,
            signalLevel = rssi?.let { WifiManager.calculateSignalLevel(it, 5) } ?: 0,
            frequencyMhz = frequency,
            band = band,
            standard = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                DeepProbes.wifiStandardName(info.wifiStandard, band)
            } else {
                ""
            }
        )
    }

    private fun collectCellularDetail(capabilities: NetworkCapabilities?): CellularDetail? {
        if (capabilities?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) != true) return null
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
            ?: return null
        return try {
            CellularDetail(
                carrier = tm.networkOperatorName.orEmpty().ifBlank { "Unknown" },
                simOperator = tm.simOperatorName.orEmpty(),
                countryIso = tm.networkCountryIso.orEmpty().uppercase(Locale.US),
                phoneType = when (tm.phoneType) {
                    TelephonyManager.PHONE_TYPE_GSM -> "GSM"
                    TelephonyManager.PHONE_TYPE_CDMA -> "CDMA"
                    TelephonyManager.PHONE_TYPE_SIP -> "SIP"
                    else -> "None"
                },
                roaming = try { tm.isNetworkRoaming } catch (_: Exception) { false }
            ).withSignal(tm)
        } catch (_: Exception) {
            null
        }
    }

    private fun describeCapabilities(capabilities: NetworkCapabilities?): List<String> {
        if (capabilities == null) return emptyList()
        val flags = listOf(
            "Internet" to NetworkCapabilities.NET_CAPABILITY_INTERNET,
            "Validated" to NetworkCapabilities.NET_CAPABILITY_VALIDATED,
            "Not metered" to NetworkCapabilities.NET_CAPABILITY_NOT_METERED,
            "Not restricted" to NetworkCapabilities.NET_CAPABILITY_NOT_RESTRICTED,
            "Not VPN" to NetworkCapabilities.NET_CAPABILITY_NOT_VPN,
            "Captive portal" to NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL
        )
        return flags.filter { (_, flag) ->
            try { capabilities.hasCapability(flag) } catch (_: Exception) { false }
        }.map { it.first }
    }
}
