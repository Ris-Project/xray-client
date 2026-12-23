package com.v2ray.ang.fmt

import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.idnHost
import com.v2ray.ang.extension.isNotNullEmpty
import com.v2ray.ang.util.Utils
import java.net.URI

/**
 * SSH share-link format used by the admin "Config Gratis SSH" subscription:
 *
 *   ssh://user:password@host:port#Nama Server
 *
 * The password-less form is accepted as well (no authentication is attempted
 * beyond the SSH defaults). Parsing mirrors SocksFmt, the closest simple-auth
 * protocol, so behavior stays consistent across both formats.
 */
object SshFmt : FmtBase() {
    /**
     * Parses an SSH URI string into a ProfileItem object.
     *
     * @param str the SSH URI string to parse
     * @return the parsed ProfileItem object, or null if parsing fails
     */
    fun parse(str: String): ProfileItem? {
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
     * Converts a ProfileItem object to an SSH URI string.
     *
     * @param config the ProfileItem object to convert
     * @return the converted URI string
     */
    fun toUri(config: ProfileItem): String {
        val pw =
            if (config.username.isNotNullEmpty())
                "${config.username}:${config.password}"
            else
                ""

        return toUri(config, Utils.encode(pw, true), null)
    }
}
