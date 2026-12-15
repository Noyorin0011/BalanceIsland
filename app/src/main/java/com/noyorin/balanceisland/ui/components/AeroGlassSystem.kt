package com.noyorin.balanceisland.ui.components

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.noyorin.balanceisland.R
import com.noyorin.balanceisland.display.AppAppearanceConfig
import com.noyorin.balanceisland.display.AppBackgroundPreferences
import com.noyorin.balanceisland.display.AppDesignStyle
import com.noyorin.balanceisland.display.AppThemeColorPreset
import com.noyorin.balanceisland.display.AppThemeMode
import com.styropyr0.prismal.PrismalBackdrop
import com.styropyr0.prismal.components.LocalPrismalParentGlassLayer
import com.styropyr0.prismal.depth.PrismalDepthShadow
import com.styropyr0.prismal.drawPrismalGlass
import com.styropyr0.prismal.effects.PrismalAdaptiveTuning
import com.styropyr0.prismal.effects.applyPrismalGlassEffects
import com.styropyr0.prismal.shapes.PrismalRoundedRectangle
import com.styropyr0.prismal.sources.emptyGlassSource
import com.styropyr0.prismal.sources.rememberPrismalGlassLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

@Stable
class DropdownOverlayHost {
    var owner by mutableStateOf<Any?>(null)
        private set
    var content by mutableStateOf<(@Composable () -> Unit)?>(null)
        private set

    fun show(token: Any, overlay: @Composable () -> Unit) {
        owner = token
        content = overlay
    }

    fun clear(token: Any) {
        if (owner === token) {
            owner = null
            content = null
        }
    }
}

@Immutable
data class GlassEnvironment(
    val designStyle: AppDesignStyle,
    val wallpaperBackdrop: PrismalBackdrop,
    val pageBackdrop: PrismalBackdrop,
    val luminance: () -> Float,
    val isDarkTheme: Boolean,
    val frostIntensity: Float = AppBackgroundPreferences.DEFAULT_FROST_INTENSITY,
    val dropdownHost: DropdownOverlayHost? = null,
    val showHelp: (title: String, body: String) -> Unit
)

val LocalGlassEnvironment = staticCompositionLocalOf {
    GlassEnvironment(
        designStyle = AppDesignStyle.LIQUID_GLASS,
        wallpaperBackdrop = emptyGlassSource(),
        pageBackdrop = emptyGlassSource(),
        luminance = { 0.5f },
        isDarkTheme = false,
        frostIntensity = AppBackgroundPreferences.DEFAULT_FROST_INTENSITY,
        dropdownHost = null,
        showHelp = { _, _ -> }
    )
}

/**
 * Full-screen canvas rendering either the user's persisted custom photo with adaptive dim
 * or a restrained, non-glaring dark/light theme backdrop.
 */
@Composable
fun AppBackgroundCanvas(
    config: AppAppearanceConfig,
    modifier: Modifier = Modifier
) {
    val isDark = LocalGlassEnvironment.current.isDarkTheme
    val customBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = config.customImageEnabled,
        key2 = config.customImagePath,
        key3 = config.customImageVersion
    ) {
        value = if (config.customImageEnabled && !config.customImagePath.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                runCatching {
                    BitmapFactory.decodeFile(config.customImagePath)?.asImageBitmap()
                }.getOrNull()
            }
        } else {
            null
        }
    }

    Box(modifier = modifier) {
        val loadedBitmap = customBitmap
        if (config.customImageEnabled && loadedBitmap != null) {
            Image(
                bitmap = loadedBitmap,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            val veilColor = if (isDark) {
                Color(0xFF04070E).copy(alpha = config.dimAlpha)
            } else {
                Color(0xFFF5F7FB).copy(alpha = (config.dimAlpha * 0.75f).coerceIn(0f, 0.50f))
            }
            if (veilColor.alpha > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(veilColor)
                )
            }
        } else {
            Spacer(
                modifier = Modifier
                    .fillMaxSize()
                    .drawWithCache {
                        val top = if (isDark) Color(0xFF0A0D14) else Color(0xFFF2F4F8)
                        val bottom = if (isDark) Color(0xFF101622) else Color(0xFFE7ECF3)
                        val bgBrush = Brush.verticalGradient(colors = listOf(top, bottom))
                        val centerTop = Offset(size.width * 0.2f, size.height * 0.16f)
                        val radiusTop = size.maxDimension * 0.55f
                        val glowTop = Brush.radialGradient(
                            colors = listOf(
                                if (isDark) Color(0x281B3548) else Color(0x229DB4CC),
                                Color.Transparent
                            ),
                            center = centerTop,
                            radius = radiusTop
                        )
                        val centerBottom = Offset(size.width * 0.85f, size.height * 0.78f)
                        val radiusBottom = size.maxDimension * 0.52f
                        val glowBottom = Brush.radialGradient(
                            colors = listOf(
                                if (isDark) Color(0x22232D4B) else Color(0x1EA6B2CC),
                                Color.Transparent
                            ),
                            center = centerBottom,
                            radius = radiusBottom
                        )
                        onDrawBehind {
                            drawRect(brush = bgBrush)
                            drawCircle(brush = glowTop, center = centerTop, radius = radiusTop)
                            drawCircle(brush = glowBottom, center = centerBottom, radius = radiusBottom)
                        }
                    }
            )
        }
    }
}

