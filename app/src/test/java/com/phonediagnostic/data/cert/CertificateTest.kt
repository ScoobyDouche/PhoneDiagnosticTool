package com.phonediagnostic.data.cert

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Base64

class CertificateTest {

    private fun payload(label: String? = "Stock #12") = CertificatePayload(
        createdAtMs = 1_766_000_000_000L,
        appVersion = "1.7.0",
        manufacturer = "Google",
        model = "Pixel 8",
        androidVersion = "16",
        apiLevel = 36,
        securityPatch = "2026-11-05",
        healthScore = 82,
        deductions = listOf(Triple("BATTERY_WORN", 10, "87%"), Triple("BATTERY_UNKNOWN", 0, "")),
        batteryHealthPercent = 87,
        batteryCycles = 412,
        batteryDesignMah = 4575,
        batteryMeasuredMah = 3980,
        batteryCondition = "Good",
        storageTotalGb = 128.0,
        storageUsedGb = 40.5,
        flashLifeUsed = "0–10% used",
        bootloaderLocked = true,
        encryption = "Encrypted (file-based)",
        checkup = mapOf("TOUCH" to "PASS", "SPEAKER" to "FAIL"),
        label = label,
        shopName = null,
        shopContact = null
    )

    @Test
    fun payloadRoundTrips() {
        val p = payload()
        assertEquals(p, CertificatePayload.parse(p.toBytes()))
        assertEquals(1, p.checkupPassed)
        assertEquals(1, p.checkupFailed)
        assertNull(CertificatePayload.parse(payload(label = null).toBytes()).label)
        val withDrain = payload().copy(drainPerHour = 9.4f)
        assertEquals(9.4f, CertificatePayload.parse(withDrain.toBytes()).drainPerHour!!, 0.001f)
    }

    @Test
    fun fileRoundTrips() {
        val c = CheckupCertificate(payload().toBytes(), byteArrayOf(1, 2, 3), listOf(byteArrayOf(9), byteArrayOf(8)), Alg.ES384)
        val back = CheckupCertificate.fromFileJson(c.toFileJson())
        assertArrayEquals(c.payload, back.payload)
        assertArrayEquals(c.signature, back.signature)
        assertEquals(2, back.chain.size)
        assertEquals(Alg.ES384, back.alg)
        assertEquals(c.code, back.code)
    }

    @Test
    fun codeIsStableAndGrouped() {
        val code = CheckupCertificate.codeFor("hello".toByteArray())
        assertTrue(code.matches(Regex("[0-9A-F]{4}-[0-9A-F]{4}-[0-9A-F]{4}")))
        // SHA-256("hello") starts 2cf24dba5fb0
        assertEquals("2CF2-4DBA-5FB0", code)
    }

    @Test
    fun rejectsGarbage() {
        assertEquals(Verdict.INVALID, CertificateVerifier.verify("not json".toByteArray()).verdict)
        assertEquals(Verdict.INVALID, CertificateVerifier.verify("""{"format":"other"}""".toByteArray()).verdict)
    }

    @Test
    fun rejectsUnknownAlgorithm() {
        val json = """{"format":"phonediag-cert/1","alg":"RS1","payload":"","signature":"","chain":[]}"""
        val r = CertificateVerifier.verify(json.toByteArray())
        assertEquals(Verdict.INVALID, r.verdict)
        assertEquals(VerificationCheck.Kind.FORMAT, r.checks.single().kind)
    }

    @Test
    fun rejectsBadChainBytes() {
        val c = CheckupCertificate(payload().toBytes(), byteArrayOf(1), listOf(byteArrayOf(1, 2, 3)), Alg.ES256)
        assertEquals(Verdict.INVALID, CertificateVerifier.verify(c.toFileJson().toByteArray()).verdict)
    }

    /**
     * A real certificate made on a phone, when one is supplied: run with
     * -Dcert.fixture=/path/to/…-certificate.json. Not committed, since a real
     * attestation chain belongs to a real phone. The instrumented test signs
     * and verifies on a device instead.
     */
    @Test
    fun realCertificateVerifiesAndTamperingIsCaught() {
        val path = System.getProperty("cert.fixture")
        assumeTrue("no fixture", !path.isNullOrBlank() && File(path).exists())
        val bytes = File(path!!).readBytes()
        val ok = CertificateVerifier.verify(bytes)
        assertTrue(ok.verdict != Verdict.INVALID)
        assertTrue(ok.checks.first { it.kind == VerificationCheck.Kind.GOOGLE_ROOT }.ok == true)

        val cert = CheckupCertificate.fromFileJson(String(bytes))
        val edited = String(cert.payload).replace("\"score\":", "\"score\":1")
        val tampered = cert.copy(payload = edited.toByteArray())
        val bad = CertificateVerifier.verify(tampered)
        assertEquals(Verdict.INVALID, bad.verdict)
        assertEquals(false, bad.checks.first { it.kind == VerificationCheck.Kind.SIGNATURE }.ok)
        assertEquals(false, bad.checks.first { it.kind == VerificationCheck.Kind.CHALLENGE }.ok)
        Base64.getDecoder() // keep import used on JVMs that warn
    }
}
