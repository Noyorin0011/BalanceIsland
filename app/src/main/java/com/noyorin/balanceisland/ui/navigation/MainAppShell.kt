package com.noyorin.balanceisland.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.display.AppDesignStyle
import com.noyorin.balanceisland.display.AppThemeMode
import com.noyorin.balanceisland.localization.AppLanguage
import com.noyorin.balanceisland.ui.MainUiState
import com.noyorin.balanceisland.ui.MainViewModel
import com.noyorin.balanceisland.ui.components.AeroGlassCard
import com.noyorin.balanceisland.ui.components.AppBackgroundCanvas
import com.noyorin.balanceisland.ui.components.DropdownOverlayHost
import com.noyorin.balanceisland.ui.components.GlassAppearanceSheet
import com.noyorin.balanceisland.ui.components.GlassEnvironment
import com.noyorin.balanceisland.ui.components.GlassInfoOverlay
import com.noyorin.balanceisland.ui.components.LocalGlassEnvironment
import com.noyorin.balanceisland.ui.screen.AccountsScreen
import com.noyorin.balanceisland.ui.screen.DisplayScreen
import com.noyorin.balanceisland.ui.screen.OverviewScreen
import com.noyorin.balanceisland.ui.screen.SystemScreen
import com.styropyr0.prismal.PrismalBackdrop
import com.styropyr0.prismal.PrismalGlass
import com.styropyr0.prismal.PrismalGlassPipeline
import com.styropyr0.prismal.components.PrismalGlassButton
import com.styropyr0.prismal.depth.PrismalDepthInset
import com.styropyr0.prismal.depth.PrismalDepthShadow
import com.styropyr0.prismal.drawPrismalGlass
import com.styropyr0.prismal.effects.applyPrismalGlassEffects
import com.styropyr0.prismal.effects.prismalLens
import com.styropyr0.prismal.interactive.PrismalPressRipple
import com.styropyr0.prismal.interactive.PrismalSpringMotion
import com.styropyr0.prismal.shapes.PrismalCapsule
import com.styropyr0.prismal.sources.emptyGlassSource
import com.styropyr0.prismal.sources.prismalGlassLayer
import com.styropyr0.prismal.sources.rememberPrismalGlassLayer
import com.styropyr0.prismal.sources.rememberPrismalMergedSource
import com.styropyr0.prismal.sources.rememberPrismalWrappedSource
import com.styropyr0.prismal.specular.PrismalSpecular
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

enum class AppTab(
    @StringRes val labelRes: Int,
    @DrawableRes val iconRes: Int
) {
    OVERVIEW(R.string.menu_overview, R.drawable.ic_nav_overview),
    ACCOUNTS(R.string.menu_accounts, R.drawable.ic_nav_accounts),
    DISPLAY(R.string.menu_display, R.drawable.ic_nav_display),
    SYSTEM(R.string.menu_system, R.drawable.ic_nav_system)
}

