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
data class VisualDescriptor(
    val colorHistogram: List<Double>,
    val spatialGrid: List<Double>,
    val edgeHistogram: List<Double>,
    val width: Int? = null,
    val height: Int? = null,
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
data class AuthorizedAgent(
    val agentId: String,
    val agentLabel: String,
    val canAttachOwnPhotos: Boolean = true,
    val status: String = "active",
    val createdAt: String = "",
    val expiresAt: String = "",
    val revokedAt: String? = null,
    val attachedProofIds: List<String> = emptyList(),
)

@Serializable
data class AuthorizedAgentMatch(
    val agentId: String,
    val agentLabel: String,
    val ownerLabel: String,
    val masterProofId: String,
    val expiresAt: String = "",
)

@Serializable
data class DisputeRecord(
    val challengeId: String,
    val challengerProofId: String,
    val openedAt: String,
    val counterDeadlineAt: String,
    val similarityScore: Int = 0,
    val originalityWin: Boolean = false,
    val resolution: String = "pending_counter",
    val resolvedAt: String? = null,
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
    val proofTier: String? = null,
    val privacyMode: String? = null,
    val imageStored: Boolean? = null,
    val anchorProofId: String? = null,
    val bundleId: String? = null,
    val attachedProofIds: List<String>? = null,
    val anchorSimilarityScore: Int? = null,
    val dispute: DisputeRecord? = null,
    val authorizedAgents: List<AuthorizedAgent>? = null,
    val parentProofId: String? = null,
    val authorizedAgentId: String? = null,
    val authorizedAgentLabel: String? = null,
)

@Serializable
data class CreateProofRequest(
    val itemTitle: String,
    val imageDataUrl: String,
    val pHashHex: String? = null,
    val ownerLabel: String? = null,
    val liveness: LivenessSummary? = null,
    val privacyMode: String = "hash_only",
    val ownerSecretHash: String? = null,
    val secretSalt: String? = null,
    val visualDescriptor: VisualDescriptor? = null,
)

@Serializable
data class CreateProofResponse(
    val proof: PublicProofRecord,
    val ownerSecret: String? = null,
    val proofUrl: String,
    val selfVerifyingImageDataUrl: String,
)

// Pillar 1: Gallery Multi-Select + 1 Live Anchor Shot
@Serializable
data class BatchAnchorInput(
    val imageDataUrl: String,
    val pHashHex: String? = null,
    val liveness: LivenessSummary,
    val visualDescriptor: VisualDescriptor? = null,
)

@Serializable
data class BatchGalleryPhotoInput(
    val imageDataUrl: String,
    val pHashHex: String? = null,
    val visualDescriptor: VisualDescriptor? = null,
)

@Serializable
data class CreateBatchProofRequest(
    val itemTitle: String,
    val ownerLabel: String? = null,
    val privacyMode: String = "hash_only",
    val ownerSecretHash: String? = null,
    val secretSalt: String? = null,
    val anchor: BatchAnchorInput,
    val galleryPhotos: List<BatchGalleryPhotoInput>,
)

@Serializable
data class BatchSelfVerifyingImage(
    val proofId: String,
    val role: String,
    val similarityScore: Int = 100,
    val matchTag: String? = null,
    val dataUrl: String,
)

@Serializable
data class CreateBatchProofResponse(
    val bundleId: String,
    val masterProof: PublicProofRecord,
    val attachedProofs: List<PublicProofRecord> = emptyList(),
    val ownerSecret: String? = null,
    val proofUrl: String,
    val selfVerifyingImages: List<BatchSelfVerifyingImage> = emptyList(),
)

// Pillar 2: Cascading "Delete All My Data"
@Serializable
data class EraseProofItem(
    val proofId: String,
    val ownerSecret: String,
)

@Serializable
data class EraseUserDataRequest(
    val items: List<EraseProofItem>,
    val vaultId: String? = null,
    val vaultAuthToken: String? = null,
    val anonymizeTransferredLabels: Boolean = true,
)

@Serializable
data class EraseUserDataResponse(
    val deletedProofs: Int = 0,
    val deletedClaims: Int = 0,
    val deletedChallenges: Int = 0,
    val deletedAgentInvites: Int = 0,
    val deletedVault: Boolean = false,
    val anonymizedHistoryCount: Int = 0,
)

// Pillar 3: Zero-Knowledge Encrypted Vault
@Serializable
data class VaultUpsertRequest(
    val ciphertext: String,
    val iv: String,
)

@Serializable
data class PublicVaultRecord(
    val vaultId: String,
    val ciphertext: String,
    val iv: String,
    val version: Int = 1,
    val updatedAt: String = "",
)

@Serializable
data class VaultWrapperResponse(
    val vault: PublicVaultRecord,
)

// Pillar 4: Live Challenge Dispute
@Serializable
data class LiveChallenge(
    val challengeId: String,
    val targetProofId: String,
    val nonceCode: String,
    val promptText: String,
    val createdAt: String,
    val expiresAt: String,
    val purpose: String = "dispute",
)

@Serializable
data class ChallengeWrapperResponse(
    val challenge: LiveChallenge,
)

@Serializable
data class InitiateChallengeRequest(
    val purpose: String = "dispute",
)

@Serializable
data class SubmitChallengeRequest(
    val imageDataUrl: String,
    val pHashHex: String? = null,
    val liveness: LivenessSummary,
    val visualDescriptor: VisualDescriptor? = null,
    val ownerLabel: String? = null,
    val ownerSecretHash: String? = null,
    val secretSalt: String? = null,
)

@Serializable
data class SubmitChallengeResponse(
    val disputedProof: PublicProofRecord,
    val challengerProof: PublicProofRecord,
    val challengerOwnerSecret: String? = null,
    val similarityScore: Int = 0,
    val originalityWin: Boolean = false,
)

// Pillar 5: Authorized Agents
@Serializable
data class AuthorizeAgentRequest(
    val ownerSecret: String,
    val agentLabel: String,
    val ttlDays: Int = 14,
    val canAttachOwnPhotos: Boolean = true,
)

@Serializable
data class AuthorizeAgentResponse(
    val agent: AuthorizedAgent,
    val token: String,
    val agentPortalUrl: String,
    val proof: PublicProofRecord,
)

@Serializable
data class RevokeAgentResponse(
    val proof: PublicProofRecord,
    val revokedAgentId: String,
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
    val authorizedAgentMatch: AuthorizedAgentMatch? = null,
    val masterProof: PublicProofRecord? = null,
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
    val secretSalt: String? = null,
    val privacyMode: String = "standard",
    val proofTier: String = "live",
    val activeClaimToken: String? = null,
    val activeDeliveryPin: String? = null,
    val activeClaimUrl: String? = null,
    val authorizedAgents: List<AuthorizedAgent> = emptyList(),
)

// Cross-Device Desktop-to-Mobile QR Handoff Capture Sessions
@Serializable
data class CaptureSessionPendingPhoto(
    val pHashHex: String,
    val sha256: String? = null,
    val label: String? = null,
)

@Serializable
data class CaptureSession(
    val sessionId: String,
    val itemTitle: String,
    val ownerLabel: String,
    val marketplaceName: String? = null,
    val pendingPhotos: List<CaptureSessionPendingPhoto> = emptyList(),
    val status: String = "pending",
    val createdAt: String = "",
    val expiresAt: String = "",
    val completedAt: String? = null,
    val masterProofId: String? = null,
    val proofUrl: String? = null,
    val masterProof: PublicProofRecord? = null,
)

@Serializable
data class CaptureSessionWrapperResponse(
    val session: CaptureSession,
)

@Serializable
data class CompleteCaptureSessionRequest(
    val anchor: BatchAnchorInput,
    val ownerLabel: String? = null,
    val ownerSecretHash: String? = null,
    val secretSalt: String? = null,
    val privacyMode: String = "hash_only",
)

@Serializable
data class CompleteCaptureSessionResponse(
    val session: CaptureSession,
    val masterProof: PublicProofRecord,
    val attachedProofs: List<PublicProofRecord> = emptyList(),
    val ownerSecret: String? = null,
    val proofUrl: String,
    val selfVerifyingImageDataUrl: String,
)
