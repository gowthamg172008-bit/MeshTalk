package com.meshtalk.communication

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class TransportConnection(val deviceId: String, val deviceName: String)

data class ConnectedPeer(val id: String, val name: String)

sealed interface TransportEvent {
    data class MessageReceived(
        val id: String,
        val text: String,
        val timestamp: Long,
        val senderId: String,
        val senderName: String,
        val conversationId: String
    ) : TransportEvent
    data class ImageReceived(
        val id: String,
        val fileName: String,
        val mimeType: String,
        val bytes: ByteArray,
        val timestamp: Long,
        val senderId: String,
        val senderName: String,
        val conversationId: String
    ) : TransportEvent
    data class MessageAcknowledged(val id: String) : TransportEvent
    data class Disconnected(val reason: String?) : TransportEvent
    data class Failure(val message: String) : TransportEvent
}

interface CommunicationTransport {
    val connection: StateFlow<TransportConnection?>
    val events: Flow<TransportEvent>
    val participants: StateFlow<List<ConnectedPeer>>
    val isHosting: StateFlow<Boolean>
    val groupKeyword: StateFlow<String?>

    fun startListening()
    suspend fun createGroup(keyword: String)
    suspend fun joinGroup(keyword: String)
    suspend fun reconnect()
    suspend fun sendMessage(id: String, text: String, timestamp: Long)
    suspend fun sendImage(id: String, fileName: String, mimeType: String, bytes: ByteArray, timestamp: Long)
    suspend fun acknowledge(id: String)
    suspend fun reportFailure(message: String)
    suspend fun disconnect()

    companion object {
        const val GROUP_CHAT_ID = "hotspot-group"
    }
}