@Composable
fun MainAppShell(
    viewModel: MainViewModel,
    startOverlay: () -> Unit,
    stopOverlay: () -> Unit,
    requestQuickSettingsTile: () -> Unit,
    openExternalUrl: (String) -> Unit,
    onPickBackgroundImage: () -> Unit,
    changeLanguage: (AppLanguage) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { AppTab.entries.size })
    val clampedIndex = pagerState.currentPage.coerceIn(0, AppTab.entries.lastIndex)
    val selectedTab = AppTab.entries[clampedIndex]

    // Keep stable providers so CompactPrismalBottomTabs tracks both swipes and dock drags smoothly.
    val currentTabIndex by rememberUpdatedState(clampedIndex)
    val selectedTabIndexProvider = remember { { currentTabIndex } }
    val pagePositionProvider = remember(pagerState) {
        { (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, (AppTab.entries.size - 1).toFloat()) }
    }
    val isPagerScrollingProvider = remember(pagerState) { { pagerState.isScrollInProgress } }
    val navigateToTab: (Int) -> Unit = remember(pagerState, coroutineScope) {
        { target ->
            val clamped = target.coerceIn(0, AppTab.entries.lastIndex)
            if (pagerState.targetPage != clamped || pagerState.currentPage != clamped) {
                coroutineScope.launch {
                    pagerState.animateScrollToPage(clamped)
                }
            }
        }
    }
    val tabScrollStates = List(AppTab.entries.size) { rememberScrollState() }

    var helpDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showAppearanceSheet by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            viewModel.clearMessage()
        }
    }

    val systemDark = isSystemInDarkTheme()
    val isDarkTheme = when (state.appearanceConfig.themeMode) {
        AppThemeMode.DARK -> true
        AppThemeMode.LIGHT -> false
        AppThemeMode.SYSTEM -> systemDark
    }
    val designStyle = state.appearanceConfig.designStyle
    val hasCustomWallpaper = state.appearanceConfig.customImageEnabled &&
        !state.appearanceConfig.customImagePath.isNullOrBlank()

    val wallpaperLayer = if (designStyle == AppDesignStyle.LIQUID_GLASS) {
        rememberPrismalGlassLayer()
    } else {
        null
    }
    val contentLayer = if (designStyle == AppDesignStyle.LIQUID_GLASS) {
        rememberPrismalGlassLayer()
    } else {
        null
    }
    val wallpaperBackdrop: PrismalBackdrop = wallpaperLayer ?: emptyGlassSource()
    val pageBackdrop: PrismalBackdrop = if (wallpaperLayer != null && contentLayer != null) {
        rememberPrismalMergedSource(wallpaperLayer, contentLayer)
    } else {
        emptyGlassSource()
    }
    val staticLuminance = remember(
        isDarkTheme,
        hasCustomWallpaper,
        state.appearanceConfig.dimAlpha
    ) {
        val dim = if (hasCustomWallpaper) state.appearanceConfig.dimAlpha else 0f
        if (isDarkTheme) {
            (0.26f * (1f - dim * 0.6f)).coerceIn(0.12f, 0.30f)
        } else {
            (0.84f - dim * 0.32f).coerceIn(0.45f, 0.88f)
        }
    }
    val currentLuminance by rememberUpdatedState(staticLuminance)
    val luminanceProvider = remember { { currentLuminance } }

    val dropdownHost = remember { DropdownOverlayHost() }
    val frostIntensity = state.appearanceConfig.frostIntensity
    val pagerScrollEnabled = dropdownHost.owner == null &&
        !showAppearanceSheet &&
        helpDialog == null &&
        state.keyCheckError == null
    val environment = remember(designStyle, wallpaperBackdrop, pageBackdrop, isDarkTheme, frostIntensity, dropdownHost) {
        GlassEnvironment(
            designStyle = designStyle,
            wallpaperBackdrop = wallpaperBackdrop,
            pageBackdrop = pageBackdrop,
            luminance = luminanceProvider,
            isDarkTheme = isDarkTheme,
            frostIntensity = frostIntensity,
            dropdownHost = dropdownHost,
            showHelp = { title, body -> helpDialog = title to body }
        )
    }

    val overlayActive = state.runtimeState.isOverlayActive

    CompositionLocalProvider(
        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        LocalGlassEnvironment provides environment
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (designStyle == AppDesignStyle.MATERIAL_3) {
                AppBackgroundCanvas(
                    config = state.appearanceConfig,
                    modifier = Modifier.fillMaxSize()
                )
                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets(0),
                    snackbarHost = { SnackbarHost(snackbar) },
                    bottomBar = {
                        NavigationBar {
                            AppTab.entries.forEachIndexed { index, tab ->
                                NavigationBarItem(
                                    selected = clampedIndex == index,
                                    onClick = { navigateToTab(index) },
                                    icon = {
                                        Icon(
                                            painter = painterResource(tab.iconRes),
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) }
                                )
                            }
                        }
                    },
                    floatingActionButton = {
                        Box(modifier = Modifier.size(48.dp)) {
                            SmallFloatingActionButton(
                                onClick = { if (overlayActive) stopOverlay() else startOverlay() },
                                containerColor = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    painter = painterResource(
                                        if (overlayActive) R.drawable.ic_stop else R.drawable.ic_play
                                    ),
                                    contentDescription = stringResource(
                                        if (overlayActive) R.string.overlay_control_stop else R.string.overlay_control_start
                                    )
                                )
                            }
                            OverlayStatusDot(
                                active = overlayActive,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(2.dp)
                            )
                        }
                    }
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = padding.calculateBottomPadding())
                    ) {
                        TopFadedPagerViewport(
                            pagerState = pagerState,
                            pagerScrollEnabled = pagerScrollEnabled,
                            tabScrollStates = tabScrollStates,
                            topContentPadding = 56.dp,
                            includeStatusBarSpacer = true,
                            bottomClearance = 64.dp,
                            includeNavigationBarSpacer = false,
                            state = state,
                            viewModel = viewModel,
                            onNavigateToTab = { navigateToTab(it.ordinal) },
                            openExternalUrl = openExternalUrl,
                            onPickBackgroundImage = onPickBackgroundImage,
                            requestQuickSettingsTile = requestQuickSettingsTile,
                            changeLanguage = changeLanguage,
                            modifier = Modifier.fillMaxSize()
                        )
                        FloatingTopHeaderOverlay(
                            selectedTab = selectedTab,
                            isDarkTheme = isDarkTheme,
                            designStyle = designStyle,
                            hasCustomWallpaper = hasCustomWallpaper,
                            refreshing = state.refreshing,
                            canRefresh = state.credentials.isNotEmpty(),
                            onOpenAppearance = { showAppearanceSheet = true },
                            onRefresh = { viewModel.refresh() },
                            modifier = Modifier.align(Alignment.TopCenter)
                        )
                    }
                }
            } else {
                AppBackgroundCanvas(
                    config = state.appearanceConfig,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer()
                        .then(if (wallpaperLayer != null) Modifier.prismalGlassLayer(wallpaperLayer) else Modifier)
                )

                // Captured foreground content layer (cards + faded viewport + top header), merged with static wallpaperLayer for floating dock & menus.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (contentLayer != null) Modifier.prismalGlassLayer(contentLayer) else Modifier)
                ) {
                    TopFadedPagerViewport(
                        pagerState = pagerState,
                        pagerScrollEnabled = pagerScrollEnabled,
                        tabScrollStates = tabScrollStates,
                        topContentPadding = 56.dp,
                        includeStatusBarSpacer = true,
                        bottomClearance = 92.dp,
                        includeNavigationBarSpacer = true,
                        state = state,
                        viewModel = viewModel,
                        onNavigateToTab = { navigateToTab(it.ordinal) },
                        openExternalUrl = openExternalUrl,
                        onPickBackgroundImage = onPickBackgroundImage,
                        requestQuickSettingsTile = requestQuickSettingsTile,
                        changeLanguage = changeLanguage,
                        modifier = Modifier.fillMaxSize()
                    )

                    FloatingTopHeaderOverlay(
                        selectedTab = selectedTab,
                        isDarkTheme = isDarkTheme,
                        designStyle = designStyle,
                        hasCustomWallpaper = hasCustomWallpaper,
                        refreshing = state.refreshing,
                        canRefresh = state.credentials.isNotEmpty(),
                        onOpenAppearance = { showAppearanceSheet = true },
                        onRefresh = { viewModel.refresh() },
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }

                // Centered compact 50.dp PrismalAGSL liquid glass Dock matching the 50.dp toggle orb diameter.
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactPrismalBottomTabs(
                        selectedTabIndex = selectedTabIndexProvider,
                        pagePositionProvider = pagePositionProvider,
                        isPagerScrollingProvider = isPagerScrollingProvider,
                        onTabSelected = navigateToTab,
                        backdrop = pageBackdrop,
                        tabsCount = AppTab.entries.size,
                        isDarkTheme = isDarkTheme,
                        adaptiveLuminance = false,
                        luminance = luminanceProvider,
                        tintDropletContent = true,
                        dropletContentTint = MaterialTheme.colorScheme.primary,
                        blurRadius = (3f + 8f * frostIntensity).dp,
                        barHeight = 50.dp,
                        refractionHeight = 14.dp,
                        refractionAmount = 24.dp,
                        dropletRefractionHeight = 14.dp,
                        dropletRefractionAmount = 18.dp,
                        dropletChromaticAberration = 0.35f,
                        pressGlow = 0.40f,
                        modifier = Modifier.width(232.dp)
                    ) {
                        val highlightedIndex = LocalCompactBottomTabHighlightedIndex.current
                        AppTab.entries.forEachIndexed { index, tab ->
                            val highlighted = highlightedIndex() == index
                            val itemColor = if (highlighted) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            CompactBottomTabItem(
                                onClick = { navigateToTab(index) }
                            ) {
                                Icon(
                                    painter = painterResource(tab.iconRes),
                                    contentDescription = stringResource(tab.labelRes),
                                    tint = itemColor,
                                    modifier = Modifier.size(17.dp)
                                )
                                Text(
                                    text = stringResource(tab.labelRes),
                                    color = itemColor,
                                    fontSize = 9.5.sp,
                                    lineHeight = 11.sp,
                                    fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.size(50.dp)) {
                        PrismalGlassButton(
                            onClick = { if (overlayActive) stopOverlay() else startOverlay() },
                            backdrop = pageBackdrop,
                            modifier = Modifier.fillMaxSize(),
                            adaptiveLuminance = false,
                            luminance = luminanceProvider,
                            blurRadius = (3f + 8f * frostIntensity).dp,
                            height = 50.dp,
                            tint = if (overlayActive) {
                                Color(0xFFAF7575)
                            } else {
                                MaterialTheme.colorScheme.primary
                            },
                            tintAlpha = if (isDarkTheme) 0.16f else 0.13f,
                            shape = { PrismalCapsule() },
                            refractionHeight = 8.dp,
                            refractionAmount = 14.dp,
                            chromaticAberration = 0.12f,
                            specular = null,
                            depthShadow = null,
                            contentPadding = PaddingValues(0.dp)
                        ) {
                            Icon(
                                painter = painterResource(
                                    if (overlayActive) R.drawable.ic_stop else R.drawable.ic_play
                                ),
                                contentDescription = stringResource(
                                    if (overlayActive) R.string.overlay_control_stop else R.string.overlay_control_start
                                ),
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        OverlayStatusDot(
                            active = overlayActive,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(1.dp)
                        )
                    }
                }

                SnackbarHost(
                    hostState = snackbar,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp, vertical = 84.dp)
                ) { data ->
                    AeroGlassCard(
                        backdrop = pageBackdrop,
                        cornerRadius = 16.dp,
                        provideNestedLayer = false,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = data.visuals.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            if (showAppearanceSheet) {
                GlassAppearanceSheet(
                    config = state.appearanceConfig,
                    onSelectDesignStyle = viewModel::setDesignStyle,
                    onSelectThemeMode = viewModel::setThemeMode,
                    onSelectColorPreset = viewModel::setThemeColorPreset,
                    onSetCustomAccentHue = viewModel::setCustomAccentHue,
                    onPickImage = onPickBackgroundImage,
                    onClearCustomImage = viewModel::clearCustomBackground,
                    onSetDimAlpha = viewModel::setBackgroundDimAlpha,
                    onSetFrostIntensity = viewModel::setGlassFrostIntensity,
                    onDismiss = { showAppearanceSheet = false }
                )
            }

            dropdownHost.content?.invoke()

            helpDialog?.let { (title, body) ->
                GlassInfoOverlay(
                    title = title,
                    body = body,
                    onDismiss = { helpDialog = null }
                )
            }

            state.keyCheckError?.let { errorMessage ->
                GlassInfoOverlay(
                    title = stringResource(R.string.api_key_test_failed_title),
                    body = errorMessage,
                    onDismiss = viewModel::clearKeyCheckError
                )
            }
        }
    }
}

@Composable
private fun MinimalTopHeader(
    selectedTab: AppTab,
    isDarkTheme: Boolean,
    designStyle: AppDesignStyle,
    refreshing: Boolean,
    canRefresh: Boolean,
    onOpenAppearance: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val titleRes = if (selectedTab == AppTab.OVERVIEW) R.string.screen_title else selectedTab.labelRes
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedContent(
            targetState = titleRes,
            transitionSpec = {
                fadeIn(tween(180, easing = FastOutSlowInEasing)) togetherWith
                    fadeOut(tween(120, easing = FastOutSlowInEasing))
            },
            label = "header_title",
            modifier = Modifier.weight(1f)
        ) { resId ->
            Text(
                text = stringResource(resId),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        HeaderActionCircle(
            iconRes = R.drawable.ic_wallpaper,
            contentDescription = stringResource(R.string.section_appearance),
            isDarkTheme = isDarkTheme,
            designStyle = designStyle,
            onClick = onOpenAppearance
        )
        HeaderActionCircle(
            iconRes = R.drawable.ic_refresh,
            contentDescription = stringResource(R.string.refresh_all),
            isDarkTheme = isDarkTheme,
            designStyle = designStyle,
            enabled = !refreshing && canRefresh,
            loading = refreshing,
            onClick = onRefresh
        )
    }
}

@Composable
private fun FloatingTopHeaderOverlay(
    selectedTab: AppTab,
    isDarkTheme: Boolean,
    designStyle: AppDesignStyle,
    hasCustomWallpaper: Boolean,
    refreshing: Boolean,
    canRefresh: Boolean,
    onOpenAppearance: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scrimBase = MaterialTheme.colorScheme.background
    val scrimBrush = remember(scrimBase, hasCustomWallpaper) {
        if (hasCustomWallpaper) {
            Brush.verticalGradient(
                0.00f to scrimBase.copy(alpha = 0.68f),
                0.46f to scrimBase.copy(alpha = 0.36f),
                0.78f to scrimBase.copy(alpha = 0.10f),
                1.00f to Color.Transparent
            )
        } else {
            Brush.verticalGradient(
                0.00f to scrimBase.copy(alpha = 0.94f),
                0.48f to scrimBase.copy(alpha = 0.72f),
                0.80f to scrimBase.copy(alpha = 0.24f),
                1.00f to Color.Transparent
            )
        }
    }
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(scrimBrush)
    ) {
        MinimalTopHeader(
            selectedTab = selectedTab,
            isDarkTheme = isDarkTheme,
            designStyle = designStyle,
            refreshing = refreshing,
            canRefresh = canRefresh,
            onOpenAppearance = onOpenAppearance,
            onRefresh = onRefresh,
            modifier = Modifier
                .statusBarsPadding()
                .padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 18.dp)
        )
    }
}

@Composable
private fun TopFadedPagerViewport(
    pagerState: PagerState,
    pagerScrollEnabled: Boolean,
    tabScrollStates: List<ScrollState>,
    topContentPadding: Dp,
    includeStatusBarSpacer: Boolean,
    bottomClearance: Dp,
    includeNavigationBarSpacer: Boolean,
    state: MainUiState,
    viewModel: MainViewModel,
    onNavigateToTab: (AppTab) -> Unit,
    openExternalUrl: (String) -> Unit,
    onPickBackgroundImage: () -> Unit,
    requestQuickSettingsTile: () -> Unit,
    changeLanguage: (AppLanguage) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val statusTopPx = WindowInsets.statusBars.getTop(density).toFloat()
    val headerFadePx = with(density) { 54.dp.toPx() }
    val fadeEndPx = (statusTopPx + headerFadePx).coerceAtLeast(1f)
    val stop0 = (statusTopPx * 0.75f / fadeEndPx).coerceIn(0f, 0.90f)
    val stop1 = (statusTopPx / fadeEndPx).coerceIn(stop0 + 0.01f, 0.93f)
    val stop2 = ((statusTopPx + headerFadePx * 0.44f) / fadeEndPx).coerceIn(stop1 + 0.01f, 0.96f)
    val stop3 = ((statusTopPx + headerFadePx * 0.84f) / fadeEndPx).coerceIn(stop2 + 0.01f, 0.99f)
    val topFadeBrush = remember(fadeEndPx, stop0, stop1, stop2, stop3) {
        Brush.verticalGradient(
            0f to Color.Transparent,
            stop0 to Color.Transparent,
            stop1 to Color.Black.copy(alpha = 0.08f),
            stop2 to Color.Black.copy(alpha = 0.42f),
            stop3 to Color.Black.copy(alpha = 0.88f),
            1f to Color.Black,
            startY = 0f,
            endY = fadeEndPx
        )
    }

    Box(
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                drawRect(
                    brush = topFadeBrush,
                    topLeft = Offset.Zero,
                    size = Size(size.width, minOf(fadeEndPx, size.height)),
                    blendMode = BlendMode.DstIn
                )
            }
    ) {
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 0,
            userScrollEnabled = pagerScrollEnabled,
            key = { it },
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val tab = AppTab.entries[page]
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(tabScrollStates[page])
                    .imePadding()
                    .padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Spacer(
                    modifier = if (includeStatusBarSpacer) {
                        Modifier
                            .statusBarsPadding()
                            .height(topContentPadding)
                    } else {
                        Modifier.height(topContentPadding)
                    }
                )
                TabContentBody(
                    selectedTab = tab,
                    state = state,
                    viewModel = viewModel,
                    onNavigateToTab = onNavigateToTab,
                    openExternalUrl = openExternalUrl,
                    onPickBackgroundImage = onPickBackgroundImage,
                    requestQuickSettingsTile = requestQuickSettingsTile,
                    changeLanguage = changeLanguage
                )
                Spacer(
                    modifier = if (includeNavigationBarSpacer) {
                        Modifier
                            .navigationBarsPadding()
                            .height(bottomClearance)
                    } else {
                        Modifier.height(bottomClearance)
                    }
                )
            }
        }
    }
}

