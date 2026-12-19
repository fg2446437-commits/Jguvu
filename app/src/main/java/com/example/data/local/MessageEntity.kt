package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "messages",
    indices = [
        Index(value = ["chatId", "timestamp"]),
        Index(value = ["status"])
    ]
)
data class MessageEntity(
    @PrimaryKey
    val messageId: String,
    val chatId: String,
    val senderId: String,
    val senderName: String,
    val receiverId: String,
    val chatType: String, // "PRIVATE", "GROUP", or "GROUP_CUSTOM"
    val type: String,     // "TEXT", "IMAGE", "FILE"
    val content: String,
    val filePath: String? = null,
    val fileName: String? = null,
    val fileSize: Long? = null,
    val mimeType: String? = null,
    val timestamp: Long,
    val status: String,   // "SENDING", "SENT", "DELIVERED", "READ", "FAILED"
    val isOutgoing: Boolean,
    val isReadLocally: Boolean = true,
    val replyToMessageId: String? = null,
    val replyToSenderName: String? = null,
    val replyToPreview: String? = null
)
