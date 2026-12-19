package com.meshtalk.model

data class Message(
    val id: String,
    val peerId: String,
    val content: String,
    val timestamp: Long,
    val outgoing: Boolean,
    val status: DeliveryStatus,
    val imagePath: String? = null,
    val mimeType: String? = null,
    val fileName: String? = null
)

enum class DeliveryStatus {
    PENDING,
    SENT,
    RECEIVED,
    CONFIRMED,
    FAILED
}