@Composable
private fun HeaderActionCircle(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    isDarkTheme: Boolean,
    designStyle: AppDesignStyle,
    onClick: () -> Unit,
    enabled: Boolean = true,
    loading: Boolean = false
) {
    val bg = when {
        designStyle == AppDesignStyle.MATERIAL_3 -> MaterialTheme.colorScheme.surfaceVariant
        isDarkTheme -> Color.White.copy(alpha = 0.08f)
        else -> Color.Black.copy(alpha = 0.05f)
    }
    val stroke = when {
        designStyle == AppDesignStyle.MATERIAL_3 -> MaterialTheme.colorScheme.outline.copy(alpha = 0.30f)
        isDarkTheme -> Color.White.copy(alpha = 0.16f)
        else -> Color.Black.copy(alpha = 0.10f)
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .border(0.6.dp, stroke, CircleShape)
            .clickable(enabled = enabled && !loading, role = Role.Button, onClick = onClick)
            .alpha(if (enabled || loading) 1f else 0.40f),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 2.dp
            )
        } else {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun OverlayStatusDot(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(11.dp)
            .background(
                color = if (active) Color(0xFF7FA98F) else Color(0xFF64748B),
                shape = CircleShape
            )
            .border(
                width = 1.5.dp,
                color = MaterialTheme.colorScheme.background,
                shape = CircleShape
            )
    )
}

