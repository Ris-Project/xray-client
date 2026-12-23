package com.v2ray.ang.core

import android.app.Activity
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import androidx.core.content.ContextCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.contracts.IDialerService
import com.v2ray.ang.contracts.ServiceControl
import com.v2ray.ang.dto.ConnectionTestResult
import com.v2ray.ang.dto.OutboundTrafficStat
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.BrowserDialerMode
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.delay
import com.v2ray.ang.extension.isNotNullEmpty
import com.v2ray.ang.handler.AdminConfigManager
import com.v2ray.ang.handler.AdminSshAssetsManager
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.handler.NotificationManager
import com.v2ray.ang.handler.SettingsManager
import com.v2ray.ang.handler.SpeedtestManager
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.service.DialerNativeService
import com.v2ray.ang.service.DialerWebviewService
import com.v2ray.ang.service.NetworkMonitor
import com.v2ray.ang.util.LogUtil
import com.v2ray.ang.util.Utils
import com.v2ray.ang.handler.ConnectionHistoryManager
import com.v2ray.ang.handler.ConnectionLogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.ProcessFinder
import java.lang.ref.SoftReference
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicBoolean

object CoreServiceManager {

    private val coreController: CoreController = CoreNativeManager.newCoreController(CoreCallback())
    private val mMsgReceive = ReceiveMessageHandler()
    private var currentConfig: ProfileItem? = null
    private var processFinder: XrayProcessFinder? = null
    private var browserDialer: IDialerService? = null
    private var networkMonitor: NetworkMonitor? = null
    private val connectionTestScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Fires the stale-config auto-heal once per service run, after the SSH data path first proves healthy. */
    private val sshAutoUpdateFired = AtomicBoolean(false)

    /**
     * Pending "Koneksi terhubung" line: armed on every core start/reload and fired by
     * the first successful connection test, so the log shows a clear "connected" entry
     * (with the profile name) right where the old "Koneksi diputus" line used to make
     * a successful session look like a failure.
     */
    @Volatile
    private var connectedAnnouncePending = false

    @Volatile
    private var isReloading = false

    /** Tun descriptor the core was started with, null in the proxy only and root run modes. */
    private var currentVpnInterface: ParcelFileDescriptor? = null

    // Live session traffic (Stats tab + speed notification). One 1s tick owns the delta
    // computation; the notification consumes the deltas accumulated since its last query.
    private val statsLock = Any()
    private var statsRecorderJob: Job? = null
    private var lastTickUplink = 0L
    private var lastTickDownlink = 0L
    private var coreTotalUplink = 0L
    private var coreTotalDownlink = 0L
    private var sessionUplink = 0L
    private var sessionDownlink = 0L
    private var pendingNotificationUplink = 0L
    private var pendingNotificationDownlink = 0L
    private var pendingDirectUplink = 0L
    private var pendingDirectDownlink = 0L

    var serviceControl: SoftReference<ServiceControl>? = null
        set(value) {
            field = value
            val service = value?.get()?.getService()
            CoreNativeManager.initCoreEnv(service)
            if (service != null && processFinder == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                processFinder = XrayProcessFinder(service)
                coreController.registerProcessFinder(processFinder)
            }
        }

    /**
     * Checks if the V2Ray service is running.
     * The SSH tunnel counts as running once its local SOCKS port is bound; brief SSH
     * reconnects happen underneath without stopping the service.
     * @return True if the service is running, false otherwise.
     */
    fun isRunning(): Boolean {
        return if (SshTunnelManager.isSshMode()) {
            SshTunnelManager.isBound()
        } else {
            coreController.isRunning
        }
    }

    /**
     * Gets the name of the currently running server.
     * @return The name of the running server.
     */
    fun getRunningServerName() = currentConfig?.remarks.orEmpty()

    private const val STATS_TICK_MS = 1_000L

