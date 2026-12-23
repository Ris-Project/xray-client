package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.foundation.shape.CircleShape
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
import com.v2ray.ang.extension.toTrafficString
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
import kotlinx.coroutines.delay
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
    val selectedGuid = uiState.selectedGuid
    val confirmRemove = uiState.confirmRemove
    val shareQRCodeBitmap = uiState.shareQRCodeBitmap
    val updatePrompt by mainViewModel.updatePrompt.collectAsStateWithLifecycle()
    val announcement by mainViewModel.announcement.collectAsStateWithLifecycle()
    val announceUnread by mainViewModel.announceUnread.collectAsStateWithLifecycle()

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

    // Connection-card live state: session duration since the tunnel started and the
    // session traffic totals (written every second by the core stats ticker).
    var connectedAt by remember { mutableLongStateOf(0L) }
    var nowTick by remember { mutableLongStateOf(0L) }
    LaunchedEffect(isRunning) {
        if (isRunning) {
            if (connectedAt == 0L) connectedAt = System.currentTimeMillis()
            while (true) {
                nowTick = System.currentTimeMillis()
                delay(1000)
            }
        } else {
            connectedAt = 0L
            nowTick = 0L
        }
    }
    val sessionSeconds = if (isRunning && connectedAt > 0L) (nowTick - connectedAt) / 1000 else 0L

    var statUp by remember { mutableLongStateOf(0L) }
    var statDown by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) {
            statUp = MmkvManager.decodeSettingsLong(AppConfig.CACHE_STAT_SESSION_UP, 0L)
            statDown = MmkvManager.decodeSettingsLong(AppConfig.CACHE_STAT_SESSION_DOWN, 0L)
            delay(1000)
        }
    }

    // Admin broadcast (kirimbc.txt): fetch once per launch, auto-open when unread.
    var showAnnouncement by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { mainViewModel.fetchAnnouncement() }
    LaunchedEffect(announcement) {
        if (announcement != null) showAnnouncement = true
    }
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

    // Tapping a config card (or its Connect button): select it and start the tunnel;
    // when it is already selected but not running, just start the tunnel.
    val connectFromCard: (String) -> Unit = { guid ->
        if (guid == selectedGuid && !isRunning) {
            onAction(MainAction.ToggleService)
        } else {
            onAction(MainAction.SelectServer(guid))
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

    announcement?.let { message ->
        if (showAnnouncement) {
            AlertDialog(
                onDismissRequest = {
                    showAnnouncement = false
                    mainViewModel.markAnnouncementRead()
                },
                title = { Text(stringResource(R.string.announce_title)) },
                text = { Text(message) },
                confirmButton = {
                    TextButton(onClick = {
                        showAnnouncement = false
                        mainViewModel.markAnnouncementRead()
                    }) {
                        Text(stringResource(R.string.announce_ok))
                    }
                },
                containerColor = MaterialTheme.colorScheme.surface
            )
        }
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
                    // BaseTunnel bottom navigation like the poster: dark navy bar,
                    // active tab bright blue with a small underline, inactive tabs white.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xE60A1533))
                            .navigationBarsPadding()
                    ) {
                        // Thin glowing top edge, like the mockup's floating bar.
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(Color(0x662F9BF0))
                        )
                        Row(modifier = Modifier.fillMaxWidth().height(60.dp)) {
                            bottomNavItems().forEachIndexed { index, item ->
                                val selected = selectedTab == index
                                // Thin vertical separator between the nav items,
                                // like the mockup's floating bar.
                                if (index > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .padding(vertical = 14.dp)
                                            .width(1.dp)
                                            .background(Color(0x2EFFFFFF))
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clickable {
                                            if (item.settings) {
                                                // Pengaturan opens the existing settings screen.
                                                context.startActivity(
                                                    android.content.Intent(context, SettingsActivity::class.java)
                                                )
                                            } else {
                                                selectedTab = index
                                                if (selectedTab == 0) showSearch = false
                                            }
                                        },
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier.weight(1f),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                            Icon(
                                                painter = painterResource(item.iconRes),
                                                contentDescription = stringResource(item.labelRes),
                                                tint = if (selected) AccentBlueBright else Color.White,
                                                modifier = Modifier.size(24.dp)
                                            )
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                text = stringResource(item.labelRes),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                                color = if (selected) AccentBlueBright else Color.White
                                            )
                                        }
                                    }
                                    // Small underline indicator under the active tab.
                                    Box(
                                        modifier = Modifier
                                            .padding(bottom = 3.dp)
                                            .width(40.dp)
                                            .height(3.dp)
                                            .background(
                                                if (selected) AccentBlueBright else Color.Transparent,
                                                RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp)
                                            )
                                    )
                                }
                            }
                        }
                    }
                },
                topBar = {
                    MainTopBar(
                        isLoading = isLoading,
                        showSearch = showSearch,
                        searchQuery = searchQuery,
                        showAnnounceDot = announceUnread,
                        onAnnounceClick = { if (announcement != null) showAnnouncement = true },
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

                Box(Modifier.fillMaxSize()) {
                    // The brand artwork as the full-page background, shown behind every state.
                    Image(
                        painter = painterResource(R.drawable.brand_background),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize()
                    )
                    // Dark gradient scrim over the artwork: the new navy background is
                    // already dark, so only a whisper of shading keeps labels readable
                    // while the neon streaks stay fully visible.
                    Box(
                        Modifier
                            .matchParentSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0x0D000000), Color(0x14000000), Color(0x33000000))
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
                                .padding(top = innerPadding.calculateTopPadding(), bottom = innerPadding.calculateBottomPadding())
                        )

                        2 -> WaAdminScreen(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding(), bottom = innerPadding.calculateBottomPadding())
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
                                    HomeHeaderCard(
                                        onJoinChannel = { Utils.openUri(context, AppConfig.WA_CHANNEL_URL) },
                                        onDonate = { showDonationDialog = true }
                                    )
                                    ConnectionStatusCard(
                                        isRunning = isRunning,
                                        sessionSeconds = sessionSeconds,
                                        totalUp = statUp,
                                        totalDown = statDown,
                                        onToggle = { onAction(MainAction.ToggleService) },
                                        onRefresh = { onAction(MainAction.TestCurrentServer) }
                                    )

                                    if (groups.size > 1) {
                                        SectionHeader(
                                            stringResource(R.string.config_section_pick),
                                            iconRes = R.drawable.ic_layers_24dp
                                        )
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
                                    }

                                    SectionHeader(
                                        stringResource(R.string.config_section_list),
                                        iconRes = R.drawable.ic_cube_24dp,
                                        trailing = {
                                            // Mockup-style link; opens config search so the
                                            // user can really look through every config.
                                            Row(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .clickable { showSearch = true }
                                                    .padding(horizontal = 6.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.action_see_all),
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                                Spacer(Modifier.width(2.dp))
                                                Text(
                                                    text = "\u203A",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color.White
                                                )
                                            }
                                        }
                                    )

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
                                            onConnectCard = connectFromCard,
                                            contentPadding = PaddingValues(
                                                start = 0.dp,
                                                top = 0.dp,
                                                end = 0.dp,
                                                bottom = innerPadding.calculateBottomPadding() + 12.dp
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
                                        .padding(bottom = innerPadding.calculateBottomPadding()),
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
private fun SectionHeader(
    title: String,
    iconRes: Int? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = AccentCyan,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

/** Soft glow blue used across the mockup-style cards and pills. */
private val AccentBlue = Color(0xFF2F6FEF)
private val AccentBlueBright = Color(0xFF1E88E5)
private val AccentCyan = Color(0xFF4FC3F7)
private val AccentGreen = Color(0xFF3DDC78)
private val AccentRed = Color(0xFFE53935)

@Composable
private fun HomeHeaderCard(
    onJoinChannel: () -> Unit,
    onDonate: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // Rounded-square logo tile with a bright glowing border, like the mockup.
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color(0xFF0A1B4D).copy(alpha = 0.85f))
                    .border(2.dp, Color(0xFF2F9BF0), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(R.drawable.brand_logo_mono),
                    contentDescription = null,
                    modifier = Modifier.size(64.dp)
                )
            }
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
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xDEFFFFFF)
                )
            }
        }
        Row(
            modifier = Modifier.padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Compact clickable chips, no TextButton padding, like the poster.
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onDonate)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_donate_24dp),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = Color.White
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    stringResource(R.string.brand_donate_button),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
            Spacer(Modifier.width(10.dp))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onJoinChannel)
                    .padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_promotion_24dp),
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = Color.White
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    stringResource(R.string.brand_join_wa_channel),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun ConnectionStatusCard(
    isRunning: Boolean,
    sessionSeconds: Long,
    totalUp: Long,
    totalDown: Long,
    onToggle: () -> Unit,
    onRefresh: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        // Status card + big glowing globe beside it, exactly like the mockup:
        // the card takes the left part, the bright globe fills the right side.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xFF0A1B4D).copy(alpha = 0.66f))
                    .border(1.2.dp, Color(0xFF2F8FEF).copy(alpha = 0.85f), RoundedCornerShape(18.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(R.drawable.ic_shield_check_24dp),
                            contentDescription = null,
                            tint = if (isRunning) AccentGreen else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.status_connection),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = stringResource(
                                    if (isRunning) R.string.status_connected else R.string.status_not_connected
                                ),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = if (isRunning) AccentGreen else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(R.drawable.ic_stopwatch_24dp),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = formatSessionDuration(sessionSeconds),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        StatDivider()
                        Icon(
                            painter = painterResource(R.drawable.ic_download_24dp),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = totalDown.toTrafficString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        StatDivider()
                        Icon(
                            painter = painterResource(R.drawable.ic_upload_24dp),
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = totalUp.toTrafficString(),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            }
            Spacer(Modifier.width(4.dp))
            // Big bright globe at the card's right side (mockup style).
            Image(
                painter = painterResource(R.drawable.brand_globe),
                contentDescription = null,
                modifier = Modifier
                    .size(136.dp)
                    .alpha(if (isRunning) 1f else 0.55f)
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            // Big toggle pill: Connect / Disconnect.
            Box(
                modifier = Modifier
                    .weight(1.55f)
                    .height(48.dp)
                    .clip(CircleShape)
                    // Blue gradient pill like the poster's Disconnect button.
                    .background(Brush.horizontalGradient(listOf(Color(0xFF0D47A1), Color(0xFF2196F3))))
                    .clickable(onClick = onToggle),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // The poster shows the lightning glyph on the toggle in both
                    // states, so keep it for Connect and Disconnect alike.
                    Icon(
                        painter = painterResource(R.drawable.ic_flash_on_24dp),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            if (isRunning) R.string.disconnect_button else R.string.connect_button
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            // Refresh pill: re-test the current config so the user sees it is alive.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF07123A).copy(alpha = 0.72f))
                    .border(1.2.dp, Color(0xCC2F9BF0), CircleShape)
                    .clickable(onClick = onRefresh),
                contentAlignment = Alignment.Center
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        painter = painterResource(R.drawable.ic_refresh_24dp),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.refresh_button),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                }
            }
        }
    }
}

@Composable
private fun StatDivider() {
    Spacer(Modifier.width(8.dp))
    Box(
        Modifier
            .width(1.dp)
            .height(12.dp)
            .background(Color(0x40FFFFFF))
    )
    Spacer(Modifier.width(8.dp))
}

/** 00:12:34 style session duration. */
private fun formatSessionDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return String.format("%02d:%02d:%02d", hours, minutes, seconds)
}
