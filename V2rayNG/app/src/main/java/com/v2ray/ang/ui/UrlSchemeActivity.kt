package com.v2ray.ang.ui

import android.os.Bundle
import androidx.compose.runtime.Composable
import com.v2ray.ang.ui.mobile.base.BaseComponentActivity

/**
 * Importing configs through shared links (ACTION_SEND) or the v2rayng:// scheme is
 * disabled: configs are admin-managed and only the built-in admin subscription
 * ("Config Gratis") may fill them. The activity still exists for manifest compatibility
 * but immediately finishes without importing anything.
 */
class UrlSchemeActivity : BaseComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }

    @Composable
    override fun ScreenContent() {
    }
}