/**
 * Dual-style container rendering either Aero frosted + PrismalAGSL liquid glass or
 * clean Material 3 ElevatedCard depending on [GlassEnvironment.designStyle].
 */
@Composable
fun AeroGlassCard(
    modifier: Modifier = Modifier,
    backdrop: PrismalBackdrop? = null,
    cornerRadius: Dp = 20.dp,
    tint: Color = Color.Unspecified,
    tintAlpha: Float = 0.10f,
    provideNestedLayer: Boolean = false,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val env = LocalGlassEnvironment.current
    val onSurface = MaterialTheme.colorScheme.onSurface

    if (env.designStyle == AppDesignStyle.MATERIAL_3) {
        val containerColor = if (tint.isSpecified) {
            MaterialTheme.colorScheme.surface
        } else {
            MaterialTheme.colorScheme.surface
        }
        ElevatedCard(
            modifier = modifier.fillMaxWidth(),
            shape = RoundedCornerShape(cornerRadius),
            colors = CardDefaults.elevatedCardColors(
                containerColor = containerColor,
                contentColor = onSurface
            )
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CompositionLocalProvider(LocalContentColor provides onSurface) {
                    content()
                }
            }
        }
        return
    }

    val resolvedBackdrop = backdrop ?: env.wallpaperBackdrop
    val density = LocalDensity.current
    val dark = env.isDarkTheme
    val frost = env.frostIntensity.coerceIn(0f, 1f)
    val blurDp = if (frost <= 0.005f) 0.dp else (2f + 24f * frost).dp
    val cardLayer = if (provideNestedLayer) rememberPrismalGlassLayer() else null

    val frostColor = if (dark) {
        Color(0xFF141923).copy(alpha = 0.14f + 0.64f * frost)
    } else {
        Color(0xFFFFFFFF).copy(alpha = 0.24f + 0.64f * frost)
    }
    val borderColor = if (dark) {
        Color.White.copy(alpha = 0.20f)
    } else {
        Color.Black.copy(alpha = 0.10f)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawPrismalGlass(
                backdrop = resolvedBackdrop,
                shape = { PrismalRoundedRectangle(cornerRadius) },
                effects = {
                    applyPrismalGlassEffects(
                        density = density,
                        adaptiveLuminance = false,
                        luminance = env.luminance(),
                        blurRadiusPx = with(density) { blurDp.toPx() },
                        refractionHeightPx = with(density) { 6.dp.toPx() },
                        refractionAmountPx = with(density) { 12.dp.toPx() },
                        chromaticAberration = 0.06f,
                        useVibrancy = false,
                        adaptiveTuning = PrismalAdaptiveTuning.Subtle
                    )
                },
                specular = null,
                depthShadow = null,
                depthInset = null,
                nestedGlassSource = cardLayer,
                onDrawSurface = {
                    drawRect(frostColor)
                    if (tint.isSpecified) {
                        drawRect(tint.copy(alpha = tintAlpha))
                    }
                },
                onDrawFront = {
                    val cornerPx = with(density) { cornerRadius.toPx() }
                    val strokePx = with(density) { 0.8.dp.toPx() }
                    drawRoundRect(
                        color = borderColor,
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = Stroke(width = strokePx)
                    )
                }
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (cardLayer != null) {
                CompositionLocalProvider(
                    LocalContentColor provides onSurface,
                    LocalPrismalParentGlassLayer provides cardLayer
                ) {
                    content()
                }
            } else {
                CompositionLocalProvider(LocalContentColor provides onSurface) {
                    content()
                }
            }
        }
    }
}

/** Apple-style grouped container putting related settings inside one shared frosted glass card. */
@Composable
fun SettingsGroupCard(
    title: String,
    modifier: Modifier = Modifier,
    helpTitle: String? = null,
    helpBody: String? = null,
    headerAction: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!helpBody.isNullOrBlank()) {
                HelpInfoButton(title = helpTitle ?: title, body = helpBody)
            }
            Spacer(Modifier.weight(1f))
            if (headerAction != null) {
                headerAction()
            }
        }
        AeroGlassCard(
            cornerRadius = 20.dp,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            content = content
        )
    }
}

private class AnchorBoundsRef(var bounds: Rect = Rect.Zero)

