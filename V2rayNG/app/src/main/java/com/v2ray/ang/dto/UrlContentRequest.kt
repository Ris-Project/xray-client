package com.v2ray.ang.dto

data class UrlContentRequest(
    val url: String?,
    val timeout: Int = 15000,
    val httpPort: Int = 0,
    /** Local SOCKS5 port (the SSH tunnel's inbound). When set, the fetch rides the tunnel - used by subscription updates while an SSH profile is selected, because the app's own process usually has no usable carrier internet then. */
    val socksPort: Int = 0,
    val proxyUsername: String? = null,
    val proxyPassword: String? = null,
    val userAgent: String? = null,
    val requestHeaders: String? = null
)