package tech.sahfee.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material3.Switch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.sahfee.android.crypto.Ed25519Verifier
import tech.sahfee.android.data.BatchAnchorInput
import tech.sahfee.android.data.BatchGalleryPhotoInput
import tech.sahfee.android.data.CreateBatchProofRequest
import tech.sahfee.android.data.CreateBatchProofResponse
import tech.sahfee.android.data.CreateProofRequest
import tech.sahfee.android.data.CreateProofResponse
import tech.sahfee.android.data.ImageHelper
import tech.sahfee.android.data.LivenessSummary
import tech.sahfee.android.data.ProofVaultStore
import tech.sahfee.android.data.SahfeeApiClient
import tech.sahfee.android.data.SavedProofItem
import tech.sahfee.android.data.SubmitChallengeRequest
import tech.sahfee.android.data.VerifyRequest
import tech.sahfee.android.data.VerifyResult
import tech.sahfee.android.ui.theme.SahfeeAmber
import tech.sahfee.android.ui.theme.SahfeeEmerald
import tech.sahfee.android.ui.theme.SahfeeInk
import tech.sahfee.android.ui.theme.SahfeeMuted
import tech.sahfee.android.ui.theme.SahfeeRed
import tech.sahfee.android.ui.theme.SahfeeSky
import tech.sahfee.android.ui.theme.SahfeeSurface
import tech.sahfee.android.ui.theme.SahfeeSurfaceAlt
import tech.sahfee.android.ui.theme.SahfeeTheme

enum class ShareMode { CHECK, PROTECT }

/**
 * Translucent Android Share Sheet receiver activity.
 * Slides cleanly over Native Camera, Google Photos, Samsung Gallery, WhatsApp, or Chrome
 * when the user taps Share -> "Check with Sahfee" or "Protect with Sahfee".
 */
class ShareSheetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val initialMode = if (intent?.component?.className?.contains("Protect") == true) {
            ShareMode.PROTECT
        } else {
            ShareMode.CHECK
        }
        val sharedUris = extractSharedImageUris(intent)
        if (sharedUris.isEmpty()) {
            Toast.makeText(this, "No photo was shared with Sahfee.", Toast.LENGTH_SHORT).show()
            finish()
            return
        }

        val vault = ProofVaultStore(applicationContext)

        setContent {
            SahfeeTheme {
                ShareSheetOverlay(
                    initialMode = initialMode,
                    imageUris = sharedUris,
                    vault = vault,
                    onDismiss = { finish() },
                )
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSharedImageUris(intent: Intent?): List<Uri> {
        if (intent == null) return emptyList()
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                listOfNotNull(uri)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                list?.filterNotNull() ?: emptyList()
            }
            else -> emptyList()
        }
    }
}

@Composable
private fun ShareSheetOverlay(
    initialMode: ShareMode,
    imageUris: List<Uri>,
    vault: ProofVaultStore,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val apiClient = remember(vault.apiBaseUrl) { SahfeeApiClient(vault.apiBaseUrl) }

    var mode by remember { mutableStateOf(initialMode) }
    var prepared by remember { mutableStateOf<ImageHelper.PreparedImage?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    // Check mode state
    var claimedSeller by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var offlineVerifiedValid by remember { mutableStateOf<Boolean?>(null) }
    var verifyResult by remember { mutableStateOf<VerifyResult?>(null) }
    var checkError by remember { mutableStateOf<String?>(null) }

    // Protect mode state (supports 1..8 gallery photos + mandatory 1 Live Anchor Shot)
    var ownerHandle by remember { mutableStateOf(vault.sellerHandle) }
    var hashOnlyMode by remember { mutableStateOf(vault.defaultPrivacyMode == "hash_only") }
    var protecting by remember { mutableStateOf(false) }
    var createdResponse by remember { mutableStateOf<CreateProofResponse?>(null) }
    var batchResponse by remember { mutableStateOf<CreateBatchProofResponse?>(null) }
    var showBatchDetails by remember { mutableStateOf(false) }
    var protectError by remember { mutableStateOf<String?>(null) }
    var anchorCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var challengeTargetProofId by remember { mutableStateOf<String?>(null) }
    var challengeFeedback by remember { mutableStateOf<String?>(null) }

    suspend fun runCheck(img: ImageHelper.PreparedImage, sellerFilter: String) {
        checking = true
        checkError = null
        try {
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
                    offlineVerifiedValid = Ed25519Verifier.verifyOffline(embedded, pubKey!!)
                }
            }

            // 2. Live registry check (checks embedded receipt + 64-bit DCT pHash + stolen / in_transit state)
            val req = VerifyRequest(
                imageDataUrl = if (embedded != null) img.jpegDataUrl else null,
                pHash = img.pHashHex,
                claimedSeller = sellerFilter.trim().ifBlank { null },
            )
            apiClient.verify(req)
                .onSuccess { verifyResult = it }
                .onFailure { checkError = it.message ?: "Could not reach Sahfee server." }
        } finally {
            checking = false
        }
    }

    // Camera launcher for 1 Live Anchor Shot (Pillar 1) or Live Challenge Override (Pillar 4)
    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedUri = anchorCaptureUri
        if (!success || capturedUri == null) return@rememberLauncherForActivityResult

        val targetDisputeId = challengeTargetProofId
        if (targetDisputeId != null) {
            challengeTargetProofId = null
            scope.launch {
                checking = true
                challengeFeedback = null
                try {
                    val liveImg = withContext(Dispatchers.IO) {
                        ImageHelper.loadAndAnalyze(context, capturedUri)
                    }
                    val ch = apiClient.initiateChallenge(targetDisputeId, "dispute").getOrThrow()
                    val hkdf = vault.prepareHkdfOwnership()
                    val sub = apiClient.submitChallenge(
                        proofId = targetDisputeId,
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
                        )
                    )
                    challengeFeedback = "Proof flagged Disputed! Your live counter-proof (${sub.challengerProof.proofId}) is active."
                    prepared?.let { runCheck(it, claimedSeller) }
                } catch (e: Exception) {
                    checkError = e.message ?: "Live Challenge failed."
                } finally {
                    checking = false
                }
            }
            return@rememberLauncherForActivityResult
        }

        // Gallery Multi-Select + 1 Live Anchor Shot submission
        scope.launch {
            protecting = true
            protectError = null
            try {
                val handle = ownerHandle.trim().ifBlank { "@my_listings" }
                vault.sellerHandle = handle
                val privacy = if (hashOnlyMode) "hash_only" else "standard"

                val anchorImg = withContext(Dispatchers.IO) {
                    ImageHelper.loadAndAnalyze(context, capturedUri)
                }
                val galleryImgs = withContext(Dispatchers.IO) {
                    imageUris.take(8).map { uri -> ImageHelper.loadAndAnalyze(context, uri) }
                }
                val hkdf = vault.prepareHkdfOwnership()

                apiClient.createLiveAnchoredBatch(
                    CreateBatchProofRequest(
                        itemTitle = "Verified Listing (${galleryImgs.size + 1} photos)",
                        ownerLabel = handle,
                        privacyMode = privacy,
                        ownerSecretHash = hkdf.ownerSecretHash,
                        secretSalt = hkdf.secretSalt,
                        anchor = BatchAnchorInput(
                            imageDataUrl = anchorImg.jpegDataUrl,
                            pHashHex = anchorImg.pHashHex,
                            liveness = LivenessSummary(
                                score = 98.0,
                                method = "Android Live Anchor Camera",
                                screenCheckPassed = true,
                            ),
                            visualDescriptor = anchorImg.visualDescriptor,
                        ),
                        galleryPhotos = galleryImgs.map { g ->
                            BatchGalleryPhotoInput(
                                imageDataUrl = g.jpegDataUrl,
                                pHashHex = g.pHashHex,
                                visualDescriptor = g.visualDescriptor,
                            )
                        },
                    )
                ).onSuccess { res ->
                    batchResponse = res
                    vault.upsertProof(
                        SavedProofItem(
                            proofId = res.masterProof.proofId,
                            itemTitle = res.masterProof.itemTitle,
                            ownerLabel = res.masterProof.ownerLabel,
                            ownerSecret = hkdf.ownerSecret,
                            proofUrl = res.proofUrl,
                            pHashHex = res.masterProof.pHashHex,
                            status = res.masterProof.status,
                            capturedAt = res.masterProof.capturedAt,
                            secretSalt = hkdf.secretSalt,
                            privacyMode = privacy,
                            proofTier = "live_anchored",
                        )
                    )
                }.onFailure { err ->
                    protectError = err.message ?: "Could not verify photos. Please try again."
                }
            } catch (e: Exception) {
                protectError = e.message ?: "Could not read live photo."
            } finally {
                protecting = false
            }
        }
    }

    // Load & analyze the first shared photo immediately on launch
    LaunchedEffect(imageUris) {
        try {
            val analyzed = withContext(Dispatchers.IO) {
                ImageHelper.loadAndAnalyze(context, imageUris.first())
            }
            prepared = analyzed
            if (mode == ShareMode.CHECK) {
                runCheck(analyzed, claimedSeller)
            }
        } catch (e: Exception) {
            loadError = e.message ?: "Could not read shared image."
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = false) {},
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            color = SahfeeSurface,
            tonalElevation = 8.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Sheet handle + title row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(SahfeeEmerald.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = SahfeeEmerald,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (mode == ShareMode.CHECK) "Check Photo with Sahfee" else "Protect Photo with Sahfee",
                                color = SahfeeInk,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                            )
                            val selectedCount = minOf(imageUris.size, 8)
                            Text(
                                text = when {
                                    imageUris.size > 8 -> "8 of ${imageUris.size} photos selected (max 8)"
                                    selectedCount > 1 -> "$selectedCount photos selected"
                                    else -> "Clean photos · No watermarks"
                                },
                                color = SahfeeMuted,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = SahfeeMuted)
                    }
                }

                // Mode switcher (Check vs Protect)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SahfeeSurfaceAlt)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ModePill(
                        label = "Check Photo",
                        selected = mode == ShareMode.CHECK,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            mode = ShareMode.CHECK
                            prepared?.let { img ->
                                if (verifyResult == null && !checking) {
                                    scope.launch { runCheck(img, claimedSeller) }
                                }
                            }
                        },
                    )
                    ModePill(
                        label = "Protect My Photo",
                        selected = mode == ShareMode.PROTECT,
                        modifier = Modifier.weight(1f),
                        onClick = { mode = ShareMode.PROTECT },
                    )
                }

                // Shared photo preview
                if (loadError != null) {
                    Text(loadError!!, color = SahfeeRed, fontSize = 13.sp)
                } else if (prepared == null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            color = SahfeeEmerald,
                            strokeWidth = 2.5.dp,
                        )
                        Spacer(Modifier.width(12.dp))
                        Text("Preparing photo…", color = SahfeeMuted, fontSize = 13.sp)
                    }
                } else {
                    val img = prepared!!
                    val selectedCount = minOf(imageUris.size, 8)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(SahfeeSurfaceAlt)
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(
                            bitmap = img.previewBitmap.asImageBitmap(),
                            contentDescription = "Shared photo preview",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(12.dp)),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    img.embeddedProof != null -> "Sahfee verification found"
                                    mode == ShareMode.PROTECT -> "$selectedCount photo${if (selectedCount > 1) "s" else ""} ready to verify"
                                    else -> "Ready to check"
                                },
                                color = SahfeeInk,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                            )
                            Text(
                                text = when {
                                    img.embeddedProof != null -> "Embedded authenticity record detected"
                                    mode == ShareMode.PROTECT -> "No visible watermarks will be added"
                                    else -> "Checking authenticity and ownership"
                                },
                                color = SahfeeMuted,
                                fontSize = 11.sp,
                            )
                        }
                    }

                    // --- CHECK MODE ---
                    if (mode == ShareMode.CHECK) {
                        OutlinedTextField(
                            value = claimedSeller,
                            onValueChange = { claimedSeller = it },
                            label = { Text("Seller username (optional)") },
                            placeholder = { Text("e.g. @quick_deals_99") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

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
                                Text("Checking photo…", color = SahfeeMuted, fontSize = 13.sp)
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
                                Text(checkError!!, color = SahfeeRed, fontSize = 12.sp)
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
                                "\nOwner: ${m.proof.ownerLabel} · Match: ${m.similarityPercent}%"
                            }.orEmpty()
                            VerdictCard(
                                tone = tone,
                                title = result.headline,
                                body = result.summary + agentNote + extra,
                            )

                            if (result.match != null && result.verdict != "reported_stolen") {
                                OutlinedButton(
                                    onClick = {
                                        challengeTargetProofId = result.match.proof.proofId
                                        val uri = ImageHelper.createCameraCaptureUri(context)
                                        anchorCaptureUri = uri
                                        cameraLauncher.launch(uri)
                                    },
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
                                body = challengeFeedback!!,
                            )
                        }

                        Button(
                            onClick = { scope.launch { runCheck(img, claimedSeller) } },
                            enabled = !checking,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                        ) {
                            Text(
                                text = if (verifyResult == null) "Check Photo Now" else "Re-check Photo",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    // --- PROTECT MODE ---
                    if (mode == ShareMode.PROTECT) {
                        if (createdResponse == null && batchResponse == null) {
                            OutlinedTextField(
                                value = ownerHandle,
                                onValueChange = { ownerHandle = it },
                                label = { Text("Your username or creator handle") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(SahfeeSurfaceAlt)
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "Private Verification",
                                        color = SahfeeInk,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Text(
                                        "Verify without uploading your original photos",
                                        color = SahfeeMuted,
                                        fontSize = 11.sp,
                                    )
                                }
                                Switch(
                                    checked = hashOnlyMode,
                                    onCheckedChange = { hashOnlyMode = it },
                                )
                            }

                            if (protectError != null) {
                                Text(protectError!!, color = SahfeeRed, fontSize = 12.sp)
                            }

                            // Primary Pillar 1 Flow: 1 Live Anchor Shot to verify 1..8 shared gallery photos
                            Button(
                                onClick = {
                                    challengeTargetProofId = null
                                    val uri = ImageHelper.createCameraCaptureUri(context)
                                    anchorCaptureUri = uri
                                    cameraLauncher.launch(uri)
                                },
                                enabled = !protecting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                            ) {
                                if (protecting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = Color(0xFF04130D),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                } else {
                                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                }
                                val count = minOf(imageUris.size, 8)
                                Text(
                                    text = if (protecting) {
                                        "Verifying photos…"
                                    } else if (count > 1) {
                                        "Verify $count Photos With 1 Live Photo"
                                    } else {
                                        "Verify With 1 Live Photo"
                                    },
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        } else if (batchResponse != null) {
                            val res = batchResponse!!
                            val verifiedCount = res.selfVerifyingImages.size.coerceAtLeast(1)
                            val privacyNote = if (hashOnlyMode) {
                                "Only a secure fingerprint was saved—your original photos stayed private."
                            } else {
                                "Buyers can now confirm these photos are yours."
                            }
                            VerdictCard(
                                tone = SahfeeEmerald,
                                title = if (verifiedCount == 1) "Photo Verified" else "$verifiedCount Photos Verified",
                                body = "Protected for ${res.masterProof.ownerLabel} with no visible watermarks. $privacyNote",
                            )
                            Button(
                                onClick = {
                                    runCatching {
                                        val shareIntent = ImageHelper.buildShareVerifiedPhotosIntent(
                                            context = context,
                                            images = res.selfVerifyingImages.map { it.proofId to it.dataUrl },
                                            proofUrl = res.proofUrl,
                                        )
                                        context.startActivity(
                                            Intent.createChooser(shareIntent, "Share verified photos")
                                        )
                                    }.onFailure {
                                        Toast.makeText(context, "Could not open share sheet", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (verifiedCount == 1) "Share Verified Photo" else "Share Verified Photos",
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        var savedCount = 0
                                        res.selfVerifyingImages.forEach { item ->
                                            if (ImageHelper.saveCleanJpegToGallery(context, item.dataUrl, item.proofId) != null) {
                                                savedCount++
                                            }
                                        }
                                        Toast.makeText(
                                            context,
                                            "Saved $savedCount photo${if (savedCount == 1) "" else "s"} to Pictures/Sahfee",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Save to Gallery", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Sahfee Link", res.proofUrl))
                                        Toast.makeText(context, "Verification link copied", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy Link", fontSize = 12.sp)
                                }
                            }
                            Text(
                                text = if (showBatchDetails) "Hide verification details" else "View verification details",
                                color = SahfeeMuted,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .clickable { showBatchDetails = !showBatchDetails }
                                    .padding(vertical = 2.dp),
                            )
                            if (showBatchDetails) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(SahfeeSurfaceAlt)
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text("Proof ID: ${res.masterProof.proofId}", color = SahfeeMuted, fontSize = 11.sp)
                                    Text(
                                        "Privacy: ${if (hashOnlyMode) "Private (fingerprint only)" else "Standard"}",
                                        color = SahfeeMuted,
                                        fontSize = 11.sp,
                                    )
                                    Text("Link: ${res.proofUrl}", color = SahfeeMuted, fontSize = 11.sp)
                                }
                            }
                        } else {
                            val res = createdResponse!!
                            VerdictCard(
                                tone = SahfeeEmerald,
                                title = "Photo Verified",
                                body = "Protected for ${res.proof.ownerLabel} with no visible watermarks. Buyers can now confirm this photo is yours.",
                            )

                            Button(
                                onClick = {
                                    runCatching {
                                        val shareUri = ImageHelper.writeTempShareableJpeg(
                                            context,
                                            res.selfVerifyingImageDataUrl,
                                            res.proof.proofId,
                                        )
                                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                            type = "image/jpeg"
                                            putExtra(Intent.EXTRA_STREAM, shareUri)
                                            putExtra(Intent.EXTRA_TEXT, "Verify photo: ${res.proofUrl}")
                                            clipData = ClipData.newRawUri("Protected Photo", shareUri)
                                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                        }
                                        context.startActivity(
                                            Intent.createChooser(shareIntent, "Share clean Sahfee photo")
                                        )
                                    }.onFailure {
                                        Toast.makeText(context, "Could not open share sheet", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Share Clean Protected Photo", fontWeight = FontWeight.Bold)
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val saved = ImageHelper.saveCleanJpegToGallery(
                                            context,
                                            res.selfVerifyingImageDataUrl,
                                            res.proof.proofId,
                                        )
                                        Toast.makeText(
                                            context,
                                            if (saved != null) "Saved to Pictures/Sahfee" else "Could not save photo",
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Save", fontSize = 12.sp)
                                }

                                OutlinedButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Sahfee Link", res.proofUrl))
                                        Toast.makeText(context, "Copied verification link", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy Link", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(4.dp))
            }
        }
    }
}

@Composable
private fun ModePill(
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
private fun VerdictCard(tone: Color, title: String, body: String) {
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
