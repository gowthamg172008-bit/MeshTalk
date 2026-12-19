package com.meshtalk.communication

class CommunicationRepository(val transport: CommunicationTransport) {
    val connection = transport.connection
    val events = transport.events
    val localAddresses = transport.localAddresses
    val isHosting = transport.isHosting

    fun startListening() = transport.startListening()
    fun refreshLocalAddresses() = transport.refreshLocalAddresses()
    suspend fun connect(address: String) = transport.connect(address)
    suspend fun sendMessage(id: String, text: String, timestamp: Long) =
        transport.sendMessage(id, text, timestamp)
    suspend fun sendImage(id: String, fileName: String, mimeType: String, bytes: ByteArray, timestamp: Long) =
        transport.sendImage(id, fileName, mimeType, bytes, timestamp)
    suspend fun acknowledge(id: String) = transport.acknowledge(id)
    suspend fun reportFailure(message: String) = transport.reportFailure(message)
    suspend fun disconnect() = transport.disconnect()
}
