package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.AppSettings
import com.example.data.local.PeerEntity
import com.example.data.network.QuickOnlineScanState
import com.example.ui.MessengerHomeUiState
import com.example.ui.components.ChatWallpaperBackground
import com.example.ui.components.ConnectedPeersBottomSheet
import com.example.ui.components.CreateGroupDialog
import com.example.ui.components.HybridConnectivityPulseBadge
import com.example.ui.components.PeerAvatar
import com.example.ui.components.RadarPulseDot
import com.example.ui.components.SanadStaggeredReveal
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.EmeraldPrimary
import com.example.ui.theme.EmeraldPrimaryDark
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StatusOfflineSlate
import com.example.ui.theme.StatusOnlineGreen
import com.example.ui.theme.StatusReadBlue

@Composable
fun PeersRadarTabScreen(
    state: MessengerHomeUiState,
    appSettings: AppSettings,
    onOpenChat: (String) -> Unit,
    onCreateCustomGroup: (name: String, iconKey: String, colorInt: Int, peers: List<PeerEntity>) -> Unit = { _, _, _, _ -> },
    quickScanState: QuickOnlineScanState = QuickOnlineScanState(),
    onQuickScanPeers: (String?) -> Unit = {},
    modifier: Modifier = Modifier
) {
    var showConnectedSheet by remember { mutableStateOf(false) }
    var showCreateGroup by remember { mutableStateOf(false) }

    val activeContactIds = remember(state.peerThreads) {
        state.peerThreads
            .filter { it.lastMessage != null || it.isPinned || it.unreadCount > 0 }
            .map { it.chatId }
            .toSet()
    }
    val activeContactPeers = remember(state.allPeers, activeContactIds) {
        state.allPeers.filter { it.deviceId in activeContactIds }
    }

    Box(modifier = modifier.fillMaxSize()) {
        ChatWallpaperBackground(
            wallpaperId = appSettings.homeWallpaperId,
            customImagePath = appSettings.homeWallpaperPath,
            darkTheme = appSettings.isDarkMode,
            modifier = Modifier.fillMaxSize()
        )

        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("peers_radar_list"),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    SanadStaggeredReveal(index = 0) {
                        RadarStatusCard(
                            state = state,
                            appSettings = appSettings,
                            quickScanState = quickScanState,
                            onQuickScanPeers = { onQuickScanPeers(null) },
                            onOpenConnectedSheet = { showConnectedSheet = true }
                        )
                    }
                }

                if (activeContactPeers.isEmpty()) {
                    item {
                        SanadStaggeredReveal(index = 1) {
                            EmptyActiveContactsCard(
                                onBrowseDevices = { showConnectedSheet = true }
                            )
                        }
                    }
                } else {
                    item {
                        SectionLabel(
                            title = "جهات التواصل النشطة (${activeContactPeers.size})",
                            accentColor = StatusOnlineGreen
                        )
                    }
                    items(activeContactPeers, key = { "active_${it.deviceId}" }) { peer ->
                        PeerDeviceCard(peer = peer, onClick = { onOpenChat(peer.deviceId) })
                    }
                }
            }
        }
    }

    if (showConnectedSheet) {
        ConnectedPeersBottomSheet(
            peers = state.allPeers,
            localIp = state.localIp,
            isEngineRunning = state.isEngineRunning,
            onSelectPeer = { peer -> onOpenChat(peer.deviceId) },
            quickScanState = quickScanState,
            onQuickScanPeers = onQuickScanPeers,
            onDismiss = { showConnectedSheet = false }
        )
    }
}

