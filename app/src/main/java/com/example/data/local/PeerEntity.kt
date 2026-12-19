package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "peers")
data class PeerEntity(
    @PrimaryKey
    val deviceId: String,
    val deviceName: String,
    val lastIp: String,
    val tcpPort: Int = 45455,
    val lastSeen: Long,
    val isOnline: Boolean,
    val avatarColor: Int
)
