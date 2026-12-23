package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.ui.mobile.compose.ArtBackdropTheme
import com.v2ray.ang.ui.mobile.compose.LocalDarkTheme
import com.v2ray.ang.ui.mobile.compose.DonationQrisDialog
import com.v2ray.ang.ui.mobile.compose.QRCodeDialog
import com.v2ray.ang.ui.mobile.compose.SubscriptionUpdateDialog
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.SettingsActivity
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.util.Utils
import com.v2ray.ang.vm.MainViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

@Composable
fun MainScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
) {
    val uiState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val groups = uiState.groups
    val isLoading by mainViewModel.isLoading.collectAsStateWithLifecycle()
    val isRunning = uiState.isRunning
    val displayText = mainViewModel.formatStatus(uiState.status)
    val selectedGuid = uiState.selectedGuid
    val confirmRemove = uiState.confirmRemove
    val shareQRCodeBitmap = uiState.shareQRCodeBitmap
    val updatePrompt by mainViewModel.updatePrompt.collectAsStateWithLifecycle()

    val isDarkTheme = LocalDarkTheme.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    val searchQuery = uiState.searchQuery
    var showDelAllConfirm by remember { mutableStateOf(false) }
    var showDelDuplicateConfirm by remember { mutableStateOf(false) }
    var showDelInvalidConfirm by remember { mutableStateOf(false) }
    var showSubscriptionUpdateDialog by remember { mutableStateOf(false) }
    var showDonationDialog by remember { mutableStateOf(false) }
    var showRemoveConfirm by rememberSaveable(stateSaver = ServerDeleteTarget.Saver) {
        mutableStateOf<ServerDeleteTarget?>(null)
    }

    var shareTarget by remember { mutableStateOf<Triple<String, ProfileItem, Boolean>?>(null) }
    val removeServer: (String, String) -> Unit = { guid, profileName ->
        if (confirmRemove) {
            showRemoveConfirm = ServerDeleteTarget(guid, profileName)
        } else {
            onAction(MainAction.RemoveServer(guid))
        }
    }

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { groups.size.coerceAtLeast(1) }
    )

    LaunchedEffect(groups, uiState.selectedGroupId) {
        if (groups.isEmpty()) return@LaunchedEffect
        val selectedIndex = groups.indexOfFirst { it.id == uiState.selectedGroupId }
            .takeIf { it >= 0 } ?: 0
        if (!pagerState.isScrollInProgress && pagerState.settledPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }

    val latestGroups by rememberUpdatedState(groups)
    // Height of the floating connection bar, so the server lists can scroll clear of it.
    var bottomBarHeightPx by remember { mutableIntStateOf(0) }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { page ->
                val currentGroups = latestGroups
                if (page in currentGroups.indices) {
                    onAction(MainAction.SelectGroup(currentGroups[page].id))
                }
            }
    }

    MainDialogs(
        showDelAllConfirm = showDelAllConfirm,
        onDismissDelAll = { showDelAllConfirm = false },
        onConfirmDelAll = { showDelAllConfirm = false; onAction(MainAction.RemoveAllServers) },
        showDelDuplicateConfirm = showDelDuplicateConfirm,
        onDismissDelDuplicate = { showDelDuplicateConfirm = false },
        onConfirmDelDuplicate = { showDelDuplicateConfirm = false; onAction(MainAction.RemoveDuplicateServers) },
        showDelInvalidConfirm = showDelInvalidConfirm,
        onDismissDelInvalid = { showDelInvalidConfirm = false },
        onConfirmDelInvalid = { showDelInvalidConfirm = false; onAction(MainAction.RemoveInvalidServers) },
        showRemoveConfirm = showRemoveConfirm,
        onDismissRemove = { showRemoveConfirm = null },
        onConfirmRemove = { guid -> showRemoveConfirm = null; onAction(MainAction.RemoveServer(guid)) }
    )

    if (shareTarget != null) {
        val (guid, profile, more) = shareTarget!!
        ShareMethodDialog(
            guid = guid,
            profile = profile,
            more = more,
            onDismiss = { shareTarget = null },
            onAction = onAction,
            onRemove = removeServer,
        )
    }
    if (shareQRCodeBitmap != null) {
        QRCodeDialog(bitmap = shareQRCodeBitmap, onDismiss = { onAction(MainAction.DismissQRCodeDialog) })
    }
    if (showSubscriptionUpdateDialog) {
        SubscriptionUpdateDialog(
            onLoadingStateChanged = { loading -> mainViewModel.setLoading(loading) },
            onUpdated = {
                onAction(MainAction.RefreshGroups)
                mainViewModel.refreshSelectedGuid()
            },
            onDismiss = { showSubscriptionUpdateDialog = false }
        )
    }
    if (showDonationDialog) {
        DonationQrisDialog(onDismiss = { showDonationDialog = false })
    }

    updatePrompt?.let { update ->
        AlertDialog(
            onDismissRequest = { mainViewModel.dismissUpdatePrompt() },
            title = { Text(stringResource(R.string.update_new_version_title, update.latestVersion ?: "")) },
            text = { Text(stringResource(R.string.update_new_version_message)) },
            confirmButton = {
                TextButton(onClick = {
                    mainViewModel.dismissUpdatePrompt()
                    update.downloadUrl?.let { url -> onAction(MainAction.UpdateAppNow(url)) }
                }) {
                    Text(stringResource(R.string.update_now_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { mainViewModel.dismissUpdatePrompt() }) {
                    Text(stringResource(R.string.update_later_button))
                }
            },
            containerColor = MaterialTheme.colorScheme.surface
        )
    }

    // Dark palette wrapper: keeps every text/icon on the config page light and readable
    // over the navy promo-art backdrop, whatever the system theme is.
    ArtBackdropTheme {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                MainDrawerContent(
                    drawerState = drawerState,
                    onNavigate = { route ->
                        scope.launch { drawerState.close() }
                        onNavigate(route)
                    }
                )
            }
        ) {
            Scaffold(
                // Fully transparent chrome: the brand art shows through behind every UI element.
                containerColor = Color.Transparent,
                contentWindowInsets = ScaffoldDefaults.contentWindowInsets,
                bottomBar = {
                    // BaseTunnel bottom navigation: Home, Stats, WA Admin, Pengaturan.
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        bottomNavItems().forEachIndexed { index, item ->
                            NavigationBarItem(
                                selected = selectedTab == index,
                                onClick = {
                                    if (item.settings) {
                                        // Pengaturan opens the existing settings screen.
                                        context.startActivity(android.content.Intent(context, SettingsActivity::class.java))
                                    } else {
                                        selectedTab = index
                                        if (selectedTab == 0) showSearch = false
                                    }
                                },
                                icon = {
                                    Icon(
                                        painter = painterResource(item.iconRes),
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) }
                            )
                        }
                    }
                },
                topBar = {
                    MainTopBar(
                        isLoading = isLoading,
                        showSearch = showSearch,
                        searchQuery = searchQuery,
                        onSearchQueryChange = { onAction(MainAction.Search(it)) },
                        onSearchClose = {
                            onAction(MainAction.Search(""))
                            showSearch = false
                        },
                        onSearchToggle = { show: Boolean -> showSearch = show },
                        onMenuClick = { scope.launch { drawerState.open() } },
                        onMoreMenuAction = { action ->
                            when (action) {
                                MainMoreMenuAction.RestartService -> onAction(MainAction.RestartService)
                                MainMoreMenuAction.DeleteAll -> showDelAllConfirm = true
                                MainMoreMenuAction.DeleteDuplicate -> showDelDuplicateConfirm = true
                                MainMoreMenuAction.DeleteInvalid -> showDelInvalidConfirm = true
                                MainMoreMenuAction.ExportAll -> onAction(MainAction.ExportAll)
                                MainMoreMenuAction.LocateSelected -> onAction(MainAction.LocateSelectedServer)
                                MainMoreMenuAction.SortByTestResults -> onAction(MainAction.SortByTestResults)
                                MainMoreMenuAction.TestAll -> onAction(MainAction.TestAllServers)
                                MainMoreMenuAction.TestAllRealPing -> onAction(MainAction.TestRealAllServers)
                                MainMoreMenuAction.UpdateSubscriptions -> onAction(MainAction.UpdateSubscriptions)
                                MainMoreMenuAction.UpdateSubscriptionsMore -> showSubscriptionUpdateDialog = true
                            }
                        }
                    )
                },
                floatingActionButton = {},
            ) { innerPadding ->
                val layoutDirection = LocalLayoutDirection.current
                val bottomBarHeight = with(LocalDensity.current) { bottomBarHeightPx.toDp() }

                Box(Modifier.fillMaxSize()) {
                    // The brand artwork as the full-page background, shown behind every state.
                    Image(
                        painter = painterResource(R.drawable.brand_background),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                    // Dark gradient scrim over the colorful artwork: keeps every white
                    // label, heading and status line clearly readable on top of it while
                    // still letting the vibrant wallpaper colors show through.
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x1A000000), Color(0x33000000), Color(0x59000000))
                                )
                            )
                    )
                    when (selectedTab) {
                        1 -> StatsScreen(
                            isRunning = isRunning,
                            runningServerName = remember(selectedGuid) {
                                selectedGuid?.let { MmkvManager.decodeServerConfig(it)?.remarks }.orEmpty()
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding(), bottom = bottomBarHeight)
                        )

                        2 -> WaAdminScreen(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding(), bottom = bottomBarHeight)
                        )

                        else -> {
                            if (groups.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        // No bottom padding: the lists run behind the floating connection bar.
                                        .padding(
                                            start = innerPadding.calculateStartPadding(layoutDirection),
                                            top = innerPadding.calculateTopPadding(),
                                            end = innerPadding.calculateEndPadding(layoutDirection)
                                        )
                                ) {
                                    BrandBanner(
                                        onJoinChannel = { Utils.openUri(context, AppConfig.WA_CHANNEL_URL) },
                                        onDonate = { showDonationDialog = true }
                                    )

                                    if (groups.size > 1) {
                                        SectionHeader(stringResource(R.string.config_section_pick))
                                        GroupTabBar(
                                            groups = groups,
                                            selectedTabIndex = pagerState.currentPage.coerceIn(0, groups.lastIndex),
                                            mainViewModel = mainViewModel,
                                            onTabClick = { targetIndex ->
                                                scope.launch {
                                                    pagerState.navigateToPageOptimized(
                                                        targetPage = targetIndex,
                                                        animateAdjacentPage = true
                                                    )
                                                }
                                            }
                                        )
                                        SectionHeader(stringResource(R.string.config_section_list))
                                    }

                                    HorizontalPager(
                                        state = pagerState,
                                        modifier = Modifier.fillMaxSize(),
                                        userScrollEnabled = true,
                                        beyondViewportPageCount = 1,
                                        key = { page -> groups.getOrNull(page)?.id ?: "group-page-$page" }
                                    ) { page ->
                                        val group = groups.getOrNull(page) ?: return@HorizontalPager

                                        GroupPagerPage(
                                            groupId = group.id,
                                            mainViewModel = mainViewModel,
                                            selectedGuid = selectedGuid,
                                            locateTarget = uiState.locateTarget,
                                            searchQuery = searchQuery,
                                            onSelectServer = { guid -> onAction(MainAction.SelectServer(guid)) },
                                            onEditServer = { guid, profile -> onAction(MainAction.EditServer(guid, profile)) },
                                            onShareServer = { guid, profile ->
                                                // Admin subscription configs stay locked; the user's own
                                                // profiles ("Config Saya") get the edit/delete menu.
                                                if (isUserOwnedConfig(profile)) {
                                                    shareTarget = Triple(guid, profile, false)
                                                }
                                            },
                                            onMoreServer = { guid, profile ->
                                                if (isUserOwnedConfig(profile)) {
                                                    shareTarget = Triple(guid, profile, true)
                                                }
                                            },
                                            onRemoveServer = removeServer,
                                            contentPadding = PaddingValues(
                                                start = 0.dp,
                                                top = 0.dp,
                                                end = 0.dp,
                                                bottom = bottomBarHeight + 8.dp
                                            )
                                        )
                                    }
                                }
                            } else {
                                // Empty state: the transparent brand art with a hint that configs
                                // are filled automatically by the admin.
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(top = innerPadding.calculateTopPadding())
                                        .padding(bottom = bottomBarHeight + 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Image(
                                        painter = painterResource(R.drawable.brand_logo),
                                        contentDescription = null,
                                        modifier = Modifier
                                            .size(150.dp)
                                            .alpha(0.65f)
                                    )
                                    Spacer(Modifier.height(16.dp))
                                    Text(
                                        text = stringResource(R.string.brand_empty_config_hint),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    MainBottomBar(
                        displayText = displayText,
                        isRunning = isRunning,
                        isDarkTheme = isDarkTheme,
                        onAction = onAction,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            // Measure the full distance from the screen bottom to the top
                            // of the bar (gap to the navigation bar + bar itself), so the
                            // config lists scroll clear of the whole floating pill.
                            .onSizeChanged { bottomBarHeightPx = it.height }
                            // The content Box spans the whole screen behind the bottom
                            // navigation bar; lift the connect pill above it, otherwise
                            // the navigation bar paints over the pill completely.
                            .padding(bottom = innerPadding.calculateBottomPadding())
                    )
                }
            }
        }
    }

}

