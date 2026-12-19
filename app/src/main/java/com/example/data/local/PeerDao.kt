package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface PeerDao {

    @Query("SELECT * FROM peers ORDER BY isOnline DESC, lastSeen DESC")
    fun observeAllPeers(): Flow<List<PeerEntity>>

    @Query("SELECT * FROM peers WHERE isOnline = 1 ORDER BY deviceName ASC")
    suspend fun getOnlinePeers(): List<PeerEntity>

    @Query("SELECT * FROM peers ORDER BY isOnline DESC, lastSeen DESC")
    suspend fun getAllPeers(): List<PeerEntity>

    @Query("SELECT * FROM peers WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getPeerById(deviceId: String): PeerEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPeer(peer: PeerEntity)

    @Query("SELECT * FROM peers WHERE deviceName = :deviceName LIMIT 1")
    suspend fun getPeerByName(deviceName: String): PeerEntity?

    @Query("DELETE FROM peers WHERE deviceId = :deviceId")
    suspend fun deletePeerById(deviceId: String)

    @Query("UPDATE peers SET isOnline = 0 WHERE isOnline = 1 AND lastSeen < :cutoffTimestamp")
    suspend fun markStalePeersOffline(cutoffTimestamp: Long)

    @Query(
        """
        UPDATE peers
        SET deviceName = :deviceName,
            lastIp = :lastIp,
            tcpPort = :tcpPort,
            lastSeen = :lastSeen,
            isOnline = 1,
            avatarColor = :avatarColor
        WHERE deviceId = :deviceId
        """
    )
    suspend fun refreshPeerHeartbeat(
        deviceId: String,
        deviceName: String,
        lastIp: String,
        tcpPort: Int,
        lastSeen: Long,
        avatarColor: Int
    ): Int
}
