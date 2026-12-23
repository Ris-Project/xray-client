package com.v2ray.ang.core

import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SocketFactory
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.util.LogUtil
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.Hashtable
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

    private var lastReportedUplink = 0L
    private var lastReportedDownlink = 0L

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
     * Delta of tunneled bytes since the previous call, following the Xray core's
     * reset-on-query stats semantics consumed by the speed notification.
     */
    fun consumeTrafficDelta(): Pair<Long, Long> {
        val up = uplinkCounter.get()
        val down = downlinkCounter.get()
        val deltaUp = if (up >= lastReportedUplink) up - lastReportedUplink else up
        val deltaDown = if (down >= lastReportedDownlink) down - lastReportedDownlink else down
        lastReportedUplink = up
        lastReportedDownlink = down
        return deltaUp to deltaDown
    }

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

        val jsch = JSch()
        val session = jsch.getSession(user, host, port)
        session.setPassword(password)
        val config = Hashtable<String, String>()
        // Host keys are not pinned for the admin's tunnel accounts (same as the SSH apps
        // users come from); the SSH transport itself is still encrypted and authenticated.
        config["StrictHostKeyChecking"] = "no"
        config["PreferredAuthentications"] = "password,keyboard-interactive"
        session.setConfig(config)
        session.setSocketFactory(ProtectingSocketFactory(::protectSocket))
        session.setServerAliveInterval(KEEPALIVE_INTERVAL_MS)
        session.setServerAliveCountMax(KEEPALIVE_COUNT_MAX)
        return session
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

    /** JSch socket factory that protects every socket before the first packet is sent. */
    private class ProtectingSocketFactory(
        private val protect: (Socket) -> Boolean,
    ) : SocketFactory {
        override fun createSocket(host: String, port: Int): Socket {
            val socket = Socket()
            protect(socket)
            socket.connect(InetSocketAddress(host, port), SOCKET_CONNECT_TIMEOUT_MS)
            return socket
        }

        override fun getInputStream(socket: Socket): InputStream = socket.getInputStream()

        override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()
    }

    @Volatile
    private var firstConnectError: String? = null

    private var firstConnectLatch = CountDownLatch(0)

    private const val SSH_DEFAULT_USER = "root"
    private const val FIRST_CONNECT_TIMEOUT_MS = 15_000L
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val SOCKET_CONNECT_TIMEOUT_MS = 15_000
    private const val CONNECTION_POLL_MS = 1_000L
    private const val RECONNECT_DELAY_MS = 5_000L
    private const val STOP_JOIN_TIMEOUT_MS = 3_000L
    private const val KEEPALIVE_INTERVAL_MS = 30_000
    private const val KEEPALIVE_COUNT_MAX = 3
    private const val MEASURE_TIMEOUT_S = 10L
}
