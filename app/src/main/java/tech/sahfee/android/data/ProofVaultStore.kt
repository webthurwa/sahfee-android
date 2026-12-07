package tech.sahfee.android.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import tech.sahfee.android.BuildConfig

/**
 * Encrypted on-device vault storing the seller's handle, Sahfee API server URL,
 * cached Ed25519 JWKS for offline checks, and ownerSecrets for handover / stolen actions.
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
        get() = prefs.getString(KEY_API_URL, BuildConfig.DEFAULT_SAHFEE_API_URL)
            ?.takeIf { it.isNotBlank() } ?: BuildConfig.DEFAULT_SAHFEE_API_URL
        set(value) {
            prefs.edit().putString(KEY_API_URL, value.trim().trimEnd('/')).apply()
        }

    var sellerHandle: String
        get() = prefs.getString(KEY_SELLER_HANDLE, "@my_listings")
            ?.takeIf { it.isNotBlank() } ?: "@my_listings"
        set(value) {
            prefs.edit().putString(KEY_SELLER_HANDLE, value.trim()).apply()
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

    companion object {
        private const val KEY_API_URL = "api_base_url"
        private const val KEY_SELLER_HANDLE = "seller_handle"
        private const val KEY_JWKS = "cached_jwks"
        private const val KEY_PROOFS = "saved_proofs"
    }
}