    /**
     * Refer to the official documentation for [registerReceiver](https://developer.android.com/reference/androidx/core/content/ContextCompat#registerReceiver(android.content.Context,android.content.BroadcastReceiver,android.content.IntentFilter,int):
     * `registerReceiver(Context, BroadcastReceiver, IntentFilter, int)`.
     * Starts the V2Ray core service.
     */
    fun startCoreLoop(vpnInterface: ParcelFileDescriptor?): Boolean {
        if (isRunning()) {
            LogUtil.w(AppConfig.TAG, "StartCore-Manager: Core already running")
            return false
        }

        val service = getService()
        if (service == null) {
            LogUtil.e(AppConfig.TAG, "StartCore-Manager: Service is null")
            return false
        }

        try {
            doStartCoreLoop(service, vpnInterface)
            return true
        } catch (e: Exception) {
            val message = e.message?.takeUnless { it.isBlank() } ?: e.javaClass.simpleName
            LogUtil.e(AppConfig.TAG, "StartCore-Manager: $message", e)
            MessageHelper.sendMsg2UI(service, AppConfig.MSG_STATE_START_FAILURE, message)
            NotificationManager.cancelNotification()
            return false
        }
    }

    @Throws(Exception::class)
    private fun doStartCoreLoop(service: Service, vpnInterface: ParcelFileDescriptor?) {
        val mFilter = IntentFilter(AppConfig.BROADCAST_ACTION_SERVICE)
        mFilter.addAction(Intent.ACTION_SCREEN_ON)
        mFilter.addAction(Intent.ACTION_SCREEN_OFF)
        mFilter.addAction(Intent.ACTION_USER_PRESENT)
        ContextCompat.registerReceiver(service, mMsgReceive, mFilter, Utils.receiverFlags())

        currentVpnInterface = vpnInterface
        launchCore(service, vpnInterface)
        startNetworkMonitor(service)
    }

    @Throws(Exception::class)
    private fun launchCore(service: Service, vpnInterface: ParcelFileDescriptor?, isReload: Boolean = false) {
        val guid = MmkvManager.getSelectServer() ?: error("No server selected")
        val config = MmkvManager.decodeServerConfig(guid) ?: error("Failed to decode server config")

        LogUtil.i(AppConfig.TAG, "StartCore-Manager: Starting core loop for ${config.remarks}")

        currentConfig = config
        connectedAnnouncePending = true
        var tunFd = vpnInterface?.fd ?: 0
        val dialerMode = BrowserDialerMode.from(config.browserDialerMode)
        val dialerAddr = if (dialerMode != null) {
            "127.0.0.1:${Utils.findRandomFreePort()}"
        } else {
            ""
        }
        if (SettingsManager.isUsingHevTun()) {
            tunFd = 0
        }

        NotificationManager.showNotification(currentConfig)
        ConnectionLogManager.log(
            if (config.configType == EConfigType.SSH) {
                "SSH: memulai tunnel ke ${config.server}:${config.serverPort} (${config.remarks})"
            } else {
                "V2Ray: memulai core untuk ${config.remarks} ..."
            }
        )
        if (dialerAddr.isNotNullEmpty()) {
            CoreNativeManager.reconcileBrowserDialer(dialerAddr)
        }

        if (config.configType == EConfigType.SSH) {
            // SSH profiles cannot run inside the Xray core (no SSH outbound in Xray-core):
            // the SSH client itself takes over the local SOCKS port the tunnel stack consumes.
            SshTunnelManager.start(config)
        } else {
            val result = CoreConfigManager.getV2rayConfig(service, guid)
            LogUtil.d(AppConfig.TAG, result.content)
            if (!result.status) {
                ConnectionLogManager.error("V2Ray: config gagal - ${result.errorMessage.ifBlank { "unknown" }}")
                error(result.errorMessage.ifBlank { "Failed to get V2Ray config" })
            }
            coreController.startLoop(result.content, tunFd)

            if (!isRunning()) {
                ConnectionLogManager.error("V2Ray: core gagal dijalankan")
                error("Core failed to start")
            }
            ConnectionLogManager.ok("V2Ray: core aktif")
        }

        if (browserDialer != null) {
            browserDialer!!.stop()
            browserDialer = null
        }
        when (dialerMode) {
            BrowserDialerMode.OKHTTP -> {
                browserDialer = DialerNativeService()
                browserDialer!!.start(service, dialerAddr)
            }

            BrowserDialerMode.WEBVIEW -> {
                browserDialer = DialerWebviewService()
                browserDialer!!.start(service, dialerAddr)
            }

            else -> {}
        }

        if (!isReload) {
            MessageHelper.sendMsg2UI(service, AppConfig.MSG_STATE_START_SUCCESS, "")
            // Riwayat + Stats: record the connect and start the 1s traffic ticker.
            ConnectionHistoryManager.record(config.remarks, config.configType.name, started = true)
            startStatsRecorder()
        }
        NotificationManager.startSpeedNotification()
        LogUtil.i(AppConfig.TAG, "StartCore-Manager: Core started successfully")
        ConnectionLogManager.ok(if (currentConfig?.configType == EConfigType.SSH) "VPN berjalan (mode SSH)" else "VPN berjalan (mode V2Ray)")
    }

