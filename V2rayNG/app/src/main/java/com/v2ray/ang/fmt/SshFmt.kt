package com.v2ray.ang.fmt

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.idnHost
import com.v2ray.ang.extension.isNotNullEmpty
import com.v2ray.ang.util.Utils
import java.net.URI

/**
 * SSH share formats used by the admin "Config Gratis SSH" subscription:
 *
 * 1. Tunnel-app account format (host:port@user:pass), one account per line:
 *        sgg1.seni-sanggar.my.id:80@cutee:123
 *    The port is the connection port of the SSH endpoint (with payload mode this is
 *    the port the bug/proxy edge answers on; the real SSH server sits behind it).
 *    The port may be omitted (defaults to 22). A remark may follow a '#'.
 *
 * 2. Tunnel-app account format with a per-config payload and proxy, so every config
 *    carries its own bug/payload instead of sharing the global admin files:
 *        host:port@user:pass#Nama | payload | proxy:port
 *    Example:
 *        sgg1.seni-sanggar.my.id:80@cutee:123#XL Edukasi Jabar | HEAD / HTTP/1.1[crlf]Host: edu.ruangguru.com[crlf][crlf]PATCH / HTTP/1.1[crlf]Host: [host][crlf]Upgrade: websocket[crlf][crlf][split]HTTP/ 1[crlf][crlf] | 104.18.106.64:80
 *    The payload and proxy segments are optional (payload only = keep the global
 *    proxy, and vice versa). Payload placeholders ([host], [crlf], [split], ...)
 *    stay raw here and are resolved at connect time. Neither segment may contain
 *    the '|' separator itself.
 *
 * 3. URI format, kept for compatibility:
 *        ssh://user:password@host:port#Nama Server
 *
 * Parsing mirrors SocksFmt, the closest simple-auth protocol, so behavior stays
 * consistent across both formats. When the line carries no payload/proxy segments
 * the admin's global files (gratispayload.txt / gratisproxy.txt) are used instead.
 */
object SshFmt : FmtBase() {

    const val DEFAULT_PORT = 22

    /**
     * Parses an SSH account line into a ProfileItem object.
     *
     * The optional " | payload | proxy" segments are stripped first, so both the
     * plain account line and the extended per-config line end up in the same
     * account parser.
     *
     * @param str the SSH account line to parse
     * @return the parsed ProfileItem object, or null if parsing fails
     */
    fun parse(str: String): ProfileItem? {
        val trimmed = str.trim()
        val segments = splitPayloadSegments(trimmed)
        return if (segments.account.startsWith(AppConfig.SSH, ignoreCase = true)) {
            parseUri(segments.account)?.apply { fillPayloadSegments(this, segments) }
        } else {
            parseAccount(segments.account)?.apply { fillPayloadSegments(this, segments) }
        }
    }

    /** The optional per-config segments of an SSH line, split on '|'. */
    private data class PayloadSegments(
        val account: String,
        val payload: String?,
        val proxy: String?,
    )

    /**
     * Splits "account#Name | payload | proxy" into its segments. The account part
     * keeps its '#remark' so parseAccount can name the config. Missing trailing
     * segments stay null, so the global admin files still apply.
     */
    private fun splitPayloadSegments(str: String): PayloadSegments {
        if (!str.contains(SEGMENT_SEPARATOR)) {
            return PayloadSegments(account = str, payload = null, proxy = null)
        }
        val parts = str.split(SEGMENT_SEPARATOR)
        val account = parts[0].trim()
        val payload = parts.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        val proxy = parts.getOrNull(2)?.trim()?.takeIf { it.isNotEmpty() }
        return PayloadSegments(account = account, payload = payload, proxy = proxy)
    }

    /** Moves the parsed per-config payload/proxy into the profile. */
    private fun fillPayloadSegments(config: ProfileItem, segments: PayloadSegments) {
        config.sshPayload = segments.payload
        config.sshProxy = segments.proxy
    }

