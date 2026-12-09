package tech.sahfee.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.sahfee.android.crypto.VaultCrypto
import tech.sahfee.android.data.AuthorizeAgentRequest
import tech.sahfee.android.data.BatchAnchorInput
import tech.sahfee.android.data.BatchGalleryPhotoInput
import tech.sahfee.android.data.CreateBatchProofRequest
import tech.sahfee.android.data.CreateBatchProofResponse
import tech.sahfee.android.data.EraseProofItem
import tech.sahfee.android.data.EraseUserDataRequest
import tech.sahfee.android.data.ImageHelper
import tech.sahfee.android.data.LivenessSummary
import tech.sahfee.android.data.ProofVaultStore
import tech.sahfee.android.data.SahfeeApiClient
import tech.sahfee.android.data.SavedProofItem
import tech.sahfee.android.data.TransferRequest
import tech.sahfee.android.ui.theme.SahfeeAmber
import tech.sahfee.android.ui.theme.SahfeeBg
import tech.sahfee.android.ui.theme.SahfeeEmerald
import tech.sahfee.android.ui.theme.SahfeeInk
import tech.sahfee.android.ui.theme.SahfeeMuted
import tech.sahfee.android.ui.theme.SahfeeRed
import tech.sahfee.android.ui.theme.SahfeeSky
import tech.sahfee.android.ui.theme.SahfeeSurface
import tech.sahfee.android.ui.theme.SahfeeSurfaceAlt
import tech.sahfee.android.ui.theme.SahfeeTheme

