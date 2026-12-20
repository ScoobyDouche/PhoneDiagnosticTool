package com.phonediagnostic

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.phonediagnostic.data.cert.CertificatePayload
import com.phonediagnostic.data.cert.CertificateSigner
import com.phonediagnostic.data.cert.CertificateVerifier
import com.phonediagnostic.data.cert.VerificationCheck
import com.phonediagnostic.data.cert.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

/** Signs with this phone's real secure hardware and verifies with Android's own crypto. */
@RunWith(AndroidJUnit4::class)
class CertificateDeviceTest {

    private fun payload() = CertificatePayload(
        createdAtMs = System.currentTimeMillis(), appVersion = "test", manufacturer = "Test", model = "Device",
        androidVersion = "16", apiLevel = 36, securityPatch = "2026-11-05", healthScore = 90,
        deductions = emptyList(), batteryHealthPercent = 90, batteryCycles = null, batteryDesignMah = null,
        batteryMeasuredMah = null, batteryCondition = "Good", storageTotalGb = 128.0, storageUsedGb = 10.0,
        flashLifeUsed = null, bootloaderLocked = true, encryption = "", checkup = mapOf("TOUCH" to "PASS"),
        label = null, shopName = null, shopContact = null
    )

    private fun check(r: com.phonediagnostic.data.cert.VerificationResult, k: VerificationCheck.Kind) =
        r.checks.first { it.kind == k }.ok

    @Test
    fun signsAndVerifiesOnDevice() {
        val cert = CertificateSigner.sign(payload().toBytes())
        val r = CertificateVerifier.verify(cert.toFileJson().toByteArray())
        assertNotEquals(Verdict.INVALID, r.verdict)
        assertEquals(true, check(r, VerificationCheck.Kind.SIGNATURE))
        assertEquals(true, check(r, VerificationCheck.Kind.CHAIN))
        assertEquals(true, check(r, VerificationCheck.Kind.GOOGLE_ROOT))
        assertEquals(true, check(r, VerificationCheck.Kind.CHALLENGE))
    }

    @Test
    fun editedPayloadIsInvalid() {
        val cert = CertificateSigner.sign(payload().toBytes())
        val edited = cert.copy(payload = String(cert.payload).replace("\"score\":90", "\"score\":99").toByteArray())
        assertEquals(Verdict.INVALID, CertificateVerifier.verify(edited).verdict)
    }

    @Test
    fun droppingTheChainIsInvalid() {
        val cert = CertificateSigner.sign(payload().toBytes())
        assertEquals(Verdict.INVALID, CertificateVerifier.verify(cert.copy(chain = cert.chain.take(1))).verdict)
    }
}
