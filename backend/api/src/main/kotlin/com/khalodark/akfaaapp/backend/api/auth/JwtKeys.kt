package com.khalodark.akfaaapp.backend.api.auth

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * The P-256 key pair that signs access tokens (ES256), named by [keyId] so a new key can be rolled out
 * next to the old one. Production loads it from the environment; development may generate one.
 */
class JwtKeys(val keyId: String, val privateKey: ECPrivateKey, val publicKey: ECPublicKey) {

    /** The private key as PKCS#8 PEM. */
    fun privateKeyPem(): String = pem("PRIVATE KEY", privateKey.encoded)

    /** The public key as X.509 (SPKI) PEM. */
    fun publicKeyPem(): String = pem("PUBLIC KEY", publicKey.encoded)

    companion object {
        private const val CURVE = "secp256r1"
        private const val PEM_LINE = 64

        /** A fresh key pair. Tokens signed with it die with the process, so only development uses it. */
        fun generate(keyId: String): JwtKeys {
            val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec(CURVE)) }.generateKeyPair()
            return JwtKeys(keyId, pair.private as ECPrivateKey, pair.public as ECPublicKey)
        }

        /**
         * Loads a key pair from PEM, as made by
         * `openssl genpkey -algorithm EC -pkeyopt ec_paramgen_curve:P-256` and `openssl pkey -pubout`.
         */
        fun fromPem(privateKeyPem: String, publicKeyPem: String, keyId: String): JwtKeys {
            val factory = KeyFactory.getInstance("EC")
            return JwtKeys(
                keyId = keyId,
                privateKey = factory.generatePrivate(PKCS8EncodedKeySpec(der(privateKeyPem))) as ECPrivateKey,
                publicKey = factory.generatePublic(X509EncodedKeySpec(der(publicKeyPem))) as ECPublicKey,
            )
        }

        private fun der(pem: String): ByteArray =
            Base64.getMimeDecoder().decode(pem.replace(Regex("-----[A-Z ]+-----"), "").trim())

        private fun pem(type: String, der: ByteArray): String =
            "-----BEGIN $type-----\n" + Base64.getMimeEncoder(PEM_LINE, "\n".toByteArray()).encodeToString(der) + "\n-----END $type-----\n"
    }
}
