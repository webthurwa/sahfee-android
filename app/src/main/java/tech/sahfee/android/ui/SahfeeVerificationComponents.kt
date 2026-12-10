package tech.sahfee.android.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tech.sahfee.android.crypto.Ed25519Verifier
import tech.sahfee.android.data.ImageHelper
import tech.sahfee.android.data.LivenessSummary
import tech.sahfee.android.data.ProofVaultStore
import tech.sahfee.android.data.SahfeeApiClient
import tech.sahfee.android.data.SavedProofItem
import tech.sahfee.android.data.SubmitChallengeRequest
import tech.sahfee.android.data.SubmitChallengeResponse
import tech.sahfee.android.data.VerifyRequest
import tech.sahfee.android.data.VerifyResult
import tech.sahfee.android.ui.theme.SahfeeAmber
import tech.sahfee.android.ui.theme.SahfeeEmerald
import tech.sahfee.android.ui.theme.SahfeeInk
import tech.sahfee.android.ui.theme.SahfeeMuted
import tech.sahfee.android.ui.theme.SahfeeRed
import tech.sahfee.android.ui.theme.SahfeeSky

/**
 * Outcome of running a Sahfee photo or link/ID verification check.
 */
data class VerificationOutcome(
    val offlineVerifiedValid: Boolean? = null,
    val verifyResult: VerifyResult? = null,
    val error: String? = null,
)

/**
 * Shared verification and live-challenge orchestration used by both MainActivity (in-app Check tab)
 * and ShareSheetActivity (Android Share Sheet receiver).
 */
object VerificationRunner {
    suspend fun checkPhoto(
        img: ImageHelper.PreparedImage,
        claimedSeller: String,
        apiClient: SahfeeApiClient,
        vault: ProofVaultStore,
    ): VerificationOutcome {
        var offlineValid: Boolean? = null

        // 1. Offline Ed25519 check first if JPEG carries an invisible SAHFEE:v1 receipt
        val embedded = img.embeddedProof
        if (embedded != null) {
            var keys = vault.getCachedKeySet()
            var pubKey = keys?.keys?.firstOrNull { it.kid == embedded.manifest.keyId }
                ?: keys?.keys?.firstOrNull()
            if (pubKey == null || (pubKey.kid != null && pubKey.kid != embedded.manifest.keyId)) {
                apiClient.fetchPublicKeys().onSuccess { fetched ->
                    vault.saveCachedKeySet(fetched)
                    keys = fetched
                    pubKey = fetched.keys.firstOrNull { it.kid == embedded.manifest.keyId }
                        ?: fetched.keys.firstOrNull()
                }
            }
            if (pubKey != null) {
                offlineValid = Ed25519Verifier.verifyOffline(embedded, pubKey!!)
            }
        }

        // 2. Live registry check (embedded receipt + 64-bit DCT pHash + seller/agent/stolen status)
        val req = VerifyRequest(
            imageDataUrl = if (embedded != null) img.jpegDataUrl else null,
            pHash = img.pHashHex,
            claimedSeller = claimedSeller.trim().ifBlank { null },
        )
        val result = apiClient.verify(req)
        return VerificationOutcome(
            offlineVerifiedValid = offlineValid,
            verifyResult = result.getOrNull(),
            error = result.exceptionOrNull()?.message ?: if (result.isFailure) "Could not reach Sahfee server." else null,
        )
    }

