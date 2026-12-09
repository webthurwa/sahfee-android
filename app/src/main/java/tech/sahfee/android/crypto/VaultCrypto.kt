package tech.sahfee.android.crypto

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure JCA HKDF-SHA256 + AES-256-GCM + SHF1 Recovery Code cryptography.
 * Wire-compatible byte-for-byte with Sahfee Web (`src/lib/session/vaultCrypto.ts`) so users can
 * back up on Sahfee-Android and restore on Web (or vice versa) with zero accounts and zero PII.
 */
object VaultCrypto {
    private const val BASE32_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val rng = SecureRandom()

    @Serializable
    data class VaultKeyringEntry(
        val proofId: String,
        val secretSalt: String? = null,
        val legacySecret: String? = null,
        val itemTitle: String? = null,
    )

    @Serializable
    data class VaultPayload(
        val version: Int = 1,
        val sellerLabel: String,
        val entries: List<VaultKeyringEntry>,
        val updatedAt: String,
    )

    data class DerivedOwnership(
        val ownerSecret: String,
        val ownerSecretHash: String,
        val secretSalt: String,
    )

    data class VaultCredentials(
        val vaultId: String,
        val vaultAuthToken: String,
        val aesKeyBytes: ByteArray,
    )

    fun generateMasterKey(): ByteArray = ByteArray(32).also { rng.nextBytes(it) }

    fun generateSecretSalt(): String {
        val bytes = ByteArray(16).also { rng.nextBytes(it) }
        return "kds_${bytesToBase64Url(bytes)}"
    }

    fun bytesToBase64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    fun base64UrlToBytes(input: String): ByteArray =
        Base64.getUrlDecoder().decode(input)

    fun bytesToHex(bytes: ByteArray): String =
        bytes.joinToString("") { "%02x".format(it) }

    fun sha256Hex(text: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
        return bytesToHex(digest)
    }

    /**
     * Standard RFC 5869 HKDF-SHA256 matching WebCrypto `deriveBits({ name: "HKDF", hash: "SHA-256" })`.
     */
    fun hkdfSha256(
        ikm: ByteArray,
        salt: String,
        info: String,
        lengthBytes: Int = 32,
    ): ByteArray {
        val extractMac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(salt.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        }
        val prk = extractMac.doFinal(ikm)

        val expandMac = Mac.getInstance("HmacSHA256").apply {
            init(SecretKeySpec(prk, "HmacSHA256"))
        }
        val infoBytes = info.toByteArray(Charsets.UTF_8)
        val out = ByteArray(lengthBytes)
        var prev = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < lengthBytes) {
            expandMac.reset()
            expandMac.update(prev)
            expandMac.update(infoBytes)
            expandMac.update(counter.toByte())
            prev = expandMac.doFinal()
            val toCopy = minOf(prev.size, lengthBytes - offset)
            System.arraycopy(prev, 0, out, offset, toCopy)
            offset += toCopy
            counter++
        }
        return out
    }

    fun deriveOwnership(masterKey: ByteArray, secretSalt: String = generateSecretSalt()): DerivedOwnership {
        val derived = hkdfSha256(masterKey, "sahfee-owner-v1", secretSalt, 32)
        val secret = bytesToBase64Url(derived)
        return DerivedOwnership(
            ownerSecret = secret,
            ownerSecretHash = sha256Hex(secret),
            secretSalt = secretSalt,
        )
    }

    fun deriveVaultCredentials(masterKey: ByteArray): VaultCredentials {
        val idBytes = hkdfSha256(masterKey, "sahfee-vault-id-v1", "vault-id", 16)
        val vaultId = "vlt_${bytesToHex(idBytes).take(20)}"
        val authBytes = hkdfSha256(masterKey, "sahfee-vault-auth-v1", vaultId, 32)
        val aesKey = hkdfSha256(masterKey, "sahfee-vault-enc-v1", "aes-gcm-256", 32)
        return VaultCredentials(
            vaultId = vaultId,
            vaultAuthToken = bytesToBase64Url(authBytes),
            aesKeyBytes = aesKey,
        )
    }

    fun encryptVaultPayload(aesKeyBytes: ByteArray, payload: VaultPayload): Pair<String, String> {
        val iv = ByteArray(12).also { rng.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKeyBytes, "AES"), GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(json.encodeToString(payload).toByteArray(Charsets.UTF_8))
        return bytesToBase64Url(ciphertext) to bytesToBase64Url(iv)
    }

    fun decryptVaultPayload(aesKeyBytes: ByteArray, ciphertextB64: String, ivB64: String): VaultPayload {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        val iv = base64UrlToBytes(ivB64)
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(aesKeyBytes, "AES"), GCMParameterSpec(128, iv))
        val plain = cipher.doFinal(base64UrlToBytes(ciphertextB64))
        return json.decodeFromString(plain.toString(Charsets.UTF_8))
    }

    fun encodeRecoveryCode(masterKey: ByteArray): String {
        var bits = 0
        var value = 0
        val sb = StringBuilder()
        for (b in masterKey) {
            value = (value shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                sb.append(BASE32_ALPHABET[(value ushr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) {
            sb.append(BASE32_ALPHABET[(value shl (5 - bits)) and 31])
        }
        val grouped = sb.toString().chunked(4).joinToString("-")
        return "SHF1-$grouped"
    }

    fun decodeRecoveryCode(input: String): ByteArray {
        val stripped = input
            .trim()
            .uppercase()
            .removePrefix("SAHFEE-RECOVERY:V1:")
            .removePrefix("SHF1-")
            .removePrefix("SHF1")
            .filter { it in BASE32_ALPHABET }

        var bits = 0
        var value = 0
        val bytes = ArrayList<Byte>(32)
        for (ch in stripped) {
            val idx = BASE32_ALPHABET.indexOf(ch)
            if (idx < 0) throw IllegalArgumentException("Invalid character in Recovery Code.")
            value = (value shl 5) or idx
            bits += 5
            if (bits >= 8) {
                bytes.add(((value ushr (bits - 8)) and 0xff).toByte())
                bits -= 8
            }
        }
        if (bytes.size < 32) {
            throw IllegalArgumentException("Recovery Code is incomplete or invalid.")
        }
        return bytes.take(32).toByteArray()
    }
}
