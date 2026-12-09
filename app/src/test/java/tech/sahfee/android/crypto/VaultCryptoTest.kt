package tech.sahfee.android.crypto

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultCryptoTest {
    @Test
    fun recoveryCodeRoundTripAndDeterministicHkdf() {
        val mk = ByteArray(32) { (it * 7 + 3).toByte() }
        val code = VaultCrypto.encodeRecoveryCode(mk)
        assertTrue(code.startsWith("SHF1-"))

        val decoded = VaultCrypto.decodeRecoveryCode("sahfee-recovery:v1:$code")
        assertArrayEquals(mk, decoded)

        val d1 = VaultCrypto.deriveOwnership(mk, "kds_test_salt_123")
        val d2 = VaultCrypto.deriveOwnership(decoded, "kds_test_salt_123")
        assertEquals(d1.ownerSecret, d2.ownerSecret)
        assertEquals(d1.ownerSecretHash, d2.ownerSecretHash)
        assertEquals(64, d1.ownerSecretHash.length)
    }

    @Test
    fun encryptedVaultPayloadRoundTrip() {
        val mk = VaultCrypto.generateMasterKey()
        val creds = VaultCrypto.deriveVaultCredentials(mk)
        assertTrue(creds.vaultId.startsWith("vlt_"))

        val payload = VaultCrypto.VaultPayload(
            version = 1,
            sellerLabel = "@maurice",
            entries = listOf(
                VaultCrypto.VaultKeyringEntry(
                    proofId = "shf_car12345",
                    secretSalt = "kds_salt1",
                    itemTitle = "2020 Toyota Corolla",
                )
            ),
            updatedAt = "2026-12-09T00:00:00Z",
        )

        val (cipher, iv) = VaultCrypto.encryptVaultPayload(creds.aesKeyBytes, payload)
        val decrypted = VaultCrypto.decryptVaultPayload(creds.aesKeyBytes, cipher, iv)
        assertEquals("@maurice", decrypted.sellerLabel)
        assertEquals(1, decrypted.entries.size)
        assertEquals("shf_car12345", decrypted.entries[0].proofId)
    }
}
