package com.phonediagnostic.data.cert

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * Makes a fresh hardware key for one certificate, with the payload's hash as
 * the attestation challenge, signs the payload with it, and returns the
 * signature and attestation chain. The key is deleted afterwards: nothing
 * else is ever signed with it, and the chain carries its public half.
 */
object CertificateSigner {

    private const val KEYSTORE = "AndroidKeyStore"

    class SigningException(message: String, cause: Throwable? = null) : Exception(message, cause)

    fun sign(payload: ByteArray): CheckupCertificate {
        val alias = "checkup-cert-${System.nanoTime()}"
        val challenge = CheckupCertificate.sha256(payload)
        val ks = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        try {
            // P-384 in the trusted environment where the phone supports it.
            // StrongBox chips are only required to do P-256, so that is the
            // fallback, first in StrongBox and then in the trusted environment.
            val alg = when {
                runCatching { generate(alias, challenge, Alg.ES384, strongBox = false) }.isSuccess -> Alg.ES384
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    runCatching { generate(alias, challenge, Alg.ES256, strongBox = true) }.isSuccess -> Alg.ES256
                runCatching { generate(alias, challenge, Alg.ES256, strongBox = false) }.isSuccess -> Alg.ES256
                else -> throw SigningException("This phone could not make an attested key")
            }

            val key = ks.getKey(alias, null) as? PrivateKey
                ?: throw SigningException("Key not found after generation")
            val signature = Signature.getInstance(alg.jca).run {
                initSign(key)
                update(payload)
                sign()
            }
            val chain = ks.getCertificateChain(alias)?.map { it.encoded }
            if (chain.isNullOrEmpty() || chain.size < 2) {
                throw SigningException("This phone does not provide key attestation")
            }
            return CheckupCertificate(payload, signature, chain, alg)
        } finally {
            runCatching { ks.deleteEntry(alias) }
        }
    }

    private fun generate(alias: String, challenge: ByteArray, alg: Alg, strongBox: Boolean) {
        runCatching { KeyStore.getInstance(KEYSTORE).apply { load(null) }.deleteEntry(alias) }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_SIGN)
            .setAlgorithmParameterSpec(ECGenParameterSpec(alg.curve))
            .setDigests(if (alg == Alg.ES384) KeyProperties.DIGEST_SHA384 else KeyProperties.DIGEST_SHA256)
            .setAttestationChallenge(challenge)
            .apply {
                if (strongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) setIsStrongBoxBacked(true)
            }
            .build()
        KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE).run {
            initialize(spec)
            generateKeyPair()
        }
    }
}
