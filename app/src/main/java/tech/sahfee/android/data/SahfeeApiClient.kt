package tech.sahfee.android.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * Lightweight OkHttp client speaking Sahfee REST API v1 (https://app.sahfee.tech or self-hosted).
 * Supports single proofs, Live-Anchored gallery batches, cascading erasure, zero-knowledge vault
 * sync, Live Challenge disputes, and Master Proof Authorized Agent delegation.
 */
class SahfeeApiClient(baseUrl: String) {
    private val cleanBaseUrl = baseUrl.trim().trimEnd('/')

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchPublicKeys(): Result<SahfeeKeySet> = executeRequest("fetchPublicKeys") {
        val req = Request.Builder()
            .url("$cleanBaseUrl/.well-known/sahfee-keys.json")
            .get()
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(extractError(body, "Could not load public keys (HTTP ${res.code})"))
            }
            json.decodeFromString<SahfeeKeySet>(body)
        }
    }

    suspend fun createProof(input: CreateProofRequest): Result<CreateProofResponse> =
        executeRequest("createProof") {
            val req = Request.Builder()
                .url("$cleanBaseUrl/api/v1/proofs")
                .post(json.encodeToString(input).toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IOException(extractError(body, "Failed to protect photo (HTTP ${res.code})"))
                }
                json.decodeFromString<CreateProofResponse>(body)
            }
        }

    suspend fun createLiveAnchoredBatch(
        input: CreateBatchProofRequest,
    ): Result<CreateBatchProofResponse> = executeRequest("createLiveAnchoredBatch") {
        val req = Request.Builder()
            .url("$cleanBaseUrl/api/v1/proofs/batch")
            .post(json.encodeToString(input).toRequestBody(jsonMediaType))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(
                    extractError(body, "Failed to verify gallery batch (HTTP ${res.code})")
                )
            }
            json.decodeFromString<CreateBatchProofResponse>(body)
        }
    }

    suspend fun eraseAllUserData(
        input: EraseUserDataRequest,
    ): Result<EraseUserDataResponse> = executeRequest("eraseAllUserData") {
        val req = Request.Builder()
            .url("$cleanBaseUrl/api/v1/proofs/erase")
            .post(json.encodeToString(input).toRequestBody(jsonMediaType))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(extractError(body, "Server erasure failed (HTTP ${res.code})"))
            }
            json.decodeFromString<EraseUserDataResponse>(body)
        }
    }

    suspend fun upsertVault(
        vaultId: String,
        vaultAuthToken: String,
        ciphertext: String,
        iv: String,
    ): Result<PublicVaultRecord> = executeRequest("upsertVault") {
        val payload = json.encodeToString(VaultUpsertRequest(ciphertext = ciphertext, iv = iv))
        val req = Request.Builder()
            .url("$cleanBaseUrl/api/v1/vaults/$vaultId")
            .header("x-sahfee-vault-token", vaultAuthToken)
            .put(payload.toRequestBody(jsonMediaType))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(extractError(body, "Could not sync encrypted backup (HTTP ${res.code})"))
            }
            json.decodeFromString<VaultWrapperResponse>(body).vault
        }
    }

    suspend fun getVault(vaultId: String): Result<PublicVaultRecord> = executeRequest("getVault") {
        val req = Request.Builder()
            .url("$cleanBaseUrl/api/v1/vaults/$vaultId")
            .get()
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(extractError(body, "Backup vault not found (HTTP ${res.code})"))
            }
            json.decodeFromString<VaultWrapperResponse>(body).vault
        }
    }

    suspend fun initiateChallenge(
        proofId: String,
        purpose: String = "dispute",
    ): Result<LiveChallenge> = executeRequest("initiateChallenge") {
        val payload = json.encodeToString(InitiateChallengeRequest(purpose = purpose))
        val req = Request.Builder()
            .url("$cleanBaseUrl/api/v1/proofs/$proofId/challenge")
            .post(payload.toRequestBody(jsonMediaType))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(extractError(body, "Could not start live challenge (HTTP ${res.code})"))
            }
            json.decodeFromString<ChallengeWrapperResponse>(body).challenge
        }
    }

    suspend fun submitChallenge(
        proofId: String,
        challengeId: String,
        input: SubmitChallengeRequest,
    ): Result<SubmitChallengeResponse> = executeRequest("submitChallenge") {
        val req = Request.Builder()
            .url("$cleanBaseUrl/api/v1/proofs/$proofId/challenge/$challengeId/submit")
            .post(json.encodeToString(input).toRequestBody(jsonMediaType))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(extractError(body, "Live challenge failed (HTTP ${res.code})"))
            }
            json.decodeFromString<SubmitChallengeResponse>(body)
        }
    }

    suspend fun authorizeAgent(
        proofId: String,
        input: AuthorizeAgentRequest,
    ): Result<AuthorizeAgentResponse> = executeRequest("authorizeAgent") {
        val req = Request.Builder()
            .url("$cleanBaseUrl/api/v1/proofs/$proofId/agents")
            .post(json.encodeToString(input).toRequestBody(jsonMediaType))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(extractError(body, "Could not authorize agent (HTTP ${res.code})"))
            }
            json.decodeFromString<AuthorizeAgentResponse>(body)
        }
    }

    suspend fun revokeAgent(
        proofId: String,
        agentId: String,
        ownerSecret: String,
    ): Result<PublicProofRecord> = executeRequest("revokeAgent") {
        val req = Request.Builder()
            .url("$cleanBaseUrl/api/v1/proofs/$proofId/agents/$agentId")
            .header("x-sahfee-owner-secret", ownerSecret)
            .delete()
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(extractError(body, "Could not revoke agent (HTTP ${res.code})"))
            }
            json.decodeFromString<RevokeAgentResponse>(body).proof
        }
    }

    suspend fun verify(input: VerifyRequest): Result<VerifyResult> =
        executeRequest("verify") {
            val req = Request.Builder()
                .url("$cleanBaseUrl/api/v1/verify")
                .post(json.encodeToString(input).toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IOException(extractError(body, "Verification failed (HTTP ${res.code})"))
                }
                json.decodeFromString<VerifyResult>(body)
            }
        }

    suspend fun createTransfer(
        proofId: String,
        input: TransferRequest,
    ): Result<TransferResponse> = executeRequest("createTransfer") {
        val req = Request.Builder()
            .url("$cleanBaseUrl/api/v1/proofs/$proofId/transfer")
            .post(json.encodeToString(input).toRequestBody(jsonMediaType))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(extractError(body, "Failed to start handover (HTTP ${res.code})"))
            }
            json.decodeFromString<TransferResponse>(body)
        }
    }

    suspend fun cancelTransfer(token: String, ownerSecret: String): Result<PublicProofRecord> =
        executeRequest("cancelTransfer") {
            val req = Request.Builder()
                .url("$cleanBaseUrl/api/v1/claims/$token")
                .header("x-sahfee-owner-secret", ownerSecret)
                .delete()
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IOException(extractError(body, "Failed to cancel handover (HTTP ${res.code})"))
                }
                json.decodeFromString<ProofWrapperResponse>(body).proof
            }
        }

    suspend fun reportStolen(proofId: String, ownerSecret: String): Result<PublicProofRecord> =
        executeRequest("reportStolen") {
            val payload = json.encodeToString(ReportStolenRequest(ownerSecret = ownerSecret))
            val req = Request.Builder()
                .url("$cleanBaseUrl/api/v1/proofs/$proofId")
                .patch(payload.toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IOException(extractError(body, "Failed to flag stolen (HTTP ${res.code})"))
                }
                json.decodeFromString<ProofWrapperResponse>(body).proof
            }
        }

    suspend fun getCaptureSession(sessionId: String): Result<CaptureSession> =
        executeRequest("getCaptureSession") {
            val req = Request.Builder()
                .url("$cleanBaseUrl/api/v1/sessions/$sessionId")
                .get()
                .build()
            client.newCall(req).execute().use { res ->
                val body = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    throw IOException(extractError(body, "Desktop session not found or expired (HTTP ${res.code})"))
                }
                json.decodeFromString<CaptureSessionWrapperResponse>(body).session
            }
        }

    suspend fun completeCaptureSession(
        sessionId: String,
        input: CompleteCaptureSessionRequest,
    ): Result<CompleteCaptureSessionResponse> = executeRequest("completeCaptureSession") {
        val req = Request.Builder()
            .url("$cleanBaseUrl/api/v1/sessions/$sessionId/complete")
            .post(json.encodeToString(input).toRequestBody(jsonMediaType))
            .build()
        client.newCall(req).execute().use { res ->
            val body = res.body?.string().orEmpty()
            if (!res.isSuccessful) {
                throw IOException(extractError(body, "Could not complete desktop handoff (HTTP ${res.code})"))
            }
            json.decodeFromString<CompleteCaptureSessionResponse>(body)
        }
    }

    private suspend fun <T> executeRequest(
        action: String,
        block: () -> T,
    ): Result<T> = withContext(Dispatchers.IO) {
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: UnknownHostException) {
            Log.e(TAG, "$action failed: unable to resolve host ($cleanBaseUrl)", e)
            Result.failure(
                IOException("No internet connection. Connect to Wi-Fi or mobile data and try again.", e)
            )
        } catch (e: ConnectException) {
            Log.e(TAG, "$action failed: unable to connect ($cleanBaseUrl)", e)
            Result.failure(
                IOException("Could not reach Sahfee server. Check your connection and try again.", e)
            )
        } catch (e: SocketTimeoutException) {
            Log.e(TAG, "$action failed: timed out ($cleanBaseUrl)", e)
            Result.failure(
                IOException("Connection timed out. Check your internet connection and try again.", e)
            )
        } catch (e: Throwable) {
            Log.e(TAG, "$action failed: ${e.message}", e)
            Result.failure(e)
        }
    }

    private fun extractError(body: String, fallback: String): String {
        return runCatching {
            json.decodeFromString<ApiErrorResponse>(body).error
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
    }

    companion object {
        private const val TAG = "Sahfee"
    }
}