@Composable
private fun TabContentBody(
    selectedTab: AppTab,
    state: MainUiState,
    viewModel: MainViewModel,
    onNavigateToTab: (AppTab) -> Unit,
    openExternalUrl: (String) -> Unit,
    onPickBackgroundImage: () -> Unit,
    requestQuickSettingsTile: () -> Unit,
    changeLanguage: (AppLanguage) -> Unit
) {
    when (selectedTab) {
        AppTab.OVERVIEW -> OverviewScreen(
            state = state,
            onRefreshAll = { viewModel.refresh() },
            onNavigateToAccounts = { onNavigateToTab(AppTab.ACCOUNTS) },
            onReauthorizeOpenAi = { label ->
                onNavigateToTab(AppTab.ACCOUNTS)
                viewModel.startOpenAiBrowserLogin(label, 0)
            }
        )
        AppTab.ACCOUNTS -> AccountsScreen(
            state = state,
            recommendedIntervalMinutes = viewModel::recommendedRefreshIntervalMinutes,
            onAddApiCredential = viewModel::addCredential,
            onAddCustomJsonSource = viewModel::addCustomJsonSource,
            onStartBrowserOAuth = viewModel::startOpenAiBrowserLogin,
            onStartDeviceCodeOAuth = viewModel::startOpenAiDeviceCodeLogin,
            onCancelOAuth = viewModel::cancelOpenAiOAuth,
            onResetOAuth = viewModel::resetOpenAiOAuthState,
            onOpenUrl = openExternalUrl,
            onShowMessage = viewModel::showMessage,
            onRemoveCredential = viewModel::removeCredential,
            onSaveAccountSettings = viewModel::saveAccountSettings
        )
        AppTab.DISPLAY -> DisplayScreen(
            state = state,
            onSetDisplayMode = viewModel::setDisplayMode,
            onSetProviderGroup = viewModel::setProviderGroup,
            onSetContentMode = viewModel::setContentMode,
            onSetTextOverflowMode = viewModel::setTextOverflowMode,
            onSetCodexOverlayStyle = viewModel::setCodexOverlayStyle,
            onSetHideInLandscape = viewModel::setHideInLandscape,
            onSetDragRepositionEnabled = viewModel::setDragRepositionEnabled,
            onSetPositionPreset = viewModel::setPositionPreset,
            onSetHorizontalOffsetDp = viewModel::setHorizontalOffsetDp,
            onSetVerticalOffsetDp = viewModel::setVerticalOffsetDp,
            onSetContentWidthDp = viewModel::setContentWidthDp,
            onSetVisualStyle = viewModel::setVisualStyle,
            onSetTextColor = viewModel::setTextColor
        )
        AppTab.SYSTEM -> SystemScreen(
            state = state,
            onSelectDesignStyle = viewModel::setDesignStyle,
            onSelectThemeMode = viewModel::setThemeMode,
            onSelectColorPreset = viewModel::setThemeColorPreset,
            onSetCustomAccentHue = viewModel::setCustomAccentHue,
            onPickBackgroundImage = onPickBackgroundImage,
            onClearCustomImage = viewModel::clearCustomBackground,
            onSetBackgroundDimAlpha = viewModel::setBackgroundDimAlpha,
            onSetFrostIntensity = viewModel::setGlassFrostIntensity,
            onSaveRefreshAndAutoHide = viewModel::saveRefreshAndAutoHide,
            onSetScreenOffRefreshMode = viewModel::setScreenOffRefreshMode,
            onSetWifiOnlyAutoRefresh = viewModel::setWifiOnlyAutoRefresh,
            onSetAutoRestart = viewModel::setAutoRestartEnabled,
            onRequestQuickSettingsTile = requestQuickSettingsTile,
            onChangeLanguage = changeLanguage
        )
    }
}

