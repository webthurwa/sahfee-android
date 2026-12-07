package tech.sahfee.android.data

import kotlinx.serialization.Serializable

@Serializable
data class LivenessSummary(
    val score: Double = 98.5,
    val method: String = "Android Share Extension",
    val screenCheckPassed: Boolean = true,
    val verifiedAt: String? = null,
)

@Serializable
data class ProofManifest(
    val version: String = "1",
    val proofId: String,
    val capturedAt: String,
    val sha256: String,
    val pHash: String,
    val itemTitle: String,
    val livenessScore: Double,
    val issuer: String,
    val keyId: String,
)

@Serializable
data class SignedProof(
    val manifest: ProofManifest,
    val algorithm: String,
    val signature: String,
)

@Serializable
data class TransferHistoryEntry(
    val fromLabel: String,
    val toLabel: String,
    val transferredAt: String,
    val mode: String? = null,
    val carrierName: String? = null,
    val trackingRef: String? = null,
)

@Serializable
data class PublicProofRecord(
    val proofId: String,
    val itemTitle: String,
    val imageUrl: String = "",
    val mimeType: String = "image/jpeg",
    val sha256: String = "",
    val pHashHex: String = "",
    val pHashBinary: String = "",
    val capturedAt: String = "",
    val status: String = "verified",
    val liveness: LivenessSummary = LivenessSummary(),
    val ownerId: String = "",
    val ownerLabel: String = "",
    val transferCount: Int = 0,
    val transferHistory: List<TransferHistoryEntry> = emptyList(),
    val signedProof: SignedProof? = null,
)

@Serializable
data class CreateProofRequest(
    val itemTitle: String,
    val imageDataUrl: String,
    val pHashHex: String? = null,
    val ownerLabel: String? = null,
    val liveness: LivenessSummary? = null,
)

@Serializable
data class CreateProofResponse(
    val proof: PublicProofRecord,
    val ownerSecret: String,
    val proofUrl: String,
    val selfVerifyingImageDataUrl: String,
)

@Serializable
data class VerifyRequest(
    val imageDataUrl: String? = null,
    val pHash: String? = null,
    val query: String? = null,
    val claimedSeller: String? = null,
)

@Serializable
data class VerifyMatchDetails(
    val proof: PublicProofRecord,
    val matchSource: String,
    val signatureValid: Boolean,
    val similarityPercent: Double,
    val hammingDistance: Int,
    val sellerMismatch: Boolean,
)

@Serializable
data class VerifyResult(
    val verdict: String,
    val headline: String,
    val summary: String,
    val queryPHash: String? = null,
    val match: VerifyMatchDetails? = null,
)

@Serializable
data class SahfeeJwk(
    val kty: String,
    val crv: String,
    val x: String,
    val kid: String? = null,
    val use: String? = null,
    val alg: String? = null,
)

@Serializable
data class SahfeeKeySet(
    val issuer: String,
    val keys: List<SahfeeJwk>,
)

@Serializable
data class TransferRequest(
    val ownerSecret: String,
    val mode: String = "delivery",
    val requirePin: Boolean = true,
    val carrierName: String? = null,
    val trackingRef: String? = null,
    val buyerHint: String? = null,
    val ttlHours: Int = 168,
)

@Serializable
data class PublicTransferClaim(
    val token: String,
    val proofId: String,
    val itemTitle: String,
    val sellerLabel: String,
    val mode: String = "in_person",
    val pinRequired: Boolean = false,
    val carrierName: String? = null,
    val trackingRef: String? = null,
    val buyerHint: String? = null,
    val expiresAt: String,
    val createdAt: String,
)

@Serializable
data class TransferResponse(
    val claim: PublicTransferClaim,
    val claimUrl: String,
    val proof: PublicProofRecord? = null,
    val deliveryPin: String? = null,
)

@Serializable
data class ReportStolenRequest(
    val action: String = "report_stolen",
    val ownerSecret: String,
)

@Serializable
data class ProofWrapperResponse(
    val proof: PublicProofRecord,
)

@Serializable
data class ApiErrorResponse(
    val error: String? = null,
)

/** Locally persisted record in the user's on-device Proof Vault */
@Serializable
data class SavedProofItem(
    val proofId: String,
    val itemTitle: String,
    val ownerLabel: String,
    val ownerSecret: String,
    val proofUrl: String,
    val pHashHex: String,
    val status: String,
    val capturedAt: String,
    val activeClaimToken: String? = null,
    val activeDeliveryPin: String? = null,
    val activeClaimUrl: String? = null,
)
