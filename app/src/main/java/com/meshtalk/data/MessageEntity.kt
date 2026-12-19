package com.meshtalk.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.ColumnInfo
import com.meshtalk.model.DeliveryStatus
import com.meshtalk.model.Message

@Entity(
    tableName = "messages",
    indices = [Index(value = ["peerId", "timestamp"])]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val peerId: String,
    val content: String,
    val timestamp: Long,
    val outgoing: Boolean,
    val status: String,
    @ColumnInfo(defaultValue = "''") val senderName: String = "",
    val imagePath: String? = null,
    val mimeType: String? = null,
    val fileName: String? = null
) {
    fun toMessage() = Message(
        id = id,
        peerId = peerId,
        content = content,
        timestamp = timestamp,
        outgoing = outgoing,
        status = DeliveryStatus.valueOf(status),
        senderName = senderName,
        imagePath = imagePath,
        mimeType = mimeType,
        fileName = fileName
    )
}
