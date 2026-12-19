package com.example.data.security

import com.example.data.local.IdentityPreferences
import com.example.data.network.LanProtocol

sealed class OversightConversationThread {
    abstract val threadKey: String
    abstract val title: String
    abstract val eventsAscending: List<LiveOversightEvent>
    abstract val lastEvent: LiveOversightEvent?
    abstract val lastActivityAt: Long
    abstract val messageCount: Int

    data class PrivatePair(
        val pairKey: String,
        val rightParticipantId: String,
        val rightParticipantName: String,
        val rightAvatarColor: Int,
        val leftParticipantId: String,
        val leftParticipantName: String,
        val leftAvatarColor: Int,
        override val eventsAscending: List<LiveOversightEvent>,
        override val lastActivityAt: Long,
        override val messageCount: Int
    ) : OversightConversationThread() {
        override val threadKey: String = pairKey
        override val title: String = "$rightParticipantName ↔ $leftParticipantName"
        override val lastEvent: LiveOversightEvent? = eventsAscending.lastOrNull()

        fun isRightSideSender(event: LiveOversightEvent): Boolean {
            val senderId = event.senderId.trim()
            if (senderId.isNotEmpty() && senderId == rightParticipantId) return true
            if (senderId.isNotEmpty() && senderId == leftParticipantId) return false
            val senderNorm = event.senderName.trim().lowercase()
            return senderNorm.isNotEmpty() && senderNorm == rightParticipantName.trim().lowercase()
        }
    }

    data class GroupThread(
        val groupId: String,
        val groupName: String,
        val colorInt: Int,
        val iconKey: String,
        override val eventsAscending: List<LiveOversightEvent>,
        override val lastActivityAt: Long,
        override val messageCount: Int
    ) : OversightConversationThread() {
        override val threadKey: String = "group:$groupId"
        override val title: String = groupName
        override val lastEvent: LiveOversightEvent? = eventsAscending.lastOrNull()
    }
}

object OversightThreadAggregator {

