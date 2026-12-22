package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.AngApplication
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.dto.SubscriptionUpdateMessage
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.util.LogUtil

/**
 * Manages the built-in admin subscription.
 *
 * The admin (RiswanTSM) only edits configs/config.txt in the repository. On every
 * app start the app makes sure the built-in subscription exists, auto-updates it,
 * and the subscription engine replaces removed/changed configs (old ones deleted).
 * Users never need to import configs manually.
 */
object AdminConfigManager {

    /**
     * Makes sure the built-in admin subscription exists and points to the current URL.
     * Safe to call repeatedly (idempotent). Returns true when a new subscription was created.
     */
    fun ensureSubscription(): Boolean {
        val existing = MmkvManager.decodeSubscription(AppConfig.ADMIN_CONFIG_SUB_ID)
        if (existing == null) {
            val item = SubscriptionItem(
                remarks = AppConfig.ADMIN_CONFIG_SUB_REMARKS,
                url = AppConfig.ADMIN_CONFIG_URL,
                enabled = true,
                autoUpdate = true,
                updateInterval = AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES,
                lastUpdated = -1,
            )
            MmkvManager.encodeSubscription(AppConfig.ADMIN_CONFIG_SUB_ID, item)
            LogUtil.i(AppConfig.TAG, "AdminConfigManager: built-in admin subscription created")
            return true
        }

        // Keep the built-in subscription aligned with this build's source URL.
        if (!existing.enabled || !existing.autoUpdate || existing.url != AppConfig.ADMIN_CONFIG_URL) {
            existing.enabled = true
            existing.autoUpdate = true
            existing.url = AppConfig.ADMIN_CONFIG_URL
            MmkvManager.encodeSubscription(AppConfig.ADMIN_CONFIG_SUB_ID, existing)
            LogUtil.i(AppConfig.TAG, "AdminConfigManager: built-in admin subscription refreshed")
        }
        return false
    }

    /**
     * Forces an immediate update of the admin subscription, throttled so the admin
     * source is not hammered on every app start (min 10 minutes between fetches).
     * A subscription that has never been updated is always fetched immediately.
     */
    fun forceUpdateIfStale() {
        val sub = MmkvManager.decodeSubscription(AppConfig.ADMIN_CONFIG_SUB_ID) ?: return
        val now = System.currentTimeMillis()
        val stale = sub.lastUpdated <= 0L ||
                (now - sub.lastUpdated) > AppConfig.ADMIN_SUB_FORCE_UPDATE_THROTTLE_MS
        if (!stale) return

        LogUtil.i(AppConfig.TAG, "AdminConfigManager: forcing admin config auto-update")
        MessageHelper.sendMsg2SubscriptionService(
            AngApplication.application,
            SubscriptionUpdateMessage(AppConfig.MSG_SUB_UPDATE_START, true, listOf(AppConfig.ADMIN_CONFIG_SUB_ID))
        )
    }
}