/** Left-title / right-dropdown setting row with borderless trigger and frosted attached morphing menu. */
@Composable
fun <T> SettingDropdownRow(
    label: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    helpTitle: String? = null,
    helpBody: String? = null,
    enabled: Boolean = true,
    optionEnabled: (T) -> Boolean = { true },
    optionIcon: (@Composable (T) -> Unit)? = null
) {
    val env = LocalGlassEnvironment.current
    var expanded by remember { mutableStateOf(false) }
    val liveBoundsRef = remember { AnchorBoundsRef() }
    var openedAnchorBounds by remember { mutableStateOf(Rect.Zero) }
    val triggerAlpha by animateFloatAsState(
        targetValue = if (expanded && env.designStyle == AppDesignStyle.LIQUID_GLASS) 0f else 1f,
        animationSpec = tween(durationMillis = 110),
        label = "dropdown_trigger_alpha"
    )
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.82f, stiffness = 500f),
        label = "dropdown_chevron"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 36.dp)
            .alpha(if (enabled) 1f else 0.45f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (!helpBody.isNullOrBlank()) {
                HelpInfoButton(title = helpTitle ?: label, body = helpBody)
            }
        }

        Box {
            Row(
                modifier = Modifier
                    .onGloballyPositioned { coords ->
                        liveBoundsRef.bounds = coords.boundsInRoot()
                    }
                    .widthIn(max = 186.dp)
                    .graphicsLayer { alpha = triggerAlpha }
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = enabled && options.isNotEmpty(), role = Role.DropdownList) {
                        if (!expanded) {
                            openedAnchorBounds = liveBoundsRef.bounds
                        }
                        expanded = !expanded
                    }
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.End)
            ) {
                if (optionIcon != null) {
                    optionIcon(selected)
                }
                Text(
                    text = optionLabel(selected),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = chevronAngle }
                )
            }

            if (env.designStyle == AppDesignStyle.MATERIAL_3) {
                DropdownMenu(
                    expanded = expanded,
                    onDismissRequest = { expanded = false }
                ) {
                    options.forEach { option ->
                        val itemEnabled = optionEnabled(option)
                        DropdownMenuItem(
                            enabled = itemEnabled,
                            leadingIcon = optionIcon?.let { iconFn -> { iconFn(option) } },
                            text = {
                                Text(
                                    text = optionLabel(option),
                                    color = if (option == selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    fontWeight = if (option == selected) FontWeight.SemiBold else FontWeight.Normal,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            onClick = {
                                expanded = false
                                onSelect(option)
                            }
                        )
                    }
                }
            } else {
                AttachedFrostedDropdownHost(
                    host = env.dropdownHost,
                    expanded = expanded,
                    anchorBoundsInRoot = openedAnchorBounds,
                    headerTitle = label,
                    options = options,
                    selected = selected,
                    optionLabel = optionLabel,
                    optionEnabled = optionEnabled,
                    optionIcon = optionIcon,
                    onSelect = { option ->
                        expanded = false
                        onSelect(option)
                    },
                    onDismissRequest = { expanded = false }
                )
            }
        }
    }
}

@Composable
private fun <T> AttachedFrostedDropdownHost(
    host: DropdownOverlayHost?,
    expanded: Boolean,
    anchorBoundsInRoot: Rect,
    headerTitle: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    optionEnabled: (T) -> Boolean,
    optionIcon: (@Composable (T) -> Unit)?,
    onSelect: (T) -> Unit,
    onDismissRequest: () -> Unit
) {
    val token = remember { Any() }
    val transition = updateTransition(targetState = expanded, label = "attached_morph_menu")
    val morph by transition.animateFloat(
        transitionSpec = {
            if (initialState != targetState) {
                spring(dampingRatio = 0.78f, stiffness = 460f)
            } else {
                snap()
            }
        },
        label = "menu_morph"
    ) { open -> if (open) 1f else 0f }

    val overlayVisible = (expanded || morph > 0.03f) && anchorBoundsInRoot != Rect.Zero
    val currentExpanded by rememberUpdatedState(expanded)
    val currentMorph by rememberUpdatedState(morph)
    val currentAnchorBounds by rememberUpdatedState(anchorBoundsInRoot)
    val currentOptions by rememberUpdatedState(options)
    val currentSelected by rememberUpdatedState(selected)

    LaunchedEffect(host, overlayVisible) {
        if (host != null && overlayVisible) {
            host.show(token) {
                AttachedFrostedDropdownOverlay(
                    expandedProvider = { currentExpanded },
                    morphProvider = { currentMorph },
                    anchorBoundsProvider = { currentAnchorBounds },
                    headerTitle = headerTitle,
                    optionsProvider = { currentOptions },
                    selectedProvider = { currentSelected },
                    optionLabel = optionLabel,
                    optionEnabled = optionEnabled,
                    optionIcon = optionIcon,
                    onSelect = onSelect,
                    onDismissRequest = onDismissRequest
                )
            }
        } else {
            host?.clear(token)
        }
    }

    DisposableEffect(host) {
        onDispose { host?.clear(token) }
    }
}

/**
 * In-window frosted stacked morphing menu anchored directly onto the trigger row:
 * applies live PrismalAGSL frosted blur at (`env.frostIntensity + 10%`, capped at 100%)
 * over the exact behind-menu page pixels while keeping the rest of the screen unblurred.
 */
