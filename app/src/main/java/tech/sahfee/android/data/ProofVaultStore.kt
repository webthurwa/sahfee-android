package tech.sahfee.android.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import tech.sahfee.android.BuildConfig
import tech.sahfee.android.crypto.VaultCrypto
import java.time.Instant

/**
 * Encrypted on-device vault backed by Android Keystore (AES256-GCM) with HKDF-SHA256 Master Key
 * derivation, cross-device Recovery Code (`SHF1-...`), encrypted server vault sync, and Hash-Only
 * privacy mode preference.
 */
class ProofVaultStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }

    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "sahfee_encrypted_vault",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse {
        context.getSharedPreferences("sahfee_vault_fallback", Context.MODE_PRIVATE)
    }

    var apiBaseUrl: String
        get() {
            val saved = prefs.getString(KEY_API_URL, BuildConfig.DEFAULT_SAHFEE_API_URL)
                ?.trim()
                ?.trimEnd('/')
            return when {
                saved.isNullOrBlank() || saved == LEGACY_APEX_API_URL -> BuildConfig.DEFAULT_SAHFEE_API_URL
                else -> saved
            }
        }
        set(value) {
            prefs.edit().putString(KEY_API_URL, value.trim().trimEnd('/')).apply()
        }

    var sellerHandle: String
        get() = prefs.getString(KEY_SELLER_HANDLE, "@my_listings")
            ?.takeIf { it.isNotBlank() } ?: "@my_listings"
        set(value) {
            prefs.edit().putString(KEY_SELLER_HANDLE, value.trim()).apply()
        }

    var defaultPrivacyMode: String
        get() = if (prefs.getString(KEY_PRIVACY_MODE, "standard") == "hash_only") {
            "hash_only"
        } else {
            "standard"
        }
        set(value) {
            val clean = if (value == "hash_only") "hash_only" else "standard"
            prefs.edit().putString(KEY_PRIVACY_MODE, clean).apply()
        }

    fun getOrCreateMasterKey(): ByteArray {
        val existing = prefs.getString(KEY_MASTER_KEY, null)
        if (!existing.isNullOrBlank()) {
            val bytes = runCatching { VaultCrypto.base64UrlToBytes(existing) }.getOrNull()
            if (bytes != null && bytes.size == 32) return bytes
        }
        val fresh = VaultCrypto.generateMasterKey()
        prefs.edit().putString(KEY_MASTER_KEY, VaultCrypto.bytesToBase64Url(fresh)).apply()
        return fresh
    }

    fun getRecoveryCode(): String = VaultCrypto.encodeRecoveryCode(getOrCreateMasterKey())

    fun getVaultCredentials(): VaultCrypto.VaultCredentials =
        VaultCrypto.deriveVaultCredentials(getOrCreateMasterKey())

    fun prepareHkdfOwnership(): VaultCrypto.DerivedOwnership =
        VaultCrypto.deriveOwnership(getOrCreateMasterKey())

    fun buildEncryptedVaultBlob(): Triple<String, String, Pair<String, String>> {
        val creds = getVaultCredentials()
        val entries = listProofs().map { item ->
            if (!item.secretSalt.isNullOrBlank()) {
                VaultCrypto.VaultKeyringEntry(
                    proofId = item.proofId,
                    secretSalt = item.secretSalt,
                    itemTitle = item.itemTitle,
                )
            } else {
                VaultCrypto.VaultKeyringEntry(
                    proofId = item.proofId,
                    legacySecret = item.ownerSecret,
                    itemTitle = item.itemTitle,
                )
            }
        }
        val payload = VaultCrypto.VaultPayload(
            version = 1,
            sellerLabel = sellerHandle,
            entries = entries,
            updatedAt = Instant.now().toString(),
        )
        val encrypted = VaultCrypto.encryptVaultPayload(creds.aesKeyBytes, payload)
        return Triple(creds.vaultId, creds.vaultAuthToken, encrypted)
    }

    fun applyRestoredVault(masterKey: ByteArray, record: PublicVaultRecord?): Int {
        prefs.edit().putString(KEY_MASTER_KEY, VaultCrypto.bytesToBase64Url(masterKey)).apply()
        if (record == null) return 0

        val creds = VaultCrypto.deriveVaultCredentials(masterKey)
        val payload = VaultCrypto.decryptVaultPayload(creds.aesKeyBytes, record.ciphertext, record.iv)
        if (payload.sellerLabel.isNotBlank()) {
            sellerHandle = payload.sellerLabel
        }

        var count = 0
        for (entry in payload.entries) {
            val secret = if (!entry.secretSalt.isNullOrBlank()) {
                VaultCrypto.deriveOwnership(masterKey, entry.secretSalt).ownerSecret
            } else {
                entry.legacySecret
            } ?: continue

            val existing = listProofs().firstOrNull { it.proofId == entry.proofId }
            upsertProof(
                existing?.copy(ownerSecret = secret, secretSalt = entry.secretSalt)
                    ?: SavedProofItem(
                        proofId = entry.proofId,
                        itemTitle = entry.itemTitle ?: "Restored Proof",
                        ownerLabel = sellerHandle,
                        ownerSecret = secret,
                        proofUrl = "$apiBaseUrl/p/${entry.proofId}",
                        pHashHex = "",
                        status = "verified",
                        capturedAt = payload.updatedAt,
                        secretSalt = entry.secretSalt,
                    )
            )
            count++
        }
        return count
    }

    fun getCachedKeySet(): SahfeeKeySet? {
        val raw = prefs.getString(KEY_JWKS, null) ?: return null
        return runCatching { json.decodeFromString<SahfeeKeySet>(raw) }.getOrNull()
    }

    fun saveCachedKeySet(keySet: SahfeeKeySet) {
        prefs.edit().putString(KEY_JWKS, json.encodeToString(keySet)).apply()
    }

    fun listProofs(): List<SavedProofItem> {
        val raw = prefs.getString(KEY_PROOFS, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<SavedProofItem>>(raw) }.getOrDefault(emptyList())
    }

    fun upsertProof(item: SavedProofItem) {
        val current = listProofs().filterNot { it.proofId == item.proofId }
        val updated = listOf(item) + current
        prefs.edit().putString(KEY_PROOFS, json.encodeToString(updated.take(100))).apply()
    }

    fun removeProof(proofId: String) {
        val updated = listProofs().filterNot { it.proofId == proofId }
        prefs.edit().putString(KEY_PROOFS, json.encodeToString(updated)).apply()
    }

    fun clearAllLocalData() {
        prefs.edit()
            .remove(KEY_PROOFS)
            .remove(KEY_MASTER_KEY)
            .remove(KEY_JWKS)
            .apply()
    }

    companion object {
        private const val LEGACY_APEX_API_URL = "https://sahfee.tech"
        private const val KEY_API_URL = "api_base_url"
        private const val KEY_SELLER_HANDLE = "seller_handle"
        private const val KEY_PRIVACY_MODE = "default_privacy_mode"
        private const val KEY_MASTER_KEY = "hkdf_master_key"
        private const val KEY_JWKS = "cached_jwks"
        private const val KEY_PROOFS = "saved_proofs"
    }
}
