/*
 *   Copyright 2020-2026 Leon Latsch
 *
 *   Licensed under the Apache License, Version 2.0 (the "License");
 *   you may not use this file except in compliance with the License.
 *   You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *   Unless required by applicable law or agreed to in writing, software
 *   distributed under the License is distributed on an "AS IS" BASIS,
 *   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *   See the License for the specific language governing permissions and
 *   limitations under the License.
 */

package dev.leonlatsch.photok.main.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import dev.leonlatsch.photok.BuildConfig
import dev.leonlatsch.photok.backup.ui.restore.RestoreBackupScreen
import dev.leonlatsch.photok.devsettings.ui.compose.DevSettingsScreen
import dev.leonlatsch.photok.devsettings.ui.compose.PreferencesEditorScreen
import dev.leonlatsch.photok.gallery.albums.detail.ui.compose.AlbumDetailScreen
import dev.leonlatsch.photok.gallery.albums.ui.compose.AlbumsScreen
import dev.leonlatsch.photok.gallery.ui.compose.GalleryScreen
import dev.leonlatsch.photok.imageviewer.ui.compose.ImageViewerScreen
import dev.leonlatsch.photok.navigation.LocalNavigator
import dev.leonlatsch.photok.pro.navigation.proEntries
import dev.leonlatsch.photok.settings.ui.AboutScreen
import dev.leonlatsch.photok.settings.ui.compose.SettingsScreen
import dev.leonlatsch.photok.settings.ui.credits.CreditsScreen
import dev.leonlatsch.photok.settings.ui.thirdparty.OssLicensesScreen
import dev.leonlatsch.photok.ui.animation.slideBackward
import dev.leonlatsch.photok.ui.animation.slideForward
import io.github.itshedimisawi.vitro.rememberGlassBackdrop
import io.github.itshedimisawi.vitro.glassBackdrop
import io.github.itshedimisawi.vitro.scrollEdgeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest

private val RoutesWithMenu = listOfNotNull(
    AppRoute.Gallery,
    AppRoute.Albums,
    AppRoute.Settings,
    AppRoute.DevSettings.takeIf { BuildConfig.DEBUG },
)

private val ExpandedMenuHeight = 76.dp
private val CompactMenuReservedHeight = 60.dp
private val MenuBottomSpacing = 12.dp

