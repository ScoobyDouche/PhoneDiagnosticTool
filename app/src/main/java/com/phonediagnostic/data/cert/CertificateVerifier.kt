package com.phonediagnostic.data.cert

import java.io.ByteArrayInputStream
import java.security.Signature
import java.security.cert.CertPathValidator
import java.security.cert.CertificateFactory
import java.security.cert.PKIXParameters
import java.security.cert.TrustAnchor
import java.security.cert.X509Certificate
import java.util.Date

/** One thing the verifier looked at. [ok] is null when it could not be checked. */
data class VerificationCheck(val kind: Kind, val ok: Boolean?, val detail: String = "") {
    enum class Kind {
        /** The file parses as a checkup certificate. */
        FORMAT,
        /** The payload was signed by the certified key. */
        SIGNATURE,
        /** Every certificate in the chain is signed by the next one. */
        CHAIN,
        /** The chain ends at one of Google's attestation roots. */
        GOOGLE_ROOT,
        /** The key was made for exactly this payload. */
        CHALLENGE,
        /** The key lives in secure hardware (TEE or StrongBox), not software. */
        HARDWARE_KEY,
        /** The phone booted software its maker signed. */
        VERIFIED_BOOT,
        /** The bootloader was locked. */
        BOOTLOADER_LOCKED,
        /** The key was asked for by an official build of this app. */
        GENUINE_APP
    }
}

enum class Verdict {
    /** Every check passed. */
    TRUSTED,
    /** Intact and signed, but something weakens what it proves (see the checks). */
    CAUTION,
    /** Edited, broken, or not made by this app. */
    INVALID
}

data class VerificationResult(
    val verdict: Verdict,
    val checks: List<VerificationCheck>,
    val payload: CertificatePayload? = null,
    val code: String? = null,
    val attestation: KeyAttestation? = null
)

/**
 * Checks a checkup certificate entirely offline. Pure JVM code: no Android
 * APIs, so it is unit-tested directly.
 *
 * What it cannot do offline is consult Google's attestation revocation list,
 * which is how leaked device keys are withdrawn; the screen says so.
 */
object CertificateVerifier {

    /** SHA-256 of the SubjectPublicKeyInfo of each Google hardware attestation root. */
    private val GOOGLE_ROOT_KEYS = setOf(
        // RSA root (2016, reissued 2022 with the same key)
        "feb2ea7551ee316ed4bb443c8293b884dbfdea40b603ee3e4f4a897e4580fbae",
        // ECDSA P-384 "Key Attestation CA1" root (2025)
        "3ee44512a1af2beb39c889490c60ea3f82e43f5d5a5532f5ab9419f676cd07ec"
    )

    /** SHA-256 of the certificate that signs GitHub releases. */
    const val RELEASE_SIGNER = "4c53a7f01e201f7bfd645c9be553a92c79d6359d8c88e4a77d1eb24e246829ff"

    /** SHA-256 of the CI debug certificate, whose private key is public in the repository. */
    const val DEBUG_SIGNER = "0aa446ad96d5152a535a80f1c070c85867c610421633334697defaf9103f9628"

    private const val PACKAGE_PREFIX = "com.phonediagnostic"

    private val STRUCTURAL = setOf(
        VerificationCheck.Kind.FORMAT,
        VerificationCheck.Kind.SIGNATURE,
        VerificationCheck.Kind.CHAIN,
        VerificationCheck.Kind.GOOGLE_ROOT,
        VerificationCheck.Kind.CHALLENGE
    )

    fun verify(fileBytes: ByteArray): VerificationResult {
        val cert = try {
            CheckupCertificate.fromFileJson(String(fileBytes, Charsets.UTF_8))
        } catch (e: Exception) {
            return invalid(VerificationCheck(VerificationCheck.Kind.FORMAT, false, e.message.orEmpty()))
        }
        return verify(cert)
    }

