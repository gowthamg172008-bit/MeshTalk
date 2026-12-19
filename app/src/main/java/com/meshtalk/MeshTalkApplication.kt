package com.meshtalk

import android.app.Application
import androidx.room.Room
import com.meshtalk.bluetooth.BluetoothManager
import com.meshtalk.bluetooth.BluetoothRepository
import com.meshtalk.bluetooth.TransportEvent
import com.meshtalk.data.AppDatabase
import com.meshtalk.data.MessageEntity
import com.meshtalk.model.DeliveryStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MeshTalkApplication : Application() {
    lateinit var database: AppDatabase
        private set
    lateinit var bluetoothRepository: BluetoothRepository
        private set

    override fun onCreate() {
        super.onCreate()
        database = Room.databaseBuilder(this, AppDatabase::class.java, "meshtalk.db").build()
        bluetoothRepository = BluetoothRepository(BluetoothManager(this))
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            bluetoothRepository.events.collect { event ->
                when (event) {
                    is TransportEvent.MessageReceived -> {
                        val peerId = bluetoothRepository.connection.value?.deviceId ?: return@collect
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
                        bluetoothRepository.acknowledge(event.id)
                    }
                    is TransportEvent.MessageAcknowledged ->
                        database.messageDao().updateOutgoingStatus(event.id, DeliveryStatus.CONFIRMED.name)
                    is TransportEvent.Disconnected, is TransportEvent.Failure -> Unit
                }
            }
        }
    }
}
