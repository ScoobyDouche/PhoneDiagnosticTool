package com.phonediagnostic.data.cert

import java.io.ByteArrayOutputStream

/** Minimal DER writer for building attestation records in tests. */
object DerTestEncoder {
    private fun len(n: Int): ByteArray = when {
        n < 0x80 -> byteArrayOf(n.toByte())
        n < 0x100 -> byteArrayOf(0x81.toByte(), n.toByte())
        else -> byteArrayOf(0x82.toByte(), (n shr 8).toByte(), n.toByte())
    }

    fun tlv(tag: Int, content: ByteArray): ByteArray = byteArrayOf(tag.toByte()) + len(content.size) + content

    fun seq(vararg items: ByteArray) = tlv(0x30, items.fold(ByteArray(0)) { a, b -> a + b })
    fun set(vararg items: ByteArray) = tlv(0x31, items.fold(ByteArray(0)) { a, b -> a + b })
    fun int(v: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var started = false
        for (shift in 24 downTo 0 step 8) {
            val b = (v shr shift) and 0xFF
            if (!started && b == 0 && shift > 0) continue
            if (!started && b and 0x80 != 0) out.write(0)
            started = true
            out.write(b)
        }
        return tlv(0x02, out.toByteArray())
    }
    fun enum(v: Int) = tlv(0x0A, int(v).drop(2).toByteArray())
    fun octets(b: ByteArray) = tlv(0x04, b)
    fun bool(v: Boolean) = tlv(0x01, byteArrayOf(if (v) 0xFF.toByte() else 0))

    /** Context-specific, constructed, explicit tag with a multi-byte tag number (e.g. [704]). */
    fun explicit(tagNumber: Int, inner: ByteArray): ByteArray {
        val head = if (tagNumber < 31) {
            byteArrayOf((0xA0 or tagNumber).toByte())
        } else {
            val parts = ArrayList<Int>()
            var n = tagNumber
            while (n > 0) { parts.add(0, n and 0x7F); n = n shr 7 }
            byteArrayOf(0xBF.toByte()) + parts.mapIndexed { i, p -> (if (i < parts.size - 1) p or 0x80 else p).toByte() }
        }
        return head + len(inner.size) + inner
    }

    fun keyDescription(
        securityLevel: Int = 1,
        challenge: ByteArray,
        bootState: Int = 0,
        locked: Boolean = true,
        patch: Int = 202611,
        packageName: String = "com.phonediagnostic",
        signer: ByteArray
    ): ByteArray {
        val appId = seq(
            set(seq(octets(packageName.toByteArray()), int(40))),
            set(octets(signer))
        )
        val software = seq(explicit(709, octets(appId)))
        val hardware = seq(
            explicit(704, seq(octets(ByteArray(32)), bool(locked), enum(bootState), octets(ByteArray(32)))),
            explicit(706, int(patch))
        )
        return seq(
            int(300), enum(securityLevel), int(300), enum(securityLevel),
            octets(challenge), octets(ByteArray(0)), software, hardware
        )
    }
}
