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
 * 2. URI format, kept for compatibility:
 *        ssh://user:password@host:port#Nama Server
 *
 * Parsing mirrors SocksFmt, the closest simple-auth protocol, so behavior stays
 * consistent across both formats. Payload and proxy come from the separate admin
 * files (gratispayload.txt / gratisproxy.txt), not from the account line.
 */
object SshFmt : FmtBase() {

    const val DEFAULT_PORT = 22

    /**
     * Parses an SSH account line into a ProfileItem object.
     *
     * @param str the SSH account line to parse
     * @return the parsed ProfileItem object, or null if parsing fails
     */
    fun parse(str: String): ProfileItem? {
        val trimmed = str.trim()
        return if (trimmed.startsWith(AppConfig.SSH, ignoreCase = true)) {
            parseUri(trimmed)
        } else {
            parseAccount(trimmed)
        }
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
        return "$host:$port@$auth#${config.remarks}"
    }
}
