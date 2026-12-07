package com.phonediagnostic.data

import android.content.Context

/**
 * Flash wear readings over time. A new entry is stored only when the reading
 * changes, so this stays a handful of lines for the life of the phone. The
 * readings are a chip's estimate, not personal data, but they are wiped with
 * everything else.
 */
object StorageWearHistory {
    private const val PREFS = "storage_wear_history"
    private const val KEY = "entries"
    private const val MAX = 50

    data class Entry(val timestampMs: Long, val lifeUsed: String, val preEol: String?)

    fun encode(e: Entry): String = listOf(e.timestampMs.toString(), e.lifeUsed, e.preEol.orEmpty()).joinToString("|")

    fun decode(line: String): Entry? {
        val p = line.split('|')
        if (p.size < 3) return null
        val t = p[0].toLongOrNull() ?: return null
        if (p[1].isBlank()) return null
        return Entry(t, p[1], p[2].ifBlank { null })
    }

    /** Pure: returns the list with [reading] appended if it differs from the last entry. */
    fun withReading(entries: List<Entry>, reading: Entry): List<Entry> {
        val last = entries.lastOrNull()
        if (last != null && last.lifeUsed == reading.lifeUsed && last.preEol == reading.preEol) return entries
        return (entries + reading).takeLast(MAX)
    }

    fun load(context: Context): List<Entry> =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
            ?.split('\n')?.mapNotNull { decode(it) }.orEmpty()

    fun record(context: Context, lifeUsed: String?, preEol: String?, nowMs: Long = System.currentTimeMillis()) {
        if (lifeUsed.isNullOrBlank()) return
        val current = load(context)
        val next = withReading(current, Entry(nowMs, lifeUsed.replace("|", "/"), preEol?.replace("|", "/")))
        if (next === current) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY, next.joinToString("\n") { encode(it) }).apply()
    }

    fun clear(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }
}
