package com.phonediagnostic.data

import android.content.Context
import org.json.JSONObject

/**
 * Keeps the phone checkup between app restarts, so a half-done checkup (or
 * the 10-minute drain result) is not lost when Android closes the app in the
 * background. Private app storage only; cleared by Reset and by "Delete all
 * stored data".
 */
object CheckupStore {
    private const val PREFS = "checkup"
    private const val KEY = "state"

    data class Saved(val results: CheckupResults, val drainPerHour: Float?)

    /** Pure. Unknown test or status names (from another app version) are skipped. */
    fun toJson(results: CheckupResults, drainPerHour: Float?): String = JSONObject().apply {
        put("statuses", JSONObject().apply {
            results.statuses.forEach { (t, s) -> if (s != CheckStatus.NOT_RUN) put(t.name, s.name) }
        })
        drainPerHour?.let { put("drainPerHour", it.toDouble()) }
    }.toString()

    fun fromJson(json: String?): Saved? = runCatching {
        if (json.isNullOrBlank()) return null
        val o = JSONObject(json)
        val st = o.optJSONObject("statuses") ?: JSONObject()
        val map = st.keys().asSequence().mapNotNull { k ->
            val test = CheckupTest.entries.firstOrNull { it.name == k } ?: return@mapNotNull null
            val status = CheckStatus.entries.firstOrNull { it.name == st.optString(k) } ?: return@mapNotNull null
            test to status
        }.toMap()
        Saved(CheckupResults(map), if (o.has("drainPerHour")) o.getDouble("drainPerHour").toFloat() else null)
    }.getOrNull()

    fun load(context: Context): Saved? =
        fromJson(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

    fun save(context: Context, results: CheckupResults, drainPerHour: Float?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (results.isEmpty && drainPerHour == null) prefs.remove(KEY) else prefs.putString(KEY, toJson(results, drainPerHour))
        prefs.apply()
    }
}
