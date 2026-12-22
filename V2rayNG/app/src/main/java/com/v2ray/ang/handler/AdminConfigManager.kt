package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.AngApplication
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.dto.SubscriptionUpdateMessage
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.util.LogUtil

/**
 * Manages the built-in admin subscriptions (the two config methods).
 *
 * The admin (RiswanTSM) only edits configs/premium.txt and configs/gratis.txt in the
 * repository. On every app start the app makes sure both built-in subscriptions exist,
 * auto-updates them, and the subscription engine replaces removed/changed configs
 * (old ones deleted). Users never need to import configs manually.
 *
 * - "Config Premium" (default method)  <- configs/premium.txt
 * - "Config Gratis (Admin RiswanTSM)"  <- configs/gratis.txt
 */
object AdminConfigManager {

    private data class BuiltinSubscription(val id: String, val remarks: String, val url: String)

    private val builtinSubscriptions = listOf(
        BuiltinSubscription(
            AppConfig.PREMIUM_CONFIG_SUB_ID,
            AppConfig.PREMIUM_CONFIG_SUB_REMARKS,
            AppConfig.PREMIUM_CONFIG_URL
        ),
        BuiltinSubscription(
            AppConfig.ADMIN_CONFIG_SUB_ID,
            AppConfig.ADMIN_CONFIG_SUB_REMARKS,
            AppConfig.ADMIN_CONFIG_URL
        ),
    )

    /**
     * Makes sure both built-in subscriptions exist and point to the current URLs.
     * Safe to call repeatedly (idempotent). Returns true when any subscription was created.
     */
    fun ensureSubscriptions(): Boolean {
        var created = false
        builtinSubscriptions.forEach { builtin ->
            created = ensureSubscription(builtin) || created
        }
        return created
    }

    private fun ensureSubscription(builtin: BuiltinSubscription): Boolean {
        val existing = MmkvManager.decodeSubscription(builtin.id)
        if (existing == null) {
            val item = SubscriptionItem(
                remarks = builtin.remarks,
                url = builtin.url,
                enabled = true,
                autoUpdate = true,
                updateInterval = AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES,
                lastUpdated = -1,
            )
            MmkvManager.encodeSubscription(builtin.id, item)
            LogUtil.i(AppConfig.TAG, "AdminConfigManager: built-in subscription '${builtin.remarks}' created")
            return true
        }

        // Keep the built-in subscription aligned with this build's source URL and label.
        var dirty = false
        if (!existing.enabled || !existing.autoUpdate ||
            existing.url != builtin.url || existing.remarks != builtin.remarks
        ) {
            existing.enabled = true
            existing.autoUpdate = true
            existing.url = builtin.url
            existing.remarks = builtin.remarks
            dirty = true
        }
        if (dirty) {
            MmkvManager.encodeSubscription(builtin.id, existing)
            LogUtil.i(AppConfig.TAG, "AdminConfigManager: built-in subscription '${builtin.remarks}' refreshed")
        }
        return false
    }

    /**
     * Forces an immediate update of the built-in subscriptions, throttled so the admin
     * sources are not hammered on every app start (min 10 minutes between fetches).
     * A subscription that has never been updated is always fetched immediately.
     */
    fun forceUpdateIfStale() {
        val now = System.currentTimeMillis()
        val staleIds = builtinSubscriptions.mapNotNull { builtin ->
            val sub = MmkvManager.decodeSubscription(builtin.id) ?: return@mapNotNull null
            val stale = sub.lastUpdated <= 0L ||
                    (now - sub.lastUpdated) > AppConfig.ADMIN_SUB_FORCE_UPDATE_THROTTLE_MS
            if (stale) builtin.id else null
        }
        if (staleIds.isEmpty()) return

        LogUtil.i(AppConfig.TAG, "AdminConfigManager: forcing auto-update of ${staleIds.size} built-in subscription(s)")
        MessageHelper.sendMsg2SubscriptionService(
            AngApplication.application,
            SubscriptionUpdateMessage(AppConfig.MSG_SUB_UPDATE_START, true, staleIds)
        )
    }
}