@Composable
private fun PeerDeviceCard(
    peer: PeerEntity,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (peer.isOnline) 1f else 0.78f)
            .clip(MaterialTheme.shapes.medium)
            .border(
                width = 1.dp,
                color = if (peer.isOnline) StatusOnlineGreen.copy(alpha = 0.4f)
                else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                shape = MaterialTheme.shapes.medium
            )
            .clickable(onClick = onClick)
            .testTag("peer_device_${peer.deviceId}"),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeerAvatar(
                name = peer.deviceName,
                avatarColor = peer.avatarColor,
                isOnline = peer.isOnline,
                size = 48.dp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peer.deviceName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (peer.lastIp.isBlank()) "مسار الإنترنت (هجين)" else "شبكة محلية (LAN)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "• آخر نبض ${formatTimeShort(peer.lastSeen)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = if (peer.isOnline) StatusOnlineGreen.copy(alpha = 0.16f)
                else StatusOfflineSlate.copy(alpha = 0.16f)
            ) {
                Text(
                    text = if (peer.isOnline) stringResource(R.string.status_online)
                    else stringResource(R.string.status_offline),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (peer.isOnline) StatusOnlineGreen else StatusOfflineSlate,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun RadarStatusCard(
    state: MessengerHomeUiState,
    appSettings: AppSettings,
    quickScanState: QuickOnlineScanState,
    onQuickScanPeers: () -> Unit,
    onOpenConnectedSheet: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
        ),
        border = BorderStroke(
            width = 0.85.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        RadarPulseDot(isActive = state.isEngineRunning || quickScanState.isScanning)
                        Text(
                            text = stringResource(R.string.radar_pulse),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "بث محلي ومسار الترحيل • اتصال مستقر",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (state.onlineCount > 0) StatusOnlineGreen.copy(alpha = 0.14f)
                        else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (state.onlineCount > 0) StatusOnlineGreen.copy(alpha = 0.35f)
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(50))
                            .clickable(onClick = onOpenConnectedSheet)
                            .testTag("peers_top_online_pill")
                    ) {
                        Text(
                            text = "${state.onlineCount} متصل",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = if (state.onlineCount > 0) StatusOnlineGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    HybridConnectivityPulseBadge(
                        isLanConnected = state.isLanConnected,
                        isInternetAvailable = state.isInternetAvailable,
                        hybridEnabled = appSettings.hybridNetworkEnabled,
                        hybridReachable = appSettings.hybridServerUrl.isNotBlank() && state.isInternetAvailable,
                        statusText = if (state.isLanConnected) "شبكة محلية" else state.hybridModeLabel
                    )
                }
            }

            FilledTonalButton(
                onClick = onQuickScanPeers,
                enabled = !quickScanState.isScanning,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("radar_quick_scan_button")
            ) {
                if (quickScanState.isScanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.quick_scan_running),
                        fontWeight = FontWeight.SemiBold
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
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            AnimatedVisibility(visible = quickScanState.isScanning || quickScanState.statusMessage.isNotBlank()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyActiveContactsCard(
    onBrowseDevices: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        ),
        shape = MaterialTheme.shapes.large
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            RadarEmptySweepIllustration(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(166.dp)
                    .clip(MaterialTheme.shapes.medium)
            )
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "جهات التواصل النشطة فقط تظهر هنا",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "لمنع تكدّس الأجهزة في القائمة الرئيسية، يمكنك استعراض واختيار أي جهاز متصل من المؤشر العلوي.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(14.dp))
            Button(
                onClick = onBrowseDevices,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = EmeraldPrimary,
                    contentColor = Color.White
                ),
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(
                    text = stringResource(R.string.browse_online_devices),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun RadarEmptySweepIllustration(
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "radar_sweep")
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweep_angle"
    )
    val blipPulse by infiniteTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "blip_pulse"
    )

    val containerGradient = Brush.radialGradient(
        colors = listOf(
            EmeraldPrimary.copy(alpha = 0.16f),
            StatusReadBlue.copy(alpha = 0.08f),
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
        )
    )

    Box(
        modifier = modifier
            .background(containerGradient)
            .border(
                width = 1.dp,
                color = EmeraldPrimary.copy(alpha = 0.22f),
                shape = MaterialTheme.shapes.medium
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxRadius = minOf(size.width, size.height) * 0.44f

            // Subtle crosshairs
            drawLine(
                color = EmeraldPrimary.copy(alpha = 0.14f),
                start = Offset(center.x - maxRadius * 1.15f, center.y),
                end = Offset(center.x + maxRadius * 1.15f, center.y),
                strokeWidth = 1.2.dp.toPx()
            )
            drawLine(
                color = EmeraldPrimary.copy(alpha = 0.14f),
                start = Offset(center.x, center.y - maxRadius * 1.05f),
                end = Offset(center.x, center.y + maxRadius * 1.05f),
                strokeWidth = 1.2.dp.toPx()
            )

            // Concentric radar rings
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            drawCircle(
                color = EmeraldPrimary.copy(alpha = 0.26f),
                radius = maxRadius,
                center = center,
                style = Stroke(width = 1.4.dp.toPx(), pathEffect = dashEffect)
            )
            drawCircle(
                color = StatusReadBlue.copy(alpha = 0.24f),
                radius = maxRadius * 0.68f,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )
            drawCircle(
                color = EmeraldPrimary.copy(alpha = 0.30f),
                radius = maxRadius * 0.38f,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )

            // Rotating sweep sector & radial beam
            rotate(degrees = sweepAngle, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0.0f to Color.Transparent,
                        0.72f to Color.Transparent,
                        0.92f to StatusOnlineGreen.copy(alpha = 0.14f),
                        1.0f to EmeraldPrimary.copy(alpha = 0.38f),
                        center = center
                    ),
                    startAngle = -65f,
                    sweepAngle = 65f,
                    useCenter = true,
                    topLeft = Offset(center.x - maxRadius, center.y - maxRadius),
                    size = Size(maxRadius * 2f, maxRadius * 2f)
                )
                drawLine(
                    color = StatusOnlineGreen.copy(alpha = 0.85f),
                    start = center,
                    end = Offset(center.x + maxRadius, center.y),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Ambient peer node blips
            val blip1 = Offset(center.x + maxRadius * 0.56f, center.y - maxRadius * 0.42f)
            drawCircle(
                color = StatusOnlineGreen.copy(alpha = 0.22f * blipPulse),
                radius = 9.dp.toPx(),
                center = blip1
            )
            drawCircle(
                color = StatusOnlineGreen,
                radius = 4.dp.toPx(),
                center = blip1
            )

            val blip2 = Offset(center.x - maxRadius * 0.68f, center.y + maxRadius * 0.34f)
            drawCircle(
                color = StatusReadBlue.copy(alpha = 0.20f * blipPulse),
                radius = 8.dp.toPx(),
                center = blip2
            )
            drawCircle(
                color = StatusReadBlue,
                radius = 3.5.dp.toPx(),
                center = blip2
            )
        }

        // Central glowing LAN router hub
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(
                    Brush.linearGradient(
                        colors = listOf(EmeraldPrimary, EmeraldPrimaryDark)
                    )
                )
                .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Router,
                contentDescription = stringResource(R.string.empty_peers_title),
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
private fun SectionLabel(title: String, accentColor: Color) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 4.dp, start = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(accentColor)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
    }
}
