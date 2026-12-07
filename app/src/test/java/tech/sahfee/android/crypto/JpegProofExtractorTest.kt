package tech.sahfee.android.crypto

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tech.sahfee.android.data.ProofManifest
import tech.sahfee.android.data.SahfeeJwk
import tech.sahfee.android.data.SignedProof
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.security.SecureRandom
import java.util.Base64

class JpegProofExtractorTest {
    private val json = Json { encodeDefaults = true }

    private fun sampleManifest(): ProofManifest = ProofManifest(
        version = "1",
        proofId = "shf_9k2x7p4m",
        capturedAt = "2026-12-08T10:00:00.000Z",
        sha256 = "a".repeat(64),
        pHash = "ac84f091c327de5a",
        itemTitle = "MacBook Pro 16\"",
        livenessScore = 99.0,
        issuer = "https://sahfee.tech",
        keyId = "shf-ed25519-test123",
    )

    private fun buildMinimalJpegWithCom(commentText: String): ByteArray {
        val commentBytes = commentText.toByteArray(StandardCharsets.UTF_8)
        val segLen = commentBytes.size + 2
        val out = ByteArrayOutputStream()
        // SOI
        out.write(0xFF)
        out.write(0xD8)
        // COM segment
        out.write(0xFF)
        out.write(0xFE)
        out.write((segLen shr 8) and 0xFF)
        out.write(segLen and 0xFF)
        out.write(commentBytes)
        // EOI
        out.write(0xFF)
        out.write(0xD9)
        return out.toByteArray()
    }

    @Test
    fun canonicalizesManifestInExactAlphabeticalOrder() {
        val canonical = String(JpegProofExtractor.canonicalizeManifest(sampleManifest()), StandardCharsets.UTF_8)
        val expected =
            """{"capturedAt":"2026-12-08T10:00:00.000Z","issuer":"https://sahfee.tech","itemTitle":"MacBook Pro 16\"","keyId":"shf-ed25519-test123","livenessScore":99,"pHash":"ac84f091c327de5a","proofId":"shf_9k2x7p4m","sha256":"${"a".repeat(64)}","version":"1"}"""
        assertEquals(expected, canonical)
    }

    @Test
    fun extractsEmbeddedProofAndVerifiesEd25519Offline() {
        val keyGen = Ed25519KeyPairGenerator()
        keyGen.init(Ed25519KeyGenerationParameters(SecureRandom()))
        val pair = keyGen.generateKeyPair()
        val priv = pair.private as Ed25519PrivateKeyParameters
        val pub = pair.public as Ed25519PublicKeyParameters

        val manifest = sampleManifest()
        val payload = JpegProofExtractor.canonicalizeManifest(manifest)

        val signer = Ed25519Signer()
        signer.init(true, priv)
        signer.update(payload, 0, payload.size)
        val signatureB64Url = Base64.getUrlEncoder().withoutPadding().encodeToString(signer.generateSignature())

        val signedProof = SignedProof(
            manifest = manifest,
            algorithm = "Ed25519",
            signature = signatureB64Url,
        )

        val jpegBytes = buildMinimalJpegWithCom("SAHFEE:v1:${json.encodeToString(signedProof)}")
        val extracted = JpegProofExtractor.extract(jpegBytes)
        assertNotNull(extracted)
        assertEquals("shf_9k2x7p4m", extracted!!.manifest.proofId)

        val pubJwk = SahfeeJwk(
            kty = "OKP",
            crv = "Ed25519",
            x = Base64.getUrlEncoder().withoutPadding().encodeToString(pub.encoded),
            kid = manifest.keyId,
        )

        assertTrue(Ed25519Verifier.verifyOffline(extracted, pubJwk))

        // Tampering with itemTitle must fail signature check
        val tampered = extracted.copy(manifest = extracted.manifest.copy(itemTitle = "Stolen Listing"))
        assertFalse(Ed25519Verifier.verifyOffline(tampered, pubJwk))
    }

    @Test
    fun returnsNullForPlainJpegWithoutSahfeeReceipt() {
        val plainJpeg = buildMinimalJpegWithCom("Created by Camera")
        assertNull(JpegProofExtractor.extract(plainJpeg))
    }
}
