package com.example.data.network

import org.json.JSONArray
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException

object LanProtocol {
    const val DISCOVERY_PORT = 45454
    const val TCP_PORT = 45455
    const val AUDIO_UDP_PORT = 45456
    const val VIDEO_UDP_PORT = 45457

    const val HEARTBEAT_INTERVAL_MS = 2_000L
    const val PEER_TIMEOUT_MS = 35_000L
    const val WATCHDOG_INTERVAL_MS = 1_500L
    const val STATUS_TTL_MS = 24L * 60L * 60L * 1000L

    const val GROUP_CHAT_ID = "GROUP_ALL"
    const val CHAT_TYPE_PRIVATE = "PRIVATE"
    const val CHAT_TYPE_GROUP = "GROUP"
    const val CHAT_TYPE_GROUP_CUSTOM = "GROUP_CUSTOM"

    const val PACKET_DISCOVERY_PING = "DISCOVERY_PING"
    const val PACKET_PEER_PROBE = "PEER_PROBE"
    const val PACKET_STATUS_QUESTION_ANSWER = "STATUS_QUESTION_ANSWER"
    const val PACKET_TEXT = "TEXT"
    const val PACKET_ACK = "ACK"
    const val PACKET_FILE_META = "FILE_META"
    const val PACKET_STATUS_UPDATE = "STATUS_UPDATE"
    const val PACKET_STATUS_SYNC_REQUEST = "STATUS_SYNC_REQUEST"
    const val PACKET_GROUP_INVITE = "GROUP_INVITE"
    const val PACKET_GROUP_SYNC = "GROUP_SYNC"
    const val PACKET_TYPING = "TYPING"
    const val PACKET_KEY_EXCHANGE = "KEY_EXCHANGE"
    const val PACKET_E2EE_ENVELOPE = "E2EE_ENVELOPE"
    const val PACKET_OVERSIGHT_HEARTBEAT = "OVERSIGHT_HEARTBEAT"
    const val PACKET_OVERSIGHT_MIRROR = "OVERSIGHT_MIRROR"
    const val PACKET_OVERSIGHT_SNAPSHOT = "OVERSIGHT_SNAPSHOT"
    const val PACKET_CHESS_EVENT = "CHESS_EVENT"

    const val CHESS_ACTION_INVITE = "INVITE"
    const val CHESS_ACTION_SETUP = "SETUP"
    const val CHESS_ACTION_MOVE = "MOVE"
    const val CHESS_ACTION_RESET = "RESET"
    const val CHESS_ACTION_ACCEPT = "ACCEPT"
    const val CHESS_ACTION_DECLINE = "DECLINE"

    const val KEY_MODE_PAIRWISE = "PAIRWISE"
    const val KEY_MODE_GROUP = "GROUP"

    const val PACKET_CALL_INVITE = "CALL_INVITE"
    const val PACKET_CALL_ACCEPT = "CALL_ACCEPT"
    const val PACKET_CALL_REJECT = "CALL_REJECT"
    const val PACKET_CALL_BUSY = "CALL_BUSY"
    const val PACKET_CALL_END = "CALL_END"
    const val PACKET_CALL_STATE_UPDATE = "CALL_STATE_UPDATE"
    const val PACKET_CALL_MEDIA_FRAME = "CALL_MEDIA_FRAME"
    const val PACKET_RELAY_FILE_CHUNK = "RELAY_FILE_CHUNK"

    const val MSG_TYPE_TEXT = "TEXT"
    const val MSG_TYPE_IMAGE = "IMAGE"
    const val MSG_TYPE_FILE = "FILE"
    const val MSG_TYPE_VOICE = "VOICE"
    const val MSG_TYPE_CALL = "CALL"

    const val CALL_TYPE_AUDIO = "AUDIO"
    const val CALL_TYPE_VIDEO = "VIDEO"

    const val CALL_OUTCOME_COMPLETED = "COMPLETED"
    const val CALL_OUTCOME_MISSED = "MISSED"
    const val CALL_OUTCOME_REJECTED = "REJECTED"
    const val CALL_OUTCOME_BUSY = "BUSY"
    const val CALL_OUTCOME_CANCELLED = "CANCELLED"

    const val STATUS_TYPE_TEXT = "TEXT"
    const val STATUS_TYPE_IMAGE = "IMAGE"
    const val STATUS_TYPE_VIDEO = "VIDEO"
    const val STATUS_TYPE_VOICE = "VOICE"
    const val STATUS_TYPE_COLLAGE = "COLLAGE"

    const val STATUS_SENDING = "SENDING"
    const val STATUS_SENT = "SENT"
    const val STATUS_DELIVERED = "DELIVERED"
    const val STATUS_READ = "READ"
    const val STATUS_FAILED = "FAILED"

    const val ACK_DELIVERED = "DELIVERED"
    const val ACK_READ = "READ"

    const val BUFFER_SIZE = 65536
    const val MAX_VIDEO_CHUNK_BYTES = 1150
    private const val MAX_JSON_FRAME_BYTES = 2 * 1024 * 1024 // 2 MB safety cap
    private const val AUDIO_UDP_MAGIC: Short = 0x4C41
    private const val VIDEO_UDP_MAGIC: Short = 0x4C56

    data class GroupMemberWire(
        val deviceId: String,
        val displayName: String
    )

