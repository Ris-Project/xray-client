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
        val payload = fetchText(AppConfig.ADMIN_SSH_PAYLOAD_URL)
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
        val text = MmkvManager.decodeSettingsString(AppConfig.CACHE_SSH_PROXY_TEXT) ?: return null
        val entries = text.lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapNotNull(::parseProxy)
        if (entries.isEmpty()) return null
        return entries[Random.nextInt(entries.size)]
    }

    /** Parses one "host:port" proxy line (domain or IP). */
    private fun parseProxy(line: String): SshProxy? {
        val lastColon = line.lastIndexOf(':')
        if (lastColon <= 0) return null
        val host = line.substring(0, lastColon).removeSurrounding("[", "]").trim()
        val port = line.substring(lastColon + 1).trim().toIntOrNull() ?: return null
        if (host.isEmpty() || port <= 0 || port > 65535) return null
        return SshProxy(host = host, port = port)
    }

    /** Small placeholder renderer shared by the UI preview and the tunnel handshake. */
    fun resolvePayload(raw: String, host: String, port: Int, user: String, pass: String, proxy: SshProxy?): ByteArray {
        val ua = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        val resolved = raw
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
        return resolved.toByteArray(Charsets.ISO_8859_1)
    }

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