    fun aggregate(
        events: List<LiveOversightEvent>,
        groups: List<LiveOversightGroupInfo>,
        correspondents: List<LiveOversightCorrespondentInfo>,
        myDeviceId: String = "",
        myDeviceName: String = ""
    ): List<OversightConversationThread> {
        val corrNameById = LinkedHashMap<String, String>()
        val corrColorById = LinkedHashMap<String, Int>()
        correspondents.forEach { corr ->
            if (corr.correspondentId.isNotBlank() && corr.displayName.isNotBlank()) {
                corrNameById[corr.correspondentId] = corr.displayName
                corrColorById[corr.correspondentId] = corr.avatarColor
            }
        }
        if (myDeviceId.isNotBlank() && myDeviceName.isNotBlank()) {
            corrNameById[myDeviceId] = myDeviceName
            corrColorById[myDeviceId] = IdentityPreferences.colorForDeviceName(myDeviceName)
        }

        val knownGroupById = groups.associateBy { it.groupId }
        val groupBuckets = LinkedHashMap<String, MutableList<LiveOversightEvent>>()
        groups.forEach { grp ->
            groupBuckets.getOrPut(grp.groupId) { mutableListOf() }
        }

        val privateBuckets = LinkedHashMap<String, MutableList<LiveOversightEvent>>()

        for (ev in events) {
            val isGroupEvent = !ev.groupId.isNullOrBlank() ||
                ev.chatType == LanProtocol.CHAT_TYPE_GROUP_CUSTOM ||
                ev.chatType == LanProtocol.CHAT_TYPE_GROUP
            if (isGroupEvent) {
                val grpId = ev.groupId?.takeIf { it.isNotBlank() } ?: LanProtocol.GROUP_CHAT_ID
                groupBuckets.getOrPut(grpId) { mutableListOf() }.add(ev)
            } else {
                val pA = normalizeParticipantKey(ev.senderId, ev.senderName)
                val pB = normalizeParticipantKey(ev.targetId, ev.targetName)
                val (firstKey, secondKey) = if (pA <= pB) pA to pB else pB to pA
                val pairKey = "pair:$firstKey|$secondKey"
                privateBuckets.getOrPut(pairKey) { mutableListOf() }.add(ev)

                if (ev.senderId.isNotBlank() && ev.senderName.isNotBlank()) {
                    corrNameById[ev.senderId] = ev.senderName
                }
                if (ev.targetId.isNotBlank() && ev.targetName.isNotBlank()) {
                    corrNameById[ev.targetId] = ev.targetName
                }
            }
        }

        val result = mutableListOf<OversightConversationThread>()

        for ((grpId, bucket) in groupBuckets) {
            val info = knownGroupById[grpId]
            val asc = bucket.sortedWith(compareBy<LiveOversightEvent> { it.timestamp }.thenBy { it.eventId })
            val latestEvent = asc.lastOrNull()
            val resolvedName = info?.groupName?.takeIf { it.isNotBlank() }
                ?: latestEvent?.groupName?.takeIf { it.isNotBlank() }
                ?: if (grpId == LanProtocol.GROUP_CHAT_ID) "المحادثة الجماعية العامة" else "مجموعة محلية"
            val lastTs = maxOf(info?.lastActivityAt ?: 0L, latestEvent?.timestamp ?: 0L)
            result.add(
                OversightConversationThread.GroupThread(
                    groupId = grpId,
                    groupName = resolvedName,
                    colorInt = info?.colorInt ?: 0xFF00A884.toInt(),
                    iconKey = info?.iconKey ?: "GROUP",
                    eventsAscending = asc,
                    lastActivityAt = lastTs,
                    messageCount = maxOf(asc.size, info?.liveMessageCount ?: 0)
                )
            )
        }

        for ((pairKey, bucket) in privateBuckets) {
            val asc = bucket.sortedWith(compareBy<LiveOversightEvent> { it.timestamp }.thenBy { it.eventId })
            if (asc.isEmpty()) continue

            val participants = LinkedHashMap<String, String>()
            for (ev in asc) {
                val sKey = normalizeParticipantKey(ev.senderId, ev.senderName)
                val tKey = normalizeParticipantKey(ev.targetId, ev.targetName)
                val sName = ev.senderName.ifBlank { corrNameById[ev.senderId] ?: "طرف ١" }
                val tName = ev.targetName.ifBlank { corrNameById[ev.targetId] ?: "طرف ٢" }
                participants[sKey] = sName
                participants[tKey] = tName
            }

            val keys = participants.keys.toList().sorted()
            val rightId: String
            val leftId: String
            if (keys.size >= 2) {
                if (myDeviceId.isNotBlank() && myDeviceId in keys) {
                    rightId = myDeviceId
                    leftId = keys.first { it != myDeviceId }
                } else {
                    rightId = keys[0]
                    leftId = keys[1]
                }
            } else {
                val sole = keys.firstOrNull() ?: "unknown"
                rightId = sole
                leftId = sole
            }

            val rightName = (participants[rightId] ?: corrNameById[rightId] ?: "الطرف الأول").ifBlank { "الطرف الأول" }
            val leftName = (participants[leftId] ?: corrNameById[leftId] ?: "الطرف الثاني").ifBlank { "الطرف الثاني" }
            val rightColor = corrColorById[rightId] ?: IdentityPreferences.colorForDeviceName(rightName)
            val leftColor = corrColorById[leftId] ?: IdentityPreferences.colorForDeviceName(leftName)
            val lastTs = asc.maxOf { it.timestamp }

            result.add(
                OversightConversationThread.PrivatePair(
                    pairKey = pairKey,
                    rightParticipantId = rightId,
                    rightParticipantName = rightName,
                    rightAvatarColor = rightColor,
                    leftParticipantId = leftId,
                    leftParticipantName = leftName,
                    leftAvatarColor = leftColor,
                    eventsAscending = asc,
                    lastActivityAt = lastTs,
                    messageCount = asc.size
                )
            )
        }

        return result.sortedByDescending { it.lastActivityAt }
    }

    private fun normalizeParticipantKey(id: String, name: String): String {
        val cleanId = id.trim()
        if (cleanId.isNotEmpty()) return cleanId
        val cleanName = name.trim().lowercase()
        return if (cleanName.isNotEmpty()) "name:$cleanName" else "unknown"
    }
}