    /**
     * Stops the V2Ray core service.
     * Unregisters broadcast receivers, stops notifications, and shuts down plugins.
     * @return True if the core was stopped successfully, false otherwise.
     */
    fun stopCoreLoop(): Boolean {
        connectionTestScope.coroutineContext.cancelChildren()
        stopStatsRecorder()
        currentConfig?.let {
            ConnectionHistoryManager.record(it.remarks, it.configType.name, started = false)
            ConnectionLogManager.log("Koneksi diputus (${it.remarks})")
        }
        connectedAnnouncePending = false
        val service = getService() ?: return false

        networkMonitor?.unregister()
        networkMonitor = null
        currentVpnInterface = null

        if (SshTunnelManager.isSshMode()) {
            SshTunnelManager.stop()
        } else if (isRunning()) {
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    coreController.stopLoop()
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "StartCore-Manager: Failed to stop V2Ray loop", e)
                }
            }
        }

        // Close existing browser dialer
        CoreNativeManager.reconcileBrowserDialer("")
        if (browserDialer != null) {
            browserDialer!!.stop()
            browserDialer = null
        }

        MessageHelper.sendMsg2UI(service, AppConfig.MSG_STATE_STOP_SUCCESS, "")
        NotificationManager.cancelNotification()

        try {
            service.unregisterReceiver(mMsgReceive)
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "StartCore-Manager: Failed to unregister receiver", e)
        }

        return true
    }

    /**
     * Subscribes to upstream network changes for whichever run mode is active.
     * All three services share this manager, so the tunnel recovers from a handover in proxy only
     * and root mode as well, not just behind the VPN interface.
     */
    private fun startNetworkMonitor(service: Service) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        if (networkMonitor != null) return

        val connectivity = service.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        networkMonitor = NetworkMonitor(
            connectivity = connectivity,
            onUnderlyingNetworksChanged = { networks -> serviceControl?.get()?.setUnderlyingNetworks(networks) },
            onHandover = { reloadCore() },
        ).also { it.register() }
    }

    /**
     * Restarts the core in place after the upstream network changed: the service, the notification
     * and the VPN interface all stay up, so nothing of this is visible.
     *
     * The config is rebuilt on purpose, outbound server domains are resolved while building it and
     * an address resolved on a network that is gone can be unusable on the new one.
     *
     * @return True if the core is running again.
     */
    private fun reloadCore(): Boolean {
        if (isReloading) return false
        val service = getService() ?: return false
        if (!isRunning()) return false

        return try {
            val tunFd = currentVpnInterface

            isReloading = true
            connectionTestScope.coroutineContext.cancelChildren()
            LogUtil.i(AppConfig.TAG, "StartCore-Manager: Core reload start...")

            if (SshTunnelManager.isSshMode()) {
                SshTunnelManager.stop()
            } else {
                coreController.stopLoop()
            }
            launchCore(service, tunFd, isReload = true)

            LogUtil.i(AppConfig.TAG, "StartCore-Manager: Core reload finished")
            true
        } catch (e: Exception) {
            val message = e.message?.takeUnless { it.isBlank() } ?: e.javaClass.simpleName
            LogUtil.e(AppConfig.TAG, "StartCore-Manager: Failed to reload core: $message", e)
            MessageHelper.sendMsg2UI(service, AppConfig.MSG_STATE_START_FAILURE, message)
            false
        } finally {
            isReloading = false
        }
    }

    /**
     * Queries the outbound traffic deltas accumulated since the previous call, in the
     * Go side format semantics: tag,direction,value;tag,direction,value;
     *
     * The 1s stats ticker (see [trafficTick]) is the single consumer of the raw counters,
     * so the speed notification and the Stats tab can never steal each other's deltas.
     */
    @Synchronized
    fun queryAllOutboundTrafficStats(): List<OutboundTrafficStat> = synchronized(statsLock) {
        val up = pendingNotificationUplink
        val down = pendingNotificationDownlink
        val directUp = pendingDirectUplink
        val directDown = pendingDirectDownlink
        pendingNotificationUplink = 0L
        pendingNotificationDownlink = 0L
        pendingDirectUplink = 0L
        pendingDirectDownlink = 0L
        listOf(
            OutboundTrafficStat(tag = AppConfig.TAG_PROXY, direction = AppConfig.UPLINK, value = up),
            OutboundTrafficStat(tag = AppConfig.TAG_PROXY, direction = AppConfig.DOWNLINK, value = down),
            OutboundTrafficStat(tag = AppConfig.TAG_DIRECT, direction = AppConfig.UPLINK, value = directUp),
            OutboundTrafficStat(tag = AppConfig.TAG_DIRECT, direction = AppConfig.DOWNLINK, value = directDown),
        )
    }

    // ── session stats recorder (Stats tab) ──────────────────────────────────────

    /** Resets the accumulators and starts the 1s traffic tick. */
    private fun startStatsRecorder() {
        synchronized(statsLock) {
            statsRecorderJob?.cancel()
            lastTickUplink = 0L
            lastTickDownlink = 0L
            coreTotalUplink = 0L
            coreTotalDownlink = 0L
            sessionUplink = 0L
            sessionDownlink = 0L
            pendingNotificationUplink = 0L
            pendingNotificationDownlink = 0L
            pendingDirectUplink = 0L
            pendingDirectDownlink = 0L
            MmkvManager.encodeSettings(AppConfig.CACHE_STAT_SESSION_START, System.currentTimeMillis())
            writeStatsSnapshot(0L, 0L, 0L, 0L)
            statsRecorderJob = CoroutineScope(Dispatchers.IO).launch {
                while (isActive) {
                    delay(STATS_TICK_MS)
                    try {
                        trafficTick()
                    } catch (e: Exception) {
                        LogUtil.e(AppConfig.TAG, "StartCore-Manager: stats tick failed: ${e.message}")
                    }
                }
            }
        }
    }

    /** Stops the 1s traffic tick and zeroes the published speed values. */
    private fun stopStatsRecorder() {
        synchronized(statsLock) {
            statsRecorderJob?.cancel()
            statsRecorderJob = null
            lastTickUplink = 0L
            lastTickDownlink = 0L
            coreTotalUplink = 0L
            coreTotalDownlink = 0L
            pendingNotificationUplink = 0L
            pendingNotificationDownlink = 0L
            pendingDirectUplink = 0L
            pendingDirectDownlink = 0L
            writeStatsSnapshot(0L, 0L, 0L, 0L)
        }
    }

    /**
     * One tick: query the raw tunnel counters, compute deltas, accumulate the session
     * totals and publish everything to MMKV for the Stats tab and the notification.
     */
    private fun trafficTick() {
        synchronized(statsLock) {
            val totals = if (SshTunnelManager.isSshMode()) {
                // SSH mode: the tunnel manager owns monotonic byte counters.
                SshTunnelManager.getTotalUplink() to SshTunnelManager.getTotalDownlink()
            } else {
                // Core mode: the core reports reset-on-query deltas; accumulate them here.
                if (!coreController.isRunning) {
                    return
                }
                // Session totals mirror the SSH counters (all bytes through the tunnel), so
                // every outbound counts except the blackhole "block" outbound. Counting only
                // the "proxy" tag would drop direct/balancer traffic from the Stats tab.
                // The notification keeps its proxy/direct split via separate accumulators.
                coreController.queryAllOutboundTrafficStats().split(';').forEach { entry ->
                    if (entry.isBlank()) return@forEach
                    val parts = entry.split(',', limit = 3)
                    if (parts.size != 3) return@forEach
                    val value = parts[2].toLongOrNull() ?: return@forEach
                    if (parts[0] == AppConfig.TAG_BLOCKED) return@forEach
                    when (parts[0]) {
                        AppConfig.TAG_DIRECT -> when (parts[1]) {
                            AppConfig.UPLINK -> {
                                coreTotalUplink += value
                                pendingDirectUplink += value
                            }

                            AppConfig.DOWNLINK -> {
                                coreTotalDownlink += value
                                pendingDirectDownlink += value
                            }
                        }

                        else -> when (parts[1]) {
                            AppConfig.UPLINK -> {
                                coreTotalUplink += value
                                pendingNotificationUplink += value
                            }

                            AppConfig.DOWNLINK -> {
                                coreTotalDownlink += value
                                pendingNotificationDownlink += value
                            }
                        }
                    }
                }
                coreTotalUplink to coreTotalDownlink
            }

            val deltaUp = (totals.first - lastTickUplink).coerceAtLeast(0L)
            val deltaDown = (totals.second - lastTickDownlink).coerceAtLeast(0L)
            lastTickUplink = totals.first
            lastTickDownlink = totals.second
            sessionUplink += deltaUp
            sessionDownlink += deltaDown
            pendingNotificationUplink += deltaUp
            pendingNotificationDownlink += deltaDown

            writeStatsSnapshot(deltaUp, deltaDown, sessionUplink, sessionDownlink)
        }
    }

    private fun writeStatsSnapshot(speedUp: Long, speedDown: Long, totalUp: Long, totalDown: Long) {
        MmkvManager.encodeSettings(AppConfig.CACHE_STAT_SPEED_UP, speedUp)
        MmkvManager.encodeSettings(AppConfig.CACHE_STAT_SPEED_DOWN, speedDown)
        MmkvManager.encodeSettings(AppConfig.CACHE_STAT_SESSION_UP, totalUp)
        MmkvManager.encodeSettings(AppConfig.CACHE_STAT_SESSION_DOWN, totalDown)
    }

    /**
     * Measures the connection delay for the current V2Ray configuration.
     * Tests with primary URL first, then falls back to alternative URL if needed.
     * Also fetches remote IP information if the delay test was successful.
     */
    private fun measureV2rayDelay(requestId: String) {
        val service = getService() ?: return
        if (!isRunning() || isReloading) {
            MessageHelper.sendMsg2UI(service, AppConfig.MSG_MEASURE_DELAY_CANCEL, "", requestId)
            return
        }

        connectionTestScope.coroutineContext.cancelChildren()
        connectionTestScope.launch {
            var time = -1L
            var errorStr = ""
            val sshMode = SshTunnelManager.isSshMode()

            try {
                time = if (sshMode) {
                    SshTunnelManager.measureDelay(SettingsManager.getDelayTestUrl())
                } else {
                    coreController.measureDelay(SettingsManager.getDelayTestUrl())
                }
            } catch (e: Exception) {
                LogUtil.e(AppConfig.TAG, "StartCore-Manager: Failed to measure delay", e)
                errorStr = e.message?.substringAfter("\":").orEmpty()
            }
            if (time == -1L) {
                ensureActive()
                try {
                    time = if (sshMode) {
                        SshTunnelManager.measureDelay(SettingsManager.getDelayTestUrl(true))
                    } else {
                        coreController.measureDelay(SettingsManager.getDelayTestUrl(true))
                    }
                } catch (e: Exception) {
                    LogUtil.e(AppConfig.TAG, "StartCore-Manager: Failed to measure delay", e)
                    errorStr = e.message?.substringAfter("\":").orEmpty()
                }
            }
            if (time >= 0L) {
                if (connectedAnnouncePending) {
                    connectedAnnouncePending = false
                    ConnectionLogManager.ok("Koneksi terhubung (${currentConfig?.remarks.orEmpty()})")
                }
                ConnectionLogManager.ok("Tes koneksi: $time ms")
                if (sshMode && sshAutoUpdateFired.compareAndSet(false, true)) {
                    // The data path just proved healthy: pull the admin's latest config
                    // list now, through the working tunnel if the carrier blocks it. A
                    // phone stuck on a dead old account heals itself this way.
                    AdminConfigManager.forceUpdateIfStale()
                    AdminSshAssetsManager.refreshIfStale()
                }
            } else {
                ConnectionLogManager.error("Tes koneksi gagal: ${errorStr.ifBlank { "unknown" }}")
                if (sshMode) {
                    // Login OK but no traffic moves: drop the session and dial again
                    // (next attempt rotates to the next bug/edge), like HTTP Custom.
                    SshTunnelManager.reportDataPathFailure()
                }
            }

            ensureActive()
            val initialResult = ConnectionTestResult(
                delayMillis = time,
                errorMessage = errorStr,
                country = null,
                ipAddress = null,
            )
            withContext(Dispatchers.Main.immediate) {
                if (isRunning()) {
                    MessageHelper.sendMsg2UI(service, AppConfig.MSG_MEASURE_DELAY_RESULT, initialResult, requestId)
                } else {
                    MessageHelper.sendMsg2UI(service, AppConfig.MSG_MEASURE_DELAY_CANCEL, "", requestId)
                    return@withContext
                }
            }

            if (time >= 0) {
                val endpoint = SpeedtestManager.getRemoteIPInfo()
                if (endpoint != null && (endpoint.country != null || endpoint.ipAddress != null)) {
                    ensureActive()
                    val fullResult = ConnectionTestResult(
                        delayMillis = time,
                        errorMessage = errorStr,
                        country = endpoint.country,
                        ipAddress = endpoint.ipAddress,
                    )
                    withContext(Dispatchers.Main.immediate) {
                        if (isRunning()) {
                            MessageHelper.sendMsg2UI(service, AppConfig.MSG_MEASURE_DELAY_RESULT, fullResult, requestId)
                        }
                    }
                }
            }
        }.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                MessageHelper.sendMsg2UI(service, AppConfig.MSG_MEASURE_DELAY_CANCEL, "", requestId)
            }
        }
    }

    /**
     * Gets the current service instance.
     * @return The current service instance, or null if not available.
     */
    private fun getService(): Service? {
        return serviceControl?.get()?.getService()
    }

    /**
     * Core callback handler implementation for handling V2Ray core events.
     * Handles startup, shutdown, socket protection, and status emission.
     */
    private class CoreCallback : CoreCallbackHandler {
        /**
         * Called when V2Ray core starts up.
         * @return 0 for success, any other value for failure.
         */
        override fun startup(): Long {
            LogUtil.i(AppConfig.TAG, "StartCore-Manager: CoreCallback startup")
            return 0
        }

        /**
         * Called when V2Ray core shuts down.
         * @return 0 for success, any other value for failure.
         */
        override fun shutdown(): Long {
            LogUtil.i(AppConfig.TAG, "StartCore-Manager: CoreCallback shutdown")
            return 0
        }

        /**
         * Called when V2Ray core emits status information.
         * @param l Status code.
         * @param s Status message.
         * @return Always returns 0.
         */
        override fun onEmitStatus(l: Long, s: String?): Long {
            LogUtil.i(AppConfig.TAG, "StartCore-Manager: CoreCallback onEmitStatus $s")
            return 0
        }
    }

    /**
     * Process finder implementation for Xray core.
     * Uses ConnectivityManager to find the owning UID of a connection based on network parameters.
     */
    private class XrayProcessFinder(context: Context) : ProcessFinder {
        private val cm: ConnectivityManager? = context.getSystemService(ConnectivityManager::class.java)

        override fun findProcessByConnection(network: String, srcIP: String, srcPort: Long, destIP: String, destPort: Long): Long {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return -1L
            if (cm == null) return -1L
            val proto = when (network) {
                "tcp" -> OsConstants.IPPROTO_TCP
                "udp" -> OsConstants.IPPROTO_UDP
                else -> return -1L
            }

            if (destIP.isBlank() || destPort == 0L) {
                LogUtil.d(AppConfig.TAG, "ProcessFinder: Find $network connection from $srcIP:$srcPort to :$destPort, (no dest)")
                return -1L
            }

            return try {
                val uid = cm.getConnectionOwnerUid(
                    proto,
                    InetSocketAddress(srcIP, srcPort.toInt()),
                    InetSocketAddress(destIP, destPort.toInt())
                ).toLong()
                LogUtil.d(AppConfig.TAG, "ProcessFinder: Find $network connection from $srcIP:$srcPort to $destIP:$destPort, uid=$uid")
                //LogUtil.d(AppConfig.TAG, "ProcessFinder: Find $network connection from $srcIP:$srcPort to $destIP:$destPort, uid=$uid,${PackageUidResolver.uidToPackageName(uid.toString())}")

                uid
            } catch (_: Exception) {
                -1L
            }
        }
    }

    /**
     * Broadcast receiver for handling messages sent to the service.
     * Handles registration, service control, and screen events.
     */
    private class ReceiveMessageHandler : BroadcastReceiver() {
        /**
         * Handles received broadcast messages.
         * Processes service control messages and screen state changes.
         * @param ctx The context in which the receiver is running.
         * @param intent The intent being received.
         */
        override fun onReceive(ctx: Context?, intent: Intent?) {
            val serviceControl = serviceControl?.get() ?: return
            when (intent?.getIntExtra("key", 0)) {
                AppConfig.MSG_REGISTER_CLIENT -> {
                    if (isRunning()) {
                        MessageHelper.sendMsg2UI(serviceControl.getService(), AppConfig.MSG_STATE_RUNNING, "")
                    } else {
                        MessageHelper.sendMsg2UI(serviceControl.getService(), AppConfig.MSG_STATE_NOT_RUNNING, "")
                    }
                }

                AppConfig.MSG_UNREGISTER_CLIENT -> {
                    // nothing to do
                }

                AppConfig.MSG_STATE_START -> {
                    // nothing to do
                }

                AppConfig.MSG_STATE_STOP -> {
                    LogUtil.i(AppConfig.TAG, "StartCore-Manager: Stop service")
                    serviceControl.stopService()
                }

                AppConfig.MSG_STATE_RESTART -> {
                    LogUtil.i(AppConfig.TAG, "StartCore-Manager: Restart service")
                    // The UI and daemon run in separate processes, so acknowledge the active
                    // daemon before stopping it instead of relying on possibly stale UI state.
                    if (isOrderedBroadcast) resultCode = Activity.RESULT_OK

                    val pendingResult = goAsync()
                    CoroutineScope(Dispatchers.Default).launch {
                        try {
                            serviceControl.stopService()
                            delay(500L)
                            LauncherManager.startService(serviceControl.getService())
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }

                AppConfig.MSG_MEASURE_DELAY -> {
                    if (isOrderedBroadcast) resultCode = Activity.RESULT_OK
                    measureV2rayDelay(intent.getStringExtra("content").orEmpty())
                }
            }

            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    LogUtil.i(AppConfig.TAG, "StartCore-Manager: Screen off")
                    NotificationManager.stopSpeedNotification()
                }

                Intent.ACTION_SCREEN_ON -> {
                    LogUtil.i(AppConfig.TAG, "StartCore-Manager: Screen on")
                    NotificationManager.startSpeedNotification()
                }
            }
        }
    }
}
