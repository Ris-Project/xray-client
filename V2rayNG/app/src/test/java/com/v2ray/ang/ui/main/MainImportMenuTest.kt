package com.v2ray.ang.ui.main

import com.v2ray.ang.AppConfig
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.ui.mobile.main.component.MainMoreMenuAction
import com.v2ray.ang.ui.mobile.main.component.ServerMenuAction
import com.v2ray.ang.ui.mobile.main.component.isUserOwnedConfig
import com.v2ray.ang.ui.mobile.main.component.serverMenuActions
import com.v2ray.ang.ui.tv.main.tvMoreMenuActions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class MainImportMenuTest {

    private fun profile(subId: String) = ProfileItem(
        configType = EConfigType.VMESS,
        subscriptionId = subId,
    )

    @Test
    fun tvMoreMenuLeavesRestartToTheToolbarAndOmitsManagementActions() {
        // Configs are admin-managed: bulk deletes and export are removed from the TV menu too.
        assertEquals(
            setOf(
                MainMoreMenuAction.RestartService,
                MainMoreMenuAction.DeleteAll,
                MainMoreMenuAction.DeleteDuplicate,
                MainMoreMenuAction.DeleteInvalid,
                MainMoreMenuAction.ExportAll,
            ),
            MainMoreMenuAction.entries - tvMoreMenuActions.toSet()
        )
    }

    @Test
    fun adminOwnedShareMenuShowsNothing() {
        // Configs from the admin subscription groups are admin-managed: sharing, editing
        // and deleting are all locked out.
        assertEquals(
            emptyList<ServerMenuAction>(),
            serverMenuActions(
                isComplexProfile = false,
                includeManagementActions = false,
                profile = profile(AppConfig.ADMIN_CONFIG_SUB_ID),
            )
        )
        assertEquals(
            emptyList<ServerMenuAction>(),
            serverMenuActions(
                isComplexProfile = false,
                includeManagementActions = true,
                profile = profile(AppConfig.ADMIN_SSH_CONFIG_SUB_ID),
            )
        )
    }

    @Test
    fun userOwnedConfigKeepsEditAndDelete() {
        // The user's own profiles (grup "Config Saya", manual import, "Tambah Config")
        // must stay editable and deletable even under the config lock - the whole point
        // of the group, and the fix for "hapus config saya".
        assertTrue(isUserOwnedConfig(profile(AppConfig.USER_CONFIG_SUB_ID)))
        assertTrue(isUserOwnedConfig(profile("")))
        assertFalse(isUserOwnedConfig(profile(AppConfig.ADMIN_CONFIG_SUB_ID)))

        assertEquals(
            listOf(ServerMenuAction.Edit, ServerMenuAction.Delete),
            serverMenuActions(
                isComplexProfile = false,
                includeManagementActions = true,
                profile = profile(AppConfig.USER_CONFIG_SUB_ID),
            )
        )
        assertEquals(
            listOf(ServerMenuAction.Edit, ServerMenuAction.Delete),
            serverMenuActions(
                isComplexProfile = true,
                includeManagementActions = true,
                profile = profile(""),
            )
        )
    }
}