@Composable
private fun <T> AttachedFrostedDropdownOverlay(
    expandedProvider: () -> Boolean,
    morphProvider: () -> Float,
    anchorBoundsProvider: () -> Rect,
    headerTitle: String,
    optionsProvider: () -> List<T>,
    selectedProvider: () -> T,
    optionLabel: @Composable (T) -> String,
    optionEnabled: (T) -> Boolean,
    optionIcon: (@Composable (T) -> Unit)?,
    onSelect: (T) -> Unit,
    onDismissRequest: () -> Unit
) {
    val env = LocalGlassEnvironment.current
    val density = LocalDensity.current
    val isDarkTheme = env.isDarkTheme
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val expanded = expandedProvider()
    val morph = morphProvider()
    val anchorBounds = anchorBoundsProvider()
    val options = optionsProvider()
    val selected = selectedProvider()

    BackHandler(enabled = expanded) { onDismissRequest() }

    val statusBarTopPx = WindowInsets.statusBars.getTop(density)
    val navBarBottomPx = WindowInsets.navigationBars.getBottom(density)

    var measuredHeightPx by remember { mutableIntStateOf(0) }
    val headerRowHeightDp = 44.dp
    val panelVerticalPadDp = 6.dp
    val cornerRadiusDp = 24.dp
    val marginDp = 12.dp
    val rightAlignOffsetDp = 10.dp

    val triggerWidthDp = with(density) { anchorBounds.width.toDp() }
    val targetWidthDp = maxOf(200.dp, triggerWidthDp + 36.dp).coerceAtMost(248.dp)

    val menuFrost = (env.frostIntensity + 0.10f).coerceIn(0f, 1.0f)
    val menuBlurDp = (2f + 26f * menuFrost).dp
    val surfaceColor = if (isDarkTheme) {
        Color(0xFF282B2D).copy(alpha = 0.28f + 0.52f * menuFrost)
    } else {
        Color(0xFFFCFDFF).copy(alpha = 0.36f + 0.52f * menuFrost)
    }
    val dividerColor = if (isDarkTheme) {
        Color(0xFF484A4A)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }
    val borderColor = if (isDarkTheme) {
        Color.White.copy(alpha = 0.16f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val windowW = constraints.maxWidth.toFloat()
        val windowH = constraints.maxHeight.toFloat()
        val marginPx = with(density) { marginDp.toPx() }
        val headerRowPx = with(density) { headerRowHeightDp.toPx() }
        val panelPadPx = with(density) { panelVerticalPadDp.toPx() }
        val rightAlignOffsetPx = with(density) { rightAlignOffsetDp.toPx() }

        val contentW = with(density) { targetWidthDp.toPx() }
            .coerceAtMost((windowW - marginPx * 2f).coerceAtLeast(120f))
        val estimatedHeightPx = with(density) {
            (44 + 1 + options.size * 46 + 12).dp.coerceAtMost(344.dp).toPx()
        }
        val contentH = (if (measuredHeightPx > 0) measuredHeightPx.toFloat() else estimatedHeightPx)
            .coerceAtLeast(headerRowPx + panelPadPx * 2f)

        val alignedLeft = if (isLtr) {
            (anchorBounds.right + rightAlignOffsetPx) - contentW
        } else {
            anchorBounds.left - rightAlignOffsetPx
        }
        val contentLeft = alignedLeft.coerceIn(
            marginPx,
            (windowW - contentW - marginPx).coerceAtLeast(marginPx)
        )

        val triggerCenterY = (anchorBounds.top + anchorBounds.bottom) / 2f
        val minY = statusBarTopPx + marginPx
        val maxY = (windowH - contentH - navBarBottomPx - marginPx).coerceAtLeast(minY)
        val downwardContentTop = triggerCenterY - panelPadPx - headerRowPx / 2f
        val opensAbove = !(downwardContentTop >= minY && downwardContentTop + contentH <= windowH - navBarBottomPx - marginPx)
        val upwardContentTop = triggerCenterY + headerRowPx / 2f + panelPadPx - contentH
        val contentTop = (if (!opensAbove) downwardContentTop else upwardContentTop).coerceIn(minY, maxY)

        val p = morph.coerceIn(0f, 1f)
        val seedW = maxOf(anchorBounds.width, with(density) { 96.dp.toPx() }).coerceAtMost(contentW)
        val seedH = (headerRowPx + panelPadPx * 2f).coerceAtMost(contentH)
        val curW = lerp(seedW, contentW, p)
        val curH = lerp(seedH, contentH, p)
        val drawX = contentLeft + (if (isLtr) contentW - curW else 0f)
        val drawY = contentTop + (if (opensAbove) contentH - curH else 0f)
        val cornerDp = with(density) {
            lerp(18.dp.toPx(), cornerRadiusDp.toPx(), p)
                .coerceAtMost(minOf(curW, curH) / 2f)
                .toDp()
        }

        // Transparent outside-tap catcher so the page behind stays unblurred and undimmed.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { if (expanded) onDismissRequest() }
                )
        )

        Box(
            modifier = Modifier
                .offset { IntOffset(drawX.roundToInt(), drawY.roundToInt()) }
                .size(with(density) { curW.toDp() }, with(density) { curH.toDp() })
                .graphicsLayer {
                    val s = lerp(0.96f, 1f, morph.coerceIn(0f, 1.03f))
                    scaleX = s
                    scaleY = s
                    transformOrigin = TransformOrigin(
                        pivotFractionX = if (isLtr) 1f else 0f,
                        pivotFractionY = if (opensAbove) 1f else 0f
                    )
                    alpha = if (!expanded) {
                        ((morph - 0.05f) / 0.75f).coerceIn(0f, 1f)
                    } else {
                        (morph / 0.20f).coerceIn(0f, 1f)
                    }
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .drawPrismalGlass(
                    backdrop = env.pageBackdrop,
                    shape = { PrismalRoundedRectangle(cornerDp) },
                    effects = {
                        applyPrismalGlassEffects(
                            density = density,
                            adaptiveLuminance = false,
                            luminance = env.luminance(),
                            blurRadiusPx = with(density) { menuBlurDp.toPx() },
                            refractionHeightPx = with(density) { 8.dp.toPx() },
                            refractionAmountPx = with(density) { 14.dp.toPx() },
                            chromaticAberration = 0.06f,
                            useVibrancy = false,
                            adaptiveTuning = PrismalAdaptiveTuning.Subtle
                        )
                    },
                    specular = null,
                    depthShadow = {
                        PrismalDepthShadow(
                            radius = 16.dp,
                            color = Color.Black.copy(alpha = if (isDarkTheme) 0.34f else 0.12f)
                        )
                    },
                    depthInset = null,
                    onDrawSurface = {
                        drawRect(surfaceColor)
                    },
                    onDrawFront = {
                        val r = with(density) { cornerDp.toPx() }
                        drawRoundRect(
                            color = borderColor,
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = 0.7.dp.toPx())
                        )
                    }
                )
        ) {
            Column(
                modifier = Modifier
                    .wrapContentWidth(
                        align = if (isLtr) Alignment.End else Alignment.Start,
                        unbounded = true
                    )
                    .wrapContentHeight(
                        align = if (opensAbove) Alignment.Bottom else Alignment.Top,
                        unbounded = true
                    )
                    .width(with(density) { contentW.toDp() })
                    .onSizeChanged { measuredHeightPx = it.height }
                    .padding(vertical = panelVerticalPadDp)
            ) {
                if (!opensAbove) {
                    AttachedMenuHeaderRow(
                        title = headerTitle,
                        morph = morph,
                        isDarkTheme = isDarkTheme,
                        onClick = onDismissRequest
                    )
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = dividerColor,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .verticalScroll(rememberScrollState())
                        .animateContentSize(
                            animationSpec = spring(dampingRatio = 0.82f, stiffness = 480f)
                        )
                ) {
                    options.forEach { option ->
                        val itemEnabled = optionEnabled(option)
                        MorphingMenuItemRow(
                            text = optionLabel(option),
                            selected = option == selected,
                            enabled = itemEnabled && expanded,
                            isDarkTheme = isDarkTheme,
                            leadingIcon = optionIcon?.let { iconFn -> { iconFn(option) } },
                            onClick = { onSelect(option) }
                        )
                    }
                }
                if (opensAbove) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = dividerColor,
                        modifier = Modifier.padding(horizontal = 10.dp)
                    )
                    AttachedMenuHeaderRow(
                        title = headerTitle,
                        morph = morph,
                        isDarkTheme = isDarkTheme,
                        onClick = onDismissRequest
                    )
                }
            }
        }
    }
}

