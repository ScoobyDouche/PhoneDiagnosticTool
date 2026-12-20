package com.phonediagnostic.data.cert

import java.security.cert.X509Certificate

/** Where the attested key lives. */
enum class SecurityLevel { SOFTWARE, TRUSTED_ENVIRONMENT, STRONGBOX, UNKNOWN }

/** What the bootloader said about the software it started. */
enum class BootState { VERIFIED, SELF_SIGNED, UNVERIFIED, FAILED, UNKNOWN }

/**
 * The parts of Android's key attestation record (the KeyDescription extension
 * on the leaf certificate) that a checkup certificate depends on.
 */
data class KeyAttestation(
    val attestationVersion: Int,
    val securityLevel: SecurityLevel,
    val challenge: ByteArray,
    val bootState: BootState,
    val deviceLocked: Boolean?,
    /** YYYYMM, as the secure hardware reports it. */
    val osPatchLevel: Int?,
    val packageNames: List<String>,
    /** SHA-256 digests of the signing certificates of the app that made the key. */
    val signerDigests: List<ByteArray>
) {
    companion object {
        const val OID = "1.3.6.1.4.1.11129.2.1.17"

        private const val TAG_ROOT_OF_TRUST = 704
        private const val TAG_OS_PATCH_LEVEL = 706
        private const val TAG_ATTESTATION_APP_ID = 709

        fun from(cert: X509Certificate): KeyAttestation? {
            val ext = cert.getExtensionValue(OID) ?: return null
            // getExtensionValue returns the extnValue still wrapped in its OCTET STRING.
            return parse(Der.parse(ext).content)
        }

        /** Parses a DER KeyDescription. Throws on malformed input. */
        fun parse(keyDescription: ByteArray): KeyAttestation {
            val seq = Der.parse(keyDescription).children()
            require(seq.size >= 8) { "KeyDescription has ${seq.size} fields" }
            val version = seq[0].asInt().toInt()
            val level = when (seq[1].asInt().toInt()) {
                0 -> SecurityLevel.SOFTWARE
                1 -> SecurityLevel.TRUSTED_ENVIRONMENT
                2 -> SecurityLevel.STRONGBOX
                else -> SecurityLevel.UNKNOWN
            }
            val challenge = seq[4].content
            val softwareEnforced = seq[6].children()
            val hardwareEnforced = seq[7].children()

            fun find(tag: Int): DerElement? =
                (hardwareEnforced + softwareEnforced)
                    .firstOrNull { it.isContext && it.tagNumber == tag }
                    ?.children()?.firstOrNull()

            var bootState = BootState.UNKNOWN
            var locked: Boolean? = null
            find(TAG_ROOT_OF_TRUST)?.children()?.let { rot ->
                if (rot.size >= 3) {
                    locked = rot[1].asBoolean()
                    bootState = when (rot[2].asInt().toInt()) {
                        0 -> BootState.VERIFIED
                        1 -> BootState.SELF_SIGNED
                        2 -> BootState.UNVERIFIED
                        3 -> BootState.FAILED
                        else -> BootState.UNKNOWN
                    }
                }
            }

            val patch = find(TAG_OS_PATCH_LEVEL)?.asInt()?.toInt()

            val packages = ArrayList<String>()
            val digests = ArrayList<ByteArray>()
            find(TAG_ATTESTATION_APP_ID)?.let { wrapped ->
                val appId = Der.parse(wrapped.content).children()
                if (appId.size >= 2) {
                    appId[0].children().forEach { info ->
                        info.children().firstOrNull()?.let { packages += String(it.content, Charsets.UTF_8) }
                    }
                    appId[1].children().forEach { digests += it.content }
                }
            }

            return KeyAttestation(version, level, challenge, bootState, locked, patch, packages, digests)
        }
    }
}
