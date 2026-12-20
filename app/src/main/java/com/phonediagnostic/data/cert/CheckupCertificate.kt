package com.phonediagnostic.data.cert

import com.phonediagnostic.data.CheckStatus
import com.phonediagnostic.data.CheckupResults
import com.phonediagnostic.data.CheckupTest
import com.phonediagnostic.data.FullDeviceReport
import com.phonediagnostic.data.HealthScore
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.Base64

/**
 * A checkup certificate: a short summary of the phone's condition, signed by a
 * key that the phone's secure hardware made for this one certificate.
 *
 * The key's attestation certificate chain goes with it. That chain, rooted at
 * Google, says the key lives in secure hardware, which app asked for it (by
 * package name and signing certificate), whether the phone booted verified
 * software, and carries a challenge — here the SHA-256 of the payload — so
 * the chain belongs to this payload and no other. Anyone can check all of
 * that offline with [CertificateVerifier].
 *
 * File format (JSON, saved as …-certificate.json):
 * ```
 * { "format": "phonediag-cert/1",
 *   "alg": "ES384" (P-384 / SHA-384) or "ES256" (P-256 / SHA-256, older or StrongBox-only keys),
 *   "payload": base64(UTF-8 JSON),
 *   "signature": base64(DER ECDSA over the payload bytes),
 *   "chain": [base64(DER X.509), ... leaf first] }
 * ```
 */
/** Signature algorithm of a certificate. */
enum class Alg(val curve: String, val jca: String) {
    ES384("secp384r1", "SHA384withECDSA"),
    ES256("secp256r1", "SHA256withECDSA")
}

data class CheckupCertificate(
    val payload: ByteArray,
    val signature: ByteArray,
    val chain: List<ByteArray>,
    val alg: Alg
) {
    fun toFileJson(): String = JSONObject().apply {
        put("format", FORMAT)
        put("alg", alg.name)
        put("payload", b64(payload))
        put("signature", b64(signature))
        put("chain", JSONArray().apply { chain.forEach { put(b64(it)) } })
    }.toString(2)

    /** Short code printed on the PDF so a reader can match it to the file they verify. */
    val code: String get() = codeFor(payload)

    companion object {
        const val FORMAT = "phonediag-cert/1"
        const val MIME = "application/json"

        private fun b64(bytes: ByteArray) = Base64.getEncoder().encodeToString(bytes)

        fun fromFileJson(text: String): CheckupCertificate {
            val o = JSONObject(text)
            require(o.optString("format") == FORMAT) { "Not a checkup certificate" }
            val dec = Base64.getDecoder()
            val chainJson = o.getJSONArray("chain")
            val alg = Alg.entries.firstOrNull { it.name == o.optString("alg") }
                ?: throw IllegalArgumentException("Unknown signature algorithm")
            return CheckupCertificate(
                alg = alg,
                payload = dec.decode(o.getString("payload")),
                signature = dec.decode(o.getString("signature")),
                chain = (0 until chainJson.length()).map { dec.decode(chainJson.getString(it)) }
            )
        }

        fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

        /** First 6 bytes of the payload hash as XXXX-XXXX-XXXX. */
        fun codeFor(payload: ByteArray): String =
            sha256(payload).take(6).joinToString("") { "%02X".format(it) }.chunked(4).joinToString("-")
    }
}

