package com.v2ray.ang.core

import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.SocketFactory
import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.handler.AdminSshAssetsManager
import com.v2ray.ang.handler.ConnectionLogManager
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
import java.util.concurrent.atomic.AtomicReference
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
 * resolved) and consumes the HTTP responses before the SSH handshake starts; SSH bytes
 * that slipped in behind the headers are pushed back in front of the stream. Tunnel-app
 * payloads chain several requests (bug host first, websocket upgrade second), so every
 * web answer in between is discarded and the first 101/2xx response opens the tunnel -
 * a payload that never upgrades (redirect/block page only, e.g. a dead bug host) is
 * rejected and the factory automatically retries directly against the SSH host.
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

    /** Edges whose tunnel opened (HTTP 101) but whose SSH data path died afterwards, until the ban expires. */
    private val deadEdges = ConcurrentHashMap<String, Long>()

    /** The edge that produced the socket of the most recent connect attempt ("host:port"). */
    private val lastOpenedEdge = AtomicReference<String?>(null)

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

        // Route JSch's own handshake trace (version exchange, KEX proposals, auth) into
        // our log once - the tunnel-app "debug mode" view of what the SSH session does.
        if (jschLoggerAttached.compareAndSet(false, true)) {
            try {
                JSch.setLogger(object : com.jcraft.jsch.Logger {
                    override fun isEnabled(level: Int): Boolean =
                        level >= com.jcraft.jsch.Logger.INFO

                    override fun log(level: Int, message: String) {
                        LogUtil.i(AppConfig.TAG, "JSch: $message")
                    }
                })
            } catch (e: Exception) {
                LogUtil.w(AppConfig.TAG, "SshTunnelManager: JSch logger attach failed: ${e.message}")
            }
        }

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
        lastSshError = null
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

    /** Last time a dead data path forced a redial, so one broken target cannot reconnect-storm. */
    @Volatile
    private var lastDataPathResetAt = 0L

    /**
     * Called when the tunnel is up and authenticated but the data path proves dead
     * (every connection-test URL failed). Free-SSH websocket edges sometimes answer
     * the handshake and even the login, then choke on the forwarded traffic. HTTP
     * Custom behaves the same way here: drop the session and dial again, which also
     * rotates to the next bug/edge in the list. Throttled so a permanently broken
     * network cannot churn the server.
     */
    fun reportDataPathFailure() {
        if (!running.get()) return
        val now = System.currentTimeMillis()
        if (now - lastDataPathResetAt < DATA_PATH_RESET_THROTTLE_MS) return
        lastDataPathResetAt = now
        LogUtil.w(AppConfig.TAG, "SshTunnelManager: data path dead while session is up - forcing redial")
        ConnectionLogManager.warn("SSH: jalur data mati meski login OK, dial ulang tunnel ...")
        try {
            currentSession?.disconnect()
        } catch (_: Exception) {
        }
    }

    /**
     * Measures the HTTP delay of [url] through the tunnel's own SOCKS port, mirroring
     * what the core's measureDelay reports for Xray profiles (TLS handled by OkHttp).
     * Throws with the concrete reason on failure - the caller turns that into the
     * visible "Connection test failed" detail, so a dead tunnel never surfaces as the
     * empty "no details available" message again.
     */
    fun measureDelay(url: String): Long {
        val server = socksServer
        if (server == null || !server.isBound) {
            throw IOException(
                "SSH tunnel is not up (SOCKS port not listening)" +
                        (lastSshError?.let { " - last SSH error: $it" } ?: " - still connecting")
            )
        }

        val start = System.currentTimeMillis()
        try {
            val client = OkHttpClient.Builder()
                .proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress(AppConfig.LOOPBACK, boundPort)))
                .connectTimeout(MEASURE_TIMEOUT_S, TimeUnit.SECONDS)
                .callTimeout(MEASURE_TIMEOUT_S, TimeUnit.SECONDS)
                .build()
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IOException("test URL answered HTTP ${response.code} through the tunnel")
                }
            }
            return System.currentTimeMillis() - start
        } catch (e: IOException) {
            val hint = if (currentSession?.isConnected != true) {
                " (SSH session down${lastSshError?.let { ": $it" } ?: ""})"
            } else {
                ""
            }
            throw IOException("${e.message ?: e.javaClass.simpleName}$hint", e)
        } catch (e: Exception) {
            throw IOException("${e.javaClass.simpleName}: ${e.message ?: "no details"}", e)
        }
    }

    // ── internals ────────────────────────────────────────────────────────────────

    /** Connects, reconnects and keeps the session alive while this generation owns the tunnel. */
    private fun supervisorLoop(profile: ProfileItem, generation: Int, firstConnect: CountDownLatch) {
        var firstAttempt = true
        var attempt = 0
        while (running.get() && generation == supervisorGeneration) {
            try {
                val session = createSession(profile, attempt)
                LogUtil.i(
                    AppConfig.TAG,
                    "SshTunnelManager: connect attempt #${attempt + 1} to ${profile.server}:${profile.serverPort} starting"
                )
                try {
                    session.connect(CONNECT_TIMEOUT_MS)
                    if (generation != supervisorGeneration || !running.get()) {
                        // Stopped or superseded while connecting; drop this session silently.
                        return
                    }
                    currentSession = session
                    lastSshError = null
                    // This edge carried a full SSH login: it is healthy, lift any earlier ban.
                    lastOpenedEdge.get()?.let { deadEdges.remove(it) }
                    LogUtil.i(
                        AppConfig.TAG,
                        "SshTunnelManager: SSH session up (attempt #${attempt + 1}, ${profile.server}:${profile.serverPort})"
                    )
                    ConnectionLogManager.ok("SSH: koneksi berhasil - login ${profile.username.orEmpty().ifEmpty { SSH_DEFAULT_USER }} OK (${profile.server}:${profile.serverPort})")
                    // HTTP Custom style proof of connection: the server's SSH version
                    // banner appears in the log the moment the session is up ("kalo
                    // konek langsung muncul banner SSH"), e.g. SSH-2.0-OpenSSH_8.9p1.
                    val sshBanner = runCatching { session.serverVersion }.getOrNull()?.trim().orEmpty()
                    ConnectionLogManager.ok(
                        if (sshBanner.isNotEmpty()) "Banner SSH: $sshBanner"
                        else "Banner SSH: tidak terbaca dari server"
                    )
                    if (firstAttempt) {
                        firstConnectError = null
                        firstConnect.countDown()
                    }
                    while (running.get() && generation == supervisorGeneration && session.isConnected) {
                        Thread.sleep(CONNECTION_POLL_MS)
                    }
                    LogUtil.w(
                        AppConfig.TAG,
                        "SshTunnelManager: SSH session dropped (${profile.server}:${profile.serverPort}); reconnecting"
                    )
                    ConnectionLogManager.warn("SSH: sesi terputus, menghubungkan ulang ...")
                } finally {
                    try {
                        session.disconnect()
                    } catch (_: Exception) {
                    }
                    if (currentSession === session) currentSession = null
                }
            } catch (e: Exception) {
                val raw = "${e.javaClass.simpleName}: ${e.message?.takeUnless { it.isBlank() } ?: "no details"}"
                val detail = describeSshFailure(e, raw)
                if (firstAttempt && generation == supervisorGeneration && firstConnect.count > 0L) {
                    firstConnectError = "$detail (${profile.server}:${profile.serverPort})"
                    firstConnect.countDown()
                }
                lastSshError = detail
                LogUtil.e(
                    AppConfig.TAG,
                    "SshTunnelManager: SSH connect attempt #${attempt + 1} failed: $detail (${profile.server}:${profile.serverPort})"
                )
                // The edge that just failed during the SSH handshake opened a tunnel that
                // could not carry SSH data (e.g. a websocket bug that answers 101 and then
                // resets binary traffic). Ban it for a while so the next attempt starts
                // somewhere else instead of repeating the same reset forever.
                lastOpenedEdge.get()?.let { key ->
                    deadEdges[key] = System.currentTimeMillis() + EDGE_BAN_MS
                    LogUtil.w(AppConfig.TAG, "SshTunnelManager: edge $key banned for ${EDGE_BAN_MS / 1000}s (SSH handshake died on it)")
                    ConnectionLogManager.warn("Edge $key ditandai bermasalah, mencoba jalur lain berikutnya")
                }
            }
            firstAttempt = false
            attempt++
            if (running.get() && generation == supervisorGeneration) {
                LogUtil.i(AppConfig.TAG, "SshTunnelManager: next connect attempt in ${RECONNECT_DELAY_MS / 1000}s")
                try {
                    Thread.sleep(RECONNECT_DELAY_MS)
                } catch (_: InterruptedException) {
                }
            }
        }
    }

    /**
     * Turns the low-level JSch/socket exception into one clear Indonesian sentence that
     * says WHAT is broken and WHO fixes it, with the raw exception kept in brackets as
     * the technical detail (also still logged verbatim). This is the text the red popup
     * on a failed start shows, so "JSchException: Auth fail for methods ..." becomes an
     * instruction the admin can act on instead of library jargon.
     */
    private fun describeSshFailure(e: Exception, raw: String): String {
        val msg = (e.message ?: "").lowercase()
        return when {
            // JSch: "Auth fail for methods 'publickey,password'" - the handshake reached
            // the real server, so the tunnel works but the account is rejected.
            e is com.jcraft.jsch.JSchException && msg.contains("auth fail") ->
                "Akun SSH ditolak server: username/password salah atau akun sudah expired/dihapus. " +
                        "Tunnel berfungsi - admin perlu memperbarui akun SSH asli di file config " +
                        "(configs/gratisssh.txt). Detail: $raw"
            e is com.jcraft.jsch.JSchException && (msg.contains("timeout") || msg.contains("session is down")) ->
                "Server SSH tidak merespons (timeout): bug/proxy diblok carrier atau server SSH mati. Detail: $raw"
            msg.contains("auth fail") ->
                "Login SSH gagal (auth ditolak server): cek username/password akun. Detail: $raw"
            msg.contains("connection refused") ->
                "Server SSH menolak koneksi: port salah atau service SSH/edge di server mati. Detail: $raw"
            msg.contains("connection reset") || msg.contains("socket closed") ->
                "Koneksi diputus saat handshake: bug/payload tidak lagi membuka tunnel di server ini. Detail: $raw"
            msg.contains("unknownhost") || msg.contains("unable to resolve") || msg.contains("hostname") ->
                "Hostname SSH tidak ditemukan (DNS gagal): periksa host akun di file config. Detail: $raw"
            msg.contains("broken pipe") || msg.contains("eofexception") ->
                "Tunnel tertutup sebelum login selesai: edge/bug menutup koneksi. Detail: $raw"
            else -> raw
        }
    }

    private fun createSession(profile: ProfileItem, attempt: Int): Session {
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
        val fallbackProxies: List<AdminSshAssetsManager.SshProxy>
        // Global bug list rotated by attempt, so a dead bug host heals itself by
        // moving to the next entry instead of hammering the same one.
        val globalProxies = AdminSshAssetsManager.getAllProxies().rotate(attempt)
        if (profilePayload != null) {
            rawPayload = profilePayload
            proxy = profileProxy
            // A config that dials a bug edge gets the global bugs as fallback edges
            // before the direct route, so one dead/blocked entry cannot kill it.
            // Payload-only configs (no proxy segment) keep tunneling straight to the
            // SSH host - its own HTTP edge serves the upgrade - unchanged.
            fallbackProxies = if (profileProxy != null) {
                globalProxies.filter { it != profileProxy }
            } else {
                emptyList()
            }
        } else {
            rawPayload = AdminSshAssetsManager.getPayload()
            proxy = profileProxy ?: globalProxies.firstOrNull()
            fallbackProxies = globalProxies.filter { it != proxy }
        }
        LogUtil.i(
            AppConfig.TAG,
            "SshTunnelManager: mode: " + when {
                proxy != null -> "payload via bug ${proxy.host}:${proxy.port} (attempt #${attempt + 1}, " +
                        "${fallbackProxies.size} fallback bug(s))"
                rawPayload != null -> "payload direct to $host:$port (no bug configured)"
                else -> "plain direct $host:$port (no payload)"
            }
        )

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
                primaryProxy = proxy,
                fallbackProxies = fallbackProxies,
                rawPayload = rawPayload,
                attempt = attempt,
                protect = ::protectSocket,
            )
        )
        session.setServerAliveInterval(KEEPALIVE_INTERVAL_MS)
        session.setServerAliveCountMax(KEEPALIVE_COUNT_MAX)
        return session
    }

    /**
     * JSch socket factory that realizes the payload mode: connects through the bug/proxy
     * edges when any are configured (walking the whole bug chain before falling back
     * directly against the SSH host when every edge turns out to be a plain web server),
     * injects the raw payload, consumes the HTTP handshake response, and protects every
     * socket from the VPN/root routing.
     */
    private class TunnelingSocketFactory(
        private val sshHost: String,
        private val sshPort: Int,
        private val sshUser: String,
        private val sshPass: String,
        private val primaryProxy: AdminSshAssetsManager.SshProxy?,
        private val fallbackProxies: List<AdminSshAssetsManager.SshProxy>,
        private val rawPayload: String?,
        private val attempt: Int = 0,
        private val protect: (Socket) -> Boolean,
    ) : SocketFactory {

        /** Verdict of the payload/response exchange with one edge. */
        private enum class EdgeOutcome { TUNNELED, SILENT, REJECTED }

        /** SSH bytes that arrived behind the HTTP response headers, replayed to JSch first. */
        private val pushback = ConcurrentHashMap<Socket, ByteArray>()

        override fun createSocket(host: String, port: Int): Socket {
            // Payload mode routes through the bug/proxy edges instead of the SSH host:
            // the configured edge first, then the global bug list, then direct.
            val edges = buildList {
                primaryProxy?.let { add(it) }
                fallbackProxies.forEach { if (it != primaryProxy) add(it) }
            }
            // Rotate the healthy edges by attempt, so every reconnect starts at another
            // entry and one dead bug cannot pin the tunnel. Edges whose tunnel opened but
            // whose SSH data path died (websocket bug answering 101 and then resetting
            // binary traffic) are pushed to the very back until their ban expires.
            val now = System.currentTimeMillis()
            val healthy = edges.filter { (deadEdges[it.edgeKey()] ?: 0L) < now }
            val banned = edges.filter { (deadEdges[it.edgeKey()] ?: 0L) >= now }
            val ordered = healthy.rotate(attempt) + banned
            ordered.forEachIndexed { index, edge ->
                try {
                    val socket = openEdge(edge.host, edge.port, edge)
                    lastOpenedEdge.set(edge.edgeKey())
                    return socket
                } catch (e: IOException) {
                    // The edge answered like a plain HTTP server (redirect/block page) or
                    // refused us: it cannot carry the tunnel. Walk the remaining bug list,
                    // then retry directly against the SSH host, whose own edge (nginx
                    // websocket upgrade, sslh, ...) can.
                    val next = if (index < ordered.lastIndex || banned.isNotEmpty()) {
                        "trying next bug"
                    } else {
                        "retrying direct to $sshHost:$sshPort"
                    }
                    LogUtil.w(
                        AppConfig.TAG,
                        "SshTunnelManager: edge ${edge.host}:${edge.port} unusable (${e.message}); $next"
                    )
                }
            }
            val socket = openEdge(sshHost, sshPort, null)
            lastOpenedEdge.set("$sshHost:$sshPort")
            return socket
        }

        /** Opens [host:port], injects the payload and consumes the handshake response. Throws [IOException] when the edge cannot carry the tunnel. */
        private fun openEdge(host: String, port: Int, edge: AdminSshAssetsManager.SshProxy?): Socket {
            val socket = Socket()
            protect(socket)
            ConnectionLogManager.log("TCP: menghubungkan $host:$port ...")
            try {
                LogUtil.i(AppConfig.TAG, "SshTunnelManager: TCP connecting to edge $host:$port ...")
                socket.connect(InetSocketAddress(host, port), SOCKET_CONNECT_TIMEOUT_MS)
                LogUtil.i(AppConfig.TAG, "SshTunnelManager: TCP connected to edge $host:$port")
                ConnectionLogManager.ok("TCP: tersambung ke $host:$port")
                val parts = resolveParts(edge)
                var live: Socket = socket
                if (needsTls(port)) {
                    live = wrapTls(socket, sniHostFor(host, parts))
                }
                if (injectPayload(live, parts) == EdgeOutcome.REJECTED) {
                    ConnectionLogManager.warn("Edge $host:$port menjawab seperti web biasa, bukan tunnel")
                    throw IOException("edge $host:$port answered like a web server, not a tunnel")
                }
                return live
            } catch (e: IOException) {
                closeQuietly(socket)
                throw e
            } catch (e: Exception) {
                closeQuietly(socket)
                throw IOException("connect $host:$port failed: ${e.message ?: e.javaClass.simpleName}", e)
            }
        }

        /** SSL/TLS mode (HTTP Custom's "SSL/TLS" checkbox): every 443 edge speaks TLS first, and an [ssl] marker in the payload forces it too. */
        private fun needsTls(port: Int): Boolean =
            port == TLS_PORT || rawPayload?.contains(PAYLOAD_SSL_MARKER, ignoreCase = true) == true

        /** SNI for the TLS handshake: the connect host, or - when it is a bare IP (bug lists are mostly IPs) - the payload's first Host header. */
        private fun sniHostFor(host: String, parts: List<ByteArray>): String {
            val isIp = host.matches(Regex("\\d{1,3}(\\.\\d{1,3}){3}"))
            if (!isIp) return host
            val firstHost = parts.asSequence()
                .map { it.toString(Charsets.ISO_8859_1) }
                .mapNotNull { Regex("(?im)^Host:\\s*(\\S+?)(:\\d+)?\\s*$").find(it)?.groupValues?.get(1) }
                .firstOrNull()
            return firstHost ?: host
        }

        /**
         * Wraps the just-connected TCP socket in TLS with the given SNI. Certificates are
         * not verified - tunnel bugs present arbitrary certificates, and the SSH transport
         * on top is the layer that actually authenticates and encrypts the tunnel traffic
         * (same trust model as HTTP Custom's SSL/TLS mode).
         */
        private fun wrapTls(socket: Socket, sniHost: String): Socket {
            try {
                LogUtil.i(AppConfig.TAG, "SshTunnelManager: TLS handshake starting (SNI $sniHost) ...")
                ConnectionLogManager.log("SSL/TLS: handshake ke $sniHost ...")
                socket.soTimeout = TLS_HANDSHAKE_TIMEOUT_MS
                val context = javax.net.ssl.SSLContext.getInstance("TLS")
                context.init(
                    null,
                    arrayOf<javax.net.ssl.TrustManager>(
                        object : javax.net.ssl.X509TrustManager {
                            override fun checkClientTrusted(chain: Array<java.security.cert.X509Certificate>, authType: String) {}
                            override fun checkServerTrusted(chain: Array<java.security.cert.X509Certificate>, authType: String) {}
                            override fun getAcceptedIssuers(): Array<java.security.cert.X509Certificate> = arrayOf()
                        }
                    ),
                    null,
                )
                val ssl = context.socketFactory.createSocket(
                    socket,
                    socket.inetAddress?.hostAddress ?: sniHost,
                    socket.port,
                    true,
                ) as javax.net.ssl.SSLSocket
                val params = ssl.sslParameters
                params.serverNames = listOf(javax.net.ssl.SNIHostName(sniHost))
                params.endpointIdentificationAlgorithm = null
                ssl.sslParameters = params
                ssl.startHandshake()
                ssl.soTimeout = 0
                LogUtil.i(
                    AppConfig.TAG,
                    "SshTunnelManager: TLS handshake OK (SNI $sniHost, ${ssl.session.protocol} ${ssl.session.cipherSuite})"
                )
                ConnectionLogManager.ok("SSL/TLS: handshake OK (${ssl.session.protocol})")
                return ssl
            } catch (e: Exception) {
                throw IOException("TLS handshake with $sniHost failed: ${e.message ?: e.javaClass.simpleName}", e)
            }
        }

        /** Resolves the payload once per edge attempt so the SNI pick and the injection share the same parts; the placeholders resolve against the edge being dialed. */
        private fun resolveParts(edge: AdminSshAssetsManager.SshProxy?): List<ByteArray> {
            val payload = rawPayload ?: return emptyList()
            return try {
                AdminSshAssetsManager.resolvePayloadParts(
                    raw = payload,
                    host = sshHost,
                    port = sshPort,
                    user = sshUser,
                    pass = sshPass,
                    proxy = edge,
                )
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "SshTunnelManager: payload resolve failed: ${e.message}")
                throw IOException("payload resolve failed: ${e.message ?: e.javaClass.simpleName}", e)
            }
        }

        /**
         * Sends the resolved payload ([split] parts one by one) and decides from the HTTP responses
         * whether the tunnel opened. Tunnel-app payloads chain several requests behind one
         * another (bug host request first, websocket upgrade second), so the edge answers
         * several responses in a row: every web answer (301 redirect, 400/403 page, ...) is
         * read and discarded, and the first 101/2xx response opens the tunnel. The remaining
         * [split] parts are only sent while no response has opened the tunnel yet, so
         * trailing filler (e.g. "[split]HTTP/ 1[crlf][crlf]") never lands inside the open
         * tunnel. The response headers are consumed here - they must never reach JSch,
         * which expects the SSH version banner as the very first bytes - and only SSH bytes
         * that arrived behind the headers are pushed back in front of the stream; duplicate
         * upgrade answers (a server that answers every pipelined request with its own 101)
         * are stripped off the pushback too. An edge that answers like a plain web server
         * and never upgrades (redirect/block page, e.g. a Cloudflare bug host) is rejected
         * and the factory automatically retries directly against the SSH host, while an
         * edge that never answers at all (sslh probe waiting for the SSH banner) is
         * accepted after the grace window without sending further payload parts.
         */
        private fun injectPayload(socket: Socket, parts: List<ByteArray>): EdgeOutcome {
            if (parts.isEmpty()) return EdgeOutcome.SILENT

            val input = socket.getInputStream()
            val output = socket.getOutputStream()
            var sawResponseBytes = false
            LogUtil.i(AppConfig.TAG, "SshTunnelManager: payload resolved: ${parts.size} part(s)")
            if (parts.isNotEmpty()) {
                ConnectionLogManager.log("Payload: mengirim ${parts.size} bagian ...")
            }
            try {
                parts.forEachIndexed { index, part ->
                    if (index > 0) {
                        // Tunnel-app style: pause between the split parts so the bug edge
                        // answers the previous request before the next one arrives.
                        LogUtil.i(
                            AppConfig.TAG,
                            "SshTunnelManager: split pause ${SPLIT_SEND_DELAY_MS}ms before part ${index + 1}"
                        )
                        Thread.sleep(SPLIT_SEND_DELAY_MS)
                    }
                    LogUtil.i(
                        AppConfig.TAG,
                        "SshTunnelManager: sending payload part ${index + 1}/${parts.size} (${part.size} bytes)"
                    )
                    output.write(part)
                    output.flush()
                    when (val phase = readTunnelResponse(socket, input)) {
                        is ResponsePhase.Tunneled -> {
                            if (phase.pushback.isNotEmpty()) {
                                pushback[socket] = phase.pushback
                            }
                            LogUtil.i(
                                AppConfig.TAG,
                                "SshTunnelManager: tunnel opened (part ${index + 1}/${parts.size}, ${phase.pushback.size} SSH bytes pushed back)"
                            )
                            val banner = phase.pushback.toString(Charsets.ISO_8859_1).lineSequence().firstOrNull().orEmpty()
                            if (banner.startsWith("SSH-")) {
                                ConnectionLogManager.ok("Tunnel terbuka - server SSH: $banner")
                            } else {
                                ConnectionLogManager.ok("Tunnel terbuka (bug jawab 101/2xx)")
                            }
                            return EdgeOutcome.TUNNELED
                        }

                        ResponsePhase.Silent -> {
                            // Probe-style edge that wants the client to speak first: stop
                            // here instead of injecting the remaining parts into the stream.
                            LogUtil.i(
                                AppConfig.TAG,
                                "SshTunnelManager: edge stayed silent after ${index + 1} part(s) - accepting as probe-style edge"
                            )
                            return EdgeOutcome.SILENT
                        }

                        ResponsePhase.Rejected -> sawResponseBytes = true
                    }
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "SshTunnelManager: payload exchange failed: ${e.message}")
                return EdgeOutcome.REJECTED
            }
            return if (sawResponseBytes) EdgeOutcome.REJECTED else EdgeOutcome.SILENT
        }

        /** Outcome of one payload part's response phase. */
        private sealed interface ResponsePhase {
            /** Tunnel open; [pushback] holds the SSH bytes that arrived behind the headers. */
            data class Tunneled(val pushback: ByteArray) : ResponsePhase

            /** The edge answered like a web server and no upgrade response followed. */
            data object Rejected : ResponsePhase

            /** The edge sent nothing at all within the grace window. */
            data object Silent : ResponsePhase
        }

        /**
         * Reads the HTTP responses of the payload part that was just sent. Web answers are
         * discarded (with the bytes behind them) and the next response is awaited for a
         * short grace window; the first 101/2xx response opens the tunnel. A raw "SSH-"
         * banner with no HTTP edge in front is a tunnel too. Read timeouts simply end the
         * phase - what arrived decides the outcome.
         */
        private fun readTunnelResponse(socket: Socket, input: InputStream): ResponsePhase {
            val buffer = ByteArray(PUSHBACK_READ_BUFFER)
            val captured = java.io.ByteArrayOutputStream()
            val deadline = System.currentTimeMillis() + PAYLOAD_RESPONSE_TIMEOUT_MS
            var silenceGraceMs = PAYLOAD_RESPONSE_GRACE_MS
            try {
                while (System.currentTimeMillis() < deadline) {
                    socket.setSoTimeout(
                        minOf(silenceGraceMs, deadline - System.currentTimeMillis()).coerceAtLeast(1L).toInt()
                    )
                    val n = input.read(buffer)
                    if (n < 0) {
                        LogUtil.i(AppConfig.TAG, "SshTunnelManager: edge closed the connection (EOF) during payload handshake")
                        break
                    }
                    captured.write(buffer, 0, n)
                    var pending = captured.toString("ISO-8859-1")
                    while (true) {
                        if (pending.startsWith("SSH-")) {
                            // No HTTP edge in between: the server itself started the SSH banner.
                            LogUtil.i(
                                AppConfig.TAG,
                                "SshTunnelManager: raw SSH banner first: ${pending.lineSequence().firstOrNull() ?: ""}"
                            )
                            return ResponsePhase.Tunneled(pending.toByteArray(Charsets.ISO_8859_1))
                        }
                        val headerEnd = pending.indexOf("\r\n\r\n")
                        if (headerEnd < 0) break
                        val status = Regex("(?i)^HTTP/[0-9.]+\\s+(\\d{3})").find(pending.substring(0, headerEnd))
                            ?.groupValues?.get(1)?.toIntOrNull()
                        // HTTP Custom debug mode style: show the server's raw answer so a
                        // dead/mismatched bug host is visible to the user immediately.
                        LogUtil.i(
                            AppConfig.TAG,
                            "SshTunnelManager: server response: ${pending.substring(0, pending.indexOf("\r\n")).take(120)} (HTTP $status)"
                        )
                        ConnectionLogManager.log(
                            "Server: ${pending.substring(0, pending.indexOf("\r\n")).take(60)}" +
                                    (status?.let { " (HTTP $it)" } ?: "")
                        )
                        if (status != null && (status == 101 || status in 200..299)) {
                            val after = stripLeadingHttpResponses(pending.substring(headerEnd + 4))
                            return ResponsePhase.Tunneled(after.toByteArray(Charsets.ISO_8859_1))
                        }
                        // A web answer (301 redirect, 400/403 page, ...) belongs to a request
                        // that only punches the path open: drop it and wait for the next
                        // response - the websocket upgrade usually answers right behind it.
                        LogUtil.i(AppConfig.TAG, "SshTunnelManager: web answer (no upgrade), waiting for the next response")
                        silenceGraceMs = PAYLOAD_NEXT_RESPONSE_GRACE_MS
                        val after = pending.substring(headerEnd + 4)
                        captured.reset()
                        captured.write(after.toByteArray(Charsets.ISO_8859_1))
                        pending = after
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
            return if (captured.size() == 0) ResponsePhase.Silent else ResponsePhase.Rejected
        }

        /**
         * Consumes duplicate HTTP response blocks that arrived behind the tunnel-opening
         * one (a server that answers every pipelined request with its own 101) so JSch
         * only ever sees the raw SSH stream. Blocks that do not parse as a complete HTTP
         * response header are left in place - they are already the tunnel's binary traffic.
         */
        private fun stripLeadingHttpResponses(data: String): String {
            var rest = data
            while (rest.startsWith("HTTP/")) {
                val headerEnd = rest.indexOf("\r\n\r\n")
                if (headerEnd < 0 || headerEnd > STRIP_HEADER_LIMIT) break
                rest = rest.substring(headerEnd + 4)
            }
            return rest
        }

        private fun closeQuietly(socket: Socket) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
        }

        override fun getInputStream(socket: Socket): InputStream {
            val pre = pushback.remove(socket) ?: ByteArray(0)
            if (pre.isNotEmpty()) {
                LogUtil.i(
                    AppConfig.TAG,
                    "SshTunnelManager: replaying ${pre.size} pushback byte(s) to JSch: ${pre.toString(Charsets.ISO_8859_1).lineSequence().firstOrNull()?.take(80) ?: ""}"
                )
            }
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

    /** Reason of the most recent failed SSH connect attempt, shown by the connection test when the tunnel is down. */
    @Volatile
    private var lastSshError: String? = null

    fun getLastError(): String? = lastSshError

    private val jschLoggerAttached = AtomicBoolean(false)

    /** Rotates the list left by [n] so consecutive connect attempts start at different bug entries. */
    private fun <T> List<T>.rotate(n: Int): List<T> =
        if (isEmpty()) this else drop(n % size) + take(n % size)

    /** Stable identifier of an edge for the dead-edge ban map. */
    private fun AdminSshAssetsManager.SshProxy.edgeKey(): String = "$host:$port"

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
    private const val PAYLOAD_NEXT_RESPONSE_GRACE_MS = 3_000L
    private const val SPLIT_SEND_DELAY_MS = 700L
    private const val STRIP_HEADER_LIMIT = 16_384
    private const val TLS_PORT = 443
    private const val TLS_HANDSHAKE_TIMEOUT_MS = 10_000
    private const val PAYLOAD_SSL_MARKER = "[ssl]"
    private const val EDGE_BAN_MS = 10 * 60_000L
    private const val DATA_PATH_RESET_THROTTLE_MS = 60_000L
}
