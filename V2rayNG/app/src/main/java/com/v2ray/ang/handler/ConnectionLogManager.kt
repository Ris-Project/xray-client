package com.v2ray.ang.handler

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.v2ray.ang.AppConfig
import com.v2ray.ang.util.JsonUtil
import com.v2ray.ang.util.LogUtil

/**
 * Live connection log for the "Log" tab (HTTP Custom style: one line per tunnel
 * step - TCP connect, payload, server answers, SSH login, connection test).
 *
 * Lines are written by the daemon process while the tunnel runs and read by the
 * UI process, so they live in MMKV (multiprocess safe), capped to the newest
 * [MAX_LINES] entries. Written from the same places [LogUtil] traces the SSH
 * handshake, but in short Indonesian sentences a tunnel-app user expects.
 */
object ConnectionLogManager {

    private const val MAX_LINES = 400
    private val listType = object : TypeToken<List<Line>>() {}.type

    /** Severity of one line; drives the colour in the Log tab. */
    const val LEVEL_INFO = "info"
    const val LEVEL_OK = "ok"
    const val LEVEL_WARN = "warn"
    const val LEVEL_ERROR = "error"

    data class Line(
        val time: Long = 0L,
        val text: String = "",
        val level: String = LEVEL_INFO,
    )

    /** Appends one line (newest first). Safe to call from any process, cheap enough per handshake step. */
    @JvmOverloads
    fun log(text: String, level: String = LEVEL_INFO) {
        try {
            val lines = decode().toMutableList()
            lines.add(0, Line(time = System.currentTimeMillis(), text = text, level = level))
            while (lines.size > MAX_LINES) {
                lines.removeAt(lines.size - 1)
            }
            MmkvManager.encodeSettings(AppConfig.CACHE_CONNECTION_LOG, JsonUtil.toJson(lines))
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "ConnectionLogManager: log failed: ${e.message}")
        }
    }

    fun ok(text: String) = log(text, LEVEL_OK)

    fun warn(text: String) = log(text, LEVEL_WARN)

    fun error(text: String) = log(text, LEVEL_ERROR)

    /** The stored log, newest first. */
    fun decode(): List<Line> {
        return try {
            val raw = MmkvManager.decodeSettingsString(AppConfig.CACHE_CONNECTION_LOG).orEmpty()
            if (raw.isBlank()) {
                emptyList()
            } else {
                Gson().fromJson<List<Line>>(raw, listType) ?: emptyList()
            }
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "ConnectionLogManager: decode failed: ${e.message}")
            emptyList()
        }
    }

    /** Clears the log (Log tab menu). */
    fun clear() {
        MmkvManager.encodeSettings(AppConfig.CACHE_CONNECTION_LOG, "")
    }
}
