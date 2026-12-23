package com.v2ray.ang.core

import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SocketFactory
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.AdminSshAssetsManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.util.LogUtil
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.SequenceInputStream
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.Hashtable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Owns the SSH tunnel when an SSH profile is selected.
 *
 * Xray-core has no SSH outbound (the feature request was declined upstream), so SSH
 * profiles bypass the native core entirely: this manager authenticates to the SSH
 * server with JSch and serves the same local SOCKS5 port the Xray core would serve,
 * using [SshSocksServer] as the bridge. The VPN tun (hev), proxy-only mode and root
 * routing are unchanged - they only ever talk to the local SOCKS port.
 *
 * Payload mode (Indonesian tunnel-app style, admin files gratisproxy.txt and
 * gratispayload.txt): the SSH handshake runs through an HTTP edge. The socket factory
 * connects to the edge, injects the raw HTTP payload (with [crlf]/[host] placeholders
 * resolved) and consumes the HTTP response (e.g. "HTTP/1.1 101 Switching Protocols")
 * before the SSH handshake starts; SSH bytes that slipped in behind the headers are
 * pushed back in front of the stream. A config line that carries its own payload but
 * no proxy segment connects straight to the SSH host - its own edge (nginx websocket
 * upgrade, sslh, ...) opens the tunnel - while an edge that answers like a plain web
 * server (redirect/block page, e.g. a Cloudflare bug host) is rejected and the factory
 * automatically retries directly against the SSH host.
 *
 * Runs in the daemon process only. Lifecycle is driven from [CoreServiceManager],
 * so the daemon stays the single authority for "is the tunnel running".
 */
object SshTunnelManager {

    /** True while an SSH profile owns the local SOCKS port (cheap flag, safe in any process). */
    @Volatile
    private var sshMode = false

    private val running = AtomicBoolean(false)
    private val uplinkCounter = AtomicLong(0)
    private val downlinkCounter = AtomicLong(0)

    /** Incremented on every start/stop so a stale supervisor cannot keep a zombie session. */
    @Volatile
    private var supervisorGeneration = 0

    @Volatile
    private var currentSession: Session? = null

    @Volatile
    private var socksServer: SshSocksServer? = null

    @Volatile
    private var supervisorThread: Thread? = null

    @Volatile
    private var boundPort = 0

    fun isSshMode(): Boolean = sshMode

    /** The tunnel is "running" as soon as the SOCKS port is bound; brief SSH reconnects happen under it. */
    fun isBound(): Boolean = socksServer?.isBound == true

    fun isConnected(): Boolean = currentSession?.isConnected == true

    /**
     * Starts the tunnel: binds the local SOCKS port, then connects and authenticates to the
     * SSH server. Throws when the first connection attempt fails so the service start reports
     * a proper failure instead of staying silently broken.
     */
    @Throws(IOException::class)
    fun start(profile: ProfileItem) {
        check(!running.get()) { "SSH tunnel already running" }

        val port = SettingsManager.getSocksPort()
        boundPort = port
        val server = SshSocksServer(
            port = port,
            socksUsername = SettingsManager.getSocksUsername(),
            socksPassword = SettingsManager.getSocksPassword(),
            sessionProvider = { currentSession },
            uplink = uplinkCounter,
            downlink = downlinkCounter,
        )
        try {
            server.bind()
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "SshTunnelManager: failed to bind ${AppConfig.LOOPBACK}:$port", e)
            throw IOException("SSH tunnel bind failed: ${e.message ?: e.javaClass.simpleName}", e)
        }
        socksServer = server

        val latch = CountDownLatch(1)
        firstConnectError = null
        firstConnectLatch = latch
        supervisorGeneration += 1
        val generation = supervisorGeneration
        running.set(true)
        sshMode = true

        val thread = Thread { supervisorLoop(profile, generation, latch) }
        thread.name = "ssh-tunnel-supervisor"
        thread.isDaemon = true
        supervisorThread = thread
        thread.start()

