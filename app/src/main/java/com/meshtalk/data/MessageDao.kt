package com.meshtalk.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MessageDao {
    @Query("SELECT * FROM messages WHERE peerId = :peerId ORDER BY timestamp ASC")
    fun observeForPeer(peerId: String): Flow<List<MessageEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(message: MessageEntity): Long

    @Query("UPDATE messages SET status = :status WHERE id = :id AND outgoing = 1 AND status = 'PENDING'")
    suspend fun markSent(id: String, status: String)

    @Query("UPDATE messages SET status = :status WHERE id = :id AND outgoing = 1 AND status IN ('PENDING', 'SENT')")
    suspend fun updateOutgoingStatus(id: String, status: String)

    @Query("SELECT * FROM messages WHERE id = :id LIMIT 1")
    suspend fun findById(id: String): MessageEntity?
}
