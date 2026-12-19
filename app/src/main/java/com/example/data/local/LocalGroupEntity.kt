package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "local_groups")
data class LocalGroupEntity(
    @PrimaryKey
    val groupId: String,
    val name: String,
    val iconKey: String, // "GROUP", "WORK", "STUDY", "FAMILY", "GAME"
    val colorInt: Int,
    val createdById: String,
    val createdAt: Long
)

@Entity(
    tableName = "group_members",
    primaryKeys = ["groupId", "deviceId"]
)
data class GroupMemberEntity(
    val groupId: String,
    val deviceId: String,
    val displayName: String,
    val joinedAt: Long
)

typealias GroupEntity = LocalGroupEntity