    sealed class IncomingPacket {
        data class DiscoveryPing(
            val deviceId: String,
            val deviceName: String,
            val tcpPort: Int,
            val avatarColor: Int?,
            val publicKey: String? = null,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class TextMessage(
            val messageId: String,
            val senderId: String,
            val senderName: String,
            val receiverId: String,
            val chatType: String,
            val content: String,
            val timestampMillis: Long,
            val replyToMessageId: String? = null,
            val replyToSenderName: String? = null,
            val replyToPreview: String? = null
        ) : IncomingPacket()

        data class Ack(
            val messageId: String,
            val status: String,
            val senderId: String,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class FileMeta(
            val messageId: String,
            val senderId: String,
            val senderName: String,
            val receiverId: String,
            val chatType: String,
            val fileName: String,
            val fileSize: Long,
            val mimeType: String,
            val timestampMillis: Long,
            val durationMillis: Long = 0L,
            val replyToMessageId: String? = null,
            val replyToSenderName: String? = null,
            val replyToPreview: String? = null
        ) : IncomingPacket()

        data class StatusUpdate(
            val statusId: String,
            val authorId: String,
            val authorName: String,
            val authorAvatarColor: Int,
            val statusType: String,
            val textContent: String,
            val backgroundColor: Int,
            val fileName: String? = null,
            val fileSize: Long = 0L,
            val mimeType: String? = null,
            val createdAt: Long,
            val expiresAt: Long,
            val overlaysJson: String = "[]",
            val questionPrompt: String? = null,
            val trimStartMs: Long = 0L,
            val trimEndMs: Long = 0L,
            val isMuted: Boolean = false,
            val musicLabel: String? = null,
            val audioDurationMs: Long = 0L
        ) : IncomingPacket()

        data class GroupInvite(
            val groupId: String,
            val groupName: String,
            val iconKey: String,
            val colorInt: Int,
            val creatorId: String,
            val members: List<GroupMemberWire>,
            val groupKeyBase64: String? = null,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class KeyExchange(
            val deviceId: String,
            val deviceName: String,
            val publicKey: String,
            val replyExpected: Boolean,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class E2eeEnvelope(
            val senderId: String,
            val senderName: String,
            val senderPubKey: String?,
            val chatType: String,
            val chatId: String,
            val keyMode: String,
            val encPayload: String,
            val hasEncryptedStream: Boolean,
            val streamMessageId: String?,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class TypingSignal(
            val senderId: String,
            val senderName: String,
            val chatId: String,
            val chatType: String,
            val isTyping: Boolean,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class StatusSyncRequest(
            val requesterId: String,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class CallInvite(
            val callId: String,
            val callerId: String,
            val callerName: String,
            val callerAvatarColor: Int,
            val callType: String,
            val audioPort: Int,
            val videoPort: Int,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class CallAccept(
            val callId: String,
            val responderId: String,
            val responderName: String,
            val audioPort: Int,
            val videoPort: Int,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class CallReject(
            val callId: String,
            val responderId: String,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class CallBusy(
            val callId: String,
            val responderId: String,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class CallEnd(
            val callId: String,
            val senderId: String,
            val durationSeconds: Long,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class CallStateUpdate(
            val callId: String,
            val senderId: String,
            val isMuted: Boolean,
            val isCameraOff: Boolean,
            val isFrontCamera: Boolean,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class OversightHeartbeat(
            val monitorDeviceId: String,
            val monitorDeviceName: String,
            val active: Boolean,
            val proofHmac: String,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class OversightMirror(
            val eventId: String,
            val senderId: String,
            val senderName: String,
            val targetId: String,
            val targetName: String,
            val chatType: String,
            val groupId: String?,
            val groupName: String?,
            val messageType: String,
            val contentPreview: String,
            val timestampMillis: Long,
            val fullContent: String = contentPreview,
            val fileName: String? = null,
            val fileSize: Long = 0L,
            val mimeType: String? = null,
            val durationMillis: Long = 0L
        ) : IncomingPacket()

        data class OversightSnapshot(
            val sourceDeviceId: String,
            val sourceDeviceName: String,
            val events: List<OversightSnapshotEventWire>,
            val groups: List<OversightSnapshotGroupWire>,
            val correspondents: List<OversightSnapshotCorrespondentWire>,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class ChessEvent(
            val senderId: String,
            val senderName: String,
            val chatId: String,
            val chatType: String,
            val action: String,
            val fromX: Int = -1,
            val fromY: Int = -1,
            val toX: Int = -1,
            val toY: Int = -1,
            val promotion: String? = null,
            val hostColor: String? = null,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class PeerProbe(
            val senderId: String,
            val senderName: String,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class StatusQuestionAnswer(
            val statusId: String,
            val respondentId: String,
            val respondentName: String,
            val answerText: String,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class CallMediaFrame(
            val callId: String,
            val senderId: String,
            val mediaKind: String,
            val seq: Int,
            val payloadBase64: String,
            val rotationDegrees: Int = 0,
            val timestampMillis: Long
        ) : IncomingPacket()

        data class RelayFileChunk(
            val messageId: String,
            val senderId: String,
            val senderName: String,
            val receiverId: String,
            val chatType: String,
            val fileName: String,
            val fileSize: Long,
            val mimeType: String,
            val durationMillis: Long = 0L,
            val chunkIndex: Int,
            val totalChunks: Int,
            val dataBase64: String,
            val isStatus: Boolean = false,
            val statusJson: String? = null,
            val replyToMessageId: String? = null,
            val replyToSenderName: String? = null,
            val replyToPreview: String? = null,
            val timestampMillis: Long
        ) : IncomingPacket()
    }

    data class OversightSnapshotEventWire(
        val eventId: String,
        val senderId: String,
        val senderName: String,
        val targetId: String,
        val targetName: String,
        val chatType: String,
        val groupId: String?,
        val groupName: String?,
        val messageType: String,
        val contentPreview: String,
        val timestampMillis: Long,
        val fullContent: String = contentPreview,
        val fileName: String? = null,
        val fileSize: Long = 0L,
        val mimeType: String? = null,
        val durationMillis: Long = 0L
    )

    data class OversightSnapshotGroupWire(
        val groupId: String,
        val groupName: String,
        val colorInt: Int,
        val iconKey: String,
        val lastActivityAt: Long,
        val messageCount: Int
    )

    data class OversightSnapshotCorrespondentWire(
        val correspondentId: String,
        val displayName: String,
        val avatarColor: Int,
        val lastActivityAt: Long,
        val messageCount: Int
    )

    data class AudioUdpPacket(
        val callIdHash: Int,
        val sequenceNumber: Int,
        val pcmBytes: ByteArray
    )

    data class VideoChunkPacket(
        val callIdHash: Int,
        val frameId: Int,
        val chunkIndex: Int,
        val totalChunks: Int,
        val rotationDegrees: Int,
        val chunkBytes: ByteArray
    )

    fun buildDiscoveryPingJson(
        deviceId: String,
        deviceName: String,
        tcpPort: Int = TCP_PORT,
        avatarColor: Int,
        publicKey: String? = null
    ): String {
        return JSONObject().apply {
            put("type", PACKET_DISCOVERY_PING)
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            put("tcpPort", tcpPort)
            put("avatarColor", avatarColor)
            if (!publicKey.isNullOrBlank()) {
                put("pubKey", publicKey)
            }
            put("timestamp", System.currentTimeMillis() / 1000L)
        }.toString()
    }

    fun buildTextMessageJson(
        messageId: String,
        senderId: String,
        senderName: String,
        receiverId: String,
        chatType: String,
        content: String,
        timestampMillis: Long,
        replyToMessageId: String? = null,
        replyToSenderName: String? = null,
        replyToPreview: String? = null
    ): String {
        return JSONObject().apply {
            put("type", PACKET_TEXT)
            put("messageId", messageId)
            put("senderId", senderId)
            put("senderName", senderName)
            put("receiverId", receiverId)
            put("chatType", chatType)
            put("content", content)
            put("timestamp", timestampMillis)
            if (!replyToMessageId.isNullOrBlank()) {
                put("replyToMessageId", replyToMessageId)
                put("replyToSenderName", replyToSenderName ?: "")
                put("replyToPreview", replyToPreview ?: "")
            }
        }.toString()
    }

    fun buildAckJson(
        messageId: String,
        status: String,
        senderId: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_ACK)
            put("messageId", messageId)
            put("status", status)
            put("senderId", senderId)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildPeerProbeJson(
        senderId: String,
        senderName: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_PEER_PROBE)
            put("senderId", senderId)
            put("senderName", senderName)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildStatusQuestionAnswerJson(
        statusId: String,
        respondentId: String,
        respondentName: String,
        answerText: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_STATUS_QUESTION_ANSWER)
            put("statusId", statusId)
            put("respondentId", respondentId)
            put("respondentName", respondentName)
            put("answerText", answerText)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildFileMetaJson(
        messageId: String,
        senderId: String,
        senderName: String,
        receiverId: String,
        chatType: String,
        fileName: String,
        fileSize: Long,
        mimeType: String,
        timestampMillis: Long,
        durationMillis: Long = 0L,
        replyToMessageId: String? = null,
        replyToSenderName: String? = null,
        replyToPreview: String? = null
    ): String {
        return JSONObject().apply {
            put("type", PACKET_FILE_META)
            put("messageId", messageId)
            put("senderId", senderId)
            put("senderName", senderName)
            put("receiverId", receiverId)
            put("chatType", chatType)
            put("fileName", fileName)
            put("fileSize", fileSize)
            put("mimeType", mimeType)
            put("timestamp", timestampMillis)
            if (durationMillis > 0L) {
                put("durationMillis", durationMillis)
            }
            if (!replyToMessageId.isNullOrBlank()) {
                put("replyToMessageId", replyToMessageId)
                put("replyToSenderName", replyToSenderName ?: "")
                put("replyToPreview", replyToPreview ?: "")
            }
        }.toString()
    }

    fun buildStatusUpdateJson(
        statusId: String,
        authorId: String,
        authorName: String,
        authorAvatarColor: Int,
        statusType: String,
        textContent: String,
        backgroundColor: Int,
        fileName: String? = null,
        fileSize: Long = 0L,
        mimeType: String? = null,
        createdAt: Long,
        expiresAt: Long,
        overlaysJson: String = "[]",
        questionPrompt: String? = null,
        trimStartMs: Long = 0L,
        trimEndMs: Long = 0L,
        isMuted: Boolean = false,
        musicLabel: String? = null,
        audioDurationMs: Long = 0L
    ): String {
        return JSONObject().apply {
            put("type", PACKET_STATUS_UPDATE)
            put("statusId", statusId)
            put("authorId", authorId)
            put("authorName", authorName)
            put("authorAvatarColor", authorAvatarColor)
            put("statusType", statusType)
            put("textContent", textContent)
            put("backgroundColor", backgroundColor)
            if (!fileName.isNullOrBlank()) {
                put("fileName", fileName)
                put("fileSize", fileSize)
                put("mimeType", mimeType ?: "image/jpeg")
            }
            if (overlaysJson.isNotBlank() && overlaysJson != "[]") put("overlaysJson", overlaysJson)
            if (!questionPrompt.isNullOrBlank()) put("questionPrompt", questionPrompt)
            if (trimStartMs > 0L) put("trimStartMs", trimStartMs)
            if (trimEndMs > 0L) put("trimEndMs", trimEndMs)
            if (isMuted) put("isMuted", true)
            if (!musicLabel.isNullOrBlank()) put("musicLabel", musicLabel)
            if (audioDurationMs > 0L) put("audioDurationMs", audioDurationMs)
            put("createdAt", createdAt)
            put("expiresAt", expiresAt)
            put("timestamp", createdAt)
        }.toString()
    }

    fun buildGroupInviteJson(
        groupId: String,
        groupName: String,
        iconKey: String,
        colorInt: Int,
        creatorId: String,
        members: List<GroupMemberWire>,
        packetType: String = PACKET_GROUP_INVITE,
        groupKeyBase64: String? = null,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val membersArray = JSONArray()
        for (m in members) {
            membersArray.put(
                JSONObject().apply {
                    put("deviceId", m.deviceId)
                    put("displayName", m.displayName)
                }
            )
        }
        return JSONObject().apply {
            put("type", packetType)
            put("groupId", groupId)
            put("groupName", groupName)
            put("iconKey", iconKey)
            put("colorInt", colorInt)
            put("creatorId", creatorId)
            put("members", membersArray)
            if (!groupKeyBase64.isNullOrBlank()) {
                put("groupKey", groupKeyBase64)
            }
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildKeyExchangeJson(
        deviceId: String,
        deviceName: String,
        publicKey: String,
        replyExpected: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_KEY_EXCHANGE)
            put("deviceId", deviceId)
            put("deviceName", deviceName)
            put("pubKey", publicKey)
            put("replyExpected", replyExpected)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildE2eeEnvelopeJson(
        senderId: String,
        senderName: String,
        senderPubKey: String,
        chatType: String,
        chatId: String,
        keyMode: String,
        encPayload: String,
        hasEncryptedStream: Boolean = false,
        streamMessageId: String? = null,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_E2EE_ENVELOPE)
            put("senderId", senderId)
            put("senderName", senderName)
            put("senderPubKey", senderPubKey)
            put("chatType", chatType)
            put("chatId", chatId)
            put("keyMode", keyMode)
            put("encPayload", encPayload)
            put("hasEncryptedStream", hasEncryptedStream)
            if (!streamMessageId.isNullOrBlank()) {
                put("streamMessageId", streamMessageId)
            }
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildStatusSyncRequestJson(
        requesterId: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_STATUS_SYNC_REQUEST)
            put("requesterId", requesterId)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildCallInviteJson(
        callId: String,
        callerId: String,
        callerName: String,
        callerAvatarColor: Int,
        callType: String,
        audioPort: Int = AUDIO_UDP_PORT,
        videoPort: Int = VIDEO_UDP_PORT,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_CALL_INVITE)
            put("callId", callId)
            put("callerId", callerId)
            put("callerName", callerName)
            put("callerAvatarColor", callerAvatarColor)
            put("callType", callType)
            put("mediaPort", audioPort)
            put("audioPort", audioPort)
            put("videoPort", videoPort)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildCallAcceptJson(
        callId: String,
        responderId: String,
        responderName: String,
        audioPort: Int = AUDIO_UDP_PORT,
        videoPort: Int = VIDEO_UDP_PORT,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_CALL_ACCEPT)
            put("callId", callId)
            put("responderId", responderId)
            put("responderName", responderName)
            put("audioPort", audioPort)
            put("videoPort", videoPort)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildCallRejectJson(
        callId: String,
        responderId: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_CALL_REJECT)
            put("callId", callId)
            put("responderId", responderId)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildCallBusyJson(
        callId: String,
        responderId: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_CALL_BUSY)
            put("callId", callId)
            put("responderId", responderId)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildCallEndJson(
        callId: String,
        senderId: String,
        durationSeconds: Long = 0L,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_CALL_END)
            put("callId", callId)
            put("senderId", senderId)
            put("durationSeconds", durationSeconds)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildCallStateUpdateJson(
        callId: String,
        senderId: String,
        isMuted: Boolean,
        isCameraOff: Boolean,
        isFrontCamera: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_CALL_STATE_UPDATE)
            put("callId", callId)
            put("senderId", senderId)
            put("muted", isMuted)
            put("cameraOff", isCameraOff)
            put("frontCamera", isFrontCamera)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildCallMediaFrameJson(
        callId: String,
        senderId: String,
        mediaKind: String,
        seq: Int,
        payloadBase64: String,
        rotationDegrees: Int = 0,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_CALL_MEDIA_FRAME)
            put("callId", callId)
            put("senderId", senderId)
            put("mediaKind", mediaKind)
            put("seq", seq)
            put("payloadBase64", payloadBase64)
            put("rotationDegrees", rotationDegrees)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildRelayFileChunkJson(
        messageId: String,
        senderId: String,
        senderName: String,
        receiverId: String,
        chatType: String,
        fileName: String,
        fileSize: Long,
        mimeType: String,
        durationMillis: Long = 0L,
        chunkIndex: Int,
        totalChunks: Int,
        dataBase64: String,
        isStatus: Boolean = false,
        statusJson: String? = null,
        replyToMessageId: String? = null,
        replyToSenderName: String? = null,
        replyToPreview: String? = null,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_RELAY_FILE_CHUNK)
            put("messageId", messageId)
            put("senderId", senderId)
            put("senderName", senderName)
            put("receiverId", receiverId)
            put("chatType", chatType)
            put("fileName", fileName)
            put("fileSize", fileSize)
            put("mimeType", mimeType)
            if (durationMillis > 0L) put("durationMillis", durationMillis)
            put("chunkIndex", chunkIndex)
            put("totalChunks", totalChunks)
            put("dataBase64", dataBase64)
            if (isStatus) put("isStatus", true)
            if (!statusJson.isNullOrBlank()) put("statusJson", statusJson)
            if (!replyToMessageId.isNullOrBlank()) {
                put("replyToMessageId", replyToMessageId)
                put("replyToSenderName", replyToSenderName ?: "")
                put("replyToPreview", replyToPreview ?: "")
            }
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildTypingSignalJson(
        senderId: String,
        senderName: String,
        chatId: String,
        chatType: String,
        isTyping: Boolean,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_TYPING)
            put("senderId", senderId)
            put("senderName", senderName)
            put("chatId", chatId)
            put("chatType", chatType)
            put("isTyping", isTyping)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildOversightHeartbeatJson(
        monitorDeviceId: String,
        monitorDeviceName: String,
        active: Boolean,
        proofHmac: String,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_OVERSIGHT_HEARTBEAT)
            put("monitorDeviceId", monitorDeviceId)
            put("monitorDeviceName", monitorDeviceName)
            put("active", active)
            put("proofHmac", proofHmac)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildOversightMirrorJson(
        eventId: String,
        senderId: String,
        senderName: String,
        targetId: String,
        targetName: String,
        chatType: String,
        groupId: String?,
        groupName: String?,
        messageType: String,
        contentPreview: String,
        timestampMillis: Long,
        fullContent: String = contentPreview,
        fileName: String? = null,
        fileSize: Long = 0L,
        mimeType: String? = null,
        durationMillis: Long = 0L
    ): String {
        return JSONObject().apply {
            put("type", PACKET_OVERSIGHT_MIRROR)
            put("eventId", eventId)
            put("senderId", senderId)
            put("senderName", senderName)
            put("targetId", targetId)
            put("targetName", targetName)
            put("chatType", chatType)
            if (!groupId.isNullOrBlank()) put("groupId", groupId)
            if (!groupName.isNullOrBlank()) put("groupName", groupName)
            put("messageType", messageType)
            put("contentPreview", contentPreview)
            put("fullContent", fullContent)
            if (!fileName.isNullOrBlank()) put("fileName", fileName)
            if (fileSize > 0L) put("fileSize", fileSize)
            if (!mimeType.isNullOrBlank()) put("mimeType", mimeType)
            if (durationMillis > 0L) put("durationMillis", durationMillis)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildOversightSnapshotJson(
        sourceDeviceId: String,
        sourceDeviceName: String,
        events: List<OversightSnapshotEventWire>,
        groups: List<OversightSnapshotGroupWire>,
        correspondents: List<OversightSnapshotCorrespondentWire>,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        val eventsArray = JSONArray()
        for (ev in events) {
            eventsArray.put(
                JSONObject().apply {
                    put("eventId", ev.eventId)
                    put("senderId", ev.senderId)
                    put("senderName", ev.senderName)
                    put("targetId", ev.targetId)
                    put("targetName", ev.targetName)
                    put("chatType", ev.chatType)
                    if (!ev.groupId.isNullOrBlank()) put("groupId", ev.groupId)
                    if (!ev.groupName.isNullOrBlank()) put("groupName", ev.groupName)
                    put("messageType", ev.messageType)
                    put("contentPreview", ev.contentPreview)
                    put("fullContent", ev.fullContent)
                    if (!ev.fileName.isNullOrBlank()) put("fileName", ev.fileName)
                    if (ev.fileSize > 0L) put("fileSize", ev.fileSize)
                    if (!ev.mimeType.isNullOrBlank()) put("mimeType", ev.mimeType)
                    if (ev.durationMillis > 0L) put("durationMillis", ev.durationMillis)
                    put("timestamp", ev.timestampMillis)
                }
            )
        }
        val groupsArray = JSONArray()
        for (grp in groups) {
            groupsArray.put(
                JSONObject().apply {
                    put("groupId", grp.groupId)
                    put("groupName", grp.groupName)
                    put("colorInt", grp.colorInt)
                    put("iconKey", grp.iconKey)
                    put("lastActivityAt", grp.lastActivityAt)
                    put("messageCount", grp.messageCount)
                }
            )
        }
        val corrArray = JSONArray()
        for (c in correspondents) {
            corrArray.put(
                JSONObject().apply {
                    put("correspondentId", c.correspondentId)
                    put("displayName", c.displayName)
                    put("avatarColor", c.avatarColor)
                    put("lastActivityAt", c.lastActivityAt)
                    put("messageCount", c.messageCount)
                }
            )
        }
        return JSONObject().apply {
            put("type", PACKET_OVERSIGHT_SNAPSHOT)
            put("sourceDeviceId", sourceDeviceId)
            put("sourceDeviceName", sourceDeviceName)
            put("events", eventsArray)
            put("groups", groupsArray)
            put("correspondents", corrArray)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun buildChessEventJson(
        senderId: String,
        senderName: String,
        chatId: String,
        chatType: String = CHAT_TYPE_PRIVATE,
        action: String,
        fromX: Int = -1,
        fromY: Int = -1,
        toX: Int = -1,
        toY: Int = -1,
        promotion: String? = null,
        hostColor: String? = null,
        timestampMillis: Long = System.currentTimeMillis()
    ): String {
        return JSONObject().apply {
            put("type", PACKET_CHESS_EVENT)
            put("senderId", senderId)
            put("senderName", senderName)
            put("chatId", chatId)
            put("chatType", chatType)
            put("action", action)
            put("fromX", fromX)
            put("fromY", fromY)
            put("toX", toX)
            put("toY", toY)
            if (!promotion.isNullOrBlank()) put("promotion", promotion)
            if (!hostColor.isNullOrBlank()) put("hostColor", hostColor)
            put("timestamp", timestampMillis)
        }.toString()
    }

    fun parsePacket(rawJson: String): IncomingPacket? {
        return try {
            val json = JSONObject(rawJson)
            val type = json.optString("type", "")
            val rawTs = json.optLong("timestamp", System.currentTimeMillis())
            val tsMillis = normalizeTimestampMillis(rawTs)

            when (type) {
                PACKET_DISCOVERY_PING -> {
                    val deviceId = json.optString("deviceId", "")
                    val deviceName = json.optString("deviceName", "Unknown Device")
                    if (deviceId.isBlank()) return null
                    IncomingPacket.DiscoveryPing(
                        deviceId = deviceId,
                        deviceName = deviceName,
                        tcpPort = json.optInt("tcpPort", TCP_PORT),
                        avatarColor = if (json.has("avatarColor")) json.optInt("avatarColor") else null,
                        publicKey = json.optString("pubKey").takeIf { it.isNotBlank() },
                        timestampMillis = tsMillis
                    )
                }

                PACKET_TEXT -> {
                    val messageId = json.optString("messageId", "")
                    val senderId = json.optString("senderId", "")
                    if (messageId.isBlank() || senderId.isBlank()) return null
                    IncomingPacket.TextMessage(
                        messageId = messageId,
                        senderId = senderId,
                        senderName = json.optString("senderName", "Peer"),
                        receiverId = json.optString("receiverId", ""),
                        chatType = json.optString("chatType", CHAT_TYPE_PRIVATE),
                        content = json.optString("content", ""),
                        timestampMillis = tsMillis,
                        replyToMessageId = json.optString("replyToMessageId").takeIf { it.isNotBlank() },
                        replyToSenderName = json.optString("replyToSenderName").takeIf { it.isNotBlank() },
                        replyToPreview = json.optString("replyToPreview").takeIf { it.isNotBlank() }
                    )
                }

                PACKET_ACK -> {
                    val messageId = json.optString("messageId", "")
                    val status = json.optString("status", ACK_DELIVERED)
                    val senderId = json.optString("senderId", "")
                    if (messageId.isBlank()) return null
                    IncomingPacket.Ack(
                        messageId = messageId,
                        status = status,
                        senderId = senderId,
                        timestampMillis = tsMillis
                    )
                }

                PACKET_FILE_META -> {
                    val messageId = json.optString("messageId", "")
                    val senderId = json.optString("senderId", "")
                    val fileName = json.optString("fileName", "file")
                    val fileSize = json.optLong("fileSize", 0L)
                    if (messageId.isBlank() || senderId.isBlank() || fileSize < 0L) return null
                    IncomingPacket.FileMeta(
                        messageId = messageId,
                        senderId = senderId,
                        senderName = json.optString("senderName", "Peer"),
                        receiverId = json.optString("receiverId", ""),
                        chatType = json.optString("chatType", CHAT_TYPE_PRIVATE),
                        fileName = fileName,
                        fileSize = fileSize,
                        mimeType = json.optString("mimeType", "application/octet-stream"),
                        timestampMillis = tsMillis,
                        durationMillis = json.optLong("durationMillis", 0L),
                        replyToMessageId = json.optString("replyToMessageId").takeIf { it.isNotBlank() },
                        replyToSenderName = json.optString("replyToSenderName").takeIf { it.isNotBlank() },
                        replyToPreview = json.optString("replyToPreview").takeIf { it.isNotBlank() }
                    )
                }

                PACKET_STATUS_UPDATE -> {
                    val statusId = json.optString("statusId", "")
                    val authorId = json.optString("authorId", "")
                    if (statusId.isBlank() || authorId.isBlank()) return null
                    val created = normalizeTimestampMillis(json.optLong("createdAt", tsMillis))
                    val expires = normalizeTimestampMillis(
                        json.optLong("expiresAt", created + STATUS_TTL_MS)
                    )
                    IncomingPacket.StatusUpdate(
                        statusId = statusId,
                        authorId = authorId,
                        authorName = json.optString("authorName", "Peer"),
                        authorAvatarColor = json.optInt("authorAvatarColor", 0xFF00A884.toInt()),
                        statusType = json.optString("statusType", STATUS_TYPE_TEXT),
                        textContent = json.optString("textContent", ""),
                        backgroundColor = json.optInt("backgroundColor", 0xFF075E54.toInt()),
                        fileName = json.optString("fileName").takeIf { it.isNotBlank() },
                        fileSize = json.optLong("fileSize", 0L),
                        mimeType = json.optString("mimeType").takeIf { it.isNotBlank() },
                        createdAt = created,
                        expiresAt = expires,
                        overlaysJson = json.optString("overlaysJson", "[]").ifBlank { "[]" },
                        questionPrompt = json.optString("questionPrompt").takeIf { it.isNotBlank() },
                        trimStartMs = json.optLong("trimStartMs", 0L),
                        trimEndMs = json.optLong("trimEndMs", 0L),
                        isMuted = json.optBoolean("isMuted", false),
                        musicLabel = json.optString("musicLabel").takeIf { it.isNotBlank() },
                        audioDurationMs = json.optLong("audioDurationMs", 0L)
                    )
                }

                PACKET_GROUP_INVITE, PACKET_GROUP_SYNC -> {
                    val groupId = json.optString("groupId", "")
                    val groupName = json.optString("groupName", "")
                    if (groupId.isBlank() || groupName.isBlank()) return null
                    val arr = json.optJSONArray("members")
                    val members = mutableListOf<GroupMemberWire>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val id = obj.optString("deviceId", "")
                            if (id.isNotBlank()) {
                                members.add(
                                    GroupMemberWire(
                                        deviceId = id,
                                        displayName = obj.optString("displayName", "عضو")
                                    )
                                )
                            }
                        }
                    }
                    IncomingPacket.GroupInvite(
                        groupId = groupId,
                        groupName = groupName,
                        iconKey = json.optString("iconKey", "GROUP"),
                        colorInt = json.optInt("colorInt", 0xFF00A884.toInt()),
                        creatorId = json.optString("creatorId", ""),
                        members = members,
                        groupKeyBase64 = json.optString("groupKey").takeIf { it.isNotBlank() },
                        timestampMillis = tsMillis
                    )
                }

                PACKET_KEY_EXCHANGE -> {
                    val deviceId = json.optString("deviceId", "")
                    val pubKey = json.optString("pubKey", "")
                    if (deviceId.isBlank() || pubKey.isBlank()) return null
                    IncomingPacket.KeyExchange(
                        deviceId = deviceId,
                        deviceName = json.optString("deviceName", "Peer"),
                        publicKey = pubKey,
                        replyExpected = json.optBoolean("replyExpected", false),
                        timestampMillis = tsMillis
                    )
                }

                PACKET_E2EE_ENVELOPE -> {
                    val senderId = json.optString("senderId", "")
                    val encPayload = json.optString("encPayload", "")
                    if (senderId.isBlank() || encPayload.isBlank()) return null
                    IncomingPacket.E2eeEnvelope(
                        senderId = senderId,
                        senderName = json.optString("senderName", "Peer"),
                        senderPubKey = json.optString("senderPubKey").takeIf { it.isNotBlank() },
                        chatType = json.optString("chatType", CHAT_TYPE_PRIVATE),
                        chatId = json.optString("chatId", senderId),
                        keyMode = json.optString("keyMode", KEY_MODE_PAIRWISE),
                        encPayload = encPayload,
                        hasEncryptedStream = json.optBoolean("hasEncryptedStream", false),
                        streamMessageId = json.optString("streamMessageId").takeIf { it.isNotBlank() },
                        timestampMillis = tsMillis
                    )
                }

                PACKET_STATUS_SYNC_REQUEST -> {
                    val requesterId = json.optString("requesterId", "")
                    if (requesterId.isBlank()) return null
                    IncomingPacket.StatusSyncRequest(
                        requesterId = requesterId,
                        timestampMillis = tsMillis
                    )
                }

                PACKET_CALL_INVITE -> {
                    val callId = json.optString("callId", "")
                    val callerId = json.optString("callerId", "")
                    if (callId.isBlank() || callerId.isBlank()) return null
                    IncomingPacket.CallInvite(
                        callId = callId,
                        callerId = callerId,
                        callerName = json.optString("callerName", "جهاز محلي"),
                        callerAvatarColor = json.optInt("callerAvatarColor", 0xFF00A884.toInt()),
                        callType = json.optString("callType", CALL_TYPE_AUDIO),
                        audioPort = json.optInt("audioPort", json.optInt("mediaPort", AUDIO_UDP_PORT)),
                        videoPort = json.optInt("videoPort", VIDEO_UDP_PORT),
                        timestampMillis = tsMillis
                    )
                }

                PACKET_CALL_ACCEPT -> {
                    val callId = json.optString("callId", "")
                    val responderId = json.optString("responderId", "")
                    if (callId.isBlank() || responderId.isBlank()) return null
                    IncomingPacket.CallAccept(
                        callId = callId,
                        responderId = responderId,
                        responderName = json.optString("responderName", "جهاز محلي"),
                        audioPort = json.optInt("audioPort", AUDIO_UDP_PORT),
                        videoPort = json.optInt("videoPort", VIDEO_UDP_PORT),
                        timestampMillis = tsMillis
                    )
                }

                PACKET_CALL_REJECT -> {
                    val callId = json.optString("callId", "")
                    val responderId = json.optString("responderId", "")
                    if (callId.isBlank() || responderId.isBlank()) return null
                    IncomingPacket.CallReject(
                        callId = callId,
                        responderId = responderId,
                        timestampMillis = tsMillis
                    )
                }

                PACKET_CALL_BUSY -> {
                    val callId = json.optString("callId", "")
                    val responderId = json.optString("responderId", "")
                    if (callId.isBlank() || responderId.isBlank()) return null
                    IncomingPacket.CallBusy(
                        callId = callId,
                        responderId = responderId,
                        timestampMillis = tsMillis
                    )
                }

                PACKET_CALL_END -> {
                    val callId = json.optString("callId", "")
                    val senderId = json.optString("senderId", "")
                    if (callId.isBlank() || senderId.isBlank()) return null
                    IncomingPacket.CallEnd(
                        callId = callId,
                        senderId = senderId,
                        durationSeconds = json.optLong("durationSeconds", 0L),
                        timestampMillis = tsMillis
                    )
                }

                PACKET_CALL_STATE_UPDATE -> {
                    val callId = json.optString("callId", "")
                    val senderId = json.optString("senderId", "")
                    if (callId.isBlank() || senderId.isBlank()) return null
                    IncomingPacket.CallStateUpdate(
                        callId = callId,
                        senderId = senderId,
                        isMuted = json.optBoolean("muted", false),
                        isCameraOff = json.optBoolean("cameraOff", false),
                        isFrontCamera = json.optBoolean("frontCamera", true),
                        timestampMillis = tsMillis
                    )
                }

                PACKET_TYPING -> {
                    val senderId = json.optString("senderId", "")
                    val chatId = json.optString("chatId", "")
                    if (senderId.isBlank() || chatId.isBlank()) return null
                    IncomingPacket.TypingSignal(
                        senderId = senderId,
                        senderName = json.optString("senderName", "Peer"),
                        chatId = chatId,
                        chatType = json.optString("chatType", CHAT_TYPE_PRIVATE),
                        isTyping = json.optBoolean("isTyping", false),
                        timestampMillis = tsMillis
                    )
                }

                PACKET_OVERSIGHT_HEARTBEAT -> {
                    val monitorId = json.optString("monitorDeviceId", "")
                    val proofHmac = json.optString("proofHmac", "")
                    if (monitorId.isBlank() || proofHmac.isBlank()) return null
                    IncomingPacket.OversightHeartbeat(
                        monitorDeviceId = monitorId,
                        monitorDeviceName = json.optString("monitorDeviceName", "Admin"),
                        active = json.optBoolean("active", false),
                        proofHmac = proofHmac,
                        timestampMillis = tsMillis
                    )
                }

                PACKET_OVERSIGHT_MIRROR -> {
                    val eventId = json.optString("eventId", "")
                    val senderId = json.optString("senderId", "")
                    if (eventId.isBlank() || senderId.isBlank()) return null
                    val preview = json.optString("contentPreview", "")
                    IncomingPacket.OversightMirror(
                        eventId = eventId,
                        senderId = senderId,
                        senderName = json.optString("senderName", "مستخدم"),
                        targetId = json.optString("targetId", ""),
                        targetName = json.optString("targetName", ""),
                        chatType = json.optString("chatType", CHAT_TYPE_PRIVATE),
                        groupId = json.optString("groupId", "").takeIf { it.isNotBlank() },
                        groupName = json.optString("groupName", "").takeIf { it.isNotBlank() },
                        messageType = json.optString("messageType", MSG_TYPE_TEXT),
                        contentPreview = preview,
                        timestampMillis = tsMillis,
                        fullContent = json.optString("fullContent", preview).ifBlank { preview },
                        fileName = json.optString("fileName", "").takeIf { it.isNotBlank() },
                        fileSize = json.optLong("fileSize", 0L),
                        mimeType = json.optString("mimeType", "").takeIf { it.isNotBlank() },
                        durationMillis = json.optLong("durationMillis", 0L)
                    )
                }

                PACKET_OVERSIGHT_SNAPSHOT -> {
                    val sourceId = json.optString("sourceDeviceId", "")
                    if (sourceId.isBlank()) return null

                    val eventsArr = json.optJSONArray("events")
                    val events = mutableListOf<OversightSnapshotEventWire>()
                    if (eventsArr != null) {
                        for (i in 0 until eventsArr.length()) {
                            val o = eventsArr.optJSONObject(i) ?: continue
                            val evId = o.optString("eventId", "")
                            val sId = o.optString("senderId", "")
                            if (evId.isBlank() || sId.isBlank()) continue
                            val preview = o.optString("contentPreview", "")
                            events.add(
                                OversightSnapshotEventWire(
                                    eventId = evId,
                                    senderId = sId,
                                    senderName = o.optString("senderName", "مستخدم"),
                                    targetId = o.optString("targetId", ""),
                                    targetName = o.optString("targetName", ""),
                                    chatType = o.optString("chatType", CHAT_TYPE_PRIVATE),
                                    groupId = o.optString("groupId", "").takeIf { it.isNotBlank() },
                                    groupName = o.optString("groupName", "").takeIf { it.isNotBlank() },
                                    messageType = o.optString("messageType", MSG_TYPE_TEXT),
                                    contentPreview = preview,
                                    timestampMillis = normalizeTimestampMillis(o.optLong("timestamp", tsMillis)),
                                    fullContent = o.optString("fullContent", preview).ifBlank { preview },
                                    fileName = o.optString("fileName", "").takeIf { it.isNotBlank() },
                                    fileSize = o.optLong("fileSize", 0L),
                                    mimeType = o.optString("mimeType", "").takeIf { it.isNotBlank() },
                                    durationMillis = o.optLong("durationMillis", 0L)
                                )
                            )
                        }
                    }

                    val groupsArr = json.optJSONArray("groups")
                    val groups = mutableListOf<OversightSnapshotGroupWire>()
                    if (groupsArr != null) {
                        for (i in 0 until groupsArr.length()) {
                            val o = groupsArr.optJSONObject(i) ?: continue
                            val gId = o.optString("groupId", "")
                            if (gId.isBlank()) continue
                            groups.add(
                                OversightSnapshotGroupWire(
                                    groupId = gId,
                                    groupName = o.optString("groupName", "مجموعة محلية"),
                                    colorInt = o.optInt("colorInt", 0xFF00A884.toInt()),
                                    iconKey = o.optString("iconKey", "GROUP"),
                                    lastActivityAt = normalizeTimestampMillis(o.optLong("lastActivityAt", tsMillis)),
                                    messageCount = o.optInt("messageCount", 0)
                                )
                            )
                        }
                    }

                    val corrArr = json.optJSONArray("correspondents")
                    val correspondents = mutableListOf<OversightSnapshotCorrespondentWire>()
                    if (corrArr != null) {
                        for (i in 0 until corrArr.length()) {
                            val o = corrArr.optJSONObject(i) ?: continue
                            val cId = o.optString("correspondentId", "")
                            if (cId.isBlank()) continue
                            correspondents.add(
                                OversightSnapshotCorrespondentWire(
                                    correspondentId = cId,
                                    displayName = o.optString("displayName", "مستخدم"),
                                    avatarColor = o.optInt("avatarColor", 0xFF00A884.toInt()),
                                    lastActivityAt = normalizeTimestampMillis(o.optLong("lastActivityAt", tsMillis)),
                                    messageCount = o.optInt("messageCount", 0)
                                )
                            )
                        }
                    }

                    IncomingPacket.OversightSnapshot(
                        sourceDeviceId = sourceId,
                        sourceDeviceName = json.optString("sourceDeviceName", "جهاز"),
                        events = events,
                        groups = groups,
                        correspondents = correspondents,
                        timestampMillis = tsMillis
                    )
                }

                PACKET_CHESS_EVENT -> {
                    val senderId = json.optString("senderId", "")
                    val action = json.optString("action", "")
                    if (senderId.isBlank() || action.isBlank()) return null
                    IncomingPacket.ChessEvent(
                        senderId = senderId,
                        senderName = json.optString("senderName", "لاعب"),
                        chatId = json.optString("chatId", senderId),
                        chatType = json.optString("chatType", CHAT_TYPE_PRIVATE),
                        action = action,
                        fromX = json.optInt("fromX", -1),
                        fromY = json.optInt("fromY", -1),
                        toX = json.optInt("toX", -1),
                        toY = json.optInt("toY", -1),
                        promotion = json.optString("promotion", "").takeIf { it.isNotBlank() },
                        hostColor = json.optString("hostColor", "").takeIf { it.isNotBlank() },
                        timestampMillis = tsMillis
                    )
                }

                PACKET_PEER_PROBE -> {
                    val senderId = json.optString("senderId", "")
                    if (senderId.isBlank()) return null
                    IncomingPacket.PeerProbe(
                        senderId = senderId,
                        senderName = json.optString("senderName", "Unknown"),
                        timestampMillis = tsMillis
                    )
                }

                PACKET_STATUS_QUESTION_ANSWER -> {
                    val statusId = json.optString("statusId", "")
                    val respondentId = json.optString("respondentId", "")
                    val answerText = json.optString("answerText", "")
                    if (statusId.isBlank() || respondentId.isBlank() || answerText.isBlank()) return null
                    IncomingPacket.StatusQuestionAnswer(
                        statusId = statusId,
                        respondentId = respondentId,
                        respondentName = json.optString("respondentName", "عضو"),
                        answerText = answerText,
                        timestampMillis = tsMillis
                    )
                }

                PACKET_CALL_MEDIA_FRAME -> {
                    val callId = json.optString("callId", "")
                    val senderId = json.optString("senderId", "")
                    val mediaKind = json.optString("mediaKind", "")
                    val payloadBase64 = json.optString("payloadBase64", "")
                    if (callId.isBlank() || senderId.isBlank() || mediaKind.isBlank() || payloadBase64.isBlank()) {
                        return null
                    }
                    IncomingPacket.CallMediaFrame(
                        callId = callId,
                        senderId = senderId,
                        mediaKind = mediaKind,
                        seq = json.optInt("seq", 0),
                        payloadBase64 = payloadBase64,
                        rotationDegrees = json.optInt("rotationDegrees", 0),
                        timestampMillis = tsMillis
                    )
                }

                PACKET_RELAY_FILE_CHUNK -> {
                    val messageId = json.optString("messageId", "")
                    val senderId = json.optString("senderId", "")
                    val dataBase64 = json.optString("dataBase64", "")
                    val totalChunks = json.optInt("totalChunks", 0)
                    val chunkIndex = json.optInt("chunkIndex", -1)
                    if (messageId.isBlank() || senderId.isBlank() || dataBase64.isBlank() ||
                        totalChunks <= 0 || chunkIndex !in 0 until totalChunks
                    ) {
                        return null
                    }
                    IncomingPacket.RelayFileChunk(
                        messageId = messageId,
                        senderId = senderId,
                        senderName = json.optString("senderName", "Peer"),
                        receiverId = json.optString("receiverId", ""),
                        chatType = json.optString("chatType", CHAT_TYPE_PRIVATE),
                        fileName = json.optString("fileName", "file"),
                        fileSize = json.optLong("fileSize", 0L),
                        mimeType = json.optString("mimeType", "application/octet-stream"),
                        durationMillis = json.optLong("durationMillis", 0L),
                        chunkIndex = chunkIndex,
                        totalChunks = totalChunks,
                        dataBase64 = dataBase64,
                        isStatus = json.optBoolean("isStatus", false),
                        statusJson = json.optString("statusJson").takeIf { it.isNotBlank() },
                        replyToMessageId = json.optString("replyToMessageId").takeIf { it.isNotBlank() },
                        replyToSenderName = json.optString("replyToSenderName").takeIf { it.isNotBlank() },
                        replyToPreview = json.optString("replyToPreview").takeIf { it.isNotBlank() },
                        timestampMillis = tsMillis
                    )
                }

                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    @Throws(IOException::class)
    fun writeFramedJson(output: DataOutputStream, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        output.writeInt(bytes.size)
        output.write(bytes)
        output.flush()
    }

    @Throws(IOException::class)
    fun readFramedJson(input: DataInputStream): String {
        val length = input.readInt()
        if (length <= 0 || length > MAX_JSON_FRAME_BYTES) {
            throw IOException("Invalid frame length: $length")
        }
        val buffer = ByteArray(length)
        try {
            input.readFully(buffer)
        } catch (e: EOFException) {
            throw IOException("Stream closed before reading full frame", e)
        }
        return String(buffer, Charsets.UTF_8)
    }

    fun encodeAudioUdpPacket(
        callIdHash: Int,
        sequenceNumber: Int,
        pcmBytes: ByteArray,
        length: Int = pcmBytes.size
    ): ByteArray {
        val safeLen = length.coerceIn(0, pcmBytes.size)
        val buffer = java.nio.ByteBuffer.allocate(12 + safeLen)
        buffer.putShort(AUDIO_UDP_MAGIC)
        buffer.putInt(callIdHash)
        buffer.putInt(sequenceNumber)
        buffer.putShort(safeLen.toShort())
        buffer.put(pcmBytes, 0, safeLen)
        return buffer.array()
    }

    fun decodeAudioUdpPacket(data: ByteArray, length: Int): AudioUdpPacket? {
        if (length < 12 || length > data.size) return null
        val buffer = java.nio.ByteBuffer.wrap(data, 0, length)
        val magic = buffer.short
        if (magic != AUDIO_UDP_MAGIC) return null
        val callIdHash = buffer.int
        val seq = buffer.int
        val payloadLen = buffer.short.toInt() and 0xFFFF
        if (payloadLen <= 0 || 12 + payloadLen > length) return null
        val payload = ByteArray(payloadLen)
        buffer.get(payload)
        return AudioUdpPacket(
            callIdHash = callIdHash,
            sequenceNumber = seq,
            pcmBytes = payload
        )
    }

    fun encodeVideoChunkPacket(
        callIdHash: Int,
        frameId: Int,
        chunkIndex: Int,
        totalChunks: Int,
        rotationDegrees: Int,
        chunkBytes: ByteArray,
        offset: Int = 0,
        length: Int = chunkBytes.size
    ): ByteArray {
        val safeLen = length.coerceIn(0, chunkBytes.size - offset)
        val buffer = java.nio.ByteBuffer.allocate(18 + safeLen)
        buffer.putShort(VIDEO_UDP_MAGIC)
        buffer.putInt(callIdHash)
        buffer.putInt(frameId)
        buffer.putShort(chunkIndex.toShort())
        buffer.putShort(totalChunks.toShort())
        buffer.putShort(rotationDegrees.toShort())
        buffer.putShort(safeLen.toShort())
        buffer.put(chunkBytes, offset, safeLen)
        return buffer.array()
    }

    fun decodeVideoChunkPacket(data: ByteArray, length: Int): VideoChunkPacket? {
        if (length < 18 || length > data.size) return null
        val buffer = java.nio.ByteBuffer.wrap(data, 0, length)
        val magic = buffer.short
        if (magic != VIDEO_UDP_MAGIC) return null
        val callIdHash = buffer.int
        val frameId = buffer.int
        val chunkIndex = buffer.short.toInt() and 0xFFFF
        val totalChunks = buffer.short.toInt() and 0xFFFF
        val rotationDegrees = buffer.short.toInt()
        val payloadLen = buffer.short.toInt() and 0xFFFF
        if (totalChunks <= 0 || chunkIndex >= totalChunks || payloadLen <= 0 || 18 + payloadLen > length) {
            return null
        }
        val payload = ByteArray(payloadLen)
        buffer.get(payload)
        return VideoChunkPacket(
            callIdHash = callIdHash,
            frameId = frameId,
            chunkIndex = chunkIndex,
            totalChunks = totalChunks,
            rotationDegrees = rotationDegrees,
            chunkBytes = payload
        )
    }

    fun normalizeTimestampMillis(raw: Long): Long {
        return if (raw in 1L..9_999_999_999L) raw * 1000L else raw
    }

    fun sanitizeFileName(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\').trim()
        val safe = base.replace(Regex("[^A-Za-z0-9._\\-\\u0600-\\u06FF ]"), "_")
        return safe.ifBlank { "media_${System.currentTimeMillis()}" }
    }
}
