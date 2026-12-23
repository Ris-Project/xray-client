package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import kotlin.random.Random

/**
 * Admin-managed SSH tunnel assets: the bug/proxy list (configs/gratisproxy.txt) and the
 * payload line (configs/gratispayload.txt).
 *
 * The UI process refreshes the cache on app start (throttled, same cadence as the admin
 * subscriptions); the daemon process only reads the MMKV cache when the tunnel starts,
 * because a device about to connect may not reach raw.githubusercontent.com anymore.
 */
object AdminSshAssetsManager {

    /**
     * One proxy/bug entry (host + port). The SSH connection goes through this host when
     * the payload mode is active.
     */
    data class SshProxy(val host: String, val port: Int)

    /**
     * Refreshes the proxy/payload caches from the repository. Throttled to one fetch per
     * [AppConfig.ADMIN_SUB_FORCE_UPDATE_THROTTLE_MS]; a failed fetch keeps the last cache.
     * Called from the UI process on app start (never from the daemon connect path).
     */
    fun refreshIfStale() {
        val now = System.currentTimeMillis()
        val last = MmkvManager.decodeSettingsLong(AppConfig.CACHE_SSH_ASSETS_UPDATED, 0L)
        if (last > 0L && (now - last) < AppConfig.ADMIN_SUB_FORCE_UPDATE_THROTTLE_MS) return

        val proxy = fetchText(AppConfig.ADMIN_SSH_PROXY_URL)
            ?: AdminBundledAssets.sshAssetText(AppConfig.ADMIN_SSH_PROXY_URL)
        val payload = fetchText(AppConfig.ADMIN_SSH_PAYLOAD_URL)
            ?: AdminBundledAssets.sshAssetText(AppConfig.ADMIN_SSH_PAYLOAD_URL)
        if (proxy != null) {
            MmkvManager.encodeSettings(AppConfig.CACHE_SSH_PROXY_TEXT, proxy)
        }
        if (payload != null) {
            MmkvManager.encodeSettings(AppConfig.CACHE_SSH_PAYLOAD_TEXT, payload)
        }
        if (proxy != null || payload != null) {
            MmkvManager.encodeSettings(AppConfig.CACHE_SSH_ASSETS_UPDATED, now)
            LogUtil.i(AppConfig.TAG, "AdminSshAssetsManager: payload/proxy cache refreshed")
        } else {
            LogUtil.e(AppConfig.TAG, "AdminSshAssetsManager: refresh failed, keeping previous cache")
        }
    }

    /**
     * The payload line for the tunnel handshake (placeholders like [host] and [crlf]
     * still raw), or null when the admin file is empty/absent.
     */
    fun getPayload(): String? {
        return MmkvManager.decodeSettingsString(AppConfig.CACHE_SSH_PAYLOAD_TEXT)
            ?.lines()
            ?.firstOrNull { it.isNotBlank() && !it.trimStart().startsWith("#") }
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    /**
     * One randomly chosen proxy entry, or null when the list is empty (direct connect).
     * Random spread the users over the bug/proxy entries of the admin file.
     */
    fun getProxy(): SshProxy? {
        val entries = getAllProxies()
        if (entries.isEmpty()) return null
        return entries[Random.nextInt(entries.size)]
    }

    /**
     * Every proxy entry in file order. The tunnel handshake walks this list round-robin
     * across connect attempts, so a dead bug host heals itself by trying the next one
     * instead of retrying the same dead address forever (tunnel apps like HTTP Custom
     * rely on the user manually switching entries - here the switch is automatic).
     */
    fun getAllProxies(): List<SshProxy> {
        val text = MmkvManager.decodeSettingsString(AppConfig.CACHE_SSH_PROXY_TEXT) ?: return emptyList()
        return text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull(::parseProxy)
    }

    /** Parses one "host:port" proxy line (domain or IP). Public so per-config proxies from the SSH line can reuse the same rules. */
    fun parseProxy(line: String): SshProxy? {
        val trimmed = line.trim()
        val lastColon = trimmed.lastIndexOf(':')
        if (lastColon <= 0) return null
        val host = trimmed.substring(0, lastColon).removeSurrounding("[", "]").trim()
        val port = trimmed.substring(lastColon + 1).trim().toIntOrNull() ?: return null
        if (host.isEmpty() || port <= 0 || port > 65535) return null
        return SshProxy(host = host, port = port)
    }

    /**
     * Placeholder renderer shared by the UI preview and the tunnel handshake.
     * A payload may contain the [split] marker; everything before it and everything
     * after it are resolved and sent as two separate writes with a pause in between
     * (the tunnel-app trick of sending a first request, waiting, then the second).
     */
    fun resolvePayload(raw: String, host: String, port: Int, user: String, pass: String, proxy: SshProxy?): ByteArray {
        val parts = resolvePayloadParts(raw, host, port, user, pass, proxy)
        return parts.reduce { acc, bytes -> acc + bytes }
    }

    /**
     * Resolves the payload placeholders and returns one byte array per [split] part.
     * Placeholders: [host] [port] [user] [pass] [proxy] [proxyport] [ua] [crlf] [cr] [lf];
     * the [split] marker itself is consumed here and becomes the part boundary.
     */
    fun resolvePayloadParts(raw: String, host: String, port: Int, user: String, pass: String, proxy: SshProxy?): List<ByteArray> {
        val ua = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        val partLines = raw.split(PAYLOAD_SPLIT_MARKER_REGEX)
        return partLines.map { part ->
            val resolved = part
                .replace("[ua]", ua, ignoreCase = true)
                .replace("[host]", host, ignoreCase = true)
                .replace("[port]", port.toString(), ignoreCase = true)
                .replace("[user]", user, ignoreCase = true)
                .replace("[pass]", pass, ignoreCase = true)
                .replace("[proxy]", proxy?.host ?: host, ignoreCase = true)
                .replace("[proxyport]", proxy?.port?.toString() ?: port.toString(), ignoreCase = true)
                .replace("[crlf]", "\r\n", ignoreCase = true)
                .replace("[cr]", "\r", ignoreCase = true)
                .replace("[lf]", "\n", ignoreCase = true)
                // The [ssl] marker only toggles TLS mode in the tunnel handshake and must
                // never reach the HTTP stream itself.
                .replace("[ssl]", "", ignoreCase = true)
            resolved.toByteArray(Charsets.ISO_8859_1)
        }
    }

    /** The [split] marker (any casing), optionally written with spaces around it like "[split] ". */
    private val PAYLOAD_SPLIT_MARKER_REGEX = Regex("(?i)\\[split\\]")

    private fun fetchText(url: String): String? {
        return try {
            val text = HttpUtil.getUrlContentWithUserAgent(
                UrlContentRequest(url = url, timeout = 15000),
            )
            text.takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "AdminSshAssetsManager: fetch failed for $url: ${e.message}")
            null
        }
    }
}
