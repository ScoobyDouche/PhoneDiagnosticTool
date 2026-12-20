package com.phonediagnostic.data.cert

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyAttestationTest {

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun parsesMultiByteTags() {
        // [709] encodes as BF 85 45
        val el = Der.parse(DerTestEncoder.explicit(709, DerTestEncoder.int(5)))
        assertEquals(709, el.tagNumber)
        assertTrue(el.isContext && el.constructed)
        assertEquals(5L, el.children().single().asInt())
    }

    @Test
    fun parsesLongLengths() {
        val big = ByteArray(300) { 7 }
        val el = Der.parse(DerTestEncoder.octets(big))
        assertEquals(300, el.length)
        assertArrayEquals(big, el.content)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsOverrun() {
        Der.parse(byteArrayOf(0x04, 0x05, 1, 2))
    }

    @Test
    fun readsTheFieldsACertificateNeeds() {
        val challenge = ByteArray(32) { it.toByte() }
        val signer = hex(CertificateVerifier.RELEASE_SIGNER)
        val att = KeyAttestation.parse(
            DerTestEncoder.keyDescription(securityLevel = 2, challenge = challenge, bootState = 0, locked = true, signer = signer)
        )
        assertEquals(SecurityLevel.STRONGBOX, att.securityLevel)
        assertArrayEquals(challenge, att.challenge)
        assertEquals(BootState.VERIFIED, att.bootState)
        assertEquals(true, att.deviceLocked)
        assertEquals(202611, att.osPatchLevel)
        assertEquals(listOf("com.phonediagnostic"), att.packageNames)
        assertArrayEquals(signer, att.signerDigests.single())
    }

    @Test
    fun readsUnlockedUnverifiedPhones() {
        val att = KeyAttestation.parse(
            DerTestEncoder.keyDescription(securityLevel = 0, challenge = ByteArray(4), bootState = 2, locked = false, signer = ByteArray(32))
        )
        assertEquals(SecurityLevel.SOFTWARE, att.securityLevel)
        assertEquals(BootState.UNVERIFIED, att.bootState)
        assertEquals(false, att.deviceLocked)
    }
}
