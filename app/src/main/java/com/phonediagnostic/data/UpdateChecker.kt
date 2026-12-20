package com.phonediagnostic.data

import com.phonediagnostic.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Asks GitHub for the newest release tag. Opt-in, full build only, at most
 * once a day automatically (or when the user taps "Check now"). The request
 * carries a generic User-Agent and nothing about the phone; it is listed on
 * the Network activity screen like every other connection.
 */
object UpdateChecker {
    private const val HOST = "api.github.com"
    private const val API = "https://$HOST/repos/ScoobyDouche/PhoneDiagnosticTool/releases/latest"
    const val RELEASES_PAGE = "https://github.com/ScoobyDouche/PhoneDiagnosticTool/releases/latest"
    const val CHECK_INTERVAL_MS = 24L * 60 * 60 * 1000
    private const val TIMEOUT_MS = 10_000
    private const val MAX_BYTES = 256 * 1024

    /** "v1.10.0" vs "1.9.2-offline" → true. Pure; non-numeric parts are ignored. */
    fun isNewer(tag: String, current: String): Boolean {
        fun parts(v: String) = v.trim().removePrefix("v").substringBefore('-')
            .split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(tag)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** Pure: the tag_name of a GitHub "latest release" response, or null. */
    fun parseTag(json: String): String? =
        runCatching { JSONObject(json).optString("tag_name").takeIf { it.isNotBlank() } }.getOrNull()

    /** The latest release tag, or null when offline, refused or malformed. */
    suspend fun fetchLatestTag(): String? = withContext(Dispatchers.IO) {
        if (!BuildConfig.NETWORK_ENABLED) return@withContext null
        var received = 0L
        var ok = false
        try {
            val conn = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                useCaches = false
                instanceFollowRedirects = false
                // Generic agent: nothing about the device or app version.
                setRequestProperty("User-Agent", "update-check")
                setRequestProperty("Accept", "application/vnd.github+json")
            }
            try {
                if (conn.responseCode != 200) return@withContext null
                val body = conn.inputStream.use { input ->
                    val buf = java.io.ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    while (true) {
                        val n = input.read(chunk)
                        if (n < 0) break
                        buf.write(chunk, 0, n)
                        if (buf.size() > MAX_BYTES) return@withContext null
                    }
                    buf.toByteArray()
                }
                received = body.size.toLong()
                parseTag(String(body, Charsets.UTF_8)).also { ok = it != null }
            } finally {
                conn.disconnect()
            }
        } catch (_: Exception) {
            null
        } finally {
            NetworkActivityLog.record(
                NetworkActivity(System.currentTimeMillis(), NetworkActivity.Purpose.UPDATE_CHECK, HOST, 0, received, ok)
            )
        }
    }
}
