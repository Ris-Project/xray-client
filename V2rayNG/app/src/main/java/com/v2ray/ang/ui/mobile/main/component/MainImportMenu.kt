package com.v2ray.ang.ui.mobile.main.component

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.extension.isComplexType
import com.v2ray.ang.ui.mobile.compose.AppDropdownMenuItems
import com.v2ray.ang.ui.mobile.compose.SelectListDialog
import com.v2ray.ang.ui.mobile.main.MainAction

enum class MainMoreMenuAction(@StringRes val labelRes: Int) {
    RestartService(R.string.title_service_restart),
    DeleteAll(R.string.title_del_all_config),
    DeleteDuplicate(R.string.title_del_duplicate_config),
    DeleteInvalid(R.string.title_del_invalid_config),
    ExportAll(R.string.title_export_all),
    LocateSelected(R.string.title_locate_selected_config),
    SortByTestResults(R.string.title_sort_by_test_results),
    TestAll(R.string.title_ping_all_server),
    TestAllRealPing(R.string.title_real_ping_all_server),
    UpdateSubscriptions(R.string.title_sub_update),
    UpdateSubscriptionsMore(R.string.title_sub_update_more)
}

internal enum class ServerMenuAction(
    @StringRes val labelRes: Int,
    val isShareAction: Boolean,
    val supportsComplexProfiles: Boolean,
) {
    ShareQRCode(R.string.share_method_qrcode, isShareAction = true, supportsComplexProfiles = false),
    ShareClipboard(R.string.share_method_clipboard, isShareAction = true, supportsComplexProfiles = false),
    ShareFullContent(R.string.share_method_full_content, isShareAction = true, supportsComplexProfiles = true),
    Edit(R.string.action_edit, isShareAction = false, supportsComplexProfiles = true),
    Delete(R.string.action_delete, isShareAction = false, supportsComplexProfiles = true),
}

/**
 * When true, configs from the admin subscription groups are locked in the UI: the
 * admin (RiswanTSM) owns them and their index is replaced wholesale on every
 * subscription update. Profiles the user created themselves stay fully usable.
 */
internal const val CONFIG_LOCK_ENABLED = true

/**
 * True when [profile] belongs to the user themselves: it has no subscription at all
 * (ungrouped leftover - the "Config Saya" group itself is deleted on start, there is
 * no manual config add anymore). These profiles may still be edited and deleted from
 * the UI; admin subscription profiles (subId set to an admin group) stay locked.
 */
internal fun isUserOwnedConfig(profile: ProfileItem): Boolean =
    profile.subscriptionId.isNullOrEmpty() ||
            profile.subscriptionId == com.v2ray.ang.AppConfig.USER_CONFIG_SUB_ID

internal fun serverMenuActions(
    isComplexProfile: Boolean,
    includeManagementActions: Boolean,
    profile: ProfileItem,
): List<ServerMenuAction> {
    // Admin-owned configs: no share, no edit, and no delete in any menu. Deletion only
    // ever happens through the admin subscription auto-replace. The user's own configs
    // ("Config Saya") stay editable and deletable.
    if (CONFIG_LOCK_ENABLED) {
        return if (isUserOwnedConfig(profile)) {
            listOf(ServerMenuAction.Edit, ServerMenuAction.Delete)
        } else {
            emptyList()
        }
    }
    return ServerMenuAction.entries.filter { action ->
        (includeManagementActions || action.isShareAction) &&
                (!isComplexProfile || action.supportsComplexProfiles)
    }
}

@Composable
fun MoreMenuContent(onSelected: (MainMoreMenuAction) -> Unit) = AppDropdownMenuItems(
    // Configs are admin-managed: exporting (sharing) and every bulk-delete option are hidden.
    items = MainMoreMenuAction.entries.filter { action ->
        !CONFIG_LOCK_ENABLED || action !in setOf(
            MainMoreMenuAction.ExportAll,
            MainMoreMenuAction.DeleteAll,
            MainMoreMenuAction.DeleteDuplicate,
            MainMoreMenuAction.DeleteInvalid,
        )
    },
    labelRes = { it.labelRes },
    onSelected = onSelected
)

@Composable
fun ShareMethodDialog(
    guid: String,
    profile: ProfileItem,
    more: Boolean,
    onDismiss: () -> Unit,
    onAction: (MainAction) -> Unit,
    onRemove: (String, String) -> Unit,
) {
    val menuActions = serverMenuActions(
        isComplexProfile = profile.configType.isComplexType(),
        includeManagementActions = more,
        profile = profile,
    )
    SelectListDialog(
        options = menuActions,
        optionText = { stringResource(it.labelRes) },
        onSelected = { action ->
            onDismiss()
            action.dispatch(guid, profile, onAction, onRemove)
        },
        onDismiss = onDismiss
    )
}

internal fun ServerMenuAction.dispatch(guid: String, profile: ProfileItem, onAction: (MainAction) -> Unit, onRemove: (String, String) -> Unit) {
    when (this) {
        ServerMenuAction.ShareQRCode -> onAction(MainAction.ShareQRCode(guid))
        ServerMenuAction.ShareClipboard -> onAction(MainAction.ShareClipboard(guid))
        ServerMenuAction.ShareFullContent -> onAction(MainAction.ShareFullContent(guid))
        ServerMenuAction.Edit -> onAction(MainAction.EditServer(guid, profile))
        ServerMenuAction.Delete -> onRemove(guid, profile.remarks)
    }
}