@Composable
private fun AttachedMenuHeaderRow(
    title: String,
    morph: Float,
    isDarkTheme: Boolean,
    onClick: () -> Unit
) {
    val headerTextColor = if (isDarkTheme) Color(0xFFF5F5F5) else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = headerTextColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Icon(
            painter = painterResource(R.drawable.ic_chevron_down),
            contentDescription = null,
            tint = headerTextColor.copy(alpha = 0.84f),
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = 180f * morph.coerceIn(0f, 1f) }
        )
    }
}

@Composable
private fun MorphingMenuItemRow(
    text: String,
    selected: Boolean,
    enabled: Boolean,
    isDarkTheme: Boolean,
    leadingIcon: (@Composable () -> Unit)?,
    onClick: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val baseText = if (isDarkTheme) Color(0xFFF5F5F5) else MaterialTheme.colorScheme.onSurface
    val rowBg = if (selected) {
        if (isDarkTheme) Color(0xFF585A5A).copy(alpha = 0.45f)
        else primary.copy(alpha = 0.10f)
    } else {
        Color.Transparent
    }
    val textColor = when {
        !enabled -> baseText.copy(alpha = 0.35f)
        selected -> if (isDarkTheme) Color.White else primary
        else -> baseText
    }
    val checkColor = if (isDarkTheme) Color(0xFFF5F5F5) else primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(rowBg, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (leadingIcon != null) {
            leadingIcon()
        }
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Canvas(modifier = Modifier.size(16.dp)) {
                val path = Path().apply {
                    moveTo(size.width * 0.14f, size.height * 0.52f)
                    lineTo(size.width * 0.42f, size.height * 0.78f)
                    lineTo(size.width * 0.86f, size.height * 0.24f)
                }
                drawPath(
                    path = path,
                    color = checkColor,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

/** Left-title / right-switch setting row for grouped cards. */
@Composable
fun SettingSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    helpTitle: String? = null,
    helpBody: String? = null,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (!helpBody.isNullOrBlank()) {
                HelpInfoButton(title = helpTitle ?: label, body = helpBody)
            }
        }
        AeroGlassSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

/** Left-title / right-action setting row with optional subtitle and secondary button. */
@Composable
fun SettingActionRow(
    label: String,
    actionLabel: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    helpTitle: String? = null,
    helpBody: String? = null,
    secondaryActionLabel: String? = null,
    onSecondaryAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (!helpBody.isNullOrBlank()) {
                    HelpInfoButton(title = helpTitle ?: label, body = helpBody)
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (secondaryActionLabel != null && onSecondaryAction != null) {
            CompactOutlinedButton(onClick = onSecondaryAction) {
                Text(secondaryActionLabel, maxLines = 1)
            }
        }
        CompactOutlinedButton(onClick = onAction) {
            Text(actionLabel, maxLines = 1)
        }
    }
}

/** Expandable Aero glass card with animated chevron and collapsed summary label. */
@Composable
fun CollapsibleAeroCard(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    helpTitle: String? = null,
    helpBody: String? = null,
    provideNestedLayer: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "aero_card_chevron"
    )
    AeroGlassCard(
        modifier = modifier,
        provideNestedLayer = provideNestedLayer,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onToggle)
                    .defaultMinSize(minHeight = 36.dp)
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (leadingIcon != null) {
                    leadingIcon()
                }
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!helpBody.isNullOrBlank()) {
                        HelpInfoButton(title = helpTitle ?: title, body = helpBody)
                    }
                }
                if (!expanded && !summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .graphicsLayer { rotationZ = chevronAngle }
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = aeroDividerColor())
                    content()
                }
            }
        }
    }
}

