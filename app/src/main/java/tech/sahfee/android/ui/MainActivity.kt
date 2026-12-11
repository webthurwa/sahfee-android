package tech.sahfee.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.ImageSearch
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import tech.sahfee.android.BuildConfig
import tech.sahfee.android.crypto.VaultCrypto
import tech.sahfee.android.data.AuthorizeAgentRequest
import tech.sahfee.android.data.BatchAnchorInput
import tech.sahfee.android.data.BatchGalleryPhotoInput
import tech.sahfee.android.data.CaptureSession
import tech.sahfee.android.data.CompleteCaptureSessionRequest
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
import tech.sahfee.android.data.VerifyResult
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

private enum class HomeTab { PROTECT, CHECK }

private data class IncomingDesktopSession(
    val sessionId: String,
    val apiOverride: String? = null,
)

private fun parseSessionIntent(intent: Intent?): IncomingDesktopSession? {
    val data = intent?.data ?: return null
    if (data.scheme != "sahfee" || data.host != "session") return null
    val sessionId = data.getQueryParameter("id")?.trim()?.takeIf { it.isNotBlank() } ?: return null
    val apiParam = data.getQueryParameter("api")?.trim()?.takeIf {
        it.startsWith("https://") ||
            (BuildConfig.DEBUG && (it.startsWith("http://10.") || it.startsWith("http://192.168.") || it.startsWith("http://localhost")))
    }
    return IncomingDesktopSession(sessionId = sessionId, apiOverride = apiParam)
}

/**
 * Companion launcher screen for Sahfee-Android.
 * Dual-purpose mobile workflow:
 *  - Protect tab: Gallery Multi-Select (up to 8) + 1 Live Anchor Shot, Desktop QR Handoff
 *    (`sahfee://session`), Saved Protected Photos, Courier Delivery Handover, Stolen Alerts &
 *    Master Proof Authorized Agents
 *  - Check tab: Verify any listing photo, screenshot, or Sahfee link/ID (offline Ed25519 +
 *    live registry + seller/agent check + Live Challenge Override)
 *  - Settings: HKDF Master Key Encrypted Vault Sync, SHF1 Recovery Code Restore & Cascading Erasure
 */
class MainActivity : ComponentActivity() {
    private val incomingSessionState = mutableStateOf<IncomingDesktopSession?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val vault = ProofVaultStore(applicationContext)
        incomingSessionState.value = parseSessionIntent(intent)

