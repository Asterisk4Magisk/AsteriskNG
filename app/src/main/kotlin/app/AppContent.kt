// Copyright 2026, AsteriskNG contributors
// SPDX-License-Identifier: GPL-3.0

package app

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import top.yukonga.miuix.kmp.basic.NavigationRailValue
import top.yukonga.miuix.kmp.basic.rememberNavigationRailState
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import app.navigation.Navigator
import app.navigation.Route
import features.about.AboutPage
import features.about.LicensePage
import features.enhancement.EnhancementModulePrompt
import features.logs.AccessLogsPage
import features.logs.CoreLogsPage
import features.logs.LogcatLogsPage
import features.proxy.app.ProxyAppListPage
import features.proxy.server.editor.ProxyServerPage
import features.proxy.server.list.ProxyServerListPage
import features.resources.ResourceManagementPage
import features.routing.RoutingPage
import features.settings.SettingsPage
import features.subscription.SubscriptionGroupListPage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.anim.folmeSpring
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.NavigationRail
import top.yukonga.miuix.kmp.basic.NavigationRailItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.GridView
import top.yukonga.miuix.kmp.icon.symbol.MindMap
import top.yukonga.miuix.kmp.icon.symbol.Send
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import ui.layout.AppPopupHost
import ui.layout.FoldCompanionPane
import ui.layout.LocalAdaptiveWindow
import ui.layout.LocalRailHandlesHorizontalInsets
import ui.layout.PageMenuHost
import ui.layout.avoidFold
import ui.layout.pageWindowPadding
import ui.layout.rememberAdaptiveWindow
import ui.layout.rememberPageBackdrop

private object MainNavigation {
    const val PROXY_PAGE_INDEX = 0
    const val ROUTING_PAGE_INDEX = 1
    const val PROXY_APP_LIST_PAGE_INDEX = 2
    const val SETTINGS_PAGE_INDEX = 3

    const val NAVIGATION_ITEMS_COUNT = 4

    @Composable
    fun navigationItems(): List<GlassNavigationItem> {
        val languageMode = LocalAppChromeState.current.languageMode
        val proxy = stringResource(R.string.nav_proxy)
        val routing = stringResource(R.string.nav_routing)
        val apps = stringResource(R.string.nav_apps)
        val settings = stringResource(R.string.settings_title)

        return remember(languageMode, proxy, routing, apps, settings) {
            listOf(
                GlassNavigationItem(MiuixIcons.Symbol.Send.toImageVector(), proxy),
                GlassNavigationItem(MiuixIcons.Symbol.MindMap.toImageVector(), routing),
                GlassNavigationItem(MiuixIcons.Symbol.GridView.toImageVector(), apps),
                GlassNavigationItem(MiuixIcons.Symbol.Settings.toImageVector(), settings),
            )
        }
    }
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("No navigator found!") }

