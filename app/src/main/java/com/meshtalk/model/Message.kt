package com.meshtalk.model

data class Message(
    val id: String,
    val peerId: String,
    val content: String,
    val timestamp: Long,
    val outgoing: Boolean,
    val status: DeliveryStatus,
    val senderName: String = "",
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

object MessageLimits {
    const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
    const val MAX_IMAGE_DIMENSION = 1280
}
