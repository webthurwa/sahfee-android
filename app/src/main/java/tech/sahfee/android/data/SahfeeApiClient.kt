package tech.sahfee.android.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Lightweight OkHttp client speaking Sahfee REST API v1 (https://app.sahfee.tech or self-hosted).
 */
class SahfeeApiClient(baseUrl: String) {
    private val cleanBaseUrl = baseUrl.trim().trimEnd('/')

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchPublicKeys(): Result<SahfeeKeySet> = withContext(Dispatchers.IO) {
        runCatching {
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
    }

    suspend fun createProof(input: CreateProofRequest): Result<CreateProofResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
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
        }

    suspend fun verify(input: VerifyRequest): Result<VerifyResult> =
        withContext(Dispatchers.IO) {
            runCatching {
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
        }

    suspend fun createTransfer(
        proofId: String,
        input: TransferRequest,
    ): Result<TransferResponse> = withContext(Dispatchers.IO) {
        runCatching {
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
    }

    suspend fun cancelTransfer(token: String, ownerSecret: String): Result<PublicProofRecord> =
        withContext(Dispatchers.IO) {
            runCatching {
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
        }

    suspend fun reportStolen(proofId: String, ownerSecret: String): Result<PublicProofRecord> =
        withContext(Dispatchers.IO) {
            runCatching {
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
        }

    private fun extractError(body: String, fallback: String): String {
        return runCatching {
            json.decodeFromString<ApiErrorResponse>(body).error
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: fallback
    }
}
