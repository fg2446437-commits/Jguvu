package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "local_statuses",
    indices = [Index(value = ["expiresAt"]), Index(value = ["authorId"])]
)
data class LocalStatusEntity(
    @PrimaryKey
    val statusId: String,
    val authorId: String,
    val authorName: String,
    val authorAvatarColor: Int,
    val type: String, // "TEXT", "IMAGE", "VIDEO", "VOICE", "COLLAGE"
    val textContent: String,
    val backgroundColor: Int,
    val imagePath: String? = null,
    val createdAt: Long,
    val expiresAt: Long,
    val isOutgoing: Boolean,
    val isViewed: Boolean = false,
    val audienceMode: String = "ALL_CONTACTS",
    val audiencePeerIdsJson: String = "[]",
    val questionPrompt: String? = null,
    val questionAnswersJson: String = "[]",
    val overlaysJson: String = "[]",
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val isMuted: Boolean = false,
    val musicLabel: String? = null,
    val audioDurationMs: Long = 0L,
    val viewsCount: Int = 0
)

typealias StatusEntity = LocalStatusEntity
