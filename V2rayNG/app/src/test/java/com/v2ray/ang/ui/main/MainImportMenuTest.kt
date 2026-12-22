package com.v2ray.ang.ui.main

import com.v2ray.ang.ui.mobile.main.component.MainMoreMenuAction
import com.v2ray.ang.ui.mobile.main.component.ServerMenuAction
import com.v2ray.ang.ui.mobile.main.component.serverMenuActions
import com.v2ray.ang.ui.tv.main.tvMoreMenuActions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MainImportMenuTest {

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
    fun lockedShareMenuShowsNothing() {
        // Configs are admin-managed: sharing, editing and deleting are all locked out.
        assertEquals(
            emptyList<ServerMenuAction>(),
            serverMenuActions(isComplexProfile = false, includeManagementActions = false)
        )
    }

    @Test
    fun lockedMoreMenuShowsNothing() {
        assertEquals(
            emptyList<ServerMenuAction>(),
            serverMenuActions(isComplexProfile = false, includeManagementActions = true)
        )
    }

    @Test
    fun lockedComplexProfileMenuShowsNothing() {
        assertEquals(
            emptyList<ServerMenuAction>(),
            serverMenuActions(isComplexProfile = true, includeManagementActions = true)
        )
    }
}