        setContent {
            SahfeeTheme {
                SahfeeHomeScreen(
                    vault = vault,
                    incomingSession = incomingSessionState.value,
                    onConsumeIncomingSession = { incomingSessionState.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        parseSessionIntent(intent)?.let { parsed ->
            incomingSessionState.value = parsed
        }
    }
}

@Composable
private fun SahfeeHomeScreen(
    vault: ProofVaultStore,
    incomingSession: IncomingDesktopSession?,
    onConsumeIncomingSession: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(HomeTab.PROTECT) }
    var apiUrl by remember { mutableStateOf(vault.apiBaseUrl) }
    var sellerHandle by remember { mutableStateOf(vault.sellerHandle) }
    var proofs by remember { mutableStateOf(vault.listProofs()) }
    var showSettings by remember { mutableStateOf(false) }
    var agentModalItem by remember { mutableStateOf<SavedProofItem?>(null) }

    // Protect tab state: Gallery Multi-Select + 1 Live Anchor Shot
    var pendingGalleryUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var pendingAnchorUri by remember { mutableStateOf<Uri?>(null) }
    var batchBusy by remember { mutableStateOf(false) }
    var lastBatchResult by remember { mutableStateOf<CreateBatchProofResponse?>(null) }

    // Cross-Device Desktop QR Handoff state
    var desktopSession by remember { mutableStateOf<CaptureSession?>(null) }
    var desktopSessionApi by remember { mutableStateOf<String?>(null) }
    var desktopSessionCodeInput by remember { mutableStateOf("") }
    var desktopSessionLoading by remember { mutableStateOf(false) }
    var desktopSessionCompleting by remember { mutableStateOf(false) }
    var desktopSessionError by remember { mutableStateOf<String?>(null) }
    var desktopSessionSuccess by remember { mutableStateOf<String?>(null) }
    var pendingSessionCaptureUri by remember { mutableStateOf<Uri?>(null) }

    // Check tab state: Photo / Screenshot / Link verification + Live Challenge
    var checkPhotoPrepared by remember { mutableStateOf<ImageHelper.PreparedImage?>(null) }
    var checkPhotoLoading by remember { mutableStateOf(false) }
    var checkQueryInput by remember { mutableStateOf("") }
    var checkSellerInput by remember { mutableStateOf("") }
    var checkBusy by remember { mutableStateOf(false) }
    var checkOfflineValid by remember { mutableStateOf<Boolean?>(null) }
    var checkVerifyResult by remember { mutableStateOf<VerifyResult?>(null) }
    var checkError by remember { mutableStateOf<String?>(null) }
    var checkChallengeTargetId by remember { mutableStateOf<String?>(null) }
    var checkChallengeCaptureUri by remember { mutableStateOf<Uri?>(null) }
    var checkChallengeFeedback by remember { mutableStateOf<String?>(null) }

    val apiClient = remember(apiUrl) { SahfeeApiClient(apiUrl) }

    fun loadDesktopSession(sessionId: String, apiOverride: String? = null) {
        val cleanId = sessionId.trim()
        if (cleanId.isBlank()) return
        scope.launch {
            activeTab = HomeTab.PROTECT
            desktopSessionLoading = true
            desktopSessionError = null
            desktopSessionSuccess = null
            desktopSessionApi = apiOverride
            val client = if (!apiOverride.isNullOrBlank()) SahfeeApiClient(apiOverride) else apiClient
            client.getCaptureSession(cleanId)
                .onSuccess { sess ->
                    desktopSession = sess
                    if (sess.status != "pending") {
                        desktopSessionError = "This desktop session is already ${sess.status}."
                    }
                }
                .onFailure { err ->
                    desktopSession = null
                    desktopSessionError = err.message ?: "Could not load desktop session."
                }
            desktopSessionLoading = false
        }
    }

    LaunchedEffect(incomingSession) {
        if (incomingSession != null) {
            loadDesktopSession(incomingSession.sessionId, incomingSession.apiOverride)
            onConsumeIncomingSession()
        }
    }

    val desktopSessionCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedUri = pendingSessionCaptureUri
        val activeSession = desktopSession
        if (!success || capturedUri == null || activeSession == null) return@rememberLauncherForActivityResult

        scope.launch {
            desktopSessionCompleting = true
            desktopSessionError = null
            try {
                val anchorImg = withContext(Dispatchers.IO) {
                    ImageHelper.loadAndAnalyze(context, capturedUri)
                }
                val hkdf = vault.prepareHkdfOwnership()
                val client = if (!desktopSessionApi.isNullOrBlank()) {
                    SahfeeApiClient(desktopSessionApi!!)
                } else {
                    apiClient
                }
                client.completeCaptureSession(
                    sessionId = activeSession.sessionId,
                    input = CompleteCaptureSessionRequest(
                        ownerLabel = sellerHandle,
                        ownerSecretHash = hkdf.ownerSecretHash,
                        secretSalt = hkdf.secretSalt,
                        privacyMode = "hash_only",
                        anchor = BatchAnchorInput(
                            imageDataUrl = anchorImg.jpegDataUrl,
                            pHashHex = anchorImg.pHashHex,
                            liveness = LivenessSummary(
                                score = 98.5,
                                method = "Sahfee Android QR Handoff Live Anchor",
                                screenCheckPassed = true,
                            ),
                            visualDescriptor = anchorImg.visualDescriptor,
                        ),
                    ),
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
                            privacyMode = "hash_only",
                            proofTier = res.masterProof.proofTier ?: "live_anchored",
                        )
                    )
                    proofs = vault.listProofs()
                    desktopSession = null
                    desktopSessionCodeInput = ""
                    desktopSessionSuccess =
                        "Desktop listing verified! Your computer will update automatically (${res.masterProof.proofId})."
                }.onFailure { err ->
                    desktopSessionError = err.message ?: "Could not complete desktop handoff."
                }
            } catch (e: Exception) {
                desktopSessionError = e.message ?: "Could not process live anchor photo."
            } finally {
                desktopSessionCompleting = false
            }
        }
    }

    suspend fun runInAppPhotoCheck(img: ImageHelper.PreparedImage, sellerFilter: String) {
        checkBusy = true
        checkError = null
        try {
            val outcome = VerificationRunner.checkPhoto(
                img = img,
                claimedSeller = sellerFilter,
                apiClient = apiClient,
                vault = vault,
            )
            checkOfflineValid = outcome.offlineVerifiedValid
            checkVerifyResult = outcome.verifyResult
            checkError = outcome.error
        } finally {
            checkBusy = false
        }
    }

    suspend fun runInAppQueryCheck(query: String, sellerFilter: String) {
        checkBusy = true
        checkError = null
        checkOfflineValid = null
        try {
            val outcome = VerificationRunner.checkQuery(
                query = query,
                claimedSeller = sellerFilter,
                apiClient = apiClient,
            )
            checkVerifyResult = outcome.verifyResult
            checkError = outcome.error
        } finally {
            checkBusy = false
        }
    }

    val singleVerifyPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            checkPhotoLoading = true
            checkError = null
            checkVerifyResult = null
            checkOfflineValid = null
            checkChallengeFeedback = null
            checkQueryInput = ""
            try {
                val analyzed = withContext(Dispatchers.IO) {
                    ImageHelper.loadAndAnalyze(context, uri)
                }
                checkPhotoPrepared = analyzed
                checkPhotoLoading = false
                runInAppPhotoCheck(analyzed, checkSellerInput)
            } catch (e: Exception) {
                checkPhotoLoading = false
                checkPhotoPrepared = null
                checkError = e.message ?: "Could not read selected photo."
            }
        }
    }

    val challengeCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedUri = checkChallengeCaptureUri
        val targetId = checkChallengeTargetId
        checkChallengeTargetId = null
        if (!success || capturedUri == null || targetId == null) return@rememberLauncherForActivityResult

        scope.launch {
            checkBusy = true
            checkChallengeFeedback = null
            VerificationRunner.submitLiveChallenge(
                context = context,
                capturedUri = capturedUri,
                targetProofId = targetId,
                apiClient = apiClient,
                vault = vault,
            ).onSuccess { sub ->
                proofs = vault.listProofs()
                checkChallengeFeedback = "Proof flagged Disputed! Your live counter-proof (${sub.challengerProof.proofId}) is now in your Protected Photos."
                val img = checkPhotoPrepared
                if (img != null) {
                    runInAppPhotoCheck(img, checkSellerInput)
                } else if (checkQueryInput.isNotBlank()) {
                    runInAppQueryCheck(checkQueryInput, checkSellerInput)
                }
            }.onFailure { err ->
                checkError = err.message ?: "Live Challenge failed."
            }
            checkBusy = false
        }
    }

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
                        privacyMode = "hash_only",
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
                            privacyMode = "hash_only",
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
                    .statusBarsPadding()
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
                            "$sellerHandle · Zero photo storage",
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(SahfeeSurfaceAlt)
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    ModePill(
                        label = "Protect Photos",
                        selected = activeTab == HomeTab.PROTECT,
                        modifier = Modifier.weight(1f),
                        onClick = { activeTab = HomeTab.PROTECT },
                    )
                    ModePill(
                        label = "Check Photo",
                        selected = activeTab == HomeTab.CHECK,
                        modifier = Modifier.weight(1f),
                        onClick = { activeTab = HomeTab.CHECK },
                    )
                }
            }

            if (activeTab == HomeTab.CHECK) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(SahfeeSurface)
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(20.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            "Check a Photo or Link",
                            color = SahfeeInk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                        Text(
                            "Pick any listing photo or screenshot from your phone—or paste a Sahfee link—to verify authenticity, ownership, and stolen alerts.",
                            color = SahfeeMuted,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                        )

                        Button(
                            onClick = {
                                singleVerifyPhotoLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            enabled = !checkBusy && !checkPhotoLoading,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                        ) {
                            Icon(Icons.Rounded.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (checkPhotoPrepared == null) "Pick Photo or Screenshot" else "Pick Different Photo",
                                fontWeight = FontWeight.Bold,
                            )
                        }

                        if (checkPhotoLoading) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = SahfeeEmerald,
                                    strokeWidth = 2.dp,
                                )
                                Spacer(Modifier.width(10.dp))
                                Text("Preparing photo…", color = SahfeeMuted, fontSize = 13.sp)
                            }
                        }

                        checkPhotoPrepared?.let { img ->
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
                                    contentDescription = "Selected photo preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(64.dp)
                                        .clip(RoundedCornerShape(12.dp)),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (img.embeddedProof != null) "Sahfee verification found" else "Photo selected",
                                        color = SahfeeInk,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp,
                                    )
                                    Text(
                                        text = if (img.embeddedProof != null) {
                                            "Embedded authenticity record detected"
                                        } else {
                                            "Ready to verify authenticity and ownership"
                                        },
                                        color = SahfeeMuted,
                                        fontSize = 11.sp,
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        checkPhotoPrepared = null
                                        checkVerifyResult = null
                                        checkOfflineValid = null
                                        checkError = null
                                        checkChallengeFeedback = null
                                    }
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Clear photo", tint = SahfeeMuted)
                                }
                            }
                        }

                        if (checkPhotoPrepared == null) {
                            OutlinedTextField(
                                value = checkQueryInput,
                                onValueChange = { checkQueryInput = it },
                                label = { Text("Or paste a Sahfee link or proof ID") },
                                placeholder = { Text("https://app.sahfee.tech/p/...") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        OutlinedTextField(
                            value = checkSellerInput,
                            onValueChange = { checkSellerInput = it },
                            label = { Text("Seller username (optional)") },
                            placeholder = { Text("e.g. @quick_deals_99") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        if (checkPhotoPrepared != null || checkQueryInput.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val img = checkPhotoPrepared
                                        if (img != null) {
                                            runInAppPhotoCheck(img, checkSellerInput)
                                        } else {
                                            runInAppQueryCheck(checkQueryInput, checkSellerInput)
                                        }
                                    }
                                },
                                enabled = !checkBusy && !checkPhotoLoading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Rounded.Search, contentDescription = null, tint = SahfeeEmerald, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = when {
                                        checkPhotoPrepared != null && checkVerifyResult != null -> "Re-check Photo"
                                        checkPhotoPrepared != null -> "Check Photo Now"
                                        else -> "Check Link or ID"
                                    },
                                    color = SahfeeInk,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        VerificationOutcomeSection(
                            checking = checkBusy,
                            offlineVerifiedValid = checkOfflineValid,
                            verifyResult = checkVerifyResult,
                            checkError = checkError,
                            challengeFeedback = checkChallengeFeedback,
                            onStartLiveChallenge = { proofId ->
                                checkChallengeTargetId = proofId
                                val uri = ImageHelper.createCameraCaptureUri(context)
                                checkChallengeCaptureUri = uri
                                challengeCameraLauncher.launch(uri)
                            },
                        )
                    }
                }

                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(SahfeeSurface)
                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(18.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "Tip: Check straight from other apps",
                            color = SahfeeInk,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                        )
                        Text(
                            "Viewing a listing in WhatsApp, Gallery, or Chrome? Tap Share → Check with Sahfee to verify a photo without leaving the app.",
                            color = SahfeeMuted,
                            fontSize = 12.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            } else {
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
                            "Protect Listing Photos",
                            color = SahfeeInk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                        )
                        Text(
                            "Pick up to 8 photos from your Gallery, then take 1 quick live photo of the item. No watermarks—Sahfee never stores your photos.",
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
                                if (batchBusy) "Protecting photos…" else "Select Photos (Up to 8)",
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                // Cross-Device Desktop QR Handoff Card (deep-linked via sahfee://session or manual code)
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(SahfeeSurface)
                            .border(
                                1.dp,
                                if (desktopSession != null) SahfeeEmerald.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.08f),
                                RoundedCornerShape(20.dp),
                            )
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (desktopSession != null) "Desktop Verification Handoff" else "Verify a Desktop Upload",
                            color = SahfeeInk,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                        if (desktopSessionLoading) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    color = SahfeeEmerald,
                                    strokeWidth = 2.dp,
                                )
                                Text("Loading desktop session…", color = SahfeeMuted, fontSize = 13.sp)
                            }
                        } else if (desktopSession != null && desktopSession?.status == "pending") {
                            val sess = desktopSession!!
                            val photoNote = if (sess.pendingPhotos.isEmpty()) {
                                "Snap 1 live photo of the item to verify this listing."
                            } else {
                                "${sess.pendingPhotos.size} desktop photo(s) waiting — snap 1 quick live anchor shot of \"${sess.itemTitle}\"."
                            }
                            Text(
                                text = "${sess.marketplaceName ?: "Web Marketplace"} · $photoNote",
                                color = SahfeeMuted,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                            )
                            Button(
                                onClick = {
                                    val uri = ImageHelper.createCameraCaptureUri(context)
                                    pendingSessionCaptureUri = uri
                                    desktopSessionCameraLauncher.launch(uri)
                                },
                                enabled = !desktopSessionCompleting,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = SahfeeEmerald),
                            ) {
                                Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    if (desktopSessionCompleting) "Verifying desktop listing…" else "Snap 1 Live Anchor Photo",
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            TextButton(
                                onClick = {
                                    desktopSession = null
                                    desktopSessionError = null
                                },
                                modifier = Modifier.align(Alignment.End),
                            ) {
                                Text("Cancel", color = SahfeeMuted, fontSize = 12.sp)
                            }
                        } else {
                            Text(
                                text = "Listing on a computer? Scan the marketplace QR code with your camera, or enter the session code (ses_…) below.",
                                color = SahfeeMuted,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedTextField(
                                    value = desktopSessionCodeInput,
                                    onValueChange = { desktopSessionCodeInput = it },
                                    placeholder = { Text("ses_...", color = SahfeeMuted, fontSize = 13.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = { loadDesktopSession(desktopSessionCodeInput) },
                                    enabled = desktopSessionCodeInput.isNotBlank() && !desktopSessionLoading,
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    Text("Open", color = SahfeeEmerald, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        desktopSessionSuccess?.let { msg ->
                            Text(
                                text = msg,
                                color = SahfeeEmerald,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                        }
                        desktopSessionError?.let { err ->
                            Text(
                                text = err,
                                color = SahfeeRed,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                            )
                        }
                    }
                }

                lastBatchResult?.let { res ->
                    item {
                        val count = res.selfVerifyingImages.size.coerceAtLeast(1)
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
                                        if (count == 1) "Photo Protected" else "$count Photos Protected",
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
                                text = "Protected for ${res.masterProof.ownerLabel} with no watermarks. Sahfee did not store your photos.",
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

    // Settings + Zero-Photo-Storage Guarantee + Encrypted Backup + Cascading Delete All My Data
    if (showSettings) {
        var draftHandle by remember { mutableStateOf(sellerHandle) }
        var draftUrl by remember { mutableStateOf(apiUrl) }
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
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(SahfeeSurfaceAlt)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("Private by Design", color = SahfeeEmerald, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Sahfee never stores your photos. Only secure verification fingerprints are saved.",
                            color = SahfeeMuted,
                            fontSize = 11.sp,
                        )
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

                    Text(
                        text = "Sahfee Android v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                        color = SahfeeMuted,
                        fontSize = 11.sp,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vault.sellerHandle = draftHandle
                        vault.apiBaseUrl = draftUrl
                        sellerHandle = vault.sellerHandle
                        apiUrl = vault.apiBaseUrl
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
