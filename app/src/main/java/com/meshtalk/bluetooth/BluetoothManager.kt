package com.meshtalk.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.util.UUID

class BluetoothManager(context: Context) : CommunicationTransport {
    private data class IncomingImage(
        val id: String,
        val fileName: String,
        val mimeType: String,
        val timestamp: Long,
        val expectedBytes: Int,
        val output: ByteArrayOutputStream = ByteArrayOutputStream(),
        var nextChunk: Int = 0
    )

    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? =
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager)?.adapter
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val serviceId = UUID.fromString("6b5b6358-00f3-4f48-95e3-7ae4f19b0510")
    private val serviceName = "MeshTalk"
    private val frameLimit = 64 * 1024
    private val outbound = Channel<JSONObject>(Channel.UNLIMITED)
    private val writeMutex = Mutex()
    private val imageSendMutex = Mutex()
    private val _connection = MutableStateFlow<TransportConnection?>(null)
    override val connection = _connection.asStateFlow()
    private val _events = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 32)
    override val events = _events.asSharedFlow()
    private val _nearbyDevices = MutableStateFlow<List<NearbyDevice>>(emptyList())
    override val nearbyDevices = _nearbyDevices.asStateFlow()

    @Volatile private var activeSocket: BluetoothSocket? = null
    @Volatile private var serverSocket: android.bluetooth.BluetoothServerSocket? = null
    @Volatile private var incomingImage: IncomingImage? = null
    private var listenerJob: Job? = null
    private var connectionJob: Job? = null
    private var discoveryReceiverRegistered = false
    private val discoveryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_FOUND -> {
                    val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    } ?: return
                    addDevice(device)
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> Unit
            }
        }
    }

    override fun hasBluetoothHardware() = adapter != null
    override fun isBluetoothEnabled() = canConnect() && adapter?.isEnabled == true

    @SuppressLint("MissingPermission")
    override fun startListening() {
        if (!canConnect()) {
            _events.tryEmit(TransportEvent.Failure("Bluetooth permission is required to listen."))
            return
        }
        if (listenerJob?.isActive == true || adapter == null || !adapter.isEnabled) return
        listenerJob = scope.launch {
            while (true) {
                try {
                    val server = adapter.listenUsingRfcommWithServiceRecord(serviceName, serviceId)
                    serverSocket = server
                    val socket = server.accept()
                    server.close()
                    serverSocket = null
                    attachSocket(socket)
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: IOException) {
                    if (listenerJob?.isActive == true) {
                        _events.emit(TransportEvent.Failure(error.message ?: "Bluetooth listener stopped."))
                    }
                    break
                } catch (error: SecurityException) {
                    _events.emit(TransportEvent.Failure("Bluetooth permission was revoked."))
                    break
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun startDiscovery() {
        if (!canScan()) {
            _events.tryEmit(TransportEvent.Failure("Bluetooth scan permission is required."))
            return
        }
        val bluetoothAdapter = adapter ?: return
        if (!bluetoothAdapter.isEnabled) return
        stopDiscovery()
        _nearbyDevices.value = emptyList()
        bluetoothAdapter.bondedDevices.orEmpty().forEach(::addDevice)
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
        }
        ContextCompat.registerReceiver(
            appContext,
            discoveryReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        discoveryReceiverRegistered = true
        bluetoothAdapter.startDiscovery()
    }

    @SuppressLint("MissingPermission")
    override fun stopDiscovery() {
        try {
            if (discoveryReceiverRegistered) {
                appContext.unregisterReceiver(discoveryReceiver)
                discoveryReceiverRegistered = false
            }
            if (canScan()) adapter?.cancelDiscovery()
        } catch (_: IllegalArgumentException) {
            discoveryReceiverRegistered = false
        } catch (_: SecurityException) {
            discoveryReceiverRegistered = false
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect(deviceId: String) {
        withContext(Dispatchers.IO) {
            val bluetoothAdapter = adapter ?: throw IOException("This device does not support Bluetooth.")
            if (!canConnect()) throw SecurityException("Bluetooth connect permission is required.")
            if (!bluetoothAdapter.isEnabled) throw IOException("Bluetooth is turned off.")
            val device = bluetoothAdapter.getRemoteDevice(deviceId)
            stopDiscovery()
            disconnectSocket()
            try {
                val socket = device.createRfcommSocketToServiceRecord(serviceId)
                socket.connect()
                attachSocket(socket)
            } catch (error: IOException) {
                throw IOException(error.message ?: "Could not connect to device.")
            } catch (error: SecurityException) {
                throw SecurityException("Bluetooth connect permission was revoked.", error)
            }
        }
    }

    override suspend fun sendMessage(id: String, text: String, timestamp: Long) {
        if (_connection.value == null) throw IOException("No Bluetooth device is connected.")
        val payload = JSONObject()
            .put("type", "message")
            .put("id", id)
            .put("text", text)
            .put("timestamp", timestamp)
        if (payload.toString().toByteArray(Charsets.UTF_8).size > frameLimit) {
            throw IOException("Message is too long to send.")
        }
        outbound.send(payload)
    }

    override suspend fun sendImage(
        id: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        timestamp: Long
    ) {
        if (_connection.value == null) throw IOException("No Bluetooth device is connected.")
        if (mimeType != "image/jpeg" || bytes.isEmpty() || bytes.size > MAX_IMAGE_BYTES) {
            throw IOException("Image must be a JPEG smaller than 5 MB.")
        }
        imageSendMutex.withLock {
            withContext(Dispatchers.IO) {
                outbound.send(
                    JSONObject()
                        .put("type", "image_start")
                        .put("id", id)
                        .put("fileName", fileName.take(80))
                        .put("mimeType", mimeType)
                        .put("timestamp", timestamp)
                        .put("size", bytes.size)
                )
                var offset = 0
                var index = 0
                while (offset < bytes.size) {
                    val count = minOf(IMAGE_CHUNK_SIZE, bytes.size - offset)
                    val encoded = Base64.encodeToString(
                        bytes.copyOfRange(offset, offset + count),
                        Base64.NO_WRAP
                    )
                    outbound.send(
                        JSONObject()
                            .put("type", "image_chunk")
                            .put("id", id)
                            .put("index", index++)
                            .put("data", encoded)
                    )
                    offset += count
                }
                outbound.send(JSONObject().put("type", "image_end").put("id", id))
            }
        }
    }

    override suspend fun acknowledge(id: String) {
        outbound.send(JSONObject().put("type", "ack").put("id", id))
    }

    override suspend fun reportFailure(message: String) {
        _events.emit(TransportEvent.Failure(message))
    }

    override suspend fun disconnect() {
        stopDiscovery()
        listenerJob?.cancel()
        listenerJob = null
        connectionJob?.cancel()
        connectionJob = null
        incomingImage = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        disconnectSocket()
        _connection.value = null
    }

    private fun attachSocket(socket: BluetoothSocket) {
        val previousSocket = activeSocket
        connectionJob?.cancel()
        runCatching { previousSocket?.close() }
        activeSocket = socket
        val device = socket.remoteDevice
        val deviceId = try {
            device.address
        } catch (_: SecurityException) {
            "unknown"
        }
        val name = try {
            device.name?.takeIf { it.isNotBlank() } ?: deviceId
        } catch (_: SecurityException) {
            deviceId
        }
        _connection.value = TransportConnection(deviceId, name)
        connectionJob = scope.launch {
            try {
                val input = DataInputStream(socket.inputStream)
                val output = DataOutputStream(socket.outputStream)
                val writer = launch {
                    try {
                        for (frame in outbound) {
                            val bytes = frame.toString().toByteArray(Charsets.UTF_8)
                            if (bytes.size > frameLimit) throw IOException("Message is too large to send.")
                            writeMutex.withLock {
                                output.writeInt(bytes.size)
                                output.write(bytes)
                                output.flush()
                            }
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        _events.emit(TransportEvent.Disconnected(error.message))
                        runCatching { socket.close() }
                    }
                }
                try {
                    while (true) {
                        val size = try {
                            input.readInt()
                        } catch (eof: EOFException) {
                            break
                        }
                        if (size !in 1..frameLimit) throw IOException("Invalid Bluetooth message frame.")
                        val bytes = ByteArray(size)
                        input.readFully(bytes)
                        handleFrame(JSONObject(String(bytes, Charsets.UTF_8)))
                    }
                } finally {
                    writer.cancel()
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _events.emit(TransportEvent.Disconnected(error.message))
            } finally {
                if (activeSocket === socket) {
                    activeSocket = null
                    _connection.value = null
                    incomingImage = null
                    runCatching { socket.close() }
                }
            }
        }
    }

    private suspend fun handleFrame(frame: JSONObject) {
        when (frame.optString("type")) {
            "message" -> {
                val id = frame.optString("id")
                val text = frame.optString("text")
                if (id.isBlank() || text.isBlank()) throw IOException("Received an invalid message.")
                _events.emit(
                    TransportEvent.MessageReceived(
                        id,
                        text,
                        frame.optLong("timestamp", System.currentTimeMillis())
                    )
                )
            }
            "image_start" -> {
                val id = frame.optString("id")
                val fileName = frame.optString("fileName").take(80)
                val mimeType = frame.optString("mimeType")
                val expectedBytes = frame.optInt("size", -1)
                if (id.isBlank() || id.length > 100 || mimeType != "image/jpeg" ||
                    expectedBytes !in 1..MAX_IMAGE_BYTES || incomingImage != null
                ) {
                    throw IOException("Received an invalid or overlapping image transfer.")
                }
                incomingImage = IncomingImage(
                    id = id,
                    fileName = fileName,
                    mimeType = mimeType,
                    timestamp = frame.optLong("timestamp", System.currentTimeMillis()),
                    expectedBytes = expectedBytes
                )
            }
            "image_chunk" -> {
                val transfer = incomingImage ?: throw IOException("Received an image chunk without a transfer.")
                if (frame.optString("id") != transfer.id || frame.optInt("index", -1) != transfer.nextChunk) {
                    throw IOException("Received an out-of-order image chunk.")
                }
                val chunk = try {
                    Base64.decode(frame.getString("data"), Base64.DEFAULT)
                } catch (_: Exception) {
                    throw IOException("Received an invalid image chunk.")
                }
                if (chunk.isEmpty() || transfer.output.size() + chunk.size > transfer.expectedBytes) {
                    throw IOException("Received an oversized image chunk.")
                }
                transfer.output.write(chunk)
                transfer.nextChunk++
            }
            "image_end" -> {
                val transfer = incomingImage ?: throw IOException("Received an image end without a transfer.")
                if (frame.optString("id") != transfer.id || transfer.output.size() != transfer.expectedBytes) {
                    throw IOException("Image transfer was incomplete.")
                }
                incomingImage = null
                _events.emit(
                    TransportEvent.ImageReceived(
                        id = transfer.id,
                        fileName = transfer.fileName,
                        mimeType = transfer.mimeType,
                        bytes = transfer.output.toByteArray(),
                        timestamp = transfer.timestamp
                    )
                )
            }
            "ack" -> {
                val id = frame.optString("id")
                if (id.isNotBlank()) _events.emit(TransportEvent.MessageAcknowledged(id))
            }
            else -> throw IOException("Received an unsupported Bluetooth frame.")
        }
    }

    @SuppressLint("MissingPermission")
    private fun addDevice(device: BluetoothDevice) {
        val id = try {
            device.address
        } catch (_: SecurityException) {
            return
        }
        val name = try {
            device.name?.takeIf { it.isNotBlank() } ?: "Unknown device"
        } catch (_: SecurityException) {
            "Unknown device"
        }
        if (_nearbyDevices.value.none { it.id == id }) {
            _nearbyDevices.value = _nearbyDevices.value + NearbyDevice(id, name)
        }
    }

    private fun canConnect() = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    private fun canScan() = if (Build.VERSION.SDK_INT >= 31) {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED &&
            canConnect()
    } else {
        ContextCompat.checkSelfPermission(appContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }

    private fun disconnectSocket() {
        val socket = activeSocket
        activeSocket = null
        _connection.value = null
        runCatching { socket?.close() }
    }

    companion object {
        private const val MAX_IMAGE_BYTES = 5 * 1024 * 1024
        private const val IMAGE_CHUNK_SIZE = 24 * 1024
    }
}
