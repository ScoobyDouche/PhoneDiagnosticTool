package com.phonediagnostic.data

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Rotating log — never grows past [MAX_ENTRIES].
 *
 * Backed by an append-only file in internal storage, so writing one line costs
 * one small append instead of re-serialising the whole log. The file is only
 * rewritten in full when enough lines have aged out ([COMPACT_THRESHOLD]).
 *
 * Size at full capacity (~5000 lines x ~100-150 chars): about 0.5-1 MB.
 */
class DiagnosticLog(context: Context) {

    private val appContext = context.applicationContext
    private val logFile = File(appContext.filesDir, FILE_NAME)

    /** Guards [entries] and [droppedSinceCompact]. */
    private val lock = Any()
    private val entries = ArrayList<String>(MAX_ENTRIES / 4)
    private var droppedSinceCompact = 0

    /** All disk work happens here, in submission order, off the caller's thread. */
    private val io = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "diagnostic-log").apply { isDaemon = true }
    }

    /** Lines older than this many days are dropped on load and on [prune]. */
    @Volatile
    var retentionDays: Int = AppPreferences(appContext).logRetentionDays

    init {
        LocalCrypto.init(appContext)
        load()
    }

    fun append(message: String) {
        val line = "${timestamp()}  $message"
        val needsCompaction: Boolean
        synchronized(lock) {
            entries.add(line)
            while (entries.size > MAX_ENTRIES) {
                entries.removeAt(0)
                droppedSinceCompact++
            }
            needsCompaction = droppedSinceCompact >= COMPACT_THRESHOLD
            if (needsCompaction) droppedSinceCompact = 0
        }
        if (needsCompaction) {
            io.execute { rewriteFile() }
        } else {
            io.execute { appendToFile(line) }
        }
    }

    fun snapshot(): List<String> = synchronized(lock) { entries.toList() }

    fun clear() {
        synchronized(lock) {
            entries.clear()
            droppedSinceCompact = 0
        }
        // Delete straight away so the data is gone even if the process dies here,
        // then again behind anything still queued, so an in-flight append cannot
        // resurrect the file.
        runCatching { logFile.delete() }
        io.execute { runCatching { logFile.delete() } }
    }

    /** With the date: the log holds about two days, and a bare time repeats. */
    private fun timestamp(): String =
        SimpleDateFormat("MM-dd HH:mm:ss", Locale.US).format(Date())

    private fun appendToFile(line: String) {
        runCatching {
            logFile.appendText(LocalCrypto.encrypt(line) + "\n")
        }
    }

    private fun rewriteFile() {
        val current = snapshot()
        runCatching {
            val temp = File(logFile.parentFile, "$FILE_NAME.tmp")
            val text = current.joinToString("\n", postfix = "\n") { LocalCrypto.encrypt(it) }
            temp.writeText(text)
            if (!temp.renameTo(logFile)) {
                logFile.writeText(text)
                temp.delete()
            }
        }
    }

    private fun load() {
        var hadPlain = false
        val fromFile = runCatching {
            if (logFile.exists()) {
                logFile.readLines().filter { it.isNotBlank() }.mapNotNull { raw ->
                    if (!LocalCrypto.isEncrypted(raw)) hadPlain = true
                    LocalCrypto.decrypt(raw)
                }
            } else emptyList()
        }.getOrDefault(emptyList())

        val loaded = if (fromFile.isEmpty()) migrateLegacyPrefs() else fromFile
        val restored = keepRecent(loaded, retentionDays, System.currentTimeMillis())

        synchronized(lock) {
            entries.clear()
            entries.addAll(restored.takeLast(MAX_ENTRIES))
        }
        // Whatever we dropped while loading is not on disk yet; normalise the file once.
        if (restored.size > MAX_ENTRIES || restored.size != loaded.size || hadPlain ||
            (fromFile.isEmpty() && restored.isNotEmpty())
        ) {
            io.execute { rewriteFile() }
        }
    }

    /**
     * Earlier versions stored the log as a JSON array in SharedPreferences.
     * Import it once, then drop it so it is not carried around twice.
     */
    private fun migrateLegacyPrefs(): List<String> {
        val prefs = appContext.getSharedPreferences(LEGACY_PREFS, Context.MODE_PRIVATE)
        val raw = prefs.getString(LEGACY_KEY, null) ?: return emptyList()
        val imported = runCatching {
            val array = org.json.JSONArray(raw)
            (0 until array.length()).map { array.getString(it) }
        }.getOrDefault(emptyList())
        prefs.edit().remove(LEGACY_KEY).apply()
        return imported
    }

    /** Drops lines older than [retentionDays] now, e.g. after the setting changed. */
    fun prune() {
        val changed = synchronized(lock) {
            val kept = keepRecent(entries, retentionDays, System.currentTimeMillis())
            if (kept.size == entries.size) {
                false
            } else {
                entries.clear()
                entries.addAll(kept)
                droppedSinceCompact = 0
                true
            }
        }
        if (changed) io.execute { rewriteFile() }
    }

    companion object {
        /**
         * Lines start "MM-dd HH:mm:ss" with no year. A date that would lie in
         * the future belongs to last year. Lines that do not parse are kept.
         */
        fun keepRecent(lines: List<String>, days: Int, nowMs: Long): List<String> {
            if (days <= 0) return lines
            val cutoff = nowMs - days * 86_400_000L
            val cal = java.util.Calendar.getInstance()
            val year = cal.apply { timeInMillis = nowMs }.get(java.util.Calendar.YEAR)
            val fmt = SimpleDateFormat("yyyy MM-dd HH:mm:ss", Locale.US)
            return lines.filter { line ->
                val stamp = line.take(14)
                val t = runCatching { fmt.parse("$year $stamp")?.time }.getOrNull() ?: return@filter true
                val adjusted = if (t > nowMs + 86_400_000L) {
                    runCatching { fmt.parse("${year - 1} $stamp")?.time }.getOrNull() ?: t
                } else t
                adjusted >= cutoff
            }
        }

        private const val FILE_NAME = "diagnostic_log.txt"
        private const val LEGACY_PREFS = "diagnostic_log"
        private const val LEGACY_KEY = "lines"

        /** Cap — ~0.5-1 MB when full; oldest lines drop. */
        const val MAX_ENTRIES = 5000

        /** Rewrite the file once this many lines have aged out. */
        private const val COMPACT_THRESHOLD = 250

        @Volatile
        private var instance: DiagnosticLog? = null

        fun get(context: Context): DiagnosticLog {
            return instance ?: synchronized(this) {
                instance ?: DiagnosticLog(context.applicationContext).also { instance = it }
            }
        }
    }
}
