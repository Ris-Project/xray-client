package com.v2ray.ang.core

import com.jcraft.jsch.ChannelDirectTCPIP
import com.jcraft.jsch.Session
import com.v2ray.ang.AppConfig
import com.v2ray.ang.handler.ConnectionLogManager
import com.v2ray.ang.util.LogUtil
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

/**
 * Minimal SOCKS5 server that bridges every request through an SSH session as
 * "direct-tcpip" channels (the standard `ssh -D` behavior).
 *
 * The VPN/proxy stack of this app (hev tun2socks, root routing, proxy-only mode,
 * per-app proxy, LAN sharing) only talks to a local SOCKS5 port. When an SSH profile
 * is selected, this server takes that port over from the Xray core, so every run mode
 * keeps working unchanged:
 * - TCP CONNECT: a direct-tcpip channel per connection.
 * - UDP ASSOCIATE: SSH cannot carry UDP, so only DNS (port 53) is relayed, converted
 *   to DNS-over-TCP through a direct-tcpip channel to the requested resolver.
 *
 * Runs in the daemon process only, owned by [SshTunnelManager].
 */
class SshSocksServer(
    private val port: Int,
    private val socksUsername: String?,
    private val socksPassword: String?,
    private val sessionProvider: () -> Session?,
    private val uplink: AtomicLong,
    private val downlink: AtomicLong,
) {
    interface ManagedResource : AutoCloseable {
        /** Serves this resource until it ends; called on the SOCKS handler thread. */
        fun run()
    }

    private val serverSocket = ServerSocket()
    private val isStopped = AtomicBoolean(false)
    private val connectionIds = AtomicInteger(0)
    private val activeResources = ConcurrentHashMap<String, ManagedResource>()
    private val acceptExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "ssh-socks-accept").apply { isDaemon = true }
    }
    private val connectionExecutor = Executors.newCachedThreadPool { r ->
        Thread(r, "ssh-socks-conn-${connectionIds.incrementAndGet()}").apply { isDaemon = true }
    }

    val isBound: Boolean
        get() = !isStopped.get() && serverSocket.isBound && !serverSocket.isClosed

    /** Binds the listener to the local SOCKS port consumed by the tun/proxy stack. */
    fun bind() {
        serverSocket.reuseAddress = true
        serverSocket.bind(InetSocketAddress(AppConfig.LOOPBACK, port), 128)
        acceptExecutor.execute {
            while (!isStopped.get()) {
                try {
                    val client = serverSocket.accept()
                    client.tcpNoDelay = true
                    connectionExecutor.execute { handleClient(client) }
                } catch (e: Exception) {
                    if (!isStopped.get()) {
                        LogUtil.e(AppConfig.TAG, "SshSocksServer: accept failed", e)
                    }
                }
            }
        }
        LogUtil.i(AppConfig.TAG, "SshSocksServer: listening on ${AppConfig.LOOPBACK}:$port")
    }

    /** Closes the listener, every open bridge and every UDP relay. Idempotent. */
    fun close() {
        if (!isStopped.compareAndSet(false, true)) return
        try {
            serverSocket.close()
        } catch (_: Exception) {
        }
        activeResources.values.forEach { resource ->
            try {
                resource.close()
            } catch (_: Exception) {
            }
        }
        activeResources.clear()
        acceptExecutor.shutdownNow()
        connectionExecutor.shutdownNow()
        LogUtil.i(AppConfig.TAG, "SshSocksServer: closed")
    }

    // ── SOCKS5 handshake ─────────────────────────────────────────────────────────

    private fun handleClient(client: Socket) {
        var resource: ManagedResource? = null
        try {
            client.soTimeout = SOCKS_IDLE_TIMEOUT_MS
            val input = client.getInputStream()
            val output = client.getOutputStream()

            val greeting = readSocksHeader(input, 2)
            if (greeting == null || greeting[0] != SOCKS_VERSION) return
            val methods = readSocksHeader(input, greeting[1].toInt())
            if (methods == null) return
            if (!negotiateAuth(methods, input, output)) return

            val request = readSocksHeader(input, 3)
            if (request == null || request[0] != SOCKS_VERSION) return
            val target = readTargetAddress(input, request[3].toInt()) ?: return

            // The handshake is done; idle TCP control connections (UDP ASSOCIATE) must not time out.
            client.soTimeout = 0

            when (request[1].toInt()) {
                CMD_CONNECT -> {
                    val channel = openDirectChannel(target.first, target.second)
                    if (channel == null) {
                        reply(output, REPLY_CONNECTION_REFUSED, "", 0)
                        return
                    }
                    // BND.ADDR is informational for CONNECT; 0.0.0.0 avoids a needless lookup.
                    reply(output, REPLY_SUCCEEDED, "", 0)
                    resource = TcpBridge(client, channel, uplink, downlink)
                }

                CMD_UDP_ASSOCIATE -> {
                    val udpSocket = DatagramSocket(null)
                    udpSocket.reuseAddress = true
                    udpSocket.bind(InetSocketAddress(InetAddress.getByName(AppConfig.LOOPBACK), 0))
                    // The client sends its datagrams to the advertised loopback endpoint.
                    reply(output, REPLY_SUCCEEDED, AppConfig.LOOPBACK, udpSocket.localPort)
                    resource = UdpRelay(udpSocket, uplink, downlink)
                }

                else -> {
                    reply(output, REPLY_COMMAND_NOT_SUPPORTED, "", 0)
                    return
                }
            }

            val resourceKey = "conn-${connectionIds.incrementAndGet()}"
            activeResources[resourceKey] = resource
            try {
                resource.run()
            } finally {
                activeResources.remove(resourceKey)
            }
        } catch (e: Exception) {
            // A broken handshake or a dropped client is routine; nothing to recover here.
            LogUtil.d(AppConfig.TAG, "SshSocksServer: client handler ended: ${e.message}")
        } finally {
            resource?.let {
                try {
                    it.close()
                } catch (_: Exception) {
                }
            }
            try {
                client.close()
            } catch (_: Exception) {
            }
        }
    }

    /** Answers the SOCKS5 method negotiation, true when the client may continue. */
    private fun negotiateAuth(methods: ByteArray, input: InputStream, output: OutputStream): Boolean {
        val supportsNoAuth = methods.any { it.toInt() == METHOD_NO_AUTH }
        val supportsUserPass = methods.any { it.toInt() == METHOD_USER_PASS }
        return when {
            supportsNoAuth -> {
                output.write(byteArrayOf(SOCKS_VERSION, METHOD_NO_AUTH.toByte()))
                output.flush()
                true
            }
            supportsUserPass -> {
                output.write(byteArrayOf(SOCKS_VERSION, METHOD_USER_PASS.toByte()))
                output.flush()
                val header = readSocksHeader(input, 2) ?: return false
                val userLen = header[1].toInt()
                val user = readSocksHeader(input, userLen) ?: return false
                val passLen = readSocksHeader(input, 1) ?: return false
                val pass = readSocksHeader(input, passLen[0].toInt()) ?: return false
                val username = String(user, Charsets.ISO_8859_1)
                val password = String(pass, Charsets.ISO_8859_1)
                val ok = (socksUsername == null && socksPassword == null) ||
                        (username == socksUsername && password == socksPassword)
                output.write(byteArrayOf(0x01, (if (ok) 0x00 else 0x01).toByte()))
                output.flush()
                ok
            }

            else -> {
                output.write(byteArrayOf(SOCKS_VERSION, METHOD_INVALID.toByte()))
                output.flush()
                false
            }
        }
    }

    /** Reads ATYP + address + port after the fixed request header. */
    private fun readTargetAddress(input: InputStream, atyp: Int): Pair<String, Int>? {
        return when (atyp) {
            ATYP_IPV4 -> {
                val addr = readSocksHeader(input, 4) ?: return null
                val host = addr.joinToString(".") { (it.toInt() and 0xFF).toString() }
                val port = readSocksHeader(input, 2) ?: return null
                host to ((port[0].toInt() and 0xFF) shl 8 or (port[1].toInt() and 0xFF))
            }

            ATYP_DOMAIN -> {
                val len = readSocksHeader(input, 1) ?: return null
                val host = readSocksHeader(input, len[0].toInt())?.let { String(it, Charsets.ISO_8859_1) }
                    ?: return null
                val port = readSocksHeader(input, 2) ?: return null
                host to ((port[0].toInt() and 0xFF) shl 8 or (port[1].toInt() and 0xFF))
            }

            ATYP_IPV6 -> {
                val addr = readSocksHeader(input, 16) ?: return null
                val host = InetSocketAddress(InetAddress.getByAddress(addr), 0).address.hostAddress ?: return null
                val port = readSocksHeader(input, 2) ?: return null
                host to ((port[0].toInt() and 0xFF) shl 8 or (port[1].toInt() and 0xFF))
            }

            else -> null
        }
    }

    private fun reply(output: OutputStream, code: Int, host: String, port: Int) {
        val address = try {
            InetAddress.getByName(host.ifEmpty { "0.0.0.0" })
        } catch (_: Exception) {
            InetAddress.getByName("0.0.0.0")
        }
        val data = byteArrayOf(
            SOCKS_VERSION, code.toByte(), 0x00, ATYP_IPV4.toByte(),
        ) + address.address.slice(0 until 4).map { it.toByte() } +
                byteArrayOf(((port shr 8) and 0xFF).toByte(), (port and 0xFF).toByte())
        output.write(data)
        output.flush()
    }

    private fun readSocksHeader(input: InputStream, length: Int): ByteArray? {
        if (length <= 0) return ByteArray(0)
        val buf = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(buf, read, length - read)
            if (n < 0) return null
            read += n
        }
        return buf
    }

    // ── direct-tcpip bridging ────────────────────────────────────────────────────

    private fun openDirectChannel(host: String, port: Int): ChannelDirectTCPIP? {
        val session = sessionProvider()
        if (session == null || !session.isConnected) {
            LogUtil.w(
                AppConfig.TAG,
                "SshSocksServer: no live SSH session (reconnecting?) - refusing connect to $host:$port"
            )
            ConnectionLogManager.warn("SSH: sesi tidak aktif, koneksi ke $host:$port ditolak sesaat")
            return null
        }
        return try {
            val channel = session.openChannel("direct-tcpip") as ChannelDirectTCPIP
            channel.setHost(host)
            channel.setPort(port)
            channel.connect(CHANNEL_CONNECT_TIMEOUT_MS)
            channel
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "SshSocksServer: direct-tcpip to $host:$port failed: ${e.message}")
            ConnectionLogManager.error("SSH: server menolak forwarding ke $host:$port (${e.message?.take(60) ?: "unknown"})")
            null
        }
    }

    private fun pumpBytes(from: InputStream, to: OutputStream, counter: AtomicLong) {
        val buf = ByteArray(PUMP_BUFFER_SIZE)
        while (true) {
            val n = try {
                from.read(buf)
            } catch (_: Exception) {
                return
            }
            if (n < 0) return
            try {
                to.write(buf, 0, n)
                to.flush()
            } catch (_: Exception) {
                return
            }
            counter.addAndGet(n.toLong())
        }
    }

    // ── managed resources ────────────────────────────────────────────────────────

    /** One TCP CONNECT bridge: client socket <-> direct-tcpip channel. */
    private inner class TcpBridge(
        private val client: Socket,
        private val channel: ChannelDirectTCPIP,
        private val uplink: AtomicLong,
        private val downlink: AtomicLong,
    ) : ManagedResource {
        private val closed = AtomicBoolean(false)
        private val pumps = connectionExecutor.submit {
            pumpBytes(client.getInputStream(), channel.getOutputStream(), uplink)
        }

        override fun run() {
            // Remote -> client runs on this handler thread; client -> remote on the pump above.
            pumpBytes(channel.getInputStream(), client.getOutputStream(), downlink)
        }

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            pumps.cancel(true)
            try {
                channel.disconnect()
            } catch (_: Exception) {
            }
            try {
                client.close()
            } catch (_: Exception) {
            }
        }
    }

    /** One UDP ASSOCIATE: DNS datagrams relayed as DNS-over-TCP through SSH. */
    private inner class UdpRelay(
        private val udpSocket: DatagramSocket,
        private val uplink: AtomicLong,
        private val downlink: AtomicLong,
    ) : ManagedResource {
        private val closed = AtomicBoolean(false)
        private val dnsExecutor = Executors.newCachedThreadPool { r ->
            Thread(r, "ssh-socks-dns").apply { isDaemon = true }
        }

        override fun run() {
            val buf = ByteArray(UDP_BUFFER_SIZE)
            while (!closed.get()) {
                val packet = DatagramPacket(buf, buf.size)
                try {
                    udpSocket.receive(packet)
                } catch (_: Exception) {
                    return
                }
                handleDatagram(packet)
            }
        }

        private fun handleDatagram(packet: DatagramPacket) {
            val data = packet.data
            val len = packet.length
            if (len < 4) return
            val rsv = ((data[0].toInt() and 0xFF) shl 8) or (data[1].toInt() and 0xFF)
            val frag = data[2].toInt() and 0xFF
            if (rsv != 0 || frag != 0) return
            val atyp = data[3].toInt() and 0xFF
            var offset = 4
            val host: String
            when (atyp) {
                ATYP_IPV4 -> {
                    host = data.sliceArray(4 until 8).joinToString(".") { (it.toInt() and 0xFF).toString() }
                    offset = 8
                }

                ATYP_DOMAIN -> {
                    val hostLen = data[4].toInt() and 0xFF
                    host = String(data, 5, hostLen, Charsets.ISO_8859_1)
                    offset = 5 + hostLen
                }

                ATYP_IPV6 -> {
                    host = try {
                        InetAddress.getByAddress(data.sliceArray(4 until 20)).hostAddress ?: return
                    } catch (_: Exception) {
                        return
                    }
                    offset = 20
                }

                else -> return
            }
            if (offset + 2 > len) return
            val port = ((data[offset].toInt() and 0xFF) shl 8) or (data[offset + 1].toInt() and 0xFF)
            offset += 2
            val payload = data.sliceArray(offset until len)

            // Only DNS can be carried over SSH (no UDP channels): convert to DNS-over-TCP.
            if (port != DNS_PORT) return

            val sourceAddress = packet.address
            val sourcePort = packet.port
            // SOCKS5 UDP reply header echoes ATYP + address of the requested target.
            val addrHeader = when (atyp) {
                ATYP_IPV4 -> byteArrayOf(ATYP_IPV4.toByte()) + data.sliceArray(4 until 8)
                ATYP_DOMAIN -> byteArrayOf(ATYP_DOMAIN.toByte()) +
                        byteArrayOf((host.length).toByte()) + host.toByteArray(Charsets.ISO_8859_1)
                else -> byteArrayOf(ATYP_IPV6.toByte()) + data.sliceArray(4 until 20)
            }
            uplink.addAndGet(payload.size.toLong())
            dnsExecutor.execute {
                val response = dnsOverSsh(host, port, payload)
                if (response != null) {
                    downlink.addAndGet(response.size.toLong())
                    // RSV(2) FRAG(1) ATYP+ADDR(n) PORT(2) followed by the datagram.
                    val reply = ByteArray(5 + addrHeader.size + response.size)
                    System.arraycopy(addrHeader, 0, reply, 3, addrHeader.size)
                    reply[3 + addrHeader.size] = ((port shr 8) and 0xFF).toByte()
                    reply[4 + addrHeader.size] = (port and 0xFF).toByte()
                    response.copyInto(reply, 5 + addrHeader.size)
                    try {
                        udpSocket.send(DatagramPacket(reply, reply.size, sourceAddress, sourcePort))
                    } catch (_: Exception) {
                    }
                }
            }
        }

        /** One DNS query over a dedicated direct-tcpip channel, bounded in time. */
        private fun dnsOverSsh(host: String, port: Int, query: ByteArray): ByteArray? {
            var channel: ChannelDirectTCPIP? = null
            try {
                channel = openDirectChannel(host, port) ?: return null
                val output = channel.getOutputStream()
                val input = channel.getInputStream()

                val framed = ByteArray(query.size + 2)
                framed[0] = ((query.size shr 8) and 0xFF).toByte()
                framed[1] = (query.size and 0xFF).toByte()
                query.copyInto(framed, 2)

                val worker = dnsExecutor.submit(java.util.concurrent.Callable {
                    output.write(framed)
                    output.flush()
                    val header = ByteArray(2)
                    var read = 0
                    while (read < 2) {
                        val n = input.read(header, read, 2 - read)
                        if (n < 0) throw java.io.IOException("DNS channel closed")
                        read += n
                    }
                    val respLen = ((header[0].toInt() and 0xFF) shl 8) or (header[1].toInt() and 0xFF)
                    if (respLen <= 0 || respLen > MAX_DNS_RESPONSE_BYTES) throw java.io.IOException("Bad DNS length")
                    val response = ByteArray(respLen)
                    read = 0
                    while (read < respLen) {
                        val n = input.read(response, read, respLen - read)
                        if (n < 0) throw java.io.IOException("DNS channel closed")
                        read += n
                    }
                    response
                })
                return try {
                    worker.get(DNS_QUERY_TIMEOUT_MS, TimeUnit.MILLISECONDS)
                } catch (_: Exception) {
                    null
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "SshSocksServer: DNS relay to $host:$port failed: ${e.message}")
                return null
            } finally {
                try {
                    channel?.disconnect()
                } catch (_: Exception) {
                }
            }
        }

        override fun close() {
            if (!closed.compareAndSet(false, true)) return
            try {
                udpSocket.close()
            } catch (_: Exception) {
            }
            dnsExecutor.shutdownNow()
        }
    }

    companion object {
        private const val SOCKS_VERSION: Byte = 0x05
        private const val METHOD_NO_AUTH = 0x00
        private const val METHOD_USER_PASS = 0x02
        private const val METHOD_INVALID = 0xFF
        private const val CMD_CONNECT = 0x01
        private const val CMD_UDP_ASSOCIATE = 0x03
        private const val REPLY_SUCCEEDED = 0x00
        private const val REPLY_CONNECTION_REFUSED = 0x05
        private const val REPLY_COMMAND_NOT_SUPPORTED = 0x07
        private const val ATYP_IPV4 = 0x01
        private const val ATYP_DOMAIN = 0x03
        private const val ATYP_IPV6 = 0x04
        private const val DNS_PORT = 53
        private const val PUMP_BUFFER_SIZE = 16384
        private const val UDP_BUFFER_SIZE = 65536
        private const val MAX_DNS_RESPONSE_BYTES = 65535
        private const val CHANNEL_CONNECT_TIMEOUT_MS = 10_000
        private const val DNS_QUERY_TIMEOUT_MS = 5_000L
        private const val SOCKS_IDLE_TIMEOUT_MS = 30_000
    }
}
