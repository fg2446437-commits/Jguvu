package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface GroupDao {

    @Query("SELECT * FROM local_groups ORDER BY createdAt DESC")
    fun observeAllGroups(): Flow<List<LocalGroupEntity>>

    @Query("SELECT * FROM local_groups ORDER BY createdAt DESC")
    suspend fun getAllGroups(): List<LocalGroupEntity>

    @Query("SELECT * FROM local_groups WHERE groupId = :groupId LIMIT 1")
    fun observeGroupById(groupId: String): Flow<LocalGroupEntity?>

    @Query("SELECT * FROM local_groups WHERE groupId = :groupId LIMIT 1")
    suspend fun getGroupById(groupId: String): LocalGroupEntity?

    @Query("SELECT * FROM group_members WHERE groupId = :groupId ORDER BY joinedAt ASC")
    fun observeMembersForGroup(groupId: String): Flow<List<GroupMemberEntity>>

    @Query("SELECT * FROM group_members WHERE groupId = :groupId")
    suspend fun getMembersForGroup(groupId: String): List<GroupMemberEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGroup(group: LocalGroupEntity)

    @Query("UPDATE local_groups SET name = :name WHERE groupId = :groupId")
    suspend fun updateGroupName(groupId: String, name: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMembers(members: List<GroupMemberEntity>)

    @Query("DELETE FROM group_members WHERE groupId = :groupId")
    suspend fun deleteMembersForGroup(groupId: String)

    @Query("DELETE FROM local_groups WHERE groupId = :groupId")
    suspend fun deleteGroup(groupId: String)

    @Query("UPDATE group_members SET deviceId = :newPeerId WHERE deviceId = :oldPeerId")
    suspend fun migrateGroupMemberPeerId(oldPeerId: String, newPeerId: String)

    @androidx.room.Transaction
    suspend fun replaceGroupMembers(groupId: String, members: List<GroupMemberEntity>) {
        deleteMembersForGroup(groupId)
        if (members.isNotEmpty()) {
            upsertMembers(members)
        }
    }
}
