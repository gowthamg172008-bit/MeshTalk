package com.meshtalk.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.meshtalk.communication.CommunicationRepository
import com.meshtalk.communication.TransportEvent
import com.meshtalk.data.MessageDao
import com.meshtalk.data.MessageEntity
import com.meshtalk.data.ImageStorage
import com.meshtalk.model.DeliveryStatus
import com.meshtalk.model.Message
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.UUID

class ChatViewModel(
    private val peerId: String,
    private val dao: MessageDao,
    private val communication: CommunicationRepository,
    private val imageStorage: ImageStorage
) : ViewModel() {
    val messages = dao.observeForPeer(peerId).map { rows -> rows.map(MessageEntity::toMessage) }
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    val connection = communication.connection

    init {
        viewModelScope.launch {
            communication.events.collect { event ->
                if (event is TransportEvent.Failure) _error.value = event.message
            }
        }
    }

    fun send(text: String) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return
        viewModelScope.launch {
            val id = UUID.randomUUID().toString()
            val timestamp = System.currentTimeMillis()
            dao.insert(
                MessageEntity(
                    id = id,
                    peerId = peerId,
                    content = cleanText,
                    timestamp = timestamp,
                    outgoing = true,
                    status = DeliveryStatus.PENDING.name
                )
            )
            try {
                communication.sendMessage(id, cleanText, timestamp)
                dao.markSent(id, DeliveryStatus.SENT.name)
            } catch (error: Exception) {
                dao.updateOutgoingStatus(id, DeliveryStatus.FAILED.name)
                _error.value = error.message ?: "Message could not be sent."
            }
        }
    }

    fun sendImage(uri: Uri) {
        viewModelScope.launch {
            val id = UUID.randomUUID().toString()
            val timestamp = System.currentTimeMillis()
            try {
                val image = imageStorage.importImage(uri)
                dao.insert(
                    MessageEntity(
                        id = id,
                        peerId = peerId,
                        content = "",
                        timestamp = timestamp,
                        outgoing = true,
                        status = DeliveryStatus.PENDING.name,
                        imagePath = image.path,
                        mimeType = image.mimeType,
                        fileName = image.fileName
                    )
                )
                communication.sendImage(id, image.fileName, image.mimeType, image.bytes, timestamp)
                dao.markSent(id, DeliveryStatus.SENT.name)
            } catch (error: Exception) {
                dao.updateOutgoingStatus(id, DeliveryStatus.FAILED.name)
                _error.value = error.message ?: "Image could not be sent."
            }
        }
    }

    fun dismissError() {
        _error.value = null
    }

    fun reportError(message: String) {
        _error.value = message
    }

    fun reconnect() {
        viewModelScope.launch {
            try {
                communication.startListening()
                communication.connect(peerId)
                _error.value = null
            } catch (error: Exception) {
                _error.value = error.message ?: "Could not reconnect to device."
            }
        }
    }
}
