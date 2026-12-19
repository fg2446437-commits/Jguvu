package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "call_logs",
    indices = [
        Index(value = ["peerId", "startedAt"]),
        Index(value = ["startedAt"])
    ]
)
data class CallLogEntity(
    @PrimaryKey
    val callId: String,
    val peerId: String,
    val peerName: String,
    val callType: String,   // "AUDIO" or "VIDEO"
    val outcome: String,    // "COMPLETED", "MISSED", "REJECTED", "BUSY", "CANCELLED"
    val isOutgoing: Boolean,
    val durationSeconds: Long,
    val startedAt: Long,
    val endedAt: Long
)
