package tech.sahfee.android.crypto

import kotlinx.serialization.json.Json
import tech.sahfee.android.data.ProofManifest
import tech.sahfee.android.data.SignedProof
import java.nio.charset.StandardCharsets

/**
 * Extracts invisible SAHFEE:v1: Ed25519 proof receipts embedded inside JPEG COM (0xFF 0xFE)
 * segments without altering pixels or requiring visible watermarks.
 */
object JpegProofExtractor {
    private const val MAGIC_PREFIX = "SAHFEE:v1:"

    private val json = Json {
        ignoreUnknownKeys = true
    }

    fun extract(jpegBytes: ByteArray): SignedProof? {
        if (jpegBytes.size < 4) return null
        if ((jpegBytes[0].toInt() and 0xFF) != 0xFF || (jpegBytes[1].toInt() and 0xFF) != 0xD8) {
            return null
        }

        var offset = 2
        while (offset + 4 <= jpegBytes.size) {
            if ((jpegBytes[offset].toInt() and 0xFF) != 0xFF) break
            while (offset < jpegBytes.size && (jpegBytes[offset].toInt() and 0xFF) == 0xFF) {
                offset++
            }
            if (offset >= jpegBytes.size) break

            val marker = jpegBytes[offset++].toInt() and 0xFF
            if (marker == 0xDA || marker == 0xD9) break // SOS or EOI
            if (marker == 0x01 || marker in 0xD0..0xD7) continue // TEM or RSTn

            if (offset + 2 > jpegBytes.size) break
            val length =
                ((jpegBytes[offset].toInt() and 0xFF) shl 8) or
                    (jpegBytes[offset + 1].toInt() and 0xFF)
            if (length < 2 || offset + length > jpegBytes.size) break

            if (marker == 0xFE) { // JPEG COM segment
                val payloadStart = offset + 2
                val payloadLen = length - 2
                val text = String(jpegBytes, payloadStart, payloadLen, StandardCharsets.UTF_8)
                if (text.startsWith(MAGIC_PREFIX)) {
                    return runCatching {
                        val parsed = json.decodeFromString<SignedProof>(
                            text.substring(MAGIC_PREFIX.length)
                        )
                        if (parsed.algorithm == "Ed25519" && parsed.manifest.proofId.isNotBlank() && parsed.signature.isNotBlank()) {
                            parsed
                        } else {
                            null
                        }
                    }.getOrNull()
                }
            }
            offset += length
        }
        return null
    }

    /**
     * Deterministic canonical JSON serialization matching Sahfee Server's Ed25519 signer.
     * Keys are emitted in exact alphabetical order.
     */
    fun canonicalizeManifest(manifest: ProofManifest): ByteArray {
        val sb = StringBuilder(256)
        sb.append('{')
        sb.append("\"capturedAt\":").append(escapeJsonString(manifest.capturedAt)).append(',')
        sb.append("\"issuer\":").append(escapeJsonString(manifest.issuer)).append(',')
        sb.append("\"itemTitle\":").append(escapeJsonString(manifest.itemTitle)).append(',')
        sb.append("\"keyId\":").append(escapeJsonString(manifest.keyId)).append(',')
        val scoreFormatted = if (manifest.livenessScore % 1.0 == 0.0) {
            manifest.livenessScore.toLong().toString()
        } else {
            manifest.livenessScore.toString()
        }
        sb.append("\"livenessScore\":").append(scoreFormatted).append(',')
        sb.append("\"pHash\":").append(escapeJsonString(manifest.pHash)).append(',')
        sb.append("\"proofId\":").append(escapeJsonString(manifest.proofId)).append(',')
        sb.append("\"sha256\":").append(escapeJsonString(manifest.sha256)).append(',')
        sb.append("\"version\":").append(escapeJsonString(manifest.version))
        sb.append('}')
        return sb.toString().toByteArray(StandardCharsets.UTF_8)
    }

    private fun escapeJsonString(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        sb.append(String.format("\\u%04x", ch.code))
                    } else {
                        sb.append(ch)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }
}
