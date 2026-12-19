package com.meshtalk.bluetooth

class BluetoothRepository(val transport: CommunicationTransport) {
    val connection = transport.connection
    val events = transport.events
    val nearbyDevices = transport.nearbyDevices

    fun startListening() = transport.startListening()
    fun startDiscovery() = transport.startDiscovery()
    fun stopDiscovery() = transport.stopDiscovery()
    fun hasBluetoothHardware() = transport.hasBluetoothHardware()
    fun isBluetoothEnabled() = transport.isBluetoothEnabled()
    suspend fun connect(deviceId: String) = transport.connect(deviceId)
    suspend fun sendMessage(id: String, text: String, timestamp: Long) =
        transport.sendMessage(id, text, timestamp)
    suspend fun sendImage(id: String, fileName: String, mimeType: String, bytes: ByteArray, timestamp: Long) =
        transport.sendImage(id, fileName, mimeType, bytes, timestamp)
    suspend fun acknowledge(id: String) = transport.acknowledge(id)
    suspend fun reportFailure(message: String) = transport.reportFailure(message)
    suspend fun disconnect() = transport.disconnect()
}