/** Lightweight translucent sub-card used inside Aero glass / M3 cards. */
@Composable
fun AeroSubCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    tint: Color = Color.Unspecified,
    contentPadding: PaddingValues = PaddingValues(10.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val env = LocalGlassEnvironment.current
    val dark = env.isDarkTheme
    val frost = env.frostIntensity.coerceIn(0f, 1f)
    val bgColor = when {
        tint.isSpecified -> tint
        highlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (dark) 0.36f else 0.48f)
        env.designStyle == AppDesignStyle.MATERIAL_3 ->
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
        dark -> Color.White.copy(alpha = 0.04f + 0.05f * frost)
        else -> Color.Black.copy(alpha = 0.025f + 0.035f * frost)
    }
    val strokeColor = if (highlighted) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
    } else if (dark) {
        Color.White.copy(alpha = 0.12f)
    } else {
        Color.Black.copy(alpha = 0.08f)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgColor, RoundedCornerShape(14.dp))
            .border(0.6.dp, strokeColor, RoundedCornerShape(14.dp))
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
            content()
        }
    }
}

/** Compact collapsible sub-panel for secondary fields inside an AeroGlassCard. */
@Composable
fun CollapsibleAeroSubSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    helpTitle: String? = null,
    helpBody: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        label = "aero_sub_chevron"
    )
    AeroSubCard(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggle)
                    .defaultMinSize(minHeight = 30.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!helpBody.isNullOrBlank()) {
                    HelpInfoButton(title = helpTitle ?: title, body = helpBody)
                }
                Spacer(Modifier.weight(1f))
                if (!expanded && !summary.isNullOrBlank()) {
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_down),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer { rotationZ = chevronAngle }
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.padding(top = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    content = content
                )
            }
        }
    }
}

/** Circular `?` icon button opening an explanatory glass dialog. */
@Composable
fun HelpInfoButton(
    title: String,
    body: String,
    modifier: Modifier = Modifier
) {
    val env = LocalGlassEnvironment.current
    val bgColor = if (env.isDarkTheme) {
        Color.White.copy(alpha = 0.08f)
    } else {
        Color.Black.copy(alpha = 0.05f)
    }
    Box(
        modifier = modifier
            .size(26.dp)
            .clip(CircleShape)
            .clickable(
                role = Role.Button,
                onClickLabel = stringResource(R.string.help_button_desc)
            ) { env.showHelp(title, body) },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(19.dp)
                .background(bgColor, CircleShape)
                .border(0.5.dp, Color.White.copy(alpha = if (env.isDarkTheme) 0.16f else 0.45f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_help_circle),
                contentDescription = stringResource(R.string.help_button_desc),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

/** Clean monospace tag showing only the short key suffix / account tag without mask characters. */
@Composable
fun AeroKeyTag(
    text: String,
    modifier: Modifier = Modifier
) {
    if (text.isBlank()) return
    val dark = LocalGlassEnvironment.current.isDarkTheme
    val bg = if (dark) Color.White.copy(alpha = 0.09f) else Color.Black.copy(alpha = 0.06f)
    val stroke = if (dark) Color.White.copy(alpha = 0.16f) else Color.Black.copy(alpha = 0.10f)
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontFamily = FontFamily.Monospace,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .background(bg, RoundedCornerShape(7.dp))
            .border(0.5.dp, stroke, RoundedCornerShape(7.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    )
}

@Composable
fun aeroDividerColor(): Color {
    val env = LocalGlassEnvironment.current
    return when {
        env.designStyle == AppDesignStyle.MATERIAL_3 ->
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
        env.isDarkTheme -> Color.White.copy(alpha = 0.10f)
        else -> Color.Black.copy(alpha = 0.08f)
    }
}

/** Root-level modal displaying help text triggered by any `HelpInfoButton`. */
@Composable
fun GlassInfoOverlay(
    title: String,
    body: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val env = LocalGlassEnvironment.current
    BackHandler(onBack = onDismiss)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        AeroGlassCard(
            backdrop = env.pageBackdrop,
            cornerRadius = 24.dp,
            provideNestedLayer = false,
            contentPadding = PaddingValues(18.dp),
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .background(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_help_circle),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
            }
            HorizontalDivider(color = aeroDividerColor())
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp)
                    .verticalScroll(rememberScrollState())
            )
            CompactButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.dialog_ok))
            }
        }
    }
}

