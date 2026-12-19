package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface StatusDao {

    @Query("SELECT * FROM local_statuses WHERE expiresAt > :nowMillis ORDER BY createdAt DESC")
    fun observeActiveStatuses(nowMillis: Long): Flow<List<LocalStatusEntity>>

    @Query("SELECT * FROM local_statuses WHERE isOutgoing = 1 AND expiresAt > :nowMillis ORDER BY createdAt DESC")
    suspend fun getActiveOutgoingStatuses(nowMillis: Long): List<LocalStatusEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStatus(status: LocalStatusEntity)

    @Query("UPDATE local_statuses SET isViewed = 1 WHERE statusId = :statusId")
    suspend fun markStatusViewed(statusId: String)

    @Query("DELETE FROM local_statuses WHERE statusId = :statusId")
    suspend fun deleteStatusById(statusId: String)

    @Query("SELECT * FROM local_statuses WHERE statusId = :statusId")
    suspend fun getStatusById(statusId: String): LocalStatusEntity?

    @Query("UPDATE local_statuses SET viewsCount = viewsCount + 1 WHERE statusId = :statusId")
    suspend fun incrementViewsCount(statusId: String)

    @Query("UPDATE local_statuses SET questionAnswersJson = :answersJson WHERE statusId = :statusId")
    suspend fun updateQuestionAnswers(statusId: String, answersJson: String)

    @Query("DELETE FROM local_statuses WHERE expiresAt <= :nowMillis")
    suspend fun purgeExpiredStatuses(nowMillis: Long)
}
