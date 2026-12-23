package com.v2ray.ang.handler

import com.v2ray.ang.AppConfig
import com.v2ray.ang.AngApplication
import com.v2ray.ang.dto.entities.SubscriptionItem
import com.v2ray.ang.dto.SubscriptionUpdateMessage
import com.v2ray.ang.helper.MessageHelper
import com.v2ray.ang.util.LogUtil

/**
 * Manages the built-in admin subscriptions (the only config methods shown to users).
 *
 * The admin (RiswanTSM) only edits configs/gratisv2ray.txt (v2ray links) and
 * configs/gratisssh.txt (SSH accounts) in the repository. On every app start the app
 * makes sure the built-in subscriptions exist and auto-update them; the subscription
 * engine replaces removed/changed configs (old ones deleted).
 *
 * - "Config Gratis V2Ray" (Admin RiswanTSM) <- configs/gratisv2ray.txt
 * - "Config Gratis SSH" (Admin RiswanTSM)   <- configs/gratisssh.txt
 * - "Config Saya"                            <- the user's own profiles (no URL, never updated)
 * - The legacy "Config Premium" method is fully retired (premium.txt deleted from the
 *   repo): it is removed on start if an old install still has it.
 */
object AdminConfigManager {

    private data class BuiltinSubscription(val id: String, val remarks: String, val url: String)

    private val builtinSubscriptions = listOf(
        BuiltinSubscription(
            AppConfig.ADMIN_CONFIG_SUB_ID,
            AppConfig.ADMIN_CONFIG_SUB_REMARKS,
            AppConfig.ADMIN_CONFIG_URL
        ),
        BuiltinSubscription(
            AppConfig.ADMIN_SSH_CONFIG_SUB_ID,
            AppConfig.ADMIN_SSH_CONFIG_SUB_REMARKS,
            AppConfig.ADMIN_SSH_CONFIG_URL
        ),
    )

    /**
     * Makes sure the built-in subscription exists and points to the current URL, and
     * removes the legacy "Config Premium" subscription left over from older builds.
     * Safe to call repeatedly (idempotent). Returns true when the subscription was created.
     */
    fun ensureSubscriptions(): Boolean {
        var created = false
        builtinSubscriptions.forEach { builtin ->
            created = ensureSubscription(builtin) || created
        }
        ensureUserConfigSubscription()
        removeLegacyPremiumSubscription()
        return created
    }

    /**
     * Makes sure the user's own "Config Saya" group exists. It has no URL and is
     * disabled, so no update job is scheduled for it and no subscription refresh can
     * ever replace its profile index - manual profiles survive every update.
     * Safe to call repeatedly (idempotent).
     */
    private fun ensureUserConfigSubscription() {
        if (MmkvManager.decodeSubscription(AppConfig.USER_CONFIG_SUB_ID) == null) {
            val item = SubscriptionItem(
                remarks = AppConfig.USER_CONFIG_SUB_REMARKS,
                url = "",
                enabled = false,
                autoUpdate = false,
                updateInterval = AppConfig.SUBSCRIPTION_MIN_INTERVAL_MINUTES,
                lastUpdated = -1,
            )
            MmkvManager.encodeSubscription(AppConfig.USER_CONFIG_SUB_ID, item)
            LogUtil.i(AppConfig.TAG, "AdminConfigManager: user group '${AppConfig.USER_CONFIG_SUB_REMARKS}' created")
        }
    }

    /**
     * The "Config Premium" (default) method was retired and premium.txt deleted from the
     * repo: users only see "Config Gratis".
     * Deleting the subscription also deletes its profiles from the device.
     */
    private fun removeLegacyPremiumSubscription() {
        if (MmkvManager.decodeSubscription(AppConfig.PREMIUM_CONFIG_SUB_ID) != null) {
            MmkvManager.removeSubscription(AppConfig.PREMIUM_CONFIG_SUB_ID)
            LogUtil.i(AppConfig.TAG, "AdminConfigManager: legacy 'Config Premium' subscription removed (hidden)")
        }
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