private val LocalCompactBottomTabScale = staticCompositionLocalOf<() -> Float> { { 1f } }
private val LocalCompactBottomTabHighlightedIndex = staticCompositionLocalOf<() -> Int> { { 0 } }

@Composable
private fun RowScope.CompactBottomTabItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val scaleProvider = LocalCompactBottomTabScale.current
    Column(
        modifier = modifier
            .clip(PrismalCapsule())
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
            .fillMaxHeight()
            .weight(1f)
            .graphicsLayer {
                val scale = scaleProvider()
                scaleX = scale
                scaleY = scale
            },
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content
    )
}

private const val DropletPressedScale = 64f / 44f
private const val DropletIconScale = 1.05f
private const val RestingInsetAlpha = 0.5f
private const val RestingInsetRadiusFraction = 0.75f

private fun dropletScale(motion: PrismalSpringMotion): Pair<Float, Float> {
    val velocity = motion.velocity / 10f
    val sx = motion.scaleX / (1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f))
    val sy = motion.scaleY * (1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f))
    return sx to sy
}

/**
 * Custom-height (50.dp) PrismalAGSL liquid-glass bottom tabs matching the circular toggle orb's
 * diameter while rendering the magnifying glass droplet refraction pipeline only on active press/drag
 * to keep scrolling and HorizontalPager swiping silky smooth.
 */