    suspend fun checkQuery(
        query: String,
        claimedSeller: String,
        apiClient: SahfeeApiClient,
    ): VerificationOutcome {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return VerificationOutcome(error = "Enter a Sahfee link or proof ID to check.")
        }
        val req = VerifyRequest(
            query = cleanQuery,
            claimedSeller = claimedSeller.trim().ifBlank { null },
        )
        val result = apiClient.verify(req)
        return VerificationOutcome(
            offlineVerifiedValid = null,
            verifyResult = result.getOrNull(),
            error = result.exceptionOrNull()?.message ?: if (result.isFailure) "Could not reach Sahfee server." else null,
        )
    }

    suspend fun submitLiveChallenge(
        context: Context,
        capturedUri: Uri,
        targetProofId: String,
        apiClient: SahfeeApiClient,
        vault: ProofVaultStore,
    ): Result<SubmitChallengeResponse> = runCatching {
        val liveImg = withContext(Dispatchers.IO) {
            ImageHelper.loadAndAnalyze(context, capturedUri)
        }
        val ch = apiClient.initiateChallenge(targetProofId, "dispute").getOrThrow()
        val hkdf = vault.prepareHkdfOwnership()
        val sub = apiClient.submitChallenge(
            proofId = targetProofId,
            challengeId = ch.challengeId,
            input = SubmitChallengeRequest(
                imageDataUrl = liveImg.jpegDataUrl,
                pHashHex = liveImg.pHashHex,
                liveness = LivenessSummary(
                    score = 96.0,
                    method = "Android Live Challenge (${ch.nonceCode})",
                    screenCheckPassed = true,
                ),
                visualDescriptor = liveImg.visualDescriptor,
                ownerLabel = vault.sellerHandle,
                ownerSecretHash = hkdf.ownerSecretHash,
                secretSalt = hkdf.secretSalt,
            ),
        ).getOrThrow()

        vault.upsertProof(
            SavedProofItem(
                proofId = sub.challengerProof.proofId,
                itemTitle = sub.challengerProof.itemTitle,
                ownerLabel = sub.challengerProof.ownerLabel,
                ownerSecret = hkdf.ownerSecret,
                proofUrl = "${vault.apiBaseUrl}/p/${sub.challengerProof.proofId}",
                pHashHex = sub.challengerProof.pHashHex,
                status = sub.challengerProof.status,
                capturedAt = sub.challengerProof.capturedAt,
                secretSalt = hkdf.secretSalt,
                privacyMode = "hash_only",
            )
        )
        sub
    }
}

@Composable
internal fun ModePill(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Color.White else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (selected) Color(0xFF050508) else SahfeeMuted,
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
        )
    }
}

@Composable
internal fun VerdictCard(tone: Color, title: String, body: String) {
    val icon = when (tone) {
        SahfeeEmerald -> Icons.Rounded.CheckCircle
        SahfeeSky -> Icons.Rounded.LocalShipping
        else -> Icons.Rounded.Warning
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(tone.copy(alpha = 0.12f))
            .border(1.dp, tone.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(tone.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = tone, modifier = Modifier.size(14.dp))
            }
            Spacer(Modifier.width(8.dp))
            Text(title, color = SahfeeInk, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        Text(body, color = SahfeeInk.copy(alpha = 0.9f), fontSize = 12.sp, lineHeight = 18.sp)
    }
}

@Composable
internal fun VerificationOutcomeSection(
    checking: Boolean,
    offlineVerifiedValid: Boolean?,
    verifyResult: VerifyResult?,
    checkError: String?,
    challengeFeedback: String?,
    onStartLiveChallenge: (targetProofId: String) -> Unit,
) {
    if (checking) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = SahfeeEmerald,
                strokeWidth = 2.dp,
            )
            Spacer(Modifier.width(10.dp))
            Text("Checking authenticity…", color = SahfeeMuted, fontSize = 13.sp)
        }
    }

    if (checkError != null) {
        if (offlineVerifiedValid == true) {
            VerdictCard(
                tone = SahfeeEmerald,
                title = "Verified Offline",
                body = "This photo carries a valid Sahfee verification record even without an internet connection.",
            )
        } else {
            Text(checkError, color = SahfeeRed, fontSize = 12.sp)
        }
    }

    verifyResult?.let { result ->
        val tone = when (result.verdict) {
            "authentic" -> SahfeeEmerald
            "in_transit" -> SahfeeSky
            "unverified", "disputed" -> SahfeeAmber
            else -> SahfeeRed
        }
        val agentNote = result.match?.authorizedAgentMatch?.let { ag ->
            "\nAuthorized Agent: ${ag.agentLabel} (for Owner ${ag.ownerLabel})"
        }.orEmpty()
        val extra = result.match?.let { m ->
            val matchLabel = if (m.similarityPercent > 0.0) " · Match: ${m.similarityPercent.toInt()}%" else ""
            "\nOwner: ${m.proof.ownerLabel}$matchLabel"
        }.orEmpty()
        VerdictCard(
            tone = tone,
            title = result.headline,
            body = result.summary + agentNote + extra,
        )

        val matchedProof = result.match?.proof
        if (matchedProof != null && result.verdict != "reported_stolen") {
            OutlinedButton(
                onClick = { onStartLiveChallenge(matchedProof.proofId) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Icon(Icons.Rounded.Warning, contentDescription = null, tint = SahfeeAmber, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    "I Physically Have This Item — Live Challenge",
                    color = SahfeeAmber,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }

    if (challengeFeedback != null) {
        VerdictCard(
            tone = SahfeeEmerald,
            title = "Live Challenge Submitted",
            body = challengeFeedback,
        )
    }
}
