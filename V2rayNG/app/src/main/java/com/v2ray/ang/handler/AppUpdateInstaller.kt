package com.v2ray.ang.handler

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.UrlContentRequest
import com.v2ray.ang.extension.toast
import com.v2ray.ang.util.HttpUtil
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Downloads the new APK from GitHub releases and hands it to the system installer.
 * Installing over the old version keeps all configs — no uninstall needed, as long
 * as both builds share the same signing key.
 */
object AppUpdateInstaller {

    private const val APK_NAME = "BaseTunnel-update.apk"

    /**
     * Downloads [downloadUrl] in background and opens the system installer.
     * Retries twice on failure: release assets sit on GitHub CDN, which carrier
     * networks (XL/Telkomsel) frequently stall mid-transfer.
     * Must be called from a coroutine (network on IO).
     */
    suspend fun downloadAndInstall(context: Context, downloadUrl: String) = withContext(Dispatchers.IO) {
        context.toast(R.string.update_downloading)
        val target = File(context.cacheDir, APK_NAME)
        var ok = false
        for (attempt in 1..3) {
            if (downloadToFile(downloadUrl, target)) {
                ok = true
                break
            }
            LogUtil.w(AppConfig.TAG, "AppUpdateInstaller: download attempt $attempt failed for $downloadUrl")
            if (attempt < 3) delay(3000L)
        }
        if (!ok || target.length() <= 0L) {
            LogUtil.e(AppConfig.TAG, "AppUpdateInstaller: download failed for $downloadUrl")
            withContext(Dispatchers.Main) { context.toast(R.string.update_download_failed) }
            return@withContext false
        }

        withContext(Dispatchers.Main) {
            installApk(context, target)
        }
        true
    }

    /** Single download attempt, never leaves a partial file behind. */
    private suspend fun downloadToFile(downloadUrl: String, target: File): Boolean =
        HttpUtil.downloadToFile(
            UrlContentRequest(url = downloadUrl, timeout = 600_000),
            target
        )

    /**
     * Opens the system installer for [apk]. Requests the "install unknown apps"
     * permission first when it is missing (Android 8+).
     */
    fun installApk(context: Context, apk: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                !context.packageManager.canRequestPackageInstalls()
            ) {
                context.toast(R.string.update_need_install_permission)
                val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                    data = Uri.parse("package:${context.packageName}")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                try {
                    context.startActivity(intent)
                } catch (e: ActivityNotFoundException) {
                    LogUtil.e(AppConfig.TAG, "AppUpdateInstaller: unknown-app-sources settings not found", e)
                }
                return
            }

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.cache", apk)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(intent)
            LogUtil.i(AppConfig.TAG, "AppUpdateInstaller: installer launched for ${apk.name}")
        } catch (e: Exception) {
            LogUtil.e(AppConfig.TAG, "AppUpdateInstaller: failed to launch installer", e)
            context.toast(R.string.update_download_failed)
        }
    }
}