/** What a certificate says about the phone. Built from a report; read back by the verifier. */
data class CertificatePayload(
    val createdAtMs: Long,
    val appVersion: String,
    val manufacturer: String,
    val model: String,
    val androidVersion: String,
    val apiLevel: Int,
    val securityPatch: String,
    val healthScore: Int,
    val deductions: List<Triple<String, Int, String>>,
    val batteryHealthPercent: Int?,
    val batteryCycles: Int?,
    val batteryDesignMah: Int?,
    val batteryMeasuredMah: Int?,
    val batteryCondition: String,
    val storageTotalGb: Double,
    val storageUsedGb: Double,
    val flashLifeUsed: String?,
    val bootloaderLocked: Boolean?,
    val encryption: String,
    val checkup: Map<String, String>,
    /** Screen-on drain measured by the checkup's drain test, % per hour. */
    val drainPerHour: Float? = null,
    val label: String?,
    val shopName: String?,
    val shopContact: String?
) {
    val checkupPassed get() = checkup.values.count { it == CheckStatus.PASS.name }
    val checkupFailed get() = checkup.values.count { it == CheckStatus.FAIL.name }

    fun toBytes(): ByteArray = JSONObject().apply {
        put("v", 1)
        put("createdAt", createdAtMs)
        put("app", appVersion)
        put("device", JSONObject().apply {
            put("manufacturer", manufacturer)
            put("model", model)
            put("android", androidVersion)
            put("api", apiLevel)
            put("patch", securityPatch)
        })
        put("health", JSONObject().apply {
            put("score", healthScore)
            put("deductions", JSONArray().apply {
                deductions.forEach { (f, p, d) ->
                    put(JSONObject().put("factor", f).put("points", p).put("detail", d))
                }
            })
        })
        put("battery", JSONObject().apply {
            putOpt("healthPercent", batteryHealthPercent)
            putOpt("cycles", batteryCycles)
            putOpt("designMah", batteryDesignMah)
            putOpt("measuredMah", batteryMeasuredMah)
            put("condition", batteryCondition)
        })
        put("storage", JSONObject().apply {
            put("totalGb", storageTotalGb)
            put("usedGb", storageUsedGb)
            putOpt("lifeUsed", flashLifeUsed)
        })
        put("security", JSONObject().apply {
            putOpt("bootloaderLocked", bootloaderLocked)
            put("encryption", encryption)
        })
        put("checkup", JSONObject().apply { checkup.forEach { (k, v) -> put(k, v) } })
        drainPerHour?.let { put("drainPerHour", Math.round(it * 10) / 10.0) }
        putOpt("label", label)
        putOpt("shopName", shopName)
        putOpt("shopContact", shopContact)
    }.toString().toByteArray(Charsets.UTF_8)

    companion object {
        fun from(
            report: FullDeviceReport,
            checkup: CheckupResults,
            appVersion: String,
            drainPerHour: Float? = null,
            label: String?,
            shopName: String?,
            shopContact: String?,
            nowMs: Long = System.currentTimeMillis()
        ): CertificatePayload {
            val health = HealthScore.compute(report, checkup)
            val b = report.battery
            return CertificatePayload(
                createdAtMs = nowMs,
                appVersion = appVersion,
                manufacturer = report.overview.manufacturer,
                model = report.overview.model,
                androidVersion = report.overview.androidVersion,
                apiLevel = report.overview.apiLevel,
                securityPatch = report.overview.securityPatch,
                healthScore = health.score,
                deductions = health.deductions.map { Triple(it.factor.name, it.points, it.detail) },
                batteryHealthPercent = HealthScore.batteryHealthPercent(b),
                batteryCycles = b.cycleCount,
                batteryDesignMah = b.designChargeMah ?: b.capacityMah,
                batteryMeasuredMah = b.measuredCapacity?.fullMah ?: b.fullChargeMah,
                batteryCondition = b.health,
                storageTotalGb = report.storage.totalInternalGb,
                storageUsedGb = report.storage.usedInternalGb,
                flashLifeUsed = report.storage.lifeUsed,
                bootloaderLocked = report.security.bootloaderLocked,
                encryption = report.security.encryption,
                checkup = CheckupTest.entries
                    .filter { checkup.status(it) != CheckStatus.NOT_RUN }
                    .associate { it.name to checkup.status(it).name },
                drainPerHour = drainPerHour,
                label = label?.trim()?.takeIf { it.isNotEmpty() },
                shopName = shopName?.trim()?.takeIf { it.isNotEmpty() },
                shopContact = shopContact?.trim()?.takeIf { it.isNotEmpty() }
            )
        }

        fun parse(bytes: ByteArray): CertificatePayload {
            val o = JSONObject(String(bytes, Charsets.UTF_8))
            val d = o.getJSONObject("device")
            val h = o.getJSONObject("health")
            val b = o.getJSONObject("battery")
            val s = o.getJSONObject("storage")
            val sec = o.getJSONObject("security")
            val c = o.getJSONObject("checkup")
            val ded = h.getJSONArray("deductions")
            fun JSONObject.intOrNull(k: String) = if (has(k) && !isNull(k)) getInt(k) else null
            fun JSONObject.strOrNull(k: String) = if (has(k) && !isNull(k)) getString(k) else null
            return CertificatePayload(
                createdAtMs = o.getLong("createdAt"),
                appVersion = o.getString("app"),
                manufacturer = d.getString("manufacturer"),
                model = d.getString("model"),
                androidVersion = d.getString("android"),
                apiLevel = d.getInt("api"),
                securityPatch = d.getString("patch"),
                healthScore = h.getInt("score"),
                deductions = (0 until ded.length()).map {
                    val x = ded.getJSONObject(it)
                    Triple(x.getString("factor"), x.getInt("points"), x.optString("detail"))
                },
                batteryHealthPercent = b.intOrNull("healthPercent"),
                batteryCycles = b.intOrNull("cycles"),
                batteryDesignMah = b.intOrNull("designMah"),
                batteryMeasuredMah = b.intOrNull("measuredMah"),
                batteryCondition = b.optString("condition"),
                storageTotalGb = s.getDouble("totalGb"),
                storageUsedGb = s.getDouble("usedGb"),
                flashLifeUsed = s.strOrNull("lifeUsed"),
                bootloaderLocked = if (sec.has("bootloaderLocked")) sec.getBoolean("bootloaderLocked") else null,
                encryption = sec.optString("encryption"),
                checkup = c.keys().asSequence().associateWith { c.getString(it) },
                drainPerHour = if (o.has("drainPerHour")) o.getDouble("drainPerHour").toFloat() else null,
                label = o.strOrNull("label"),
                shopName = o.strOrNull("shopName"),
                shopContact = o.strOrNull("shopContact")
            )
        }
    }
}
