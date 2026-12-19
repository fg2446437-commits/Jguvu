package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class ChatUnreadCount(
    val chatId: String,
    val unreadCount: Int
)

@Dao
interface MessageDao {

    @Query("SELECT * FROM messages WHERE chatId = :chatId ORDER BY timestamp ASC")
    fun observeMessagesForChat(chatId: String): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT m.* FROM messages m
        INNER JOIN (
            SELECT chatId, MAX(timestamp) AS maxTs
            FROM messages
            GROUP BY chatId
        ) latest ON m.chatId = latest.chatId AND m.timestamp = latest.maxTs
        ORDER BY m.timestamp DESC
        """
    )
    fun observeLatestMessagePerChat(): Flow<List<MessageEntity>>

    @Query(
        """
        SELECT chatId, COUNT(*) AS unreadCount
        FROM messages
        WHERE isOutgoing = 0 AND isReadLocally = 0
        GROUP BY chatId
        """
    )
    fun observeUnreadCounts(): Flow<List<ChatUnreadCount>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMessage(message: MessageEntity): Long

    @Query("SELECT * FROM messages WHERE messageId = :messageId LIMIT 1")
    suspend fun getMessageById(messageId: String): MessageEntity?

    @Query("UPDATE messages SET status = :status WHERE messageId = :messageId")
    suspend fun updateMessageStatus(messageId: String, status: String)

    @Query(
        """
        SELECT messageId FROM messages
        WHERE chatId = :chatId AND isOutgoing = 0 AND isReadLocally = 0 AND chatType = 'PRIVATE'
        """
    )
    suspend fun getUnreadIncomingPrivateMessageIds(chatId: String): List<String>

    @Query("UPDATE messages SET isReadLocally = 1 WHERE chatId = :chatId AND isOutgoing = 0 AND isReadLocally = 0")
    suspend fun markChatReadLocally(chatId: String)

    @Query("DELETE FROM messages WHERE messageId = :messageId")
    suspend fun deleteMessageById(messageId: String)

    @Query("DELETE FROM messages WHERE chatId = :chatId")
    suspend fun deleteMessagesByChatId(chatId: String)

    @Query("UPDATE messages SET chatId = :newChatId WHERE chatId = :oldChatId")
    suspend fun migrateChatId(oldChatId: String, newChatId: String)

    @Query("UPDATE messages SET senderId = :newSenderId WHERE senderId = :oldSenderId")
    suspend fun migrateSenderId(oldSenderId: String, newSenderId: String)

    @Query("UPDATE messages SET receiverId = :newReceiverId WHERE receiverId = :oldReceiverId")
    suspend fun migrateReceiverId(oldReceiverId: String, newReceiverId: String)

    @Query("SELECT * FROM messages ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecentMessages(limit: Int = 200): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecentMessagesSnapshot(limit: Int = 45): List<MessageEntity>

    @Query(
        """
        SELECT * FROM messages
        WHERE isOutgoing = 1 AND (status = 'SENDING' OR status = 'FAILED')
        ORDER BY timestamp ASC
        LIMIT :limit
        """
    )
    suspend fun getPendingOutgoingMessages(limit: Int = 30): List<MessageEntity>
}
