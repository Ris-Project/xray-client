package com.v2ray.ang.handler

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil

/**
 * Connection history for the "Riwayat" tab. The daemon records one entry per
 * connect/disconnect; entries live in MMKV (multiprocess safe) and are capped.
 */
object ConnectionHistoryManager {

    private const val MAX_ENTRIES = 50
    private val listType = object : TypeToken<List<Entry>>() {}.type

    data class Entry(
        val time: Long = 0L,
        val name: String = "",
        val type: String = "",
        val started: Boolean = true,
    )

    /** Records one connect/disconnect event. Safe to call from any process. */
    fun record(name: String, type: String, started: Boolean) {
        try {
            val entries = decodeHistory().toMutableList()
            entries.add(0, Entry(time = System.currentTimeMillis(), name = name, type = type, started = started))
            while (entries.size > MAX_ENTRIES) {
                entries.removeAt(entries.size - 1)
            }
            MmkvManager.encodeSettings(AppConfig.CACHE_CONNECTION_HISTORY, JsonUtil.toJson(entries))
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "ConnectionHistoryManager: record failed: ${e.message}")
        }
    }

    /** The stored history, newest first. */
    fun decodeHistory(): List<Entry> {
        return try {
            val raw = MmkvManager.decodeSettingsString(AppConfig.CACHE_CONNECTION_HISTORY).orEmpty()
            if (raw.isBlank()) {
                emptyList()
            } else {
                Gson().fromJson<List<Entry>>(raw, listType) ?: emptyList()
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "ConnectionHistoryManager: decode failed: ${e.message}")
            emptyList()
        }
    }

    /** Clears the history (Riwayat menu). */
    fun clear() {
        MmkvManager.encodeSettings(AppConfig.CACHE_CONNECTION_HISTORY, "")
    }
}
