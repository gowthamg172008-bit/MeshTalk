package com.meshtalk.bluetooth

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class NearbyDevice(val id: String, val name: String)

data class TransportConnection(val deviceId: String, val deviceName: String)

sealed interface TransportEvent {
    data class MessageReceived(val id: String, val text: String, val timestamp: Long) : TransportEvent
    data class ImageReceived(
        val id: String,
        val fileName: String,
        val mimeType: String,
        val bytes: ByteArray,
        val timestamp: Long
    ) : TransportEvent
    data class MessageAcknowledged(val id: String) : TransportEvent
    data class Disconnected(val reason: String?) : TransportEvent
    data class Failure(val message: String) : TransportEvent
}

interface CommunicationTransport {
    val connection: StateFlow<TransportConnection?>
    val events: Flow<TransportEvent>
    val nearbyDevices: StateFlow<List<NearbyDevice>>

    fun hasBluetoothHardware(): Boolean
    fun isBluetoothEnabled(): Boolean
    fun startListening()
    fun startDiscovery()
    fun stopDiscovery()
    suspend fun connect(deviceId: String)
    suspend fun sendMessage(id: String, text: String, timestamp: Long)
    suspend fun sendImage(id: String, fileName: String, mimeType: String, bytes: ByteArray, timestamp: Long)
    suspend fun acknowledge(id: String)
    suspend fun reportFailure(message: String)
    suspend fun disconnect()
}
