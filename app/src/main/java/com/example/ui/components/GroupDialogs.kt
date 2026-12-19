package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.GroupMemberEntity
import com.example.data.local.LocalGroupEntity
import com.example.data.local.PeerEntity
import com.example.ui.theme.AvatarPalette
import com.example.ui.theme.StatusOfflineSlate
import com.example.ui.theme.StatusOnlineGreen

private val GroupIconKeys = listOf("GROUP", "WORK", "STUDY", "FAMILY", "GAME", "TRAVEL")

@Composable
fun CreateGroupDialog(
    peers: List<PeerEntity>,
    onDismiss: () -> Unit,
    onCreate: (name: String, iconKey: String, colorInt: Int, selectedPeers: List<PeerEntity>) -> Unit
) {
    var groupName by remember { mutableStateOf("") }
    var selectedIconKey by remember { mutableStateOf("GROUP") }
    var selectedColor by remember { mutableIntStateOf(AvatarPalette.first()) }
    val selectedIds = remember { mutableStateListOf<String>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_group_action)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = groupName,
                    onValueChange = { groupName = it },
                    label = { Text("اسم المجموعة") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("new_group_name_input")
                )

                Text(
                    text = "أيقونة ولون المجموعة",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    GroupIconKeys.forEach { key ->
                        val active = key == selectedIconKey
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) Color(selectedColor)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .clickable { selectedIconKey = key },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = groupIconForKey(key),
                                contentDescription = key,
                                tint = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    AvatarPalette.take(6).forEach { colorInt ->
                        val active = colorInt == selectedColor
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(Color(colorInt))
                                .border(
                                    width = if (active) 2.5.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    shape = CircleShape
                                )
                                .clickable { selectedColor = colorInt },
                            contentAlignment = Alignment.Center
                        ) {
                            if (active) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "اختيار الأعضاء (${selectedIds.size})",
                    style = MaterialTheme.typography.labelLarge
                )

                if (peers.isEmpty()) {
                    Text(
                        text = "لا توجد أجهزة مكتشفة بعد — يمكنك إنشاء المجموعة وإضافة الأعضاء لاحقاً.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 190.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        items(peers, key = { it.deviceId }) { peer ->
                            val checked = peer.deviceId in selectedIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (checked) selectedIds.remove(peer.deviceId)
                                        else selectedIds.add(peer.deviceId)
                                    }
                                    .padding(vertical = 4.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isChecked ->
                                        if (isChecked) {
                                            if (!checked) selectedIds.add(peer.deviceId)
                                        } else {
                                            selectedIds.remove(peer.deviceId)
                                        }
                                    }
                                )
                                PeerAvatar(
                                    name = peer.deviceName,
                                    avatarColor = peer.avatarColor,
                                    isOnline = peer.isOnline,
                                    size = 34.dp
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = peer.deviceName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (peer.isOnline) stringResource(R.string.status_online)
                                        else stringResource(R.string.status_offline),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (peer.isOnline) StatusOnlineGreen else StatusOfflineSlate
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = peers.filter { it.deviceId in selectedIds }
                    onCreate(groupName, selectedIconKey, selectedColor, chosen)
                },
                enabled = groupName.isNotBlank(),
                modifier = Modifier.testTag("create_group_confirm_button")
            ) {
                Text("إنشاء")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
fun GroupInfoDialog(
    group: LocalGroupEntity,
    members: List<GroupMemberEntity>,
    allPeers: List<PeerEntity>,
    myDeviceId: String,
    onDismiss: () -> Unit,
    onRenameGroup: (String) -> Unit,
    onAddMembers: (List<PeerEntity>) -> Unit
) {
    var editingName by remember { mutableStateOf(false) }
    var draftName by remember(group.name) { mutableStateOf(group.name) }
    var showAddMembers by remember { mutableStateOf(false) }
    val addSelection = remember { mutableStateListOf<String>() }

    val peerById = allPeers.associateBy { it.deviceId }
    val memberIds = members.map { it.deviceId }.toSet()
    val availableToAdd = allPeers.filter { it.deviceId !in memberIds }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PeerAvatar(
                    name = group.name,
                    avatarColor = group.colorInt,
                    isOnline = true,
                    isGroup = true,
                    groupIconKey = group.iconKey,
                    size = 42.dp,
                    showStatusDot = false
                )
                if (editingName) {
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            onRenameGroup(draftName)
                            editingName = false
                        }
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = stringResource(R.string.save))
                    }
                } else {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = { editingName = true }) {
                        Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.edit_name))
                    }
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "الأعضاء (${members.size})",
                        style = MaterialTheme.typography.titleSmall
                    )
                    if (availableToAdd.isNotEmpty()) {
                        TextButton(onClick = { showAddMembers = !showAddMembers }) {
                            Icon(
                                imageVector = Icons.Rounded.PersonAdd,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (showAddMembers) "عرض الأعضاء" else "إضافة أعضاء")
                        }
                    }
                }

                HorizontalDivider()

                if (showAddMembers) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                    ) {
                        items(availableToAdd, key = { it.deviceId }) { peer ->
                            val checked = peer.deviceId in addSelection
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (checked) addSelection.remove(peer.deviceId)
                                        else addSelection.add(peer.deviceId)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { ok ->
                                        if (ok) addSelection.add(peer.deviceId)
                                        else addSelection.remove(peer.deviceId)
                                    }
                                )
                                Text(
                                    text = peer.deviceName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    if (addSelection.isNotEmpty()) {
                        Button(
                            onClick = {
                                val chosen = availableToAdd.filter { it.deviceId in addSelection }
                                onAddMembers(chosen)
                                addSelection.clear()
                                showAddMembers = false
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("إضافة المحددين (${addSelection.size})")
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(members, key = { it.deviceId }) { member ->
                            val peer = peerById[member.deviceId]
                            val isMe = member.deviceId == myDeviceId
                            val isOnline = isMe || (peer?.isOnline == true)
                            val name = if (isMe) "${member.displayName} (أنت)" else (peer?.deviceName ?: member.displayName)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    PeerAvatar(
                                        name = name,
                                        avatarColor = peer?.avatarColor ?: group.colorInt,
                                        isOnline = isOnline,
                                        size = 36.dp
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (isOnline) StatusOnlineGreen.copy(alpha = 0.14f)
                                    else StatusOfflineSlate.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        text = if (isOnline) stringResource(R.string.status_online)
                                        else stringResource(R.string.status_offline),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isOnline) StatusOnlineGreen else StatusOfflineSlate,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
