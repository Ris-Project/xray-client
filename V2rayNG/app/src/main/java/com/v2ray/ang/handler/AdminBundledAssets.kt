package com.v2ray.ang.handler

import com.v2ray.ang.AngApplication
import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.LogUtil

/**
 * The admin config files bundled inside the APK (assets/admin/*.txt, synced from the
 * repository's configs/ folder at build time by the syncAdminConfigAssets Gradle task).
 *
 * They are the fallback content for the built-in admin subscriptions: right after
 * installing or updating the app - before the tunnel ever ran - raw.githubusercontent.com
 * is often unreachable, so the network fetch fails and a device would keep whatever stale
 * list it cached (for example the old "CONTOH SSH" examples). With the bundled copy the
 * built-in lists always refresh to the config set this APK was built with, online or not;
 * a later successful fetch from GitHub replaces it again with the live content.
 */
object AdminBundledAssets {

    /** Built-in admin subscription id -> bundled asset path. */
    private val subscriptionAssets = mapOf(
        AppConfig.ADMIN_CONFIG_SUB_ID to "admin/gratisv2ray.txt",
        AppConfig.ADMIN_SSH_CONFIG_SUB_ID to "admin/gratisssh.txt",
    )

    /** Admin SSH asset URL -> bundled asset path (payload mode payload/proxy lists). */
    private val sshAssetFiles = mapOf(
        AppConfig.ADMIN_SSH_PAYLOAD_URL to "admin/gratispayload.txt",
        AppConfig.ADMIN_SSH_PROXY_URL to "admin/gratisproxy.txt",
    )

    /** Bundled config text for a built-in admin subscription, or null when not bundled. */
    fun subscriptionText(subId: String): String? = read(subscriptionAssets[subId])

    /** Bundled SSH payload/proxy text for the given admin asset URL, or null when not bundled. */
    fun sshAssetText(url: String): String? = read(sshAssetFiles[url])

    private fun read(assetPath: String?): String? {
        if (assetPath == null) return null
        return try {
            AngApplication.application.assets.open(assetPath).bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "AdminBundledAssets: bundled $assetPath not available: ${e.message}")
            null
        }
    }
}