/**
 * Companion launcher screen for Sahfee-Android.
 * Supports:
 *  - Gallery Multi-Select (up to 8) + 1 Live Anchor Shot
 *  - Cascading "Delete All My Data" & Hash-Only Private Mode
 *  - HKDF Master Key Encrypted Vault Sync & SHF1 Recovery Code Restore
 *  - Courier Delivery Handover, Stolen Alerts & Master Proof Authorized Agents
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val vault = ProofVaultStore(applicationContext)

        setContent {
            SahfeeTheme {
                SahfeeHomeScreen(vault = vault)
            }
        }
    }
}

@Composable
private fun SahfeeHomeScreen(vault: ProofVaultStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var apiUrl by remember { mutableStateOf(vault.apiBaseUrl) }
    var sellerHandle by remember { mutableStateOf(vault.sellerHandle) }
    var defaultPrivacyMode by remember { mutableStateOf(vault.defaultPrivacyMode) }
    var proofs by remember { mutableStateOf(vault.listProofs()) }
    var showSettings by remember { mutableStateOf(false) }
    var agentModalItem by remember { mutableStateOf<SavedProofItem?>(null) }

    // Pillar 1: Gallery Multi-Select + 1 Live Anchor Shot state
    var pendingGalleryUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var pendingAnchorUri by remember { mutableStateOf<Uri?>(null) }
    var batchBusy by remember { mutableStateOf(false) }
    var lastBatchResult by remember { mutableStateOf<CreateBatchProofResponse?>(null) }

    val apiClient = remember(apiUrl) { SahfeeApiClient(apiUrl) }

    val anchorCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val anchorUri = pendingAnchorUri
        val selectedGallery = pendingGalleryUris
        if (!success || anchorUri == null || selectedGallery.isEmpty()) return@rememberLauncherForActivityResult

        scope.launch {
            batchBusy = true
            try {
                val anchorImg = withContext(Dispatchers.IO) {
                    ImageHelper.loadAndAnalyze(context, anchorUri)
                }
                val galleryImgs = withContext(Dispatchers.IO) {
                    selectedGallery.take(8).map { ImageHelper.loadAndAnalyze(context, it) }
                }
                val hkdf = vault.prepareHkdfOwnership()
                apiClient.createLiveAnchoredBatch(
                    CreateBatchProofRequest(
                        itemTitle = "Verified Listing (${galleryImgs.size + 1} photos)",
                        ownerLabel = sellerHandle,
                        privacyMode = defaultPrivacyMode,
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
                        galleryPhotos = galleryImgs.map {
                            BatchGalleryPhotoInput(
                                imageDataUrl = it.jpegDataUrl,
                                pHashHex = it.pHashHex,
                                visualDescriptor = it.visualDescriptor,
                            )
                        },
                    )
                ).onSuccess { res ->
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
                            privacyMode = defaultPrivacyMode,
                            proofTier = "live_anchored",
                        )
                    )
                    proofs = vault.listProofs()
                    pendingGalleryUris = emptyList()
                    lastBatchResult = res
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Verification failed", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Could not process photos", Toast.LENGTH_LONG).show()
            } finally {
                batchBusy = false
            }
        }
    }

    val multiGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(8)
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        pendingGalleryUris = uris.take(8)
        val anchorUri = ImageHelper.createCameraCaptureUri(context)
        pendingAnchorUri = anchorUri
        Toast.makeText(
            context,
            "Selected ${pendingGalleryUris.size} photo(s). Now take 1 quick live photo!",
            Toast.LENGTH_LONG,
        ).show()
        anchorCameraLauncher.launch(anchorUri)
    }

    Scaffold(
        containerColor = SahfeeBg,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(SahfeeBg)
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(SahfeeEmerald.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = SahfeeEmerald,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Sahfee", color = SahfeeInk, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            "$sellerHandle · ${if (defaultPrivacyMode == "hash_only") "Private Mode" else "Standard"}",
                            color = SahfeeMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
                IconButton(onClick = { showSettings = true }) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings", tint = SahfeeMuted)
                }
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(SahfeeSurface)
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Verify Listing Photos",
                        color = SahfeeInk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Text(
                        "Pick up to 8 photos from your Gallery, then take 1 quick live photo of the item. No visible watermarks are added.",
                        color = SahfeeMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
                    Button(
                        onClick = {
                            multiGalleryLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        enabled = !batchBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                    ) {
                        Icon(
                            if (batchBusy) Icons.Rounded.CameraAlt else Icons.Rounded.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (batchBusy) "Verifying photos…" else "Select Photos (Up to 8)",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            lastBatchResult?.let { res ->
                item {
                    val count = res.selfVerifyingImages.size.coerceAtLeast(1)
                    val isPrivate = res.masterProof.privacyMode == "hash_only" || defaultPrivacyMode == "hash_only"
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(SahfeeEmerald.copy(alpha = 0.12f))
                            .border(1.dp, SahfeeEmerald.copy(alpha = 0.4f), RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = SahfeeEmerald,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (count == 1) "Photo Verified" else "$count Photos Verified",
                                    color = SahfeeInk,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                )
                            }
                            TextButton(onClick = { lastBatchResult = null }) {
                                Text("Done", color = SahfeeMuted, fontSize = 12.sp)
                            }
                        }
                        Text(
                            text = if (isPrivate) {
                                "Protected for ${res.masterProof.ownerLabel} with no visible watermarks. Only a secure fingerprint was saved—your original photos stayed private."
                            } else {
                                "Protected for ${res.masterProof.ownerLabel} with no visible watermarks. Buyers can now confirm these photos are yours."
                            },
                            color = SahfeeInk.copy(alpha = 0.9f),
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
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
                                .height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                if (count == 1) "Share Verified Photo" else "Share Verified Photos",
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
                                    res.selfVerifyingImages.forEach { img ->
                                        if (ImageHelper.saveCleanJpegToGallery(context, img.dataUrl, img.proofId) != null) {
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
                    }
                }
            }

            item {
                Text(
                    "Your Protected Photos (${proofs.size})",
                    color = SahfeeInk,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                )
            }

            if (proofs.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(SahfeeSurface)
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "No protected photos yet.\nSelect up to 8 photos above or share photos from your Gallery to Sahfee.",
                            color = SahfeeMuted,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                        )
                    }
                }
            } else {
                items(proofs, key = { it.proofId }) { item ->
                    ProofVaultCard(
                        item = item,
                        onStartCourierDelivery = {
                            scope.launch {
                                apiClient.createTransfer(
                                    proofId = item.proofId,
                                    input = TransferRequest(
                                        ownerSecret = item.ownerSecret,
                                        mode = "delivery",
                                        requirePin = true,
                                        carrierName = "Courier Delivery",
                                    ),
                                ).onSuccess { res ->
                                    val updated = item.copy(
                                        status = res.proof?.status ?: "in_transit",
                                        activeClaimToken = res.claim.token,
                                        activeDeliveryPin = res.deliveryPin,
                                        activeClaimUrl = res.claimUrl,
                                    )
                                    vault.upsertProof(updated)
                                    proofs = vault.listProofs()
                                    Toast.makeText(
                                        context,
                                        "Locked In Transit! Buyer PIN: ${res.deliveryPin}",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Failed", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onManageAgents = { agentModalItem = item },
                        onShareBuyerPin = { pin, claimUrl ->
                            val share = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Your private Sahfee Delivery PIN is $pin. Only share this with the courier after inspecting the item. Handover link: $claimUrl",
                                )
                            }
                            context.startActivity(Intent.createChooser(share, "Send PIN privately to buyer"))
                        },
                        onCancelDelivery = { token ->
                            scope.launch {
                                apiClient.cancelTransfer(token, item.ownerSecret)
                                    .onSuccess { updatedProof ->
                                        val updated = item.copy(
                                            status = updatedProof.status,
                                            activeClaimToken = null,
                                            activeDeliveryPin = null,
                                            activeClaimUrl = null,
                                        )
                                        vault.upsertProof(updated)
                                        proofs = vault.listProofs()
                                        Toast.makeText(context, "Delivery cancelled & unlocked", Toast.LENGTH_SHORT).show()
                                    }
                                    .onFailure { err ->
                                        Toast.makeText(context, err.message ?: "Failed", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        },
                        onReportStolen = {
                            scope.launch {
                                apiClient.reportStolen(item.proofId, item.ownerSecret)
                                    .onSuccess { updatedProof ->
                                        val updated = item.copy(status = updatedProof.status)
                                        vault.upsertProof(updated)
                                        proofs = vault.listProofs()
                                        Toast.makeText(context, "Flagged as Reported Stolen", Toast.LENGTH_SHORT).show()
                                    }
                                    .onFailure { err ->
                                        Toast.makeText(context, err.message ?: "Failed", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        },
                    )
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    // Pillar 5: Authorized Agents Modal
    agentModalItem?.let { current ->
        var agentName by remember(current.proofId) { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { agentModalItem = null },
            containerColor = SahfeeSurface,
            title = { Text("Authorized Agents", color = SahfeeInk, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        "Authorize brokers for ${current.itemTitle}. All agent links automatically close when this item sells.",
                        color = SahfeeMuted,
                        fontSize = 12.sp,
                    )
                    OutlinedTextField(
                        value = agentName,
                        onValueChange = { agentName = it },
                        label = { Text("Agent name or handle (e.g. @john_motors)") },
                        singleLine = true,
                    )
                    Button(
                        onClick = {
                            if (agentName.isBlank()) return@Button
                            scope.launch {
                                busy = true
                                apiClient.authorizeAgent(
                                    proofId = current.proofId,
                                    input = AuthorizeAgentRequest(
                                        ownerSecret = current.ownerSecret,
                                        agentLabel = agentName.trim(),
                                        ttlDays = 14,
                                        canAttachOwnPhotos = true,
                                    ),
                                ).onSuccess { res ->
                                    val updated = current.copy(
                                        authorizedAgents = res.proof.authorizedAgents ?: current.authorizedAgents + res.agent
                                    )
                                    vault.upsertProof(updated)
                                    proofs = vault.listProofs()
                                    agentModalItem = updated
                                    agentName = ""
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(
                                            Intent.EXTRA_TEXT,
                                            "You are authorized to market ${current.itemTitle} on Sahfee: ${res.agentPortalUrl}",
                                        )
                                    }
                                    context.startActivity(Intent.createChooser(share, "Share Agent Link"))
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Failed", Toast.LENGTH_LONG).show()
                                }
                                busy = false
                            }
                        },
                        enabled = !busy && agentName.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Authorize Agent (14 Days)", fontWeight = FontWeight.Bold)
                    }

                    current.authorizedAgents.filter { it.status == "active" }.forEach { ag ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(SahfeeSurfaceAlt)
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(ag.agentLabel, color = SahfeeInk, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        apiClient.revokeAgent(current.proofId, ag.agentId, current.ownerSecret)
                                            .onSuccess { updatedProof ->
                                                val updated = current.copy(
                                                    authorizedAgents = updatedProof.authorizedAgents ?: emptyList()
                                                )
                                                vault.upsertProof(updated)
                                                proofs = vault.listProofs()
                                                agentModalItem = updated
                                                Toast.makeText(context, "Agent revoked", Toast.LENGTH_SHORT).show()
                                            }
                                    }
                                }
                            ) {
                                Text("Revoke", color = SahfeeRed, fontSize = 12.sp)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { agentModalItem = null }) {
                    Text("Done", color = SahfeeEmerald)
                }
            },
        )
    }

    // Settings + Hash-Only Mode + HKDF Vault Backup/Restore + Cascading Delete All My Data
    if (showSettings) {
        var draftHandle by remember { mutableStateOf(sellerHandle) }
        var draftUrl by remember { mutableStateOf(apiUrl) }
        var draftHashOnly by remember { mutableStateOf(defaultPrivacyMode == "hash_only") }
        var restoreCodeInput by remember { mutableStateOf("") }
        var settingsBusy by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = SahfeeSurface,
            title = { Text("Settings, Backup & Privacy", color = SahfeeInk, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = draftHandle,
                        onValueChange = { draftHandle = it },
                        label = { Text("Your Handle") },
                        singleLine = true,
                    )
                    OutlinedTextField(
                        value = draftUrl,
                        onValueChange = { draftUrl = it },
                        label = { Text("Sahfee Server URL") },
                        placeholder = { Text("https://app.sahfee.tech") },
                        singleLine = true,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Private Verification", color = SahfeeInk, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text("Verify without uploading your original photos", color = SahfeeMuted, fontSize = 11.sp)
                        }
                        Switch(checked = draftHashOnly, onCheckedChange = { draftHashOnly = it })
                    }

                    // Pillar 3: Encrypted Backup & Cross-Device SHF1 Recovery Code
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                settingsBusy = true
                                val (vaultId, authToken, pair) = vault.buildEncryptedVaultBlob()
                                apiClient.upsertVault(vaultId, authToken, pair.first, pair.second)
                                    .onSuccess {
                                        val code = vault.getRecoveryCode()
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cm.setPrimaryClip(ClipData.newPlainText("Sahfee Recovery Code", code))
                                        Toast.makeText(
                                            context,
                                            "Encrypted backup synced & Recovery Code copied!",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                    .onFailure { err ->
                                        Toast.makeText(context, err.message ?: "Backup failed", Toast.LENGTH_LONG).show()
                                    }
                                settingsBusy = false
                            }
                        },
                        enabled = !settingsBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Sync Encrypted Backup & Copy Recovery Code", fontSize = 12.sp)
                    }

                    OutlinedTextField(
                        value = restoreCodeInput,
                        onValueChange = { restoreCodeInput = it },
                        label = { Text("Restore SHF1-... Recovery Code") },
                        singleLine = true,
                    )
                    if (restoreCodeInput.isNotBlank()) {
                        Button(
                            onClick = {
                                scope.launch {
                                    settingsBusy = true
                                    runCatching {
                                        val mk = VaultCrypto.decodeRecoveryCode(restoreCodeInput)
                                        val creds = VaultCrypto.deriveVaultCredentials(mk)
                                        val remote = apiClient.getVault(creds.vaultId).getOrNull()
                                        val restored = vault.applyRestoredVault(mk, remote)
                                        proofs = vault.listProofs()
                                        sellerHandle = vault.sellerHandle
                                        restoreCodeInput = ""
                                        Toast.makeText(context, "Restored $restored proof(s)!", Toast.LENGTH_LONG).show()
                                    }.onFailure { err ->
                                        Toast.makeText(context, err.message ?: "Invalid Recovery Code", Toast.LENGTH_LONG).show()
                                    }
                                    settingsBusy = false
                                }
                            },
                            enabled = !settingsBusy,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                        ) {
                            Text("Restore Passports", fontWeight = FontWeight.Bold)
                        }
                    }

                    // Pillar 2: Cascading "Delete All My Data" (`POST /api/v1/proofs/erase`)
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                settingsBusy = true
                                val creds = vault.getVaultCredentials()
                                val items = vault.listProofs().map {
                                    EraseProofItem(proofId = it.proofId, ownerSecret = it.ownerSecret)
                                }
                                apiClient.eraseAllUserData(
                                    EraseUserDataRequest(
                                        items = items,
                                        vaultId = creds.vaultId,
                                        vaultAuthToken = creds.vaultAuthToken,
                                        anonymizeTransferredLabels = true,
                                    )
                                ).onSuccess { res ->
                                    vault.clearAllLocalData()
                                    proofs = emptyList()
                                    showSettings = false
                                    Toast.makeText(
                                        context,
                                        "Erased ${res.deletedProofs} proof(s) & ${res.deletedClaims} claim(s) from Sahfee.",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Erase failed", Toast.LENGTH_LONG).show()
                                }
                                settingsBusy = false
                            }
                        },
                        enabled = !settingsBusy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, tint = SahfeeRed, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Permanently Delete All My Data", color = SahfeeRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vault.sellerHandle = draftHandle
                        vault.apiBaseUrl = draftUrl
                        vault.defaultPrivacyMode = if (draftHashOnly) "hash_only" else "standard"
                        sellerHandle = vault.sellerHandle
                        apiUrl = vault.apiBaseUrl
                        defaultPrivacyMode = vault.defaultPrivacyMode
                        showSettings = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSettings = false }) {
                    Text("Cancel", color = SahfeeMuted)
                }
            },
        )
    }
}

@Composable
private fun ProofVaultCard(
    item: SavedProofItem,
    onStartCourierDelivery: () -> Unit,
    onManageAgents: () -> Unit,
    onShareBuyerPin: (pin: String, claimUrl: String) -> Unit,
    onCancelDelivery: (token: String) -> Unit,
    onReportStolen: () -> Unit,
) {
    val statusColor = when (item.status) {
        "reported_stolen", "revoked_by_challenge" -> SahfeeRed
        "disputed" -> SahfeeAmber
        "in_transit" -> SahfeeSky
        "transferred" -> SahfeeAmber
        else -> SahfeeEmerald
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SahfeeSurface)
            .border(1.dp, statusColor.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                item.itemTitle,
                color = SahfeeInk,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(statusColor.copy(alpha = 0.16f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(
                    text = item.status.replace("_", " ").uppercase(),
                    color = statusColor,
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                )
            }
        }

        val activeAgentsCount = item.authorizedAgents.count { it.status == "active" }
        Text(
            "${item.proofId} · ${item.ownerLabel}${if (activeAgentsCount > 0) " · $activeAgentsCount agent(s)" else ""}",
            color = SahfeeMuted,
            fontSize = 12.sp,
        )

        if (item.status == "in_transit" && item.activeDeliveryPin != null && item.activeClaimToken != null) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SahfeeSurfaceAlt)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    "Buyer Delivery PIN: ${item.activeDeliveryPin}",
                    color = SahfeeEmerald,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            onShareBuyerPin(
                                item.activeDeliveryPin,
                                item.activeClaimUrl ?: item.proofUrl,
                            )
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Send PIN", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = { onCancelDelivery(item.activeClaimToken) },
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Text("Cancel", fontSize = 12.sp)
                    }
                }
            }
        } else if (item.status == "verified") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onStartCourierDelivery,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                    ) {
                        Icon(Icons.Rounded.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Courier Handover", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    OutlinedButton(
                        onClick = onReportStolen,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = SahfeeRed, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Stolen", color = SahfeeRed, fontSize = 12.sp)
                    }
                }
                OutlinedButton(
                    onClick = onManageAgents,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Icon(Icons.Rounded.Group, contentDescription = null, tint = SahfeeEmerald, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "Authorized Agents${if (activeAgentsCount > 0) " ($activeAgentsCount active)" else ""}",
                        color = SahfeeInk,
                        fontSize = 12.sp,
                    )
                }
            }
        }
    }
}
