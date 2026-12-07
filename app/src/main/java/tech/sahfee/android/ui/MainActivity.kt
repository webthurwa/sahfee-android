package tech.sahfee.android.ui

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LocalShipping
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
import kotlinx.coroutines.launch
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
 * Companion launcher screen for Sahfee Android Share Extension.
 * Lets users configure their handle/server, view their protected photos,
 * start Courier Delivery (in_transit + 6-digit buyer PIN) handovers, or report items stolen.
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
    var proofs by remember { mutableStateOf(vault.listProofs()) }
    var showSettings by remember { mutableStateOf(false) }

    val apiClient = remember(apiUrl) { SahfeeApiClient(apiUrl) }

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
                        Text(sellerHandle, color = SahfeeMuted, fontSize = 12.sp)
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
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "Use Your Normal Camera & Gallery",
                        color = SahfeeInk,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                    )
                    Text(
                        "Take photos in your phone's normal Camera app, then tap Share → \"Protect with Sahfee\". To check a listing from WhatsApp or Facebook Marketplace, screenshot it and tap Share → \"Check with Sahfee\".",
                        color = SahfeeMuted,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                    )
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
                            "No protected photos yet.\nOpen your Gallery, pick any photo, and tap Share → Protect with Sahfee.",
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

    if (showSettings) {
        var draftHandle by remember { mutableStateOf(sellerHandle) }
        var draftUrl by remember { mutableStateOf(apiUrl) }

        AlertDialog(
            onDismissRequest = { showSettings = false },
            containerColor = SahfeeSurface,
            title = { Text("Sahfee Settings", color = SahfeeInk, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
    onShareBuyerPin: (pin: String, claimUrl: String) -> Unit,
    onCancelDelivery: (token: String) -> Unit,
    onReportStolen: () -> Unit,
) {
    val statusColor = when (item.status) {
        "reported_stolen" -> SahfeeRed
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

        Text(
            "${item.proofId} · ${item.ownerLabel}",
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
        }
    }
}