        // Block the (daemon) start path only long enough to know the tunnel works.
        val connected = latch.await(FIRST_CONNECT_TIMEOUT_MS, TimeUnit.MILLISECONDS) &&
                currentSession?.isConnected == true
        if (!connected) {
            val detail = firstConnectError ?: "SSH connect timeout (${profile.server}:${profile.serverPort})"
            LogUtil.e(AppConfig.TAG, "SshTunnelManager: start failed: $detail")
            stop()
            throw IOException(detail)
        }
        LogUtil.i(AppConfig.TAG, "SshTunnelManager: tunnel established (SOCKS ${AppConfig.LOOPBACK}:$port)")
    }

    /** Tears the tunnel down. Idempotent, bounded in time so service stops never hang. */
    fun stop() {
        supervisorGeneration += 1
        running.set(false)
        sshMode = false
        socksServer?.close()
        socksServer = null
        try {
            currentSession?.disconnect()
        } catch (_: Exception) {
        }
        currentSession = null
        try {
            supervisorThread?.join(STOP_JOIN_TIMEOUT_MS)
        } catch (_: InterruptedException) {
        }
        supervisorThread = null
        boundPort = 0
        LogUtil.i(AppConfig.TAG, "SshTunnelManager: tunnel stopped")
    }

    /**
     * Monotonic tunneled byte totals. The 1s stats ticker in [CoreServiceManager] is the
     * single consumer that derives deltas, so the notification and the Stats tab share
     * one source of truth instead of resetting each other's counters.
     */
    fun getTotalUplink(): Long = uplinkCounter.get()

    fun getTotalDownlink(): Long = downlinkCounter.get()

    /**
     * Measures the HTTP delay of [url] through the tunnel's own SOCKS port, mirroring
     * what the core's measureDelay reports for Xray profiles (TLS handled by OkHttp).
     */
    fun measureDelay(url: String): Long {
        val server = socksServer ?: return -1L
        if (!server.isBound) return -1L

        val start = System.currentTimeMillis()
        try {
            val client = OkHttpClient.Builder()
                .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress(AppConfig.LOOPBACK, boundPort)))
                .connectTimeout(MEASURE_TIMEOUT_S, TimeUnit.SECONDS)
                .callTimeout(MEASURE_TIMEOUT_S, TimeUnit.SECONDS)
                .build()
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return -1L
            }
            return System.currentTimeMillis() - start
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "SshTunnelManager: measure delay failed: ${e.message}")
            return -1L
        }
    }

    // ── internals ────────────────────────────────────────────────────────────────

    /** Connects, reconnects and keeps the session alive while this generation owns the tunnel. */
    private fun supervisorLoop(profile: ProfileItem, generation: Int, firstConnect: CountDownLatch) {
        var firstAttempt = true
        while (running.get() && generation == supervisorGeneration) {
            try {
                val session = createSession(profile)
                try {
                    session.connect(CONNECT_TIMEOUT_MS)
                    if (generation != supervisorGeneration || !running.get()) {
                        // Stopped or superseded while connecting; drop this session silently.
                        return
                    }
                    currentSession = session
                    if (firstAttempt) {
                        firstConnectError = null
                        firstConnect.countDown()
                    }
                    while (running.get() && generation == supervisorGeneration && session.isConnected) {
                        Thread.sleep(CONNECTION_POLL_MS)
                    }
                } finally {
                    try {
                        session.disconnect()
                    } catch (_: Exception) {
                    }
                    if (currentSession === session) currentSession = null
                }
            } catch (e: Exception) {
                if (firstAttempt && generation == supervisorGeneration && firstConnect.count > 0L) {
                    firstConnectError = "${e.message ?: e.javaClass.simpleName} (${profile.server}:${profile.serverPort})"
                    firstConnect.countDown()
                }
                LogUtil.e(AppConfig.TAG, "SshTunnelManager: SSH session failed: ${e.message ?: e.javaClass.simpleName}")
            }
            firstAttempt = false
            if (running.get() && generation == supervisorGeneration) {
                try {
                    Thread.sleep(RECONNECT_DELAY_MS)
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    private fun createSession(profile: ProfileItem): Session {
        val host = profile.server.orEmpty()
        val port = profile.serverPort?.toIntOrNull() ?: 22
        val user = profile.username.orEmpty().ifEmpty { SSH_DEFAULT_USER }
        val password = profile.password.orEmpty()

        // Payload mode: a config with its own payload/proxy segments (the "account |
        // payload | proxy" line format) owns its edge; the admin's global files are the
        // fallback so old-style lines keep working unchanged. A per-config payload
        // WITHOUT a proxy segment tunnels straight to the SSH host - the SSH box itself
        // runs the HTTP edge - because a global bug proxy would only divert the
        // handshake to an unrelated host (a Cloudflare bug answers 301, then resets).
        val profileProxy = profile.sshProxy?.trim()?.takeIf { it.isNotEmpty() }?.let {
            AdminSshAssetsManager.parseProxy(it)
        }
        val profilePayload = profile.sshPayload?.trim()?.takeIf { it.isNotEmpty() }
        val rawPayload: String?
        val proxy: AdminSshAssetsManager.SshProxy?
        if (profilePayload != null) {
            rawPayload = profilePayload
            proxy = profileProxy
        } else {
            rawPayload = AdminSshAssetsManager.getPayload()
            proxy = profileProxy ?: AdminSshAssetsManager.getProxy()
        }

        val jsch = JSch()
        val session = jsch.getSession(user, host, port)
        session.setPassword(password)
        val config = Hashtable<String, String>()
        // Host keys are not pinned for the admin's tunnel accounts (same as the SSH apps
        // users come from); the SSH transport itself is still encrypted and authenticated.
        config["StrictHostKeyChecking"] = "no"
        config["PreferredAuthentications"] = "password,keyboard-interactive"
        session.setConfig(config)
        session.setSocketFactory(
            TunnelingSocketFactory(
                sshHost = host,
                sshPort = port,
                sshUser = user,
                sshPass = password,
                proxy = proxy,
                rawPayload = rawPayload,
                protect = ::protectSocket,
            )
        )
        session.setServerAliveInterval(KEEPALIVE_INTERVAL_MS)
        session.setServerAliveCountMax(KEEPALIVE_COUNT_MAX)
        return session
    }

    /**
     * JSch socket factory that realizes the payload mode: connects through the bug/proxy
     * edge when one is configured (retrying directly against the SSH host when the edge
     * turns out to be a plain web server), injects the raw payload, consumes the HTTP
     * handshake response, and protects every socket from the VPN/root routing.
     */
    private class TunnelingSocketFactory(
        private val sshHost: String,
        private val sshPort: Int,
        private val sshUser: String,
        private val sshPass: String,
        private val proxy: AdminSshAssetsManager.SshProxy?,
        private val rawPayload: String?,
        private val protect: (Socket) -> Boolean,
    ) : SocketFactory {

        /** Verdict of the payload/response exchange with one edge. */
        private enum class EdgeOutcome { TUNNELED, SILENT, REJECTED }

        /** SSH bytes that arrived behind the HTTP response headers, replayed to JSch first. */
        private val pushback = ConcurrentHashMap<Socket, ByteArray>()

        override fun createSocket(host: String, port: Int): Socket {
            // Payload mode routes through the bug/proxy edge instead of the SSH host.
            if (proxy != null) {
                try {
                    return openEdge(proxy.host, proxy.port)
                } catch (e: IOException) {
                    // The edge answered like a plain HTTP server (redirect/block page) or
                    // refused us: it cannot carry the tunnel. Retry directly against the
                    // SSH host, whose own edge (nginx websocket upgrade, sslh, ...) can.
                    LogUtil.w(
                        AppConfig.TAG,
                        "SshTunnelManager: edge ${proxy.host}:${proxy.port} unusable (${e.message}); retrying direct to $sshHost:$sshPort"
                    )
                }
            }
            return openEdge(sshHost, sshPort)
        }

        /** Opens [host:port], injects the payload and consumes the handshake response. Throws [IOException] when the edge cannot carry the tunnel. */
        private fun openEdge(host: String, port: Int): Socket {
            val socket = Socket()
            protect(socket)
            try {
                socket.connect(InetSocketAddress(host, port), SOCKET_CONNECT_TIMEOUT_MS)
                if (injectPayload(socket) == EdgeOutcome.REJECTED) {
                    throw IOException("edge $host:$port answered like a web server, not a tunnel")
                }
                return socket
            } catch (e: IOException) {
                closeQuietly(socket)
                throw e
            } catch (e: Exception) {
                closeQuietly(socket)
                throw IOException("connect $host:$port failed: ${e.message ?: e.javaClass.simpleName}", e)
            }
        }

        /**
         * Sends the payload (split parts one by one when it contains [split]) and reads
         * the HTTP handshake response. The response headers are consumed here - they must
         * never reach JSch, which expects the SSH version banner as the very first bytes -
         * and only SSH bytes that arrived behind the headers are pushed back in front of
         * the stream. A silent edge (no HTTP answer at all, e.g. an sslh probe waiting for
         * the client banner) is accepted after a short grace window.
         */
        private fun injectPayload(socket: Socket): EdgeOutcome {
            val payload = rawPayload ?: return EdgeOutcome.SILENT
            try {
                val parts = AdminSshAssetsManager.resolvePayloadParts(
                    raw = payload,
                    host = sshHost,
                    port = sshPort,
                    user = sshUser,
                    pass = sshPass,
                    proxy = proxy,
                )
                val output = socket.getOutputStream()
                parts.forEachIndexed { index, part ->
                    if (index > 0) {
                        // Tunnel-app style: pause between the split parts so the bug edge
                        // answers the first request before the second one arrives.
                        Thread.sleep(SPLIT_SEND_DELAY_MS)
                    }
                    output.write(part)
                    output.flush()
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "SshTunnelManager: payload send failed: ${e.message}")
                return EdgeOutcome.REJECTED
            }

            val captured = java.io.ByteArrayOutputStream()
            val input = socket.getInputStream()
            val buffer = ByteArray(PUSHBACK_READ_BUFFER)
            val deadline = System.currentTimeMillis() + PAYLOAD_RESPONSE_TIMEOUT_MS
            try {
                // Short grace window for the first byte: an edge that will answer answers
                // immediately, while a probe-style edge waits for the SSH banner instead.
                socket.setSoTimeout(PAYLOAD_RESPONSE_GRACE_MS.toInt())
                while (System.currentTimeMillis() < deadline) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    socket.setSoTimeout((deadline - System.currentTimeMillis()).coerceAtLeast(1L).toInt())
                    captured.write(buffer, 0, n)
                    val soFar = captured.toString("ISO-8859-1")
                    val headerEnd = soFar.indexOf("\r\n\r\n")
                    if (headerEnd >= 0) {
                        // Full HTTP response: the tunnel opens right after these headers.
                        val headers = soFar.substring(0, headerEnd)
                        val after = soFar.substring(headerEnd + 4)
                        val status = Regex("(?i)^HTTP/[0-9.]+\\s+(\\d{3})").find(headers)
                            ?.groupValues?.get(1)?.toIntOrNull()
                        if (status != null && (status == 101 || status in 200..299)) {
                            if (after.isNotEmpty()) {
                                pushback[socket] = after.toByteArray(Charsets.ISO_8859_1)
                            }
                            LogUtil.i(AppConfig.TAG, "SshTunnelManager: tunnel opened (HTTP $status, ${captured.size()} response bytes)")
                            return EdgeOutcome.TUNNELED
                        }
                        LogUtil.e(AppConfig.TAG, "SshTunnelManager: edge answered HTTP $status instead of a tunnel")
                        return EdgeOutcome.REJECTED
                    }
                    if (soFar.startsWith("SSH-")) {
                        // No HTTP edge in between: the server itself started the SSH banner.
                        pushback[socket] = captured.toByteArray()
                        return EdgeOutcome.TUNNELED
                    }
                }
            } catch (e: Exception) {
                // A read timeout simply ends the response phase; decide from what arrived.
                LogUtil.d(AppConfig.TAG, "SshTunnelManager: payload response phase ended: ${e.message}")
            } finally {
                try {
                    // Never leak a read timeout into the SSH handshake phase.
                    socket.setSoTimeout(0)
                } catch (_: Exception) {
                }
            }
            return if (captured.size() == 0) EdgeOutcome.SILENT else EdgeOutcome.REJECTED
        }

        private fun closeQuietly(socket: Socket) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }

        override fun getInputStream(socket: Socket): InputStream {
            val pre = pushback.remove(socket) ?: ByteArray(0)
            return if (pre.isEmpty()) {
                socket.getInputStream()
            } else {
                SequenceInputStream(ByteArrayInputStream(pre), socket.getInputStream())
            }
        }

        override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()
    }

    /**
     * Marks the tunnel's outbound socket to bypass the VPN/root routing, so the SSH
     * connection cannot loop back into the tunnel it feeds.
     */
    private fun protectSocket(socket: Socket): Boolean = try {
        CoreServiceManager.serviceControl?.get()?.vpnProtect(socket) ?: false
    } catch (e: Exception) {
        LogUtil.e(AppConfig.TAG, "SshTunnelManager: socket protection failed: ${e.message}")
        false
    }

    @Volatile
    private var firstConnectError: String? = null

    private var firstConnectLatch = CountDownLatch(0)

    private const val SSH_DEFAULT_USER = "root"
    private const val FIRST_CONNECT_TIMEOUT_MS = 20_000L
    private const val CONNECT_TIMEOUT_MS = 25_000
    private const val SOCKET_CONNECT_TIMEOUT_MS = 15_000
    private const val CONNECTION_POLL_MS = 1_000L
    private const val RECONNECT_DELAY_MS = 5_000L
    private const val STOP_JOIN_TIMEOUT_MS = 3_000L
    private const val KEEPALIVE_INTERVAL_MS = 30_000
    private const val KEEPALIVE_COUNT_MAX = 3
    private const val MEASURE_TIMEOUT_S = 10L
    private const val PUSHBACK_READ_BUFFER = 4096
    private const val PAYLOAD_RESPONSE_TIMEOUT_MS = 10_000L
    private const val PAYLOAD_RESPONSE_GRACE_MS = 1_500L
    private const val SPLIT_SEND_DELAY_MS = 700L
}
