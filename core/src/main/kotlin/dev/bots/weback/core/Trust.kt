package dev.bots.weback.core

import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * Root of trust for the verified boot chain.
 *
 * Every shipped artifact (asset manifest, methods catalog, profiles catalog,
 * ledger) is signed with the EC P-256 key whose public half is pinned here.
 * The private key never lives in the repo; see scripts/sign-artifacts.sh.
 */
object Trust {
    // X.509 SubjectPublicKeyInfo, base64 DER, single line.
    const val SIGNING_KEY_B64 =
        "MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEDd2DiBDq2bZyRSlRwq/aKLR08zI0IUKVpb15mrPR6Abm/OBwKZ/n0MkeKAegpwWS8edBNY0kqYz4LAGAmb4zPQ=="

    /** Verify a base64 ECDSA/SHA-256 signature over [data]. False on any error. */
    fun verify(
        data: ByteArray,
        signatureBase64: String,
        publicKeyBase64: String = SIGNING_KEY_B64,
    ): Boolean = runCatching {
        val decoder = Base64.getDecoder()
        val key = KeyFactory.getInstance("EC")
            .generatePublic(X509EncodedKeySpec(decoder.decode(publicKeyBase64)))
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initVerify(key)
        signature.update(data)
        signature.verify(decoder.decode(signatureBase64.trim()))
    }.getOrDefault(false)

    fun sha256Hex(data: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(data)
            .joinToString("") { "%02x".format(it) }
}