    fun verify(cert: CheckupCertificate): VerificationResult {
        val checks = ArrayList<VerificationCheck>()
        val payload = try {
            CertificatePayload.parse(cert.payload)
        } catch (e: Exception) {
            return invalid(VerificationCheck(VerificationCheck.Kind.FORMAT, false, e.message.orEmpty()))
        }
        val x509 = try {
            val cf = CertificateFactory.getInstance("X.509")
            cert.chain.map { cf.generateCertificate(ByteArrayInputStream(it)) as X509Certificate }
        } catch (e: Exception) {
            return invalid(VerificationCheck(VerificationCheck.Kind.FORMAT, false, e.message.orEmpty()))
        }
        if (x509.isEmpty()) {
            return invalid(VerificationCheck(VerificationCheck.Kind.FORMAT, false, "No certificate chain"))
        }
        checks += VerificationCheck(VerificationCheck.Kind.FORMAT, true)

        // 1. The payload was signed by the leaf key.
        val leaf = x509[0]
        val sigOk = runCatching {
            Signature.getInstance(cert.alg.jca).run {
                initVerify(leaf.publicKey)
                update(cert.payload)
                verify(cert.signature)
            }
        }.getOrDefault(false)
        checks += VerificationCheck(VerificationCheck.Kind.SIGNATURE, sigOk)

        // 2. Each certificate is signed by the next; the last signs itself.
        // Intermediates are checked for validity on the day the certificate
        // was made: provisioned attestation keys are short-lived by design,
        // and a buyer may verify weeks later.
        val made = Date(payload.createdAtMs)
        var chainOk = true
        var chainDetail = ""
        // The attestation record may appear on the leaf only.
        if (x509.drop(1).any { it.getExtensionValue(KeyAttestation.OID) != null }) {
            chainOk = false
            chainDetail = "Attestation record outside the leaf certificate"
        }
        for (i in x509.indices) {
            if (!chainOk) break
            val issuer = if (i + 1 < x509.size) x509[i + 1] else x509[i]
            val ok = runCatching { x509[i].verify(issuer.publicKey); true }.getOrDefault(false)
            if (!ok) {
                chainOk = false
                chainDetail = "Certificate ${i + 1} of ${x509.size} is not signed by its issuer"
                break
            }
            // Every issuer must be a CA allowed to sign certificates. Without
            // this, a genuine attested key from any app could sign a forged
            // leaf carrying a made-up attestation record.
            if (i + 1 < x509.size && (issuer.basicConstraints < 0 || issuer.keyUsage?.getOrNull(5) != true)) {
                chainOk = false
                chainDetail = "Certificate ${i + 2} of ${x509.size} is not a certificate authority"
                break
            }
            if (i > 0 && runCatching { x509[i].checkValidity(made); true }.getOrDefault(false).not()) {
                chainOk = false
                chainDetail = "Certificate ${i + 1} of ${x509.size} was not valid when this was made"
                break
            }
        }
        // Then the standard PKIX path check against the pinned Google root
        // certificates, which also enforces CA flags, key usage and path
        // length. Revocation needs the network, so it is off (see the note on
        // the screen). Checked at the leaf's own start time or later: the
        // payload's clock reading is taken just before the key is made.
        if (chainOk) {
            val err = pkixError(x509, Date(maxOf(payload.createdAtMs, x509[0].notBefore.time)))
            if (err != null) {
                chainOk = false
                chainDetail = err
            }
        }
        checks += VerificationCheck(VerificationCheck.Kind.CHAIN, chainOk, chainDetail)

        val rootKey = hex(CheckupCertificate.sha256(x509.last().publicKey.encoded))
        val googleRoot = rootKey in GOOGLE_ROOT_KEYS
        checks += VerificationCheck(VerificationCheck.Kind.GOOGLE_ROOT, googleRoot)

        // Everything below comes from the attestation record, which is only
        // as trustworthy as the chain that signed it. Anyone can mint their
        // own chain claiming "official app, secure hardware", so without an
        // intact chain to Google none of those claims are evaluated or shown.
        if (!chainOk || !googleRoot) return finish(checks, payload, cert, null)

        // 3. The attestation record.
        val att = runCatching { KeyAttestation.from(leaf) }.getOrNull()
        if (att == null) {
            checks += VerificationCheck(VerificationCheck.Kind.CHALLENGE, false, "No attestation record")
            return finish(checks, payload, cert, null)
        }
        checks += VerificationCheck(
            VerificationCheck.Kind.CHALLENGE,
            att.challenge.contentEquals(CheckupCertificate.sha256(cert.payload))
        )
        checks += VerificationCheck(
            VerificationCheck.Kind.HARDWARE_KEY,
            att.securityLevel == SecurityLevel.TRUSTED_ENVIRONMENT || att.securityLevel == SecurityLevel.STRONGBOX,
            att.securityLevel.name
        )
        checks += VerificationCheck(
            VerificationCheck.Kind.VERIFIED_BOOT,
            when (att.bootState) {
                BootState.UNKNOWN -> null
                BootState.VERIFIED -> true
                else -> false
            },
            att.bootState.name
        )
        checks += VerificationCheck(VerificationCheck.Kind.BOOTLOADER_LOCKED, att.deviceLocked)

        val digests = att.signerDigests.map { hex(it) }
        val ourPackage = att.packageNames.isNotEmpty() && att.packageNames.all { it.startsWith(PACKAGE_PREFIX) }
        checks += when {
            ourPackage && RELEASE_SIGNER in digests ->
                VerificationCheck(VerificationCheck.Kind.GENUINE_APP, true, att.packageNames.joinToString())
            ourPackage && DEBUG_SIGNER in digests ->
                VerificationCheck(VerificationCheck.Kind.GENUINE_APP, false, "DEVELOPMENT")
            else ->
                VerificationCheck(VerificationCheck.Kind.GENUINE_APP, false, "UNKNOWN")
        }
        return finish(checks, payload, cert, att)
    }

    private fun finish(
        checks: List<VerificationCheck>,
        payload: CertificatePayload,
        cert: CheckupCertificate,
        att: KeyAttestation?
    ): VerificationResult {
        val structuralFail = checks.any { it.kind in STRUCTURAL && it.ok == false }
        // A key made by some other app proves nothing about what it signed.
        val foreignApp = checks.any { it.kind == VerificationCheck.Kind.GENUINE_APP && it.detail == "UNKNOWN" }
        val verdict = when {
            structuralFail || foreignApp -> Verdict.INVALID
            checks.any { it.ok != true } -> Verdict.CAUTION
            else -> Verdict.TRUSTED
        }
        return VerificationResult(verdict, checks, payload, cert.code, att)
    }

    /** Null when [chain] validates to one of [GoogleRoots]; otherwise why not. */
    private fun pkixError(chain: List<X509Certificate>, at: Date): String? = try {
        val anchors = GoogleRoots.certificates.map { TrustAnchor(it, null) }.toSet()
        // The anchor itself is not part of the path PKIX validates.
        val path = chain.filterNot { c -> GoogleRoots.certificates.any { it.publicKey == c.publicKey } }
        val params = PKIXParameters(anchors).apply {
            isRevocationEnabled = false
            date = at
        }
        CertPathValidator.getInstance("PKIX")
            .validate(CertificateFactory.getInstance("X.509").generateCertPath(path), params)
        null
    } catch (e: Exception) {
        e.message ?: e.javaClass.simpleName
    }

    private fun invalid(check: VerificationCheck) = VerificationResult(Verdict.INVALID, listOf(check))

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
}