/** Root-level quick sheet for theme mode, UI style (Liquid Glass / Material 3), and custom wallpaper. */
@Composable
fun GlassAppearanceSheet(
    config: AppAppearanceConfig,
    onSelectDesignStyle: (AppDesignStyle) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectColorPreset: (AppThemeColorPreset) -> Unit,
    onSetCustomAccentHue: (Float) -> Unit,
    onPickImage: () -> Unit,
    onClearCustomImage: () -> Unit,
    onSetDimAlpha: (Float) -> Unit,
    onSetFrostIntensity: (Float) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val env = LocalGlassEnvironment.current
    BackHandler(onBack = onDismiss)
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.36f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            )
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 18.dp),
        contentAlignment = Alignment.BottomCenter
    ) {
        AeroGlassCard(
            backdrop = env.pageBackdrop,
            cornerRadius = 24.dp,
            provideNestedLayer = false,
            contentPadding = PaddingValues(16.dp),
            modifier = Modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_wallpaper),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.section_appearance),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                CompactOutlinedButton(onClick = onDismiss) {
                    Text(stringResource(R.string.save_done))
                }
            }
            HorizontalDivider(color = aeroDividerColor())
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 540.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AppearanceSettingsContent(
                    config = config,
                    onSelectDesignStyle = onSelectDesignStyle,
                    onSelectThemeMode = onSelectThemeMode,
                    onSelectColorPreset = onSelectColorPreset,
                    onSetCustomAccentHue = onSetCustomAccentHue,
                    onPickImage = onPickImage,
                    onClearCustomImage = onClearCustomImage,
                    onSetDimAlpha = onSetDimAlpha,
                    onSetFrostIntensity = onSetFrostIntensity
                )
            }
        }
    }
}

/** Shared appearance settings rows: design style, theme mode, theme color presets, glass frost, and wallpaper. */
@Composable
fun AppearanceSettingsContent(
    config: AppAppearanceConfig,
    onSelectDesignStyle: (AppDesignStyle) -> Unit,
    onSelectThemeMode: (AppThemeMode) -> Unit,
    onSelectColorPreset: (AppThemeColorPreset) -> Unit,
    onSetCustomAccentHue: (Float) -> Unit,
    onPickImage: () -> Unit,
    onClearCustomImage: () -> Unit,
    onSetDimAlpha: (Float) -> Unit,
    onSetFrostIntensity: (Float) -> Unit
) {
    SettingDropdownRow(
        label = stringResource(R.string.design_style_label),
        options = AppDesignStyle.entries,
        selected = config.designStyle,
        optionLabel = { it.localizedLabel() },
        onSelect = onSelectDesignStyle
    )

    HorizontalDivider(color = aeroDividerColor())

    SettingDropdownRow(
        label = stringResource(R.string.theme_mode_label),
        options = AppThemeMode.entries,
        selected = config.themeMode,
        optionLabel = { it.localizedLabel() },
        onSelect = onSelectThemeMode
    )

    HorizontalDivider(color = aeroDividerColor())

    ThemeColorPickerSection(
        selectedPreset = config.colorPreset,
        customAccentHue = config.customAccentHue,
        onSelectPreset = onSelectColorPreset,
        onSetCustomAccentHue = onSetCustomAccentHue
    )

    if (config.designStyle == AppDesignStyle.LIQUID_GLASS) {
        HorizontalDivider(color = aeroDividerColor())

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.glass_frost_label,
                        (config.frostIntensity * 100f).roundToInt()
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                HelpInfoButton(
                    title = stringResource(R.string.section_appearance),
                    body = stringResource(R.string.glass_frost_help)
                )
            }
            AeroGlassSlider(
                value = config.frostIntensity,
                onValueChange = { next ->
                    val rounded = AppBackgroundPreferences.clampFrostIntensity(next)
                    if (rounded != config.frostIntensity) {
                        onSetFrostIntensity(rounded)
                    }
                },
                valueRange = AppBackgroundPreferences.MIN_FROST_INTENSITY..AppBackgroundPreferences.MAX_FROST_INTENSITY,
                visibilityThreshold = 0.01f
            )
        }
    }

    HorizontalDivider(color = aeroDividerColor())

    val hasCustom = config.customImageEnabled && !config.customImagePath.isNullOrBlank()
    SettingActionRow(
        label = stringResource(R.string.custom_background_label),
        subtitle = stringResource(
            if (hasCustom) R.string.custom_background_active else R.string.custom_background_none
        ),
        actionLabel = stringResource(R.string.custom_background_pick),
        onAction = onPickImage,
        secondaryActionLabel = if (hasCustom) stringResource(R.string.custom_background_clear) else null,
        onSecondaryAction = if (hasCustom) onClearCustomImage else null
    )

    if (hasCustom) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = stringResource(
                        R.string.wallpaper_dim_label,
                        (config.dimAlpha * 100f).roundToInt()
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                HelpInfoButton(
                    title = stringResource(R.string.custom_background_label),
                    body = stringResource(R.string.wallpaper_dim_help)
                )
            }
            AeroGlassSlider(
                value = config.dimAlpha,
                onValueChange = { next ->
                    val rounded = AppBackgroundPreferences.clampDimAlpha(next)
                    if (rounded != config.dimAlpha) {
                        onSetDimAlpha(rounded)
                    }
                },
                valueRange = AppBackgroundPreferences.MIN_DIM_ALPHA..AppBackgroundPreferences.MAX_DIM_ALPHA,
                visibilityThreshold = 0.01f
            )
        }
    }
}