@Composable
private fun CompactPrismalBottomTabs(
    selectedTabIndex: () -> Int,
    pagePositionProvider: (() -> Float)?,
    isPagerScrollingProvider: () -> Boolean,
    onTabSelected: (index: Int) -> Unit,
    backdrop: PrismalBackdrop,
    tabsCount: Int,
    isDarkTheme: Boolean,
    modifier: Modifier = Modifier,
    barHeight: Dp = 50.dp,
    adaptiveLuminance: Boolean = false,
    luminance: () -> Float = { 0.5f },
    tintDropletContent: Boolean = true,
    dropletContentTint: Color? = null,
    blurRadius: Dp = 6.dp,
    refractionHeight: Dp = 14.dp,
    refractionAmount: Dp = 24.dp,
    dropletChromaticAberration: Float = 0.35f,
    dropletRefractionHeight: Dp = 14.dp,
    dropletRefractionAmount: Dp = 18.dp,
    pressGlow: Float = 0.40f,
    dropletContentScaleY: Float = 0.92f,
    dropletContentScaleX: Float = 0.92f,
    renderWithLowOverhead: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    val effectiveDropletTint = dropletContentTint ?: MaterialTheme.colorScheme.primary
    val containerColor = if (isDarkTheme) {
        Color(0xFF14171D).copy(alpha = 0.44f)
    } else {
        Color(0xFFFAFAFA).copy(alpha = 0.48f)
    }
    val dropletHeight = barHeight - 6.dp

    val tabsBackdrop = rememberPrismalGlassLayer()
    val tintPaint = remember(effectiveDropletTint) {
        Paint().apply {
            colorFilter = ColorFilter.tint(effectiveDropletTint)
        }
    }
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current

    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.CenterStart
    ) {
        val tabWidth = with(density) {
            (constraints.maxWidth.toFloat() - 8.dp.toPx()) / tabsCount
        }
        val offsetAnimation = remember { Animatable(0f) }
        val panelOffset by remember(density) {
            derivedStateOf {
                val fraction = (offsetAnimation.value / constraints.maxWidth).fastCoerceIn(-1f, 1f)
                with(density) {
                    4.dp.toPx() * fraction.sign * EaseOut.transform(abs(fraction))
                }
            }
        }

        val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
        val animationScope = rememberCoroutineScope()
        var isDockControlled by remember { mutableStateOf(false) }
        var dockTargetIndex by remember { mutableStateOf<Int?>(null) }
        var dragHighlightIndex by remember { mutableStateOf<Int?>(null) }
        val highlightedTabIndex = dragHighlightIndex ?: selectedTabIndex()

        val dampedDragAnimation = remember(animationScope, tabsCount, tabWidth, isLtr) {
            PrismalSpringMotion(
                animationScope = animationScope,
                initialValue = selectedTabIndex().toFloat(),
                valueRange = 0f..(tabsCount - 1).toFloat(),
                visibilityThreshold = 0.001f,
                initialScale = 1f,
                pressedScale = DropletPressedScale,
                onDragStarted = {
                    val livePos = (pagePositionProvider?.invoke() ?: selectedTabIndex().toFloat())
                        .fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    snapToValue(livePos)
                    isDockControlled = true
                    dockTargetIndex = null
                    dragHighlightIndex = livePos.fastRoundToInt().coerceIn(0, tabsCount - 1)
                },
                onDragStopped = {
                    val targetIndex = targetValue.fastRoundToInt().coerceIn(0, tabsCount - 1)
                    dragHighlightIndex = targetIndex
                    dockTargetIndex = targetIndex
                    animateToValue(targetIndex.toFloat())
                    onTabSelected(targetIndex)
                    animationScope.launch {
                        offsetAnimation.animateTo(
                            0f,
                            spring(1f, 300f, 0.5f)
                        )
                    }
                },
                onDrag = { _, dragAmount ->
                    val nextValue = (
                        targetValue + dragAmount.x / tabWidth * if (isLtr) 1f else -1f
                    ).fastCoerceIn(0f, (tabsCount - 1).toFloat())
                    updateValue(nextValue)
                    dragHighlightIndex = nextValue.fastRoundToInt()
                    animationScope.launch {
                        offsetAnimation.snapTo(offsetAnimation.value + dragAmount.x)
                    }
                }
            )
        }

        LaunchedEffect(haptics) {
            snapshotFlow { dragHighlightIndex ?: selectedTabIndex() }
                .drop(1)
                .collect { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        }
        LaunchedEffect(dampedDragAnimation, pagePositionProvider, isPagerScrollingProvider) {
            snapshotFlow {
                val target = dockTargetIndex ?: return@snapshotFlow false
                val pagerPos = pagePositionProvider?.invoke()
                val pagerArrived = pagerPos == null || abs(pagerPos - target.toFloat()) < 0.02f
                val dockArrived = abs(dampedDragAnimation.value - target.toFloat()) < 0.02f &&
                    dampedDragAnimation.pressProgress < 0.02f
                (pagerArrived && dockArrived) ||
                    (!isPagerScrollingProvider() && pagerArrived && dampedDragAnimation.pressProgress == 0f)
            }.collect { settled ->
                if (settled && dockTargetIndex != null) {
                    isDockControlled = false
                    dockTargetIndex = null
                    dragHighlightIndex = null
                }
            }
        }
        LaunchedEffect(selectedTabIndex) {
            snapshotFlow { selectedTabIndex() }
                .collectLatest { index ->
                    if (!isDockControlled) {
                        dampedDragAnimation.snapToValue(index.toFloat())
                        dragHighlightIndex = null
                    }
                }
        }

        val isDropletLensActive by remember(dampedDragAnimation) {
            derivedStateOf { dampedDragAnimation.pressProgress > 0.002f }
        }

        val lensAvailable = PrismalGlass.pipeline == PrismalGlassPipeline.Liquid
        val dropletContentShrink = if (lensAvailable) {
            ((dropletContentScaleX + dropletContentScaleY) / 2f).fastCoerceIn(0.5f, 1f)
        } else {
            1f
        }
        val shrunkTabsBackdrop = rememberPrismalWrappedSource(tabsBackdrop) { drawTabs ->
            val progress = if (lensAvailable) dampedDragAnimation.pressProgress else 0f
            scale(
                scaleX = lerp(1f, dropletContentScaleX.fastCoerceIn(0f, 1f), progress),
                scaleY = lerp(1f, dropletContentScaleY.fastCoerceIn(0f, 1f), progress)
            ) {
                drawTabs()
            }
        }
        val mergedDropletBackdrop = rememberPrismalMergedSource(backdrop, shrunkTabsBackdrop)
        val dropletBackdrop = if (PrismalGlass.pipeline == PrismalGlassPipeline.Legacy) {
            shrunkTabsBackdrop
        } else {
            mergedDropletBackdrop
        }

        val interactivePrismalSpecular = remember(animationScope, tabWidth, isLtr, pressGlow) {
            PrismalPressRipple(
                animationScope = animationScope,
                intensity = pressGlow,
                position = { size, _ ->
                    val pos = if (isDockControlled || pagePositionProvider == null) {
                        dampedDragAnimation.value
                    } else {
                        pagePositionProvider()
                    }
                    Offset(
                        if (isLtr) (pos + 0.5f) * tabWidth + panelOffset
                        else size.width - (pos + 0.5f) * tabWidth + panelOffset,
                        size.height / 2f
                    )
                }
            )
        }

        CompositionLocalProvider(
            LocalCompactBottomTabScale provides {
                lerp(1f, 1.05f, dampedDragAnimation.pressProgress)
            },
            LocalCompactBottomTabHighlightedIndex provides { highlightedTabIndex }
        ) {
            Row(
                Modifier
                    .graphicsLayer {
                        translationX = panelOffset
                    }
                    .drawPrismalGlass(
                        backdrop = backdrop,
                        shape = { PrismalCapsule() },
                        specular = null,
                        effects = {
                            applyPrismalGlassEffects(
                                density = density,
                                adaptiveLuminance = adaptiveLuminance,
                                luminance = luminance(),
                                blurRadiusPx = with(density) { blurRadius.toPx() },
                                refractionHeightPx = with(density) { refractionHeight.toPx() },
                                refractionAmountPx = with(density) { refractionAmount.toPx() }
                            )
                        },
                        layerBlock = {
                            val progress = dampedDragAnimation.pressProgress
                            val s = lerp(1f, 1f + 12.dp.toPx() / size.width, progress)
                            scaleX = s
                            scaleY = s
                        },
                        onDrawSurface = { drawRect(containerColor) }
                    )
                    .height(barHeight)
                    .fillMaxWidth()
                    .padding(4.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = content
            )

            if (isDropletLensActive) {
                CompositionLocalProvider(
                    LocalCompactBottomTabScale provides {
                        lerp(1f, DropletIconScale / dropletContentShrink, dampedDragAnimation.pressProgress)
                    }
                ) {
                    Row(
                        Modifier
                            .clearAndSetSemantics {}
                            .alpha(0f)
                            .prismalGlassLayer(tabsBackdrop)
                            .graphicsLayer {
                                translationX = panelOffset
                            }
                            .drawPrismalGlass(
                                backdrop = backdrop,
                                shape = { PrismalCapsule() },
                                effects = {
                                    applyPrismalGlassEffects(
                                        density = density,
                                        adaptiveLuminance = adaptiveLuminance,
                                        luminance = luminance(),
                                        blurRadiusPx = with(density) { blurRadius.toPx() }.let {
                                            if (adaptiveLuminance) it.coerceAtLeast(0.01f) else it
                                        },
                                        refractionHeightPx = with(density) { refractionHeight.toPx() },
                                        refractionAmountPx = with(density) { refractionAmount.toPx() }
                                    )
                                },
                                specular = {
                                    val progress = dampedDragAnimation.pressProgress
                                    PrismalSpecular.Default.copy(alpha = progress)
                                },
                                onDrawSurface = { drawRect(containerColor) }
                            )
                            .then(interactivePrismalSpecular.modifier)
                            .height(dropletHeight)
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                            .then(
                                if (tintDropletContent) {
                                    Modifier.drawWithContent {
                                        drawContext.canvas.saveLayer(
                                            Rect(0f, 0f, size.width, size.height),
                                            tintPaint
                                        )
                                        drawContent()
                                        drawContext.canvas.restore()
                                    }
                                } else {
                                    Modifier
                                }
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        content = content
                    )
                }
            }
        }

        Box(
            Modifier
                .padding(horizontal = 4.dp)
                .graphicsLayer {
                    val visualPos = if (isDockControlled || pagePositionProvider == null) {
                        dampedDragAnimation.value
                    } else {
                        pagePositionProvider()
                    }
                    val x = if (isLtr) {
                        visualPos * tabWidth + panelOffset
                    } else {
                        size.width - (visualPos + 1f) * tabWidth + panelOffset
                    }
                    translationX = if (renderWithLowOverhead) x else x.fastRoundToInt().toFloat()
                }
                .then(interactivePrismalSpecular.gestureModifier)
                .then(dampedDragAnimation.modifier)
                .height(dropletHeight)
                .fillMaxWidth(1f / tabsCount)
                .then(
                    if (renderWithLowOverhead) {
                        Modifier
                    } else {
                        Modifier.layout { measurable, constraints ->
                            val w = constraints.maxWidth
                            val h = constraints.maxHeight
                            val (sx, sy) = dropletScale(dampedDragAnimation)
                            val pw = (w * sx).fastRoundToInt()
                            val ph = (h * sy).fastRoundToInt()
                            val placeable = measurable.measure(Constraints.fixed(pw, ph))
                            layout(w, h) {
                                placeable.place((w - pw) / 2, (h - ph) / 2)
                            }
                        }
                    }
                )
        ) {
            if (isDropletLensActive) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawPrismalGlass(
                            backdrop = dropletBackdrop,
                            shape = { PrismalCapsule() },
                            effects = {
                                val progress = dampedDragAnimation.pressProgress
                                val effectScale = if (renderWithLowOverhead) 1f else dampedDragAnimation.scaleY
                                prismalLens(
                                    refractionHeight = with(density) { dropletRefractionHeight.toPx() } * effectScale * progress,
                                    refractionAmount = with(density) { dropletRefractionAmount.toPx() } * effectScale * progress,
                                    depthEffect = true,
                                    chromaticAberration = dropletChromaticAberration.coerceAtLeast(0f)
                                )
                            },
                            specular = {
                                val progress = dampedDragAnimation.pressProgress
                                PrismalSpecular.Default.copy(alpha = progress)
                            },
                            depthShadow = {
                                val progress = dampedDragAnimation.pressProgress
                                PrismalDepthShadow(alpha = progress)
                            },
                            depthInset = {
                                val progress = dampedDragAnimation.pressProgress
                                PrismalDepthInset(
                                    radius = 8.dp * lerp(RestingInsetRadiusFraction, 1f, progress) *
                                        if (renderWithLowOverhead) 1f else dampedDragAnimation.scaleY,
                                    alpha = lerp(RestingInsetAlpha, 1f, progress)
                                )
                            },
                            layerBlock = if (renderWithLowOverhead) {
                                {
                                    val (sx, sy) = dropletScale(dampedDragAnimation)
                                    scaleX = sx
                                    scaleY = sy
                                }
                            } else {
                                null
                            },
                            onDrawSurface = {
                                val progress = dampedDragAnimation.pressProgress
                                drawRect(
                                    if (!isDarkTheme) Color.Black.copy(0.1f)
                                    else Color.White.copy(0.1f),
                                    alpha = 1f - progress
                                )
                                drawRect(Color.Black.copy(alpha = 0.03f * progress))
                                val glow = progress * pressGlow.fastCoerceIn(0f, 1f)
                                if (glow > 0f) {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            colors = listOf(
                                                Color.White.copy(alpha = 0.30f * glow),
                                                Color.White.copy(alpha = 0.06f * glow)
                                            )
                                        ),
                                        blendMode = BlendMode.Plus
                                    )
                                }
                            }
                        )
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            color = if (isDarkTheme) {
                                Color.White.copy(alpha = 0.12f)
                            } else {
                                Color.Black.copy(alpha = 0.09f)
                            },
                            shape = PrismalCapsule()
                        )
                        .border(
                            width = 0.6.dp,
                            color = Color.White.copy(alpha = if (isDarkTheme) 0.16f else 0.35f),
                            shape = PrismalCapsule()
                        )
                )
            }
        }
    }
}
