package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CallLogDao {

    @Query("SELECT * FROM call_logs ORDER BY startedAt DESC")
    fun observeAllCallLogs(): Flow<List<CallLogEntity>>

    @Query("SELECT * FROM call_logs WHERE peerId = :peerId ORDER BY startedAt DESC")
    fun observeCallLogsForPeer(peerId: String): Flow<List<CallLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallLog(callLog: CallLogEntity)

    @Query("DELETE FROM call_logs WHERE callId = :callId")
    suspend fun deleteCallLog(callId: String)

    @Query("UPDATE call_logs SET peerId = :newPeerId WHERE peerId = :oldPeerId")
    suspend fun migratePeerId(oldPeerId: String, newPeerId: String)

    @Query("DELETE FROM call_logs WHERE peerId = :peerId")
    suspend fun deleteCallLogsForPeer(peerId: String)

    @Query("DELETE FROM call_logs")
    suspend fun clearAllCallLogs()
}
