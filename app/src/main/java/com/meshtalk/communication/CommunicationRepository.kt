package com.meshtalk.communication

class CommunicationRepository(val transport: CommunicationTransport) {
    val connection = transport.connection
    val events = transport.events
    val participants = transport.participants
    val isHosting = transport.isHosting
    val groupKeyword = transport.groupKeyword

    fun startListening() = transport.startListening()
    suspend fun createGroup(keyword: String) = transport.createGroup(keyword)
    suspend fun joinGroup(keyword: String) = transport.joinGroup(keyword)
    suspend fun reconnect() = transport.reconnect()
    suspend fun sendMessage(id: String, text: String, timestamp: Long) =
        transport.sendMessage(id, text, timestamp)
    suspend fun sendImage(id: String, fileName: String, mimeType: String, bytes: ByteArray, timestamp: Long) =
        transport.sendImage(id, fileName, mimeType, bytes, timestamp)
    suspend fun acknowledge(id: String) = transport.acknowledge(id)
    suspend fun reportFailure(message: String) = transport.reportFailure(message)
    suspend fun disconnect() = transport.disconnect()
}
