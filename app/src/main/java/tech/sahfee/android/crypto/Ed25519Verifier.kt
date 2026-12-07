package tech.sahfee.android.crypto

import org.bouncycastle.crypto.params.Ed25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import tech.sahfee.android.data.SahfeeJwk
import tech.sahfee.android.data.SignedProof
import java.util.Base64

/**
 * Offline Ed25519 signature verifier using cached public JWKs from /.well-known/sahfee-keys.json.
 * Works across all Android API 26+ devices and JVM unit tests with zero network round trips.
 */
object Ed25519Verifier {
    fun verifyOffline(signedProof: SignedProof, publicKeyJwk: SahfeeJwk): Boolean {
        if (signedProof.algorithm != "Ed25519") return false
        if (publicKeyJwk.kty != "OKP" || publicKeyJwk.crv != "Ed25519") return false

        return runCatching {
            val pubKeyBytes = decodeBase64Url(publicKeyJwk.x)
            val sigBytes = decodeBase64Url(signedProof.signature)
            if (pubKeyBytes.size != 32 || sigBytes.size != 64) return false

            val payload = JpegProofExtractor.canonicalizeManifest(signedProof.manifest)
            val verifier = Ed25519Signer()
            verifier.init(false, Ed25519PublicKeyParameters(pubKeyBytes, 0))
            verifier.update(payload, 0, payload.size)
            verifier.verifySignature(sigBytes)
        }.getOrDefault(false)
    }

    private fun decodeBase64Url(input: String): ByteArray {
        val padded = when (input.length % 4) {
            2 -> "$input=="
            3 -> "$input="
            else -> input
        }
        return Base64.getUrlDecoder().decode(padded)
    }
}
