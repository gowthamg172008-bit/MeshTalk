package com.meshtalk.communication

import android.util.Base64
import com.meshtalk.model.MessageLimits
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class WifiHotspotTransport : CommunicationTransport {
    private enum class Role {
        NONE,
        HOST,
        CLIENT
    }

    private data class IncomingImage(
        val id: String,
        val fileName: String,
        val mimeType: String,
        val timestamp: Long,
        val expectedBytes: Int,
        val senderId: String,
        val senderName: String,
        val output: ByteArrayOutputStream = ByteArrayOutputStream(),
        var nextChunk: Int = 0,
        val holdsRelayLock: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val frameLimit = MAX_FRAME_SIZE
    private val imageTransferMutex = Mutex()
    private val _connection = MutableStateFlow<TransportConnection?>(null)
    override val connection = _connection.asStateFlow()
    private val _events = MutableSharedFlow<TransportEvent>(extraBufferCapacity = 32)
    override val events = _events.asSharedFlow()
    private val _participants = MutableStateFlow<List<ConnectedPeer>>(emptyList())
    override val participants = _participants.asStateFlow()
    private val _isHosting = MutableStateFlow(false)
    override val isHosting = _isHosting.asStateFlow()
    private val _groupKeyword = MutableStateFlow<String?>(null)
    override val groupKeyword = _groupKeyword.asStateFlow()

    private val peers = ConcurrentHashMap<Socket, ConnectedPeer>()
    private val writeLocks = ConcurrentHashMap<Socket, Mutex>()
    private val incomingImages = ConcurrentHashMap<Socket, IncomingImage>()
    private val messageSources = ConcurrentHashMap<String, Socket>()

    @Volatile private var role = Role.NONE
    @Volatile private var hostSocket: Socket? = null
    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var listenerJob: Job? = null
    @Volatile private var discoverySocket: DatagramSocket? = null
    @Volatile private var discoveryJob: Job? = null
    @Volatile private var lastHostAddress: String? = null

    override fun startListening() {
        if (listenerJob?.isActive == true) return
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
                    val socket = boundServer.accept()
                    if (role == Role.CLIENT) {
                        socket.close()
                    } else {
                        acceptPeer(socket)
                    }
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

    override suspend fun createGroup(keyword: String) {
        val displayKeyword = validateKeyword(keyword)
        val activeKeyword = _groupKeyword.value
        if (role == Role.HOST && peers.isNotEmpty() &&
            activeKeyword != null && normalizeKeyword(activeKeyword) != normalizeKeyword(displayKeyword)
        ) {
            throw IOException("Disconnect all phones before changing this group's keyword.")
        }
        if (role == Role.CLIENT) disconnectHostSocket()
        role = Role.HOST
        _groupKeyword.value = displayKeyword
        startListening()
        startKeywordDiscovery()
        updateConnection()
    }

    override suspend fun joinGroup(keyword: String) {
        if (role == Role.HOST) throw IOException("This phone is already hosting a group.")
        val displayKeyword = validateKeyword(keyword)
        val address = discoverGroup(normalizeKeyword(displayKeyword))
        _groupKeyword.value = displayKeyword
        try {
            connectToAddress(address)
        } catch (error: Exception) {
            _groupKeyword.value = null
            throw error
        }
    }

    private suspend fun connectToAddress(address: String) {
        val host = address.trim()
        if (host.isEmpty() || host.any { it.isWhitespace() }) {
            throw IllegalArgumentException("Enter a valid group keyword.")
        }
        withContext(Dispatchers.IO) {
            disconnectHostSocket()
            val socket = Socket()
            try {
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(host, PORT), CONNECT_TIMEOUT_MS)
                val keyword = _groupKeyword.value
                    ?: throw IOException("Search for a group using its keyword first.")
                socket.soTimeout = JOIN_TIMEOUT_MS
                sendFrame(
                    socket,
                    JSONObject().put("type", "join").put("keyword", normalizeKeyword(keyword))
                )
                val input = DataInputStream(socket.getInputStream())
                val response = readFrame(input)
                if (response.optString("type") != "joined") {
                    throw IOException(response.optString("message", "The host rejected this group keyword."))
                }
                socket.soTimeout = 0
                role = Role.CLIENT
                lastHostAddress = host
                hostSocket = socket
                val hostPeer = ConnectedPeer(HOST_PEER_ID, "Hotspot host")
                _participants.value = listOf(hostPeer)
                updateConnection()
                startPeerReader(socket, hostPeer, input)
            } catch (error: IOException) {
                runCatching { socket.close() }
                throw IOException(error.message ?: "Could not join this group. Check the hotspot and keyword.")
            }
        }
    }

    override suspend fun reconnect() {
        if (role == Role.HOST) {
            startListening()
            return
        }
        val address = lastHostAddress ?: throw IOException("Search for the group using its keyword first.")
        connectToAddress(address)
    }

    override suspend fun sendMessage(id: String, text: String, timestamp: Long) {
        if (_connection.value == null) throw IOException("No group chat is connected.")
        val frame = if (role == Role.HOST) {
            JSONObject()
                .put("type", "message")
                .put("id", id)
                .put("text", text)
                .put("timestamp", timestamp)
                .put("senderId", HOST_PEER_ID)
                .put("senderName", HOST_NAME)
        } else {
            JSONObject()
                .put("type", "client_message")
                .put("id", id)
                .put("text", text)
                .put("timestamp", timestamp)
        }
        if (frame.toString().toByteArray(Charsets.UTF_8).size > frameLimit) {
            throw IOException("Message is too long to send.")
        }
        sendToGroup(frame)
    }

    override suspend fun sendImage(
        id: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        timestamp: Long
    ) {
        if (_connection.value == null) throw IOException("No group chat is connected.")
        if (mimeType != "image/jpeg" || bytes.isEmpty() || bytes.size > MessageLimits.MAX_IMAGE_BYTES) {
            throw IOException("Image must be a JPEG smaller than 5 MB.")
        }
        imageTransferMutex.withLock {
            val start = JSONObject()
                .put("type", "image_start")
                .put("id", id)
                .put("fileName", fileName.take(80))
                .put("mimeType", mimeType)
                .put("timestamp", timestamp)
                .put("size", bytes.size)
            if (role == Role.HOST) {
                start.put("senderId", HOST_PEER_ID).put("senderName", HOST_NAME)
            }
            sendToGroup(start)

            var offset = 0
            var index = 0
            while (offset < bytes.size) {
                val count = minOf(IMAGE_CHUNK_SIZE, bytes.size - offset)
                val encoded = Base64.encodeToString(
                    bytes.copyOfRange(offset, offset + count),
                    Base64.NO_WRAP
                )
                sendToGroup(
                    JSONObject()
                        .put("type", "image_chunk")
                        .put("id", id)
                        .put("index", index++)
                        .put("data", encoded)
                )
                offset += count
            }
            sendToGroup(JSONObject().put("type", "image_end").put("id", id))
        }
    }

    override suspend fun acknowledge(id: String) {
        if (role == Role.HOST) {
            val source = messageSources.remove(id) ?: return
            sendFrame(source, JSONObject().put("type", "ack").put("id", id))
        } else {
            val socket = hostSocket ?: throw IOException("The hotspot host is disconnected.")
            sendFrame(socket, JSONObject().put("type", "ack").put("id", id))
        }
    }

    override suspend fun reportFailure(message: String) {
        _events.emit(TransportEvent.Failure(message))
    }

    override suspend fun disconnect() {
        listenerJob?.cancel()
        listenerJob = null
        discoveryJob?.cancel()
        discoveryJob = null
        runCatching { discoverySocket?.close() }
        discoverySocket = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        disconnectHostSocket()
        peers.keys.toList().forEach(::removePeer)
        messageSources.clear()
        role = Role.NONE
        _groupKeyword.value = null
        _participants.value = emptyList()
        _connection.value = null
        _isHosting.value = false
    }

    private fun acceptPeer(socket: Socket) {
        if (role != Role.HOST || _groupKeyword.value == null) {
            runCatching { socket.close() }
            return
        }
        scope.launch {
            try {
                socket.soTimeout = JOIN_TIMEOUT_MS
                val input = DataInputStream(socket.getInputStream())
                val request = readFrame(input)
                val activeKeyword = _groupKeyword.value
                if (role != Role.HOST || activeKeyword == null ||
                    request.optString("type") != "join" ||
                    normalizeKeyword(request.optString("keyword")) != normalizeKeyword(activeKeyword)
                ) {
                    sendFrame(
                        socket,
                        JSONObject().put("type", "error").put("message", "That group keyword is not correct.")
                    )
                    socket.close()
                    return@launch
                }

                val address = socket.inetAddress.hostAddress ?: "unknown"
                val peer = ConnectedPeer(address, "Phone ${address.substringAfterLast('.')}")
                val accepted = synchronized(peers) {
                    if (role != Role.HOST || peers.size >= MAX_PEERS) {
                        false
                    } else {
                        peers[socket] = peer
                        true
                    }
                }
                if (!accepted) {
                    sendFrame(
                        socket,
                        JSONObject().put("type", "error").put("message", "The group is full or no longer available.")
                    )
                    socket.close()
                    return@launch
                }
                socket.soTimeout = 0
                sendFrame(socket, JSONObject().put("type", "joined"))
                updateConnection()
                startPeerReader(socket, peer, input)
            } catch (cancelled: CancellationException) {
                runCatching { socket.close() }
                throw cancelled
            } catch (error: IOException) {
                val removed = peers.remove(socket)
                runCatching { socket.close() }
                if (removed != null) {
                    updateConnection()
                    _events.tryEmit(TransportEvent.Disconnected(error.message))
                }
            }
        }
    }

    private fun startKeywordDiscovery() {
        discoveryJob?.cancel()
        runCatching { discoverySocket?.close() }
        discoverySocket = null
        val keyword = normalizeKeyword(_groupKeyword.value ?: return)
        discoveryJob = scope.launch {
            var socket: DatagramSocket? = null
            try {
                val server = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(DISCOVERY_PORT))
                }
                socket = server
                discoverySocket = server
                val buffer = ByteArray(DISCOVERY_PACKET_LIMIT)
                while (isActive) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    server.receive(packet)
                    val request = try {
                        JSONObject(String(packet.data, packet.offset, packet.length, Charsets.UTF_8))
                    } catch (_: Exception) {
                        continue
                    }
                    if (request.optString("type") != "find_group" ||
                        normalizeKeyword(request.optString("keyword")) != keyword
                    ) continue
                    val response = JSONObject()
                        .put("type", "group_found")
                        .put("keyword", keyword)
                        .put("port", PORT)
                        .toString()
                        .toByteArray(Charsets.UTF_8)
                    server.send(DatagramPacket(response, response.size, packet.address, packet.port))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                if (discoveryJob?.isActive == true) {
                    _events.emit(TransportEvent.Failure(error.message ?: "Group discovery stopped unexpectedly."))
                }
            } finally {
                runCatching { socket?.close() }
                if (discoverySocket === socket) discoverySocket = null
            }
        }
    }

    private suspend fun discoverGroup(keyword: String): String = withContext(Dispatchers.IO) {
        val destinations = broadcastAddresses()
        val request = JSONObject()
            .put("type", "find_group")
            .put("keyword", keyword)
            .toString()
            .toByteArray(Charsets.UTF_8)
        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.soTimeout = DISCOVERY_RETRY_MS
            val deadline = System.currentTimeMillis() + DISCOVERY_TIMEOUT_MS
            var nextSearchAt = 0L
            while (System.currentTimeMillis() < deadline) {
                val now = System.currentTimeMillis()
                if (now >= nextSearchAt) {
                    destinations.forEach { destination ->
                        socket.send(
                            DatagramPacket(
                                request,
                                request.size,
                                destination,
                                DISCOVERY_PORT
                            )
                        )
                    }
                    nextSearchAt = now + DISCOVERY_RETRY_MS
                }
                val responseBytes = ByteArray(DISCOVERY_PACKET_LIMIT)
                val responsePacket = DatagramPacket(responseBytes, responseBytes.size)
                try {
                    socket.receive(responsePacket)
                    val response = JSONObject(
                        String(
                            responsePacket.data,
                            responsePacket.offset,
                            responsePacket.length,
                            Charsets.UTF_8
                        )
                    )
                    if (response.optString("type") == "group_found" &&
                        normalizeKeyword(response.optString("keyword")) == keyword &&
                        response.optInt("port") == PORT
                    ) {
                        return@withContext responsePacket.address.hostAddress
                            ?: throw IOException("Could not read the hotspot host address.")
                    }
                } catch (_: SocketTimeoutException) {
                    // Retry the local broadcast until the discovery window expires.
                } catch (_: org.json.JSONException) {
                    // Ignore unrelated broadcast packets.
                }
            }
        }
        throw IOException("No group found with that keyword. Check that both phones are on the same hotspot and the host created the group.")
    }

    private fun broadcastAddresses(): List<java.net.InetAddress> {
        val found = mutableListOf<java.net.InetAddress>()
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()
            while (interfaces.hasMoreElements()) {
                val network = interfaces.nextElement()
                if (!network.isUp || network.isLoopback || network.isVirtual) continue
                network.interfaceAddresses.forEach { address ->
                    address.broadcast?.let(found::add)
                }
            }
        } catch (_: SocketException) {
            // The global broadcast address remains a fallback when interfaces are unavailable.
        }
        found += java.net.InetAddress.getByName(GLOBAL_BROADCAST)
        return found.distinctBy { it.hostAddress }
    }

    private fun validateKeyword(value: String): String {
        val keyword = value.trim().replace(Regex("\\s+"), " ")
        if (keyword.length !in MIN_KEYWORD_LENGTH..MAX_KEYWORD_LENGTH ||
            keyword.any { !it.isLetterOrDigit() && it != ' ' && it != '-' && it != '_' }
        ) {
            throw IllegalArgumentException("Use 3-32 letters or numbers; spaces, hyphens, and underscores are allowed.")
        }
        return keyword
    }

    private fun normalizeKeyword(value: String): String =
        value.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    private fun currentGroupId(): String {
        val keyword = _groupKeyword.value ?: return CommunicationTransport.GROUP_CHAT_ID
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest(normalizeKeyword(keyword).toByteArray(Charsets.UTF_8))
        val token = Base64.encodeToString(
            digest.copyOf(12),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "${CommunicationTransport.GROUP_CHAT_ID}-$token"
    }

    private fun startPeerReader(socket: Socket, peer: ConnectedPeer, input: DataInputStream) {
        scope.launch {
            var reason: String? = null
            try {
                while (true) {
                    val size = try {
                        input.readInt()
                    } catch (_: EOFException) {
                        break
                    }
                    if (size !in 1..frameLimit) throw IOException("Invalid group chat frame.")
                    val bytes = ByteArray(size)
                    input.readFully(bytes)
                    handleFrame(socket, peer, JSONObject(String(bytes, Charsets.UTF_8)))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                reason = error.message
            } finally {
                if (role == Role.HOST) removePeer(socket)
                else if (hostSocket === socket) {
                    hostSocket = null
                    _participants.value = emptyList()
                    updateConnection()
                }
                writeLocks.remove(socket)
                incomingImages.remove(socket)
                runCatching { socket.close() }
                _events.emit(TransportEvent.Disconnected(reason))
            }
        }
    }

    private fun readFrame(input: DataInputStream): JSONObject {
        val size = input.readInt()
        if (size !in 1..frameLimit) throw IOException("Invalid group chat frame.")
        val bytes = ByteArray(size)
        input.readFully(bytes)
        return try {
            JSONObject(String(bytes, Charsets.UTF_8))
        } catch (_: org.json.JSONException) {
            throw IOException("Received an invalid group chat frame.")
        }
    }

    private suspend fun handleFrame(socket: Socket, peer: ConnectedPeer, frame: JSONObject) {
        when (frame.optString("type")) {
            "client_message" -> {
                if (role != Role.HOST || peers[socket] == null) {
                    throw IOException("Only the hotspot host can relay group messages.")
                }
                val id = frame.optString("id")
                val text = frame.optString("text")
                if (id.isBlank() || text.isBlank()) throw IOException("Received an invalid group message.")
                val timestamp = frame.optLong("timestamp", System.currentTimeMillis())
                val sender = peers[socket] ?: peer
                messageSources[id] = socket
                val forwarded = JSONObject()
                    .put("type", "message")
                    .put("id", id)
                    .put("text", text)
                    .put("timestamp", timestamp)
                    .put("senderId", sender.id)
                    .put("senderName", sender.name)
                sendToGroup(forwarded, excludedPeer = socket, allowEmpty = true)
                _events.emit(
                    TransportEvent.MessageReceived(
                        id,
                        text,
                        timestamp,
                        sender.id,
                        sender.name,
                        currentGroupId()
                    )
                )
            }
            "message" -> {
                if (role != Role.CLIENT) throw IOException("Received a group message in an invalid role.")
                val id = frame.optString("id")
                val text = frame.optString("text")
                val senderId = frame.optString("senderId")
                val senderName = frame.optString("senderName")
                if (id.isBlank() || text.isBlank() || senderId.isBlank()) {
                    throw IOException("Received an invalid group message.")
                }
                _events.emit(
                    TransportEvent.MessageReceived(
                        id,
                        text,
                        frame.optLong("timestamp", System.currentTimeMillis()),
                        senderId,
                        senderName.ifBlank { "Phone" },
                        currentGroupId()
                    )
                )
            }
            "image_start" -> {
                val id = frame.optString("id")
                val mimeType = frame.optString("mimeType")
                val expectedBytes = frame.optInt("size", -1)
                if (id.isBlank() || id.length > 100 || mimeType != "image/jpeg" ||
                    expectedBytes !in 1..MessageLimits.MAX_IMAGE_BYTES || incomingImages.containsKey(socket)
                ) {
                    throw IOException("Received an invalid or overlapping image transfer.")
                }
                val senderId: String
                val senderName: String
                val startFrame = JSONObject(frame.toString())
                if (role == Role.HOST) {
                    val sender = peers[socket] ?: throw IOException("Image sender is no longer connected.")
                    senderId = sender.id
                    senderName = sender.name
                    startFrame.put("senderId", senderId).put("senderName", senderName)
                    messageSources[id] = socket
                    imageTransferMutex.lock()
                    if (socket.isClosed || peers[socket] == null) {
                        imageTransferMutex.unlock()
                        throw IOException("Image sender disconnected.")
                    }
                } else {
                    senderId = frame.optString("senderId")
                    senderName = frame.optString("senderName").ifBlank { "Phone" }
                    if (senderId.isBlank()) throw IOException("Image sender is missing.")
                }
                incomingImages[socket] = IncomingImage(
                    id = id,
                    fileName = frame.optString("fileName").take(80),
                    mimeType = mimeType,
                    timestamp = frame.optLong("timestamp", System.currentTimeMillis()),
                    expectedBytes = expectedBytes,
                    senderId = senderId,
                    senderName = senderName,
                    holdsRelayLock = role == Role.HOST
                )
                if (role == Role.HOST) {
                    try {
                        sendToGroup(startFrame, excludedPeer = socket, allowEmpty = true)
                    } catch (error: Exception) {
                        val transfer = incomingImages.remove(socket)
                        if (transfer?.holdsRelayLock == true) imageTransferMutex.unlock()
                        throw error
                    }
                }
            }
            "image_chunk" -> {
                val transfer = incomingImages[socket]
                    ?: throw IOException("Received an image chunk without a transfer.")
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
                if (role == Role.HOST) sendToGroup(frame, excludedPeer = socket, allowEmpty = true)
            }
            "image_end" -> {
                val transfer = incomingImages.remove(socket)
                    ?: throw IOException("Received an image end without a transfer.")
                try {
                    if (frame.optString("id") != transfer.id || transfer.output.size() != transfer.expectedBytes) {
                        throw IOException("Image transfer was incomplete.")
                    }
                    if (role == Role.HOST) sendToGroup(frame, excludedPeer = socket, allowEmpty = true)
                    _events.emit(
                        TransportEvent.ImageReceived(
                            id = transfer.id,
                            fileName = transfer.fileName,
                            mimeType = transfer.mimeType,
                            bytes = transfer.output.toByteArray(),
                            timestamp = transfer.timestamp,
                            senderId = transfer.senderId,
                            senderName = transfer.senderName,
                            conversationId = currentGroupId()
                        )
                    )
                } finally {
                    if (transfer.holdsRelayLock) imageTransferMutex.unlock()
                }
            }
            "ack" -> {
                val id = frame.optString("id")
                if (id.isNotBlank() && (role != Role.HOST || !messageSources.containsKey(id))) {
                    _events.emit(TransportEvent.MessageAcknowledged(id))
                }
            }
            "error" -> _events.emit(TransportEvent.Failure(frame.optString("message", "Group chat error.")))
            else -> throw IOException("Received an unsupported group chat frame.")
        }
    }

    private suspend fun sendToGroup(
        frame: JSONObject,
        excludedPeer: Socket? = null,
        allowEmpty: Boolean = false
    ) {
        if (role == Role.CLIENT) {
            val socket = hostSocket ?: throw IOException("The hotspot host is disconnected.")
            sendFrame(socket, frame)
            return
        }
        if (role != Role.HOST) throw IOException("This phone is not connected to a group chat.")
        val recipients = peers.keys.filter { it !== excludedPeer }
        if (recipients.isEmpty()) {
            if (allowEmpty) return
            throw IOException("No phones are connected to the hotspot host.")
        }
        var delivered = 0
        for (socket in recipients) {
            try {
                sendFrame(socket, frame)
                delivered++
            } catch (error: IOException) {
                removePeer(socket)
            }
        }
        if (delivered == 0 && !allowEmpty) throw IOException("No connected phones could receive the message.")
    }

    private suspend fun sendFrame(socket: Socket, frame: JSONObject) = withContext(Dispatchers.IO) {
        val bytes = frame.toString().toByteArray(Charsets.UTF_8)
        if (bytes.size !in 1..frameLimit) throw IOException("Message frame is too large.")
        val lock = writeLocks.computeIfAbsent(socket) { Mutex() }
        lock.withLock {
            val output = DataOutputStream(socket.getOutputStream())
            output.writeInt(bytes.size)
            output.write(bytes)
            output.flush()
        }
    }

    private fun removePeer(socket: Socket) {
        val removed = peers.remove(socket)
        val transfer = incomingImages.remove(socket)
        if (transfer?.holdsRelayLock == true) imageTransferMutex.unlock()
        messageSources.entries.removeAll { it.value === socket }
        runCatching { socket.close() }
        writeLocks.remove(socket)
        if (removed != null) {
            updateConnection()
            _events.tryEmit(TransportEvent.Disconnected("Phone ${removed.name} disconnected."))
        }
    }

    private fun disconnectHostSocket() {
        val socket = hostSocket
        hostSocket = null
        if (socket != null) {
            writeLocks.remove(socket)
            incomingImages.remove(socket)
            runCatching { socket.close() }
        }
        _participants.value = emptyList()
        updateConnection()
    }

    private fun updateConnection() {
        if (role == Role.CLIENT && hostSocket != null) {
            _participants.value = listOf(ConnectedPeer(HOST_PEER_ID, "Hotspot host"))
            _connection.value = TransportConnection(currentGroupId(), "Hotspot group")
        } else if (role == Role.HOST && peers.isNotEmpty()) {
            val participants = peers.values.sortedBy { it.name }
            _participants.value = participants
            _connection.value = TransportConnection(
                currentGroupId(),
                "Hotspot group (${participants.size} phones)"
            )
        } else {
            if (role != Role.CLIENT) _participants.value = emptyList()
            _connection.value = null
        }
    }

    companion object {
        const val PORT = 39471
        private const val HOST_ADDRESS = "0.0.0.0"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val JOIN_TIMEOUT_MS = 4_000
        private const val MAX_FRAME_SIZE = 64 * 1024
        private const val IMAGE_CHUNK_SIZE = 24 * 1024
        private const val MAX_PEERS = 8
        private const val DISCOVERY_PORT = 39472
        private const val DISCOVERY_PACKET_LIMIT = 512
        private const val DISCOVERY_RETRY_MS = 800
        private const val DISCOVERY_TIMEOUT_MS = 8_000L
        private const val GLOBAL_BROADCAST = "255.255.255.255"
        private const val MIN_KEYWORD_LENGTH = 3
        private const val MAX_KEYWORD_LENGTH = 32
        private const val HOST_PEER_ID = "hotspot-host"
        private const val HOST_NAME = "Host"
    }
}