@Composable
private fun ThemeColorPickerSection(
    selectedPreset: AppThemeColorPreset,
    customAccentHue: Float,
    onSelectPreset: (AppThemeColorPreset) -> Unit,
    onSetCustomAccentHue: (Float) -> Unit
) {
    val isDark = LocalGlassEnvironment.current.isDarkTheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = stringResource(R.string.theme_color_label),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = selectedPreset.localizedLabel(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppThemeColorPreset.entries.forEach { preset ->
                val selected = preset == selectedPreset
                val accent = themePresetAccentColor(preset, customAccentHue, isDark)
                val swatches = remember(preset, customAccentHue) {
                    themePresetSwatches(preset, customAccentHue)
                }
                val shape = RoundedCornerShape(16.dp)
                val bg = when {
                    selected -> accent.copy(alpha = if (isDark) 0.16f else 0.11f)
                    isDark -> Color.White.copy(alpha = 0.06f)
                    else -> Color.Black.copy(alpha = 0.04f)
                }
                val border = when {
                    selected -> accent
                    isDark -> Color.White.copy(alpha = 0.14f)
                    else -> Color.Black.copy(alpha = 0.10f)
                }
                Box(
                    modifier = Modifier
                        .width(78.dp)
                        .height(72.dp)
                        .clip(shape)
                        .background(bg, shape)
                        .border(if (selected) 1.6.dp else 0.75.dp, border, shape)
                        .clickable(
                            role = Role.RadioButton,
                            onClick = { onSelectPreset(preset) }
                        )
                        .padding(horizontal = 6.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Canvas(modifier = Modifier.size(width = 44.dp, height = 16.dp)) {
                            val r = size.height / 2f
                            val step = ((size.width - r * 2f) / 3f).coerceAtLeast(1f)
                            val cy = size.height / 2f
                            for (i in 3 downTo 0) {
                                drawCircle(
                                    color = swatches[i],
                                    radius = r,
                                    center = Offset(r + i * step, cy)
                                )
                            }
                        }
                        Text(
                            text = preset.localizedLabel(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = selectedPreset == AppThemeColorPreset.CUSTOM,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(
                        R.string.theme_color_custom_hue,
                        customAccentHue.roundToInt()
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                CustomHueSpectrumBar(
                    hue = customAccentHue,
                    onHueChange = onSetCustomAccentHue
                )
            }
        }
    }
}

@Composable
private fun CustomHueSpectrumBar(
    hue: Float,
    onHueChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val currentOnHueChange by rememberUpdatedState(onHueChange)
    val spectrumColors = remember {
        listOf(
            Color.hsl(0f, 0.72f, 0.56f),
            Color.hsl(60f, 0.72f, 0.56f),
            Color.hsl(120f, 0.72f, 0.52f),
            Color.hsl(180f, 0.72f, 0.50f),
            Color.hsl(240f, 0.72f, 0.60f),
            Color.hsl(300f, 0.72f, 0.58f),
            Color.hsl(360f, 0.72f, 0.56f)
        )
    }
    val thumbColor = remember(hue) {
        val normalized = ((hue % 360f) + 360f) % 360f
        Color.hsl(normalized, 0.72f, 0.56f)
    }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val fraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    currentOnHueChange(fraction * 360f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val fraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnHueChange(fraction * 360f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val fraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        currentOnHueChange(fraction * 360f)
                    }
                )
            }
    ) {
        val barHeightPx = 12.dp.toPx()
        val thumbRadiusPx = 10.dp.toPx()
        val barTopPx = (size.height - barHeightPx) / 2f
        val barRadiusPx = barHeightPx / 2f

        drawRoundRect(
            brush = Brush.horizontalGradient(spectrumColors),
            topLeft = Offset(0f, barTopPx),
            size = androidx.compose.ui.geometry.Size(size.width, barHeightPx),
            cornerRadius = CornerRadius(barRadiusPx, barRadiusPx)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.28f),
            topLeft = Offset(0f, barTopPx),
            size = androidx.compose.ui.geometry.Size(size.width, barHeightPx),
            cornerRadius = CornerRadius(barRadiusPx, barRadiusPx),
            style = Stroke(width = 0.7.dp.toPx())
        )

        val usableWidth = (size.width - thumbRadiusPx * 2f).coerceAtLeast(1f)
        val fraction = (hue.coerceIn(0f, 360f) / 360f).coerceIn(0f, 1f)
        val center = Offset(thumbRadiusPx + usableWidth * fraction, size.height / 2f)

        drawCircle(
            color = Color.Black.copy(alpha = 0.24f),
            radius = thumbRadiusPx + 0.8.dp.toPx(),
            center = center
        )
        drawCircle(
            color = thumbColor,
            radius = thumbRadiusPx,
            center = center
        )
        drawCircle(
            color = Color.White,
            radius = thumbRadiusPx - 1.dp.toPx(),
            center = center,
            style = Stroke(width = 2.dp.toPx())
        )
    }
}