@Composable
fun MainTabsScreen(homeTab: MainTab) {
    val rootNavigator = LocalNavigator.current

    var selectedTab by rememberSaveable { mutableStateOf(homeTab) }

    val galleryBackStack = rememberNavBackStack(MainTab.Gallery.rootRoute)
    val albumsBackStack = rememberNavBackStack(MainTab.Albums.rootRoute)
    val settingsBackStack = rememberNavBackStack(MainTab.Settings.rootRoute)

    val galleryEntries = rememberDecoratedNavEntries(
        backStack = galleryBackStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = { key -> tabEntry(MainTab.Gallery, key) },
    )
    val albumsEntries = rememberDecoratedNavEntries(
        backStack = albumsBackStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = { key -> tabEntry(MainTab.Albums, key) },
    )
    val settingsEntries = rememberDecoratedNavEntries(
        backStack = settingsBackStack,
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator(),
        ),
        entryProvider = { key -> tabEntry(MainTab.Settings, key) },
    )

    val selectedBackStack = when (selectedTab) {
        MainTab.Gallery -> galleryBackStack
        MainTab.Albums -> albumsBackStack
        MainTab.Settings -> settingsBackStack
    }
    val selectedEntries = when (selectedTab) {
        MainTab.Gallery -> galleryEntries
        MainTab.Albums -> albumsEntries
        MainTab.Settings -> settingsEntries
    }
    val tabNavigator = remember(selectedBackStack, rootNavigator) {
        TabNavigator(selectedBackStack, rootNavigator)
    }
    val currentRoute = selectedBackStack.lastOrNull()

    BackHandler(enabled = selectedTab != homeTab && selectedBackStack.size == 1) {
        selectedTab = homeTab
    }

    ExitConfirmationBackHandler(enabled = selectedTab == homeTab && selectedBackStack.size == 1)

    val glassBackdrop = rememberGlassBackdrop()
    val navigationBarBottomInset = WindowInsets.navigationBars
        .asPaddingValues()
        .calculateBottomPadding()
    val statusBarTopInset = WindowInsets.statusBars
        .asPaddingValues()
        .calculateTopPadding()
    var isMenuCompact by rememberSaveable { mutableStateOf(false) }
    val accumulatedScroll = remember { floatArrayOf(0f) }
    val menuScrollIdle = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }
    val scrollThresholdPx = with(LocalDensity.current) { 12.dp.toPx() }

    val menuScrollConnection = remember(scrollThresholdPx) {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                val deltaY = consumed.y
                if (deltaY == 0f) return Offset.Zero

                menuScrollIdle.tryEmit(Unit)
                accumulatedScroll[0] += deltaY
                if (accumulatedScroll[0] <= -scrollThresholdPx) {
                    if (!isMenuCompact) isMenuCompact = true
                    accumulatedScroll[0] = 0f
                } else if (accumulatedScroll[0] >= scrollThresholdPx) {
                    if (isMenuCompact) isMenuCompact = false
                    accumulatedScroll[0] = 0f
                }
                return Offset.Zero
            }
        }
    }

    LaunchedEffect(menuScrollIdle) {
        menuScrollIdle.collectLatest {
            delay(520)
            isMenuCompact = false
        }
    }

    LaunchedEffect(currentRoute) {
        val isTabRoot = currentRoute == AppRoute.Gallery ||
            currentRoute == AppRoute.Albums ||
            currentRoute == AppRoute.Settings
        if (!isTabRoot) {
            isMenuCompact = false
            accumulatedScroll[0] = 0f
        }
    }

    val menuBottomSpacing by animateDpAsState(
        targetValue = if (isMenuCompact) 4.dp else MenuBottomSpacing,
        label = "floating-menu-bottom-spacing",
    )
    val reservedMenuSpace = PaddingValues(
        bottom = (if (isMenuCompact) CompactMenuReservedHeight else ExpandedMenuHeight) +
            navigationBarBottomInset + menuBottomSpacing,
    )
    val scrollToTopRequests = remember { MutableSharedFlow<Unit>(extraBufferCapacity = 1) }

    CompositionLocalProvider(
        LocalPhotokGlassBackdrop provides glassBackdrop,
        LocalNavigator provides tabNavigator,
        LocalMainMenuPadding provides reservedMenuSpace,
        LocalScrollToTopRequests provides scrollToTopRequests,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(menuScrollConnection),
        ) {
                NavDisplay(
                    entries = selectedEntries,
                    onBack = tabNavigator::goBack,
                    modifier = Modifier
                        .fillMaxSize()
                        .glassBackdrop(glassBackdrop)
                        .scrollEdgeEffect(
                            top = statusBarTopInset,
                            bottom = navigationBarBottomInset,
                        ),
                    transitionSpec = {
                        val from = initialState.entries.lastOrNull()
                        val to = targetState.entries.lastOrNull()
                        val fromTab = from?.contentKey?.toString()?.substringBefore(':')
                        val toTab = to?.contentKey?.toString()?.substringBefore(':')
                        val switchingTabs = fromTab != null && toTab != null && fromTab != toTab
                        val crossingViewerBoundary =
                            from?.contentKey?.toString()?.contains("ImageViewer") == true ||
                                to?.contentKey?.toString()?.contains("ImageViewer") == true
                        if (switchingTabs || crossingViewerBoundary) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            slideForward()
                        }
                    },
                    popTransitionSpec = {
                        val from = initialState.entries.lastOrNull()
                        val to = targetState.entries.lastOrNull()
                        val crossingViewerBoundary =
                            from?.contentKey?.toString()?.contains("ImageViewer") == true ||
                                to?.contentKey?.toString()?.contains("ImageViewer") == true
                        if (crossingViewerBoundary) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            slideBackward()
                        }
                    },
                    predictivePopTransitionSpec = {
                        val from = initialState.entries.lastOrNull()
                        val to = targetState.entries.lastOrNull()
                        val crossingViewerBoundary =
                            from?.contentKey?.toString()?.contains("ImageViewer") == true ||
                                to?.contentKey?.toString()?.contains("ImageViewer") == true
                        if (crossingViewerBoundary) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            slideBackward()
                        }
                    },
                )

            if (currentRoute in RoutesWithMenu || currentRoute is AppRoute.AlbumDetail) {
                MainMenu(
                    selectedTab = selectedTab,
                    onTabClicked = { tab ->
                        isMenuCompact = false
                        accumulatedScroll[0] = 0f
                        if (tab == selectedTab && selectedBackStack.size > 1) {
                            popToRoot(selectedBackStack)
                        } else if (tab == selectedTab) {
                            scrollToTopRequests.tryEmit(Unit)
                        } else {
                            selectedTab = tab
                        }
                    },
                    onTabScrubbed = { tab ->
                        selectedTab = tab
                    },
                    backdrop = glassBackdrop,
                    isCompact = isMenuCompact,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = navigationBarBottomInset + menuBottomSpacing),
                )
            }
        }
    }
}

private fun popToRoot(backStack: NavBackStack<NavKey>) {
    while (backStack.size > 1) {
        backStack.removeAt(backStack.lastIndex)
    }
}

private fun tabEntry(tab: MainTab, key: NavKey): NavEntry<NavKey> {
    val entry = tabEntryProvider(key)
    return NavEntry(
        key = key,
        contentKey = "${tab.name}:${entry.contentKey}",
        metadata = entry.metadata,
        content = { entry.Content() },
    )
}

private val tabEntryProvider = entryProvider<NavKey> {
    entry<AppRoute.Gallery> {
        GalleryScreen()
    }
    entry<AppRoute.Albums> {
        AlbumsScreen()
    }
    entry<AppRoute.AlbumDetail> { route ->
        AlbumDetailScreen(albumUuid = route.albumUuid)
    }
    entry<AppRoute.ImageViewer> { route ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            ImageViewerScreen(
                photoUuid = route.photoUuid,
                albumUuid = route.albumUuid,
            )
        }
    }
    entry<AppRoute.Settings> {
        SettingsScreen()
    }
    entry<AppRoute.About> {
        AboutScreen()
    }
    entry<AppRoute.Credits> {
        CreditsScreen()
    }
    entry<AppRoute.OssLicenses> {
        OssLicensesScreen()
    }
    entry<AppRoute.DevSettings> {
        DevSettingsScreen()
    }
    if (BuildConfig.DEBUG) {
        entry<AppRoute.PreferencesEditor> {
            PreferencesEditorScreen()
        }
    }
    entry<AppRoute.RestoreBackup> { route ->
        RestoreBackupScreen(backupUri = route.backupUri.toUri())
    }
    proEntries()
}
