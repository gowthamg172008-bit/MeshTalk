package com.meshtalk

import android.app.Application
import androidx.room.Room
import com.meshtalk.communication.CommunicationRepository
import com.meshtalk.communication.TransportEvent
import com.meshtalk.communication.WifiHotspotTransport
import com.meshtalk.data.AppDatabase
import com.meshtalk.data.ImageStorage
import com.meshtalk.data.MessageEntity
import com.meshtalk.model.DeliveryStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MeshTalkApplication : Application() {
    lateinit var database: AppDatabase
        private set
    lateinit var communicationRepository: CommunicationRepository
        private set
    lateinit var imageStorage: ImageStorage
        private set

    override fun onCreate() {
        super.onCreate()
        database = Room.databaseBuilder(this, AppDatabase::class.java, "meshtalk.db")
            .addMigrations(AppDatabase.MIGRATION_1_2)
            .build()
        communicationRepository = CommunicationRepository(WifiHotspotTransport())
        imageStorage = ImageStorage(this)
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            communicationRepository.events.collect { event ->
                when (event) {
                    is TransportEvent.MessageReceived -> {
                        try {
                            val peerId = communicationRepository.connection.value?.deviceId
                                ?: throw IllegalStateException("The phone disconnected before saving the message.")
                            database.messageDao().insert(
                                MessageEntity(
                                    id = event.id,
                                    peerId = peerId,
                                    content = event.text,
                                    timestamp = event.timestamp,
                                    outgoing = false,
                                    status = DeliveryStatus.RECEIVED.name
                                )
                            )
                            communicationRepository.acknowledge(event.id)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            communicationRepository.reportFailure(
                                error.message ?: "Could not save the received message."
                            )
                        }
                    }
                    is TransportEvent.ImageReceived -> {
                        try {
                            val peerId = communicationRepository.connection.value?.deviceId
                                ?: throw IllegalStateException("The phone disconnected before saving the image.")
                            val existing = database.messageDao().findById(event.id)
                            if (existing == null) {
                                val path = imageStorage.saveReceived(event.bytes)
                                database.messageDao().insert(
                                    MessageEntity(
                                        id = event.id,
                                        peerId = peerId,
                                        content = "",
                                        timestamp = event.timestamp,
                                        outgoing = false,
                                        status = DeliveryStatus.RECEIVED.name,
                                        imagePath = path,
                                        mimeType = event.mimeType,
                                        fileName = event.fileName
                                    )
                                )
                            }
                            communicationRepository.acknowledge(event.id)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (error: Exception) {
                            communicationRepository.reportFailure(
                                error.message ?: "Could not save the received image."
                            )
                        }
                    }
                    is TransportEvent.MessageAcknowledged ->
                        database.messageDao().updateOutgoingStatus(event.id, DeliveryStatus.CONFIRMED.name)
                    is TransportEvent.Disconnected, is TransportEvent.Failure -> Unit
                }
            }
        }
    }
}