/** Bottom navigation model: Home, Stats, WA Admin, Pengaturan. */
private data class BottomNavItem(val iconRes: Int, val labelRes: Int, val settings: Boolean = false)

private fun bottomNavItems(): List<BottomNavItem> = listOf(
    BottomNavItem(R.drawable.ic_home_24dp, R.string.title_home),
    BottomNavItem(R.drawable.ic_chart_24dp, R.string.title_stats),
    BottomNavItem(R.drawable.ic_whatsapp_24dp, R.string.title_wa_admin),
    BottomNavItem(R.drawable.ic_settings_24dp, R.string.title_settings, settings = true),
)

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    )
}

@Composable
private fun BrandBanner(
    onJoinChannel: () -> Unit,
    onDonate: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        // Wide brand banner artwork: long horizontally, short vertically, with the
        // app branding overlaid on the glowing tunnel art.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .clip(RoundedCornerShape(14.dp))
        ) {
            Image(
                painter = painterResource(R.drawable.brand_banner),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            // Left-side scrim so the brand text stays readable over the bright art.
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0x66000000), Color(0x1F000000), Color(0x00000000))
                        )
                    )
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .matchParentSize()
                    .padding(horizontal = 14.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.brand_logo),
                    contentDescription = null,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                    Text(
                        text = stringResource(R.string.brand_tagline),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xE6FFFFFF)
                    )
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDonate) {
                Icon(
                    painter = painterResource(R.drawable.ic_donate_24dp),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.brand_donate_button),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            TextButton(onClick = onJoinChannel) {
                Icon(
                    painter = painterResource(R.drawable.ic_promotion_24dp),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    stringResource(R.string.brand_join_wa_channel),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}
