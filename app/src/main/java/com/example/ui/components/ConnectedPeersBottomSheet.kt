package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.TravelExplore
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.PeerEntity
import com.example.data.network.HybridNetworkPolicy
import com.example.data.network.QuickOnlineScanState
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusOfflineSlate
import com.example.ui.theme.StatusOnlineGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectedPeersBottomSheet(
    peers: List<PeerEntity>,
    localIp: String,
    isEngineRunning: Boolean,
    onSelectPeer: (PeerEntity) -> Unit,
    onCreateGroup: (() -> Unit)? = null,
    quickScanState: QuickOnlineScanState = QuickOnlineScanState(),
    onQuickScanPeers: (String?) -> Unit = {},
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val onlinePeers = peers.filter { it.isOnline }
    val offlinePeers = peers.filter { !it.isOnline }
    var showManualIpInput by remember { mutableStateOf(false) }
    var manualIpDraft by remember { mutableStateOf("") }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp)
                .padding(bottom = 18.dp)
                .testTag("connected_peers_bottom_sheet")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    RadarPulseDot(isActive = isEngineRunning || quickScanState.isScanning)
                    Column {
                        Text(
                            text = stringResource(R.string.online_devices_sheet_title),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (onlinePeers.isNotEmpty()) {
                                "${onlinePeers.size} جهاز متصل الآن • شبكة وترحيل"
                            } else {
                                "البحث نشط عبر الشبكة المتاحة"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (onlinePeers.isNotEmpty()) StatusOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = {
                        val ip = manualIpDraft.trim().takeIf { showManualIpInput && it.isNotBlank() }
                        onQuickScanPeers(ip)
                    },
                    enabled = !quickScanState.isScanning,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("quick_scan_peers_button")
                ) {
                    if (quickScanState.isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.quick_scan_running),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Radar,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.quick_scan_peers_action),
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = { showManualIpInput = !showManualIpInput },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("toggle_manual_ip_probe_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TravelExplore,
                        contentDescription = stringResource(R.string.quick_scan_manual_ip_hint),
                        tint = if (showManualIpInput) EmeraldPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            AnimatedVisibility(visible = showManualIpInput) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = manualIpDraft,
                        onValueChange = { manualIpDraft = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.quick_scan_manual_ip_hint)) },
                        placeholder = { Text("192.168.x.x أو 7001@192.168.19.1") },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Search
                        ),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                val ip = manualIpDraft.trim().takeIf { it.isNotBlank() }
                                onQuickScanPeers(ip)
                            }
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_scan_manual_ip_input")
                    )
                    FilledTonalButton(
                        onClick = {
                            val ip = manualIpDraft.trim().takeIf { it.isNotBlank() }
                            onQuickScanPeers(ip)
                        },
                        enabled = !quickScanState.isScanning && manualIpDraft.isNotBlank(),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("quick_scan_manual_ip_button")
                    ) {
                        Text(stringResource(R.string.quick_scan_probe_ip_action))
                    }
                }
            }

            AnimatedVisibility(visible = quickScanState.isScanning || quickScanState.statusMessage.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (quickScanState.isScanning && quickScanState.totalTargets > 0) {
                        LinearProgressIndicator(
                            progress = {
                                (quickScanState.scannedTargets.toFloat() / quickScanState.totalTargets.coerceAtLeast(1).toFloat())
                                    .coerceIn(0f, 1f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (quickScanState.statusMessage.isNotBlank()) {
                        Text(
                            text = quickScanState.statusMessage,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("quick_scan_status_label")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (peers.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(EmeraldPrimary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WifiFind,
                                contentDescription = null,
                                tint = EmeraldPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text(
                            text = stringResource(R.string.empty_peers_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = stringResource(R.string.empty_peers_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 8.dp)
                ) {
                    if (onlinePeers.isNotEmpty()) {
                        item {
                            Text(
                                text = "متصلون الآن (${onlinePeers.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = StatusOnlineGreen,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                        items(onlinePeers, key = { "sheet_on_${it.deviceId}" }) { peer ->
                            SheetPeerRow(
                                peer = peer,
                                localIp = localIp,
                                onClick = {
                                    onDismiss()
                                    onSelectPeer(peer)
                                }
                            )
                        }
                    }

                    if (offlinePeers.isNotEmpty()) {
                        item {
                            Text(
                                text = "أجهزة معروفة سابقاً (${offlinePeers.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = StatusOfflineSlate,
                                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 2.dp)
                            )
                        }
                        items(offlinePeers, key = { "sheet_off_${it.deviceId}" }) { peer ->
                            SheetPeerRow(
                                peer = peer,
                                localIp = localIp,
                                onClick = {
                                    onDismiss()
                                    onSelectPeer(peer)
                                }
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("إغلاق")
                }
            }
        }
    }
}

@Composable
private fun SheetPeerRow(
    peer: PeerEntity,
    localIp: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (peer.isOnline) 0.55f else 0.32f),
        border = BorderStroke(
            width = 1.dp,
            color = if (peer.isOnline) StatusOnlineGreen.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (peer.isOnline) 1f else 0.78f)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .testTag("sheet_peer_${peer.deviceId}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeerAvatar(
                name = peer.deviceName,
                avatarColor = peer.avatarColor,
                isOnline = peer.isOnline,
                size = 46.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peer.deviceName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (peer.isOnline) {
                        when {
                            peer.lastIp.isBlank() -> "مسار هجين • متصل الآن"
                            !HybridNetworkPolicy.areSameLocalSubnet(localIp, peer.lastIp) &&
                                HybridNetworkPolicy.areBehindSameGatewaySite(localIp, peer.lastIp) ->
                                "شبكة مجاورة • متصل الآن"
                            else -> "شبكة محلية • متصل الآن"
                        }
                    } else {
                        "آخر ظهور ${formatTimeShort(peer.lastSeen)}"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (peer.isOnline) StatusOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = if (peer.isOnline) EmeraldPrimary else MaterialTheme.colorScheme.surface,
                border = if (peer.isOnline) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Chat,
                        contentDescription = null,
                        tint = if (peer.isOnline) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "مراسلة",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (peer.isOnline) Color.White else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
