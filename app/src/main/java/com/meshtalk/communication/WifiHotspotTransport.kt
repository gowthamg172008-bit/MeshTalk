package com.meshtalk.communication

import android.util.Base64
import com.meshtalk.model.MessageLimits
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
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException

class WifiHotspotTransport : CommunicationTransport {
    private data class IncomingImage(
        val id: String,
        val fileName: String,
        val mimeType: String,
        val timestamp: Long,
        val expectedBytes: Int,
        val output: ByteArrayOutputStream = ByteArrayOutputStream(),
        var nextChunk: Int = 0
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val frameLimit = MAX_FRAME_SIZE
    private val outbound = Channel<JSONObject>(Channel.UNLIMITED)
    private val writeMutex = Mutex()
    private val imageSendMutex = Mutex()
    private val _connection = MutableStateFlow<TransportConnection?>(null)
    override val connection = _connection.asStateFlow()
    private val _events = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 32)
    override val events = _events.asSharedFlow()
    private val _localAddresses = MutableStateFlow<List<String>>(emptyList())
    override val localAddresses = _localAddresses.asStateFlow()
    private val _isHosting = MutableStateFlow(false)
    override val isHosting = _isHosting.asStateFlow()

    @Volatile private var activeSocket: Socket? = null
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var incomingImage: IncomingImage? = null
    private var listenerJob: Job? = null
    private var connectionJob: Job? = null

    override fun startListening() {
        if (listenerJob?.isActive == true) return
        refreshLocalAddresses()
        listenerJob = scope.launch {
            var server: ServerSocket? = null
            try {
                val boundServer = ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress(HOST_ADDRESS, PORT))
                }
                server = boundServer
                serverSocket = boundServer
                _isHosting.value = true
                while (true) {
                    attachSocket(boundServer.accept())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                if (listenerJob?.isActive == true) {
                    _events.emit(TransportEvent.Failure(error.message ?: "Could not host the local chat."))
                }
            } finally {
                runCatching { server?.close() }
                if (serverSocket === server) {
                    serverSocket = null
                    _isHosting.value = false
                }
            }
        }
    }

    override fun refreshLocalAddresses() {
        scope.launch {
            try {
                val found = mutableListOf<Pair<Int, String>>()
                val interfaces = NetworkInterface.getNetworkInterfaces()
                while (interfaces.hasMoreElements()) {
                    val network = interfaces.nextElement()
                    if (!network.isUp || network.isLoopback || network.isVirtual) continue
                    val priority = if (
                        network.name.contains("wlan", ignoreCase = true) ||
                        network.name.contains("wifi", ignoreCase = true) ||
                        network.name.contains("ap", ignoreCase = true)
                    ) 0 else 1
                    val addresses = network.inetAddresses
                    while (addresses.hasMoreElements()) {
                        val address = addresses.nextElement()
                        if (address is Inet4Address && address.isSiteLocalAddress && !address.isLoopbackAddress) {
                            found += priority to address.hostAddress
                        }
                    }
                }
                _localAddresses.value = found.sortedBy { it.first }.map { it.second }.distinct()
            } catch (error: SocketException) {
                _events.tryEmit(TransportEvent.Failure(error.message ?: "Could not read this phone's local IP address."))
            }
        }
    }

    override suspend fun connect(address: String) {
        val host = address.trim()
        if (host.isEmpty() || host.any(Char::isWhitespace)) {
            throw IllegalArgumentException("Enter the hotspot phone's IP address.")
        }
        withContext(Dispatchers.IO) {
            disconnectActiveSocket()
            val socket = Socket()
            try {
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(host, PORT), CONNECT_TIMEOUT_MS)
                attachSocket(socket)
            } catch (error: IOException) {
                runCatching { socket.close() }
                throw IOException(error.message ?: "Could not connect. Check the hotspot and IP address.")
            }
        }
    }

    override suspend fun sendMessage(id: String, text: String, timestamp: Long) {
        if (_connection.value == null) throw IOException("No phone is connected.")
        val frame = JSONObject()
            .put("type", "message")
            .put("id", id)
            .put("text", text)
            .put("timestamp", timestamp)
        if (frame.toString().toByteArray(Charsets.UTF_8).size > frameLimit) {
            throw IOException("Message is too long to send.")
        }
        outbound.send(frame)
    }

    override suspend fun sendImage(
        id: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        timestamp: Long
    ) {
        if (_connection.value == null) throw IOException("No phone is connected.")
        if (mimeType != "image/jpeg" || bytes.isEmpty() || bytes.size > MessageLimits.MAX_IMAGE_BYTES) {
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
        listenerJob?.cancel()
        listenerJob = null
        connectionJob?.cancel()
        connectionJob = null
        incomingImage = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        disconnectActiveSocket()
        _isHosting.value = false
    }

    @Synchronized
    private fun attachSocket(socket: Socket) {
        val previousSocket = activeSocket
        connectionJob?.cancel()
        runCatching { previousSocket?.close() }
        activeSocket = socket
        incomingImage = null
        val address = socket.inetAddress.hostAddress ?: "unknown"
        _connection.value = TransportConnection(address, "Phone $address")
        connectionJob = scope.launch {
            try {
                val input = DataInputStream(socket.getInputStream())
                val output = DataOutputStream(socket.getOutputStream())
                val writer = launch {
                    try {
                        for (frame in outbound) {
                            val bytes = frame.toString().toByteArray(Charsets.UTF_8)
                            if (bytes.size > frameLimit) throw IOException("Message frame is too large.")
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
                        } catch (_: EOFException) {
                            break
                        }
                        if (size !in 1..frameLimit) throw IOException("Invalid local chat frame.")
                        val bytes = ByteArray(size)
                        input.readFully(bytes)
                        handleFrame(JSONObject(String(bytes, Charsets.UTF_8)))
                    }
                } finally {
                    writer.cancel()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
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
                    expectedBytes !in 1..MessageLimits.MAX_IMAGE_BYTES || incomingImage != null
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
            else -> throw IOException("Received an unsupported local chat frame.")
        }
    }

    private fun disconnectActiveSocket() {
        val socket = activeSocket
        activeSocket = null
        _connection.value = null
        incomingImage = null
        runCatching { socket?.close() }
    }

    companion object {
        const val PORT = 39471
        private const val HOST_ADDRESS = "0.0.0.0"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val MAX_FRAME_SIZE = 64 * 1024
        private const val IMAGE_CHUNK_SIZE = 24 * 1024
    }
}
