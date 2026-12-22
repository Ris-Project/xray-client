package com.v2ray.ang.ui.main

import com.v2ray.ang.ui.mobile.main.component.MainMoreMenuAction
import com.v2ray.ang.ui.mobile.main.component.ServerMenuAction
import com.v2ray.ang.ui.mobile.main.component.serverMenuActions
import com.v2ray.ang.ui.tv.main.tvMoreMenuActions
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MainImportMenuTest {

    @Test
    fun tvMoreMenuLeavesRestartToTheToolbarAndOmitsDeleteAll() {
        assertEquals(listOf(MainMoreMenuAction.RestartService, MainMoreMenuAction.DeleteAll, MainMoreMenuAction.UpdateSubscriptionsMore),
            MainMoreMenuAction.entries - tvMoreMenuActions.toSet())
    }

    @Test
    fun lockedShareMenuShowsOnlyDelete() {
        // Configs are admin-managed: sharing and editing are locked out of the menu.
        assertEquals(
            listOf(ServerMenuAction.Delete),
            serverMenuActions(isComplexProfile = false, includeManagementActions = false)
        )
    }

    @Test
    fun lockedMoreMenuShowsOnlyDelete() {
        assertEquals(
            listOf(ServerMenuAction.Delete),
            serverMenuActions(isComplexProfile = false, includeManagementActions = true)
        )
    }

    @Test
    fun lockedComplexProfileMenuShowsOnlyDelete() {
        assertEquals(
            listOf(ServerMenuAction.Delete),
            serverMenuActions(isComplexProfile = true, includeManagementActions = true)
        )
    }
}
