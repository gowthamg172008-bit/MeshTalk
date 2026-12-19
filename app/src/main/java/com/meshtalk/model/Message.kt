package com.meshtalk.model

data class Message(
    val id: String,
    val peerId: String,
    val content: String,
    val timestamp: Long,
    val outgoing: Boolean,
    val status: DeliveryStatus
)

enum class DeliveryStatus {
    PENDING,
    SENT,
    RECEIVED,
    CONFIRMED,
    FAILED
}
