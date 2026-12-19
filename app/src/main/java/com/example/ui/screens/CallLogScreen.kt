package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CallMade
import androidx.compose.material.icons.rounded.CallMissed
import androidx.compose.material.icons.rounded.CallReceived
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.CallLogEntity
import com.example.data.network.LanCallManager
import com.example.data.network.LanProtocol
import com.example.ui.MessengerViewModel
import com.example.ui.components.PeerAvatar
import com.example.ui.components.SanadStaggeredReveal
import com.example.ui.components.formatTimeShort
import com.example.ui.theme.ErrorCoral
import com.example.ui.theme.StatusOnlineGreen

@Composable
fun CallsTabScreen(
    viewModel: MessengerViewModel,
    onOpenChat: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val callLogs by viewModel.observeCallLogs().collectAsStateWithLifecycle(initialValue = emptyList())
    val peers by viewModel.observePeers().collectAsStateWithLifecycle(initialValue = emptyList())
    val peerMap = peers.associateBy { it.deviceId }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("calls_list"),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    text = "سجل المكالمات المحلية عبر الشبكة",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
                )
            }

            if (callLogs.isEmpty()) {
                item {
                    SanadStaggeredReveal(index = 0) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            shape = MaterialTheme.shapes.large
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(48.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = "لا توجد مكالمات سابقة بعد",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "اضغط على أي جهاز متصل في قائمة الدردشات لبدء مكالمة صوتية أو فيديو مباشرة بدون إنترنت.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            } else {
                itemsIndexed(callLogs, key = { _, log -> log.callId }) { index, log ->
                    val peer = peerMap[log.peerId]
                    SanadStaggeredReveal(index = index) {
                        CallLogRowItem(
                            log = log,
                            peerAvatarColor = peer?.avatarColor ?: 0xFF0284C7.toInt(),
                            onClick = { onOpenChat(log.peerId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CallLogRowItem(
    log: CallLogEntity,
    peerAvatarColor: Int,
    onClick: () -> Unit
) {
    val isVideo = log.callType == LanProtocol.CALL_TYPE_VIDEO
    val isMissedOrRejected = log.outcome != LanProtocol.CALL_OUTCOME_COMPLETED
    val accentColor = if (isMissedOrRejected) ErrorCoral else StatusOnlineGreen
    val directionIcon = when {
        log.outcome == LanProtocol.CALL_OUTCOME_MISSED && !log.isOutgoing -> Icons.Rounded.CallMissed
        log.isOutgoing -> Icons.Rounded.CallMade
        else -> Icons.Rounded.CallReceived
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
            .testTag("call_log_${log.callId}"),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PeerAvatar(
                name = log.peerName,
                avatarColor = peerAvatarColor,
                isOnline = false,
                size = 48.dp,
                showStatusDot = false
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = log.peerName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = directionIcon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = formatCallSummaryArabic(log.callType, log.outcome, log.durationSeconds, log.isOutgoing),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isMissedOrRejected) ErrorCoral else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatTimeShort(log.startedAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Icon(
                    imageVector = if (isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private fun formatCallSummaryArabic(
    callType: String,
    outcome: String,
    durationSeconds: Long,
    isOutgoing: Boolean
): String {
    val typeLabel = if (callType == LanProtocol.CALL_TYPE_VIDEO) "مكالمة فيديو" else "مكالمة صوتية"
    return when (outcome) {
        LanProtocol.CALL_OUTCOME_COMPLETED -> "$typeLabel • ${LanCallManager.formatCallDuration(durationSeconds)}"
        LanProtocol.CALL_OUTCOME_MISSED -> if (isOutgoing) "$typeLabel • لم يتم الرد" else "$typeLabel فائتة"
        LanProtocol.CALL_OUTCOME_REJECTED -> "$typeLabel • مرفوضة"
        LanProtocol.CALL_OUTCOME_BUSY -> "$typeLabel • مشغول"
        LanProtocol.CALL_OUTCOME_CANCELLED -> "$typeLabel • ملغاة"
        else -> typeLabel
    }
}
