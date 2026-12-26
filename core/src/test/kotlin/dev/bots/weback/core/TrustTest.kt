package dev.bots.weback.core

import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrustTest {
    private fun sign(data: ByteArray, privateKey: java.security.PrivateKey): String {
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(privateKey)
        signature.update(data)
        return Base64.getEncoder().encodeToString(signature.sign())
    }

    private fun newKeyPair(): java.security.KeyPair =
        KeyPairGenerator.getInstance("EC").apply { initialize(256) }.generateKeyPair()

    @Test
    fun `valid signature verifies`() {
        val keyPair = newKeyPair()
        val data = "manifest-bytes".toByteArray()
        val sig = sign(data, keyPair.private)
        val pub = Base64.getEncoder().encodeToString(keyPair.public.encoded)
        assertTrue(Trust.verify(data, sig, pub))
    }

    @Test
    fun `tampered data fails`() {
        val keyPair = newKeyPair()
        val sig = sign("original".toByteArray(), keyPair.private)
        val pub = Base64.getEncoder().encodeToString(keyPair.public.encoded)
        assertFalse(Trust.verify("tampered".toByteArray(), sig, pub))
    }

    @Test
    fun `wrong key fails`() {
        val signer = newKeyPair()
        val other = newKeyPair()
        val data = "payload".toByteArray()
        val sig = sign(data, signer.private)
        val pub = Base64.getEncoder().encodeToString(other.public.encoded)
        assertFalse(Trust.verify(data, sig, pub))
    }

    @Test
    fun `malformed signature fails closed`() {
        val keyPair = newKeyPair()
        val pub = Base64.getEncoder().encodeToString(keyPair.public.encoded)
        assertFalse(Trust.verify("data".toByteArray(), "not-base64!!", pub))
    }

    @Test
    fun `pinned key parses and is a valid EC public key`() {
        val decoded = Base64.getDecoder().decode(Trust.SIGNING_KEY_B64)
        val key = java.security.KeyFactory.getInstance("EC")
            .generatePublic(java.security.spec.X509EncodedKeySpec(decoded))
        assertEquals("EC", key.algorithm)
    }

    @Test
    fun `sha256 hex is stable`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            Trust.sha256Hex(ByteArray(0)),
        )
    }
}
