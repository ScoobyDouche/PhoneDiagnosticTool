package com.phonediagnostic.data

import android.content.Context
import com.phonediagnostic.data.cert.CertificatePayload
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One phone that went through shop mode. */
data class ShopLogEntry(
    val createdAtMs: Long,
    val label: String,
    val manufacturer: String,
    val model: String,
    val android: String,
    val healthScore: Int,
    val batteryHealthPercent: Int?,
    val batteryCycles: Int?,
    val storageTotalGb: Double,
    val checkupPassed: Int,
    val checkupFailed: Int,
    val failedTests: List<String>,
    val code: String
) {
    fun toJson(): String = JSONObject().apply {
        put("t", createdAtMs)
        put("label", label)
        put("make", manufacturer)
        put("model", model)
        put("android", android)
        put("score", healthScore)
        putOpt("battery", batteryHealthPercent)
        putOpt("cycles", batteryCycles)
        put("storage", storageTotalGb)
        put("passed", checkupPassed)
        put("failed", checkupFailed)
        put("failedTests", failedTests.joinToString(","))
        put("code", code)
    }.toString()

    companion object {
        fun of(payload: CertificatePayload, code: String) = ShopLogEntry(
            createdAtMs = payload.createdAtMs,
            label = payload.label.orEmpty(),
            manufacturer = payload.manufacturer,
            model = payload.model,
            android = payload.androidVersion,
            healthScore = payload.healthScore,
            batteryHealthPercent = payload.batteryHealthPercent,
            batteryCycles = payload.batteryCycles,
            storageTotalGb = payload.storageTotalGb,
            checkupPassed = payload.checkupPassed,
            checkupFailed = payload.checkupFailed,
            failedTests = payload.checkup.filterValues { it == CheckStatus.FAIL.name }.keys.sorted(),
            code = code
        )

        fun fromJson(json: String): ShopLogEntry? = runCatching {
            val o = JSONObject(json)
            ShopLogEntry(
                createdAtMs = o.getLong("t"),
                label = o.optString("label"),
                manufacturer = o.optString("make"),
                model = o.optString("model"),
                android = o.optString("android"),
                healthScore = o.getInt("score"),
                batteryHealthPercent = if (o.has("battery")) o.getInt("battery") else null,
                batteryCycles = if (o.has("cycles")) o.getInt("cycles") else null,
                storageTotalGb = o.optDouble("storage", 0.0),
                checkupPassed = o.optInt("passed"),
                checkupFailed = o.optInt("failed"),
                failedTests = o.optString("failedTests").split(',').filter { it.isNotBlank() },
                code = o.optString("code")
            )
        }.getOrNull()
    }
}

/**
 * The list of phones tested in shop mode, for a shop's own records. One
 * encrypted line per phone in the app's private storage (same scheme as the
 * diagnostic log), never uploaded, cleared by "Delete all stored data".
 */
class ShopLog private constructor(context: Context) {

    private val file = File(context.applicationContext.filesDir, FILE_NAME)

    init {
        LocalCrypto.init(context.applicationContext)
    }

    @Synchronized
    fun add(entry: ShopLogEntry) {
        runCatching { file.appendText(LocalCrypto.encrypt(entry.toJson()) + "\n") }
    }

    @Synchronized
    fun entries(): List<ShopLogEntry> = runCatching {
        if (!file.exists()) return emptyList()
        file.readLines()
            .filter { it.isNotBlank() }
            .mapNotNull { line -> LocalCrypto.decrypt(line)?.let { ShopLogEntry.fromJson(it) } }
    }.getOrDefault(emptyList())

    @Synchronized
    fun clear() {
        runCatching { file.delete() }
    }

    companion object {
        private const val FILE_NAME = "shop_log.txt"

        @Volatile
        private var instance: ShopLog? = null

        fun get(context: Context): ShopLog =
            instance ?: synchronized(this) {
                instance ?: ShopLog(context).also { instance = it }
            }

        val CSV_HEADER = listOf(
            "Date", "Label", "Manufacturer", "Model", "Android", "Health score",
            "Battery health %", "Battery cycles", "Storage GB", "Checks passed",
            "Checks failed", "Failed checks", "Verification code"
        )

        /** Pure. RFC 4180 CSV with a header row; opens in Excel, Sheets and Numbers. */
        fun toCsv(entries: List<ShopLogEntry>, locale: Locale = Locale.US): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", locale)
            val rows = ArrayList<List<String>>()
            rows += CSV_HEADER
            entries.forEach { e ->
                rows += listOf(
                    fmt.format(Date(e.createdAtMs)),
                    e.label,
                    e.manufacturer,
                    e.model,
                    e.android,
                    e.healthScore.toString(),
                    e.batteryHealthPercent?.toString().orEmpty(),
                    e.batteryCycles?.toString().orEmpty(),
                    String.format(Locale.US, "%.0f", e.storageTotalGb),
                    e.checkupPassed.toString(),
                    e.checkupFailed.toString(),
                    e.failedTests.joinToString(" "),
                    e.code
                )
            }
            return rows.joinToString("\r\n", postfix = "\r\n") { row -> row.joinToString(",") { csvField(it) } }
        }

        internal fun csvField(value: String): String {
            // A leading = + - @ (or a tab / carriage return, or any of those
            // after leading spaces) makes spreadsheets run the cell as a formula.
            val first = value.trimStart(' ').firstOrNull()
            val risky = value.isNotEmpty() && (value[0] == '\t' || value[0] == '\r' || (first != null && first in "=+-@"))
            val safe = if (risky) "'$value" else value
            return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
                "\"" + safe.replace("\"", "\"\"") + "\""
            } else {
                safe
            }
        }
    }
}