@Composable
fun AppContent(
    padding: PaddingValues,
) {
    val languageMode = LocalAppChromeState.current.languageMode
    val pagerState = rememberPagerState(pageCount = { MainNavigation.NAVIGATION_ITEMS_COUNT })
    val mainPagerState = rememberMainPagerState(pagerState)
    LaunchedEffect(mainPagerState.pagerState.currentPage) {
        mainPagerState.syncPage()
    }

    val backStack = rememberNavBackStack<Route>(Route.Main)
    val navigator = remember { Navigator(backStack) }

    MainScreenBackHandler(mainPagerState, navigator)

    val window = rememberAdaptiveWindow()

    CompositionLocalProvider(
        LocalNavigator provides navigator,
        LocalAdaptiveWindow provides window,
    ) {
        val cornerRadius = rememberNavSystemCornerRadius()
        val effects = remember(cornerRadius) {
            NavDisplayEffects(
                enableCornerClip = true,
                cornerClipRadius = cornerRadius,
                dimAmount = 0.5f,
                blockInputDuringTransition = true,
            )
        }

        AppPopupHost {
            Row(Modifier.fillMaxSize().background(MiuixTheme.colorScheme.surface).avoidFold(window)) {
                if (window.showNavigationRail) MainRail(mainPagerState, window.width >= 1200.dp)
                val endInset = if (window.showNavigationRail) {
                    Modifier.windowInsetsPadding(WindowInsets.systemBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.End))
                } else Modifier
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().then(endInset)) {
                    val pane = window.copy(width = maxWidth)
                    CompositionLocalProvider(
                        LocalAdaptiveWindow provides pane,
                        LocalRailHandlesHorizontalInsets provides window.showNavigationRail,
                    ) {
                        NavDisplay(
                            backStack = backStack,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MiuixTheme.colorScheme.surface)
                                .clipToBounds()
                                .imePadding(),
                            onBack = { navigator.pop() },
                            effects = effects,
                        ) {
                            entry<Route.Main> {
                                // LocalResources updates labels in place. Replacing Home also discards open menus.
                                PageMenuHost {
                                    Home(
                                        padding = padding,
                                        mainPagerState = mainPagerState,
                                    )
                                }
                            }
                            entry<Route.About> {
                                key(languageMode) {
                                    AboutPage(padding = padding)
                                }
                            }
                            entry<Route.License> {
                                key(languageMode) {
                                    LicensePage(padding = padding)
                                }
                            }
                            entry<Route.CoreLogs> {
                                key(languageMode) {
                                    CoreLogsPage(padding = padding)
                                }
                            }
                            entry<Route.AccessLogs> {
                                key(languageMode) {
                                    AccessLogsPage(padding = padding)
                                }
                            }
                            entry<Route.LogcatLogs> {
                                key(languageMode) {
                                    LogcatLogsPage(padding = padding)
                                }
                            }
                            entry<Route.ResourceManagement> {
                                key(languageMode) {
                                    ResourceManagementPage(padding = padding)
                                }
                            }
                            entry<Route.SubscriptionGroupList> {
                                key(languageMode) {
                                    SubscriptionGroupListPage(padding = padding)
                                }
                            }
                            entry<Route.ProxyServerEditor>(contentKey = { it.entryId }) {
                                key(languageMode) {
                                    ProxyServerPage(
                                        padding = padding,
                                        ps = it.ps,
                                        serverId = it.serverId,
                                        groupId = it.groupId,
                                        returnGroupId = it.returnGroupId,
                                        resultKey = it.resultKey,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            features.proxy.ProxyErrorHost()
            FoldCompanionPane(window) {
                AppFoldOverview()
            }
            EnhancementModulePrompt()
            features.resources.SharedCoreMigrationPrompt()
        }
    }
}

@Composable
private fun AppFoldOverview() {
    val state by LocalAppStateStore.current.collectAppState()
    val status = stringResource(
        if (state.proxyRunning) R.string.quick_settings_tile_running else R.string.quick_settings_tile_stopped,
    )
    val proxy = state.proxyServers.firstOrNull { it.id == state.selectedProxyServerId }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "status") {
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(status, style = MiuixTheme.textStyles.title4)
                    proxy?.let { Text(it.displayTitle(), maxLines = 2, overflow = TextOverflow.Ellipsis) }
                }
            }
        }
        item(key = "title") {
            Text(stringResource(R.string.routing_title), style = MiuixTheme.textStyles.title4)
        }
        items(state.routeRules, key = { it.id }) { rule ->
            Card(modifier = Modifier.fillMaxWidth(), insideMargin = PaddingValues(12.dp)) {
                Text(
                    text = rule.remarks,
                    color = if (rule.enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MainRail(mainPagerState: MainPagerState, expanded: Boolean) {
    val navigator = LocalNavigator.current
    val focus = LocalFocusManager.current
    val state = rememberNavigationRailState(
        initialValue = if (expanded) NavigationRailValue.Expanded else NavigationRailValue.Collapsed,
    )
    LaunchedEffect(expanded) {
        if (expanded) state.expand() else state.collapse()
    }
    NavigationRail(state = state) {
        MainNavigation.navigationItems().forEachIndexed { index, item ->
            NavigationRailItem(
                selected = navigator.current() == Route.Main && mainPagerState.selectedPage == index,
                onClick = {
                    focus.clearFocus()
                    if (navigator.current() != Route.Main || mainPagerState.selectedPage != index) {
                        navigator.selectMainPage { mainPagerState.animateToPage(index) }
                    }
                },
                icon = item.icon,
                label = item.label.orEmpty(),
            )
        }
    }
}

@Composable
private fun Home(
    padding: PaddingValues,
    mainPagerState: MainPagerState,
) {
    val showNavigationRail = LocalRailHandlesHorizontalInsets.current
    val navigationItems = MainNavigation.navigationItems()
    val navigationBackdrop = if (showNavigationRail) null else rememberPageBackdrop()
    val focusManager = LocalFocusManager.current
    val navigator = LocalNavigator.current
    val selectPage: (Int) -> Unit = { page ->
        focusManager.clearFocus()
        if (page != mainPagerState.selectedPage) navigator.selectMainPage { mainPagerState.animateToPage(page) }
    }
    val sizeMotion = remember { folmeSpring<IntSize>(damping = 0.95f, response = 0.4f) }
    val fadeMotion = remember { folmeSpring<Float>(damping = 0.95f, response = 0.4f) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        bottomBar = {
            AnimatedVisibility(
                visible = !showNavigationRail,
                enter = expandVertically(sizeMotion, expandFrom = Alignment.Bottom) + fadeIn(fadeMotion),
                exit = shrinkVertically(sizeMotion, shrinkTowards = Alignment.Bottom) + fadeOut(fadeMotion),
            ) {
                val surface = MiuixTheme.colorScheme.surface
                val fade = remember(surface) {
                    Brush.verticalGradient(
                        0f to surface.copy(alpha = 0f),
                        0.8f to surface.copy(alpha = 0.9f),
                        1f to surface,
                    )
                }
                GlassNavigationBar(
                    items = navigationItems,
                    selectedIndex = mainPagerState.selectedPage,
                    onSelect = selectPage,
                    backdrop = navigationBackdrop,
                    selectedColor = MiuixTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().background(fade).padding(horizontal = 24.dp),
                )
            }
        },
    ) { innerPadding ->
        AppPager(
            padding = innerPadding,
            pagerState = mainPagerState.pagerState,
            modifier = if (showNavigationRail) Modifier else Modifier.pageWindowPadding(padding)
                .then(if (navigationBackdrop != null) Modifier.layerBackdrop(navigationBackdrop) else Modifier),
        )
    }
}

@Composable
fun AppPager(
    padding: PaddingValues,
    pagerState: PagerState,
    modifier: Modifier = Modifier,
) {
    HorizontalPager(
        state = pagerState,
        modifier = modifier,
        userScrollEnabled = false,
        verticalAlignment = Alignment.Top,
        pageContent = { page ->
            when (page) {
                MainNavigation.PROXY_PAGE_INDEX -> ProxyServerListPage(
                    padding = padding,
                )

                MainNavigation.ROUTING_PAGE_INDEX -> RoutingPage(
                    padding = padding,
                )

                MainNavigation.PROXY_APP_LIST_PAGE_INDEX -> ProxyAppListPage(padding = padding)

                MainNavigation.SETTINGS_PAGE_INDEX -> SettingsPage(padding = padding)
            }
        },
    )
}

@Composable
private fun MainScreenBackHandler(
    mainState: MainPagerState,
    navigator: Navigator,
) {
    val isPagerBackHandlerEnabled by remember {
        derivedStateOf {
            navigator.current() is Route.Main && navigator.backStackSize() == 1 && mainState.selectedPage != 0
        }
    }

    val navEventState = rememberNavigationEventState(NavigationEventInfo.None)

    NavigationBackHandler(
        state = navEventState,
        isBackEnabled = isPagerBackHandlerEnabled,
        onBackCompleted = {
            navigator.selectMainPage { mainState.animateToPage(0) }
        },
    )
}

@Stable
class MainPagerState(
    val pagerState: PagerState,
    private val coroutineScope: CoroutineScope,
) {
    var selectedPage by mutableIntStateOf(pagerState.currentPage)
        private set

    var isNavigating by mutableStateOf(false)
        private set

    private var navJob: Job? = null

    fun animateToPage(targetIndex: Int) {
        if (targetIndex == selectedPage) return

        navJob?.cancel()

        selectedPage = targetIndex
        isNavigating = true

        navJob = coroutineScope.launch {
            val myJob = coroutineContext.job
            try {
                pagerState.animateScrollToPage(
                    targetIndex,
                    animationSpec = folmeSpring(damping = 0.95f, response = 0.4f),
                )
            } finally {
                if (navJob == myJob) {
                    isNavigating = false
                    if (pagerState.currentPage != targetIndex) {
                        selectedPage = pagerState.currentPage
                    }
                }
            }
        }
    }

    fun syncPage() {
        if (!isNavigating && selectedPage != pagerState.currentPage) {
            selectedPage = pagerState.currentPage
        }
    }
}

@Composable
fun rememberMainPagerState(
    pagerState: PagerState,
    coroutineScope: CoroutineScope = rememberCoroutineScope(),
): MainPagerState = remember(pagerState, coroutineScope) {
    MainPagerState(pagerState, coroutineScope)
}