    /** Parses the tunnel-app account format: host:port@user:pass (port optional). */
    private fun parseAccount(str: String): ProfileItem? {
        // Strip an optional remark after '#', so admins can still name the account.
        val hashIndex = str.indexOf('#')
        val body = if (hashIndex >= 0) str.substring(0, hashIndex).trim() else str.trim()
        val remarks = if (hashIndex >= 0) {
            str.substring(hashIndex + 1).trim().ifEmpty { "none" }
        } else {
            "none"
        }

        val at = body.indexOf('@')
        if (at <= 0) return null
        val hostPart = body.substring(0, at).trim()
        val authPart = body.substring(at + 1).trim()

        if (hostPart.isEmpty() || authPart.isEmpty()) return null

        val server: String
        val port: Int
        val lastColon = hostPart.lastIndexOf(':')
        val maybePort = if (lastColon >= 0) hostPart.substring(lastColon + 1) else ""
        val portValue = maybePort.toIntOrNull()
        if (lastColon >= 0 && portValue != null && portValue > 0) {
            server = hostPart.substring(0, lastColon).removeSurrounding("[", "]").trim()
            port = portValue
        } else {
            server = hostPart.removeSurrounding("[", "]").trim()
            port = DEFAULT_PORT
        }
        if (server.isEmpty()) return null

        val authColon = authPart.indexOf(':')
        if (authColon < 0) return null
        val user = authPart.substring(0, authColon).trim()
        val password = authPart.substring(authColon + 1).trim()
        if (user.isEmpty() || password.isEmpty()) return null

        val config = ProfileItem.create(EConfigType.SSH)
        config.remarks = remarks
        config.server = server
        config.serverPort = port.toString()
        config.username = user
        config.password = password
        return config
    }

    /** Parses the URI format: ssh://user:password@host:port#Nama. */
    private fun parseUri(str: String): ProfileItem? {
        val config = ProfileItem.create(EConfigType.SSH)

        val uri = URI(Utils.fixIllegalUrl(str))
        if (uri.idnHost.isEmpty()) return null
        if (uri.port <= 0) return null

        config.remarks = Utils.decodeURIComponent(uri.fragment.orEmpty()).let { it.ifEmpty { "none" } }
        config.server = uri.idnHost
        config.serverPort = uri.port.toString()

        if (uri.userInfo?.isEmpty() == false) {
            val result = if (uri.userInfo.contains(":")) {
                uri.userInfo.split(":", limit = 2)
            } else {
                Utils.decode(uri.userInfo).split(":", limit = 2)
            }
            config.username = result.first().takeIf { it.isNotEmpty() }
            if (result.count() == 2) {
                config.password = result.last()
            }
        }

        return config
    }

    /**
     * Converts a ProfileItem object to an SSH account line (host:port@user:pass#Name).
     * When the profile carries its own payload/proxy they are appended as the
     * " | payload | proxy" segments so sharing/export keeps the full config.
     * Note: usernames and passwords must not contain '@' or ':'; that is the same
     * limitation the tunnel-app account format has.
     *
     * @param config the ProfileItem object to convert
     * @return the converted account line
     */
    fun toUri(config: ProfileItem): String {
        val host = Utils.getIpv6Address(config.server.orEmpty())
        val port = config.serverPort.orEmpty().ifEmpty { DEFAULT_PORT.toString() }
        val auth = if (config.username.isNotNullEmpty()) {
            "${config.username}:${config.password.orEmpty()}"
        } else {
            ""
        }
        val line = StringBuilder("$host:$port@$auth#${config.remarks}")
        config.sshPayload?.trim()?.takeIf { it.isNotEmpty() }?.let {
            line.append(" ").append(SEGMENT_SEPARATOR).append(" ").append(it)
        }
        config.sshProxy?.trim()?.takeIf { it.isNotEmpty() }?.let {
            line.append(" ").append(SEGMENT_SEPARATOR).append(" ").append(it)
        }
        return line.toString()
    }

    /** Segment separator of the extended "account | payload | proxy" line format. */
    const val SEGMENT_SEPARATOR = "|"
}
