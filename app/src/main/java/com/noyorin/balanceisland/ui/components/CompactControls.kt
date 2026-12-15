package com.noyorin.balanceisland.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastCoerceIn
import androidx.compose.ui.util.fastRoundToInt
import androidx.compose.ui.util.lerp
import com.noyorin.balanceisland.display.AppDesignStyle
import com.styropyr0.prismal.PrismalBackdrop
import com.styropyr0.prismal.components.LocalPrismalParentGlassLayer
import com.styropyr0.prismal.components.PrismalSegmentedControl
import com.styropyr0.prismal.depth.PrismalDepthInset
import com.styropyr0.prismal.depth.PrismalDepthShadow
import com.styropyr0.prismal.drawPrismalGlass
import com.styropyr0.prismal.effects.applyPrismalGlassEffects
import com.styropyr0.prismal.effects.prismalBlur
import com.styropyr0.prismal.effects.prismalLens
import com.styropyr0.prismal.interactive.PrismalSpringMotion
import com.styropyr0.prismal.shapes.PrismalCapsule
import com.styropyr0.prismal.shapes.PrismalRoundedRectangle
import com.styropyr0.prismal.sources.prismalGlassLayer
import com.styropyr0.prismal.sources.rememberPrismalGlassLayer
import com.styropyr0.prismal.sources.rememberPrismalMergedSource
import com.styropyr0.prismal.sources.rememberPrismalWrappedSource
import com.styropyr0.prismal.specular.PrismalSpecular
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Single-line text field with label placed cleanly above a continuous rounded border,
 * avoiding Material outlined cutout gaps on frosted glass surfaces.
 */
@Composable
fun CompactTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    readOnly: Boolean = false,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default
) {
    val env = LocalGlassEnvironment.current
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val shape = RoundedCornerShape(12.dp)

    val containerFill = when {
        env.designStyle == AppDesignStyle.MATERIAL_3 ->
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.50f else 0.25f)
        env.isDarkTheme -> Color.White.copy(alpha = if (enabled) 0.07f else 0.03f)
        else -> Color.Black.copy(alpha = if (enabled) 0.04f else 0.02f)
    }
    val borderColor = when {
        focused -> MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
        env.designStyle == AppDesignStyle.MATERIAL_3 ->
            MaterialTheme.colorScheme.outline.copy(alpha = if (enabled) 0.48f else 0.24f)
        env.isDarkTheme -> Color.White.copy(alpha = if (enabled) 0.18f else 0.08f)
        else -> Color.Black.copy(alpha = if (enabled) 0.14f else 0.06f)
    }
    val labelColor = if (focused) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val textColor = if (enabled) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.42f)
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        if (label.isNotBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = labelColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 2.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 42.dp)
                .clip(shape)
                .background(containerFill, shape)
                .border(if (focused) 1.2.dp else 0.85.dp, borderColor, shape)
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (leadingIcon != null) {
                leadingIcon()
            }
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart
            ) {
                if (value.isEmpty() && !placeholder.isNullOrBlank()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    readOnly = readOnly,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = textColor),
                    keyboardOptions = keyboardOptions,
                    visualTransformation = visualTransformation,
                    interactionSource = interactionSource,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (trailingIcon != null) {
                trailingIcon()
            }
        }
    }
}

/** Dense FlowRow wrapper for multi-choice chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CompactChipGroup(
    modifier: Modifier = Modifier,
    content: @Composable FlowRowScope.() -> Unit
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content
    )
}

/** Translucent capsule filter chip adapted to Liquid Glass or Material 3. */
@Composable
fun CompactFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: (@Composable () -> Unit)? = null
) {
    val env = LocalGlassEnvironment.current
    val shape = RoundedCornerShape(10.dp)
    val bgColor = when {
        selected && env.isDarkTheme -> MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
        env.designStyle == AppDesignStyle.MATERIAL_3 -> MaterialTheme.colorScheme.surfaceVariant
        env.isDarkTheme -> Color.White.copy(alpha = 0.08f)
        else -> Color.Black.copy(alpha = 0.05f)
    }
    val borderColor = when {
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.70f)
        env.designStyle == AppDesignStyle.MATERIAL_3 -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        env.isDarkTheme -> Color.White.copy(alpha = 0.16f)
        else -> Color.Black.copy(alpha = 0.10f)
    }
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        selected -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .background(bgColor, shape)
            .border(0.8.dp, borderColor, shape)
            .clickable(enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .alpha(if (enabled) 1f else 0.55f)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (leadingIcon != null) {
            leadingIcon()
        }
        Text(
            text = label,
            color = contentColor,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Primary action button rendering either lightweight Aero glass pill or Material 3 Button. */
@Composable
fun CompactButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = MaterialTheme.colorScheme.primary,
    @Suppress("UNUSED_PARAMETER") backdrop: PrismalBackdrop? = null,
    content: @Composable RowScope.() -> Unit
) {
    val env = LocalGlassEnvironment.current
    if (env.designStyle == AppDesignStyle.MATERIAL_3) {
        Button(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
            modifier = modifier.defaultMinSize(minHeight = 40.dp),
            content = content
        )
        return
    }
    val shape = RoundedCornerShape(12.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        label = "compact_button_scale"
    )
    val fillBrush = remember(tint, env.isDarkTheme) {
        Brush.verticalGradient(
            colors = listOf(
                tint.copy(alpha = if (env.isDarkTheme) 0.42f else 0.30f),
                tint.copy(alpha = if (env.isDarkTheme) 0.24f else 0.16f)
            )
        )
    }
    val borderColor = if (env.isDarkTheme) {
        Color.White.copy(alpha = 0.22f)
    } else {
        Color.Black.copy(alpha = 0.12f)
    }
    val contentColor = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 40.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(fillBrush, shape)
            .border(0.8.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

/** Secondary action button rendering either lightweight subtle Aero glass pill or Material 3 OutlinedButton. */
@Composable
fun CompactOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = Color.Unspecified,
    @Suppress("UNUSED_PARAMETER") backdrop: PrismalBackdrop? = null,
    content: @Composable RowScope.() -> Unit
) {
    val env = LocalGlassEnvironment.current
    if (env.designStyle == AppDesignStyle.MATERIAL_3) {
        OutlinedButton(
            onClick = onClick,
            enabled = enabled,
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = modifier.defaultMinSize(minHeight = 36.dp),
            content = content
        )
        return
    }
    val shape = RoundedCornerShape(12.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        label = "compact_outlined_scale"
    )
    val fillBrush = remember(tint, env.isDarkTheme) {
        val top = if (tint.isSpecified) {
            tint.copy(alpha = 0.20f)
        } else if (env.isDarkTheme) {
            Color.White.copy(alpha = 0.11f)
        } else {
            Color.Black.copy(alpha = 0.05f)
        }
        val bottom = if (tint.isSpecified) {
            tint.copy(alpha = 0.11f)
        } else if (env.isDarkTheme) {
            Color.White.copy(alpha = 0.06f)
        } else {
            Color.Black.copy(alpha = 0.03f)
        }
        Brush.verticalGradient(colors = listOf(top, bottom))
    }
    val borderColor = if (env.isDarkTheme) {
        Color.White.copy(alpha = 0.20f)
    } else {
        Color.Black.copy(alpha = 0.10f)
    }
    val contentColor = MaterialTheme.colorScheme.onSurface
    Row(
        modifier = modifier
            .defaultMinSize(minHeight = 36.dp)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(fillBrush, shape)
            .border(0.8.dp, borderColor, shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}

/** Toggle switch adapting between Prismal liquid glass (Neutral theme tint + live state sync) and M3 Switch. */
@Composable
fun AeroGlassSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val env = LocalGlassEnvironment.current
    if (env.designStyle == AppDesignStyle.MATERIAL_3) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = modifier
        )
        return
    }

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val animationScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val accentColor = MaterialTheme.colorScheme.primary
    val trackColor = if (env.isDarkTheme) {
        Color(0xFF787880).copy(alpha = 0.34f)
    } else {
        Color(0xFF787878).copy(alpha = 0.22f)
    }
    val thumbRestColor = Color(0xFFF3F4F6)
    val dragWidth = with(density) { 22.dp.toPx() }

    val currentChecked by rememberUpdatedState(checked)
    val currentEnabled by rememberUpdatedState(enabled)
    val currentOnChange by rememberUpdatedState(onCheckedChange)

    var didDrag by remember { mutableStateOf(false) }
    var fraction by remember { mutableFloatStateOf(if (checked) 1f else 0f) }

    val dampedDragAnimation = remember(animationScope) {
        PrismalSpringMotion(
            animationScope = animationScope,
            initialValue = fraction,
            valueRange = 0f..1f,
            visibilityThreshold = 0.001f,
            initialScale = 1f,
            pressedScale = 1.38f,
            onDragStarted = {},
            onDragStopped = {
                if (!currentEnabled) {
                    fraction = if (currentChecked) 1f else 0f
                    didDrag = false
                    return@PrismalSpringMotion
                }
                if (didDrag) {
                    fraction = if (targetValue >= 0.5f) 1f else 0f
                    val next = fraction == 1f
                    if (next != currentChecked) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    currentOnChange(next)
                    didDrag = false
                } else {
                    val next = !currentChecked
                    fraction = if (next) 1f else 0f
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnChange(next)
                }
            },
            onDrag = { _, dragAmount ->
                if (!currentEnabled) return@PrismalSpringMotion
                if (!didDrag) {
                    didDrag = dragAmount.x != 0f
                }
                val delta = dragAmount.x / dragWidth
                fraction = if (isLtr) {
                    (fraction + delta).fastCoerceIn(0f, 1f)
                } else {
                    (fraction - delta).fastCoerceIn(0f, 1f)
                }
            }
        )
    }

    LaunchedEffect(dampedDragAnimation) {
        snapshotFlow { fraction }
            .collectLatest { current ->
                dampedDragAnimation.updateValue(current)
            }
    }
    LaunchedEffect(dampedDragAnimation) {
        snapshotFlow { currentChecked }
            .collectLatest { isSelected ->
                val target = if (isSelected) 1f else 0f
                if (target != fraction) {
                    fraction = target
                    dampedDragAnimation.animateToValue(target)
                }
            }
    }

    val trackBackdrop = rememberPrismalGlassLayer()
    val parentGlassLayer = LocalPrismalParentGlassLayer.current
    val underlayBackdrop = parentGlassLayer ?: env.wallpaperBackdrop
    val isGlassActive by remember(dampedDragAnimation) {
        derivedStateOf { dampedDragAnimation.pressProgress > 0.002f }
    }

    Box(
        modifier = modifier
            .alpha(if (enabled) 1f else 0.45f)
            .pointerInput(enabled) {
                if (enabled) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .then(if (isGlassActive) Modifier.prismalGlassLayer(trackBackdrop) else Modifier)
                .clip(PrismalCapsule())
                .drawBehind {
                    val trackFraction = dampedDragAnimation.value
                    drawRect(lerp(trackColor, accentColor, trackFraction))
                }
                .size(56.dp, 28.dp)
        )

        Box(
            Modifier
                .graphicsLayer {
                    val trackFraction = dampedDragAnimation.value
                    val padding = 2.dp.toPx()
                    translationX = if (isLtr) {
                        lerp(padding, padding + dragWidth, trackFraction)
                    } else {
                        lerp(-padding, -(padding + dragWidth), trackFraction)
                    }
                }
                .semantics { role = Role.Switch }
                .then(dampedDragAnimation.modifier)
                .size(30.dp, 24.dp)
        ) {
            if (isGlassActive) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawPrismalGlass(
                            backdrop = rememberPrismalMergedSource(
                                underlayBackdrop,
                                rememberPrismalWrappedSource(trackBackdrop) { drawGlass ->
                                    val progress = dampedDragAnimation.pressProgress
                                    val sx = lerp(2f / 3f, 0.75f, progress)
                                    val sy = lerp(0f, 0.75f, progress)
                                    scale(sx, sy) {
                                        drawGlass()
                                    }
                                }
                            ),
                            shape = { PrismalCapsule() },
                            effects = {
                                val progress = dampedDragAnimation.pressProgress
                                applyPrismalGlassEffects(
                                    density = density,
                                    adaptiveLuminance = false,
                                    luminance = env.luminance(),
                                    blurRadiusPx = with(density) { 8.dp.toPx() } * (1f - progress),
                                    refractionHeightPx = with(density) { 5.dp.toPx() } * progress,
                                    refractionAmountPx = with(density) { 10.dp.toPx() } * progress,
                                    chromaticAberration = 0.6f
                                )
                            },
                            specular = {
                                val progress = dampedDragAnimation.pressProgress
                                PrismalSpecular.Ambient.copy(
                                    width = PrismalSpecular.Ambient.width / 1.5f,
                                    blurRadius = PrismalSpecular.Ambient.blurRadius / 1.5f,
                                    alpha = progress
                                )
                            },
                            depthShadow = {
                                PrismalDepthShadow(
                                    radius = 4.dp,
                                    color = Color.Black.copy(alpha = 0.08f)
                                )
                            },
                            depthInset = {
                                val progress = dampedDragAnimation.pressProgress
                                PrismalDepthInset(
                                    radius = 4.dp * progress,
                                    alpha = progress
                                )
                            },
                            layerBlock = {
                                scaleX = dampedDragAnimation.scaleX
                                scaleY = dampedDragAnimation.scaleY
                                val velocity = dampedDragAnimation.velocity / 50f
                                scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                                scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                            },
                            onDrawSurface = {
                                val progress = dampedDragAnimation.pressProgress
                                drawRect(thumbRestColor.copy(alpha = 1f - progress))
                            }
                        )
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = dampedDragAnimation.scaleX
                            scaleY = dampedDragAnimation.scaleY
                        }
                        .background(thumbRestColor, PrismalCapsule())
                        .border(0.5.dp, Color.Black.copy(alpha = 0.08f), PrismalCapsule())
                )
            }
        }
    }
}

/** Slider adapting between Prismal liquid glass (Neutral theme tint + live state sync) and M3 Slider. */
@Composable
fun AeroGlassSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    visibilityThreshold: Float = 0.01f
) {
    val env = LocalGlassEnvironment.current
    if (env.designStyle == AppDesignStyle.MATERIAL_3) {
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = modifier.fillMaxWidth()
        )
        return
    }

    val density = LocalDensity.current
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val animationScope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val accentColor = MaterialTheme.colorScheme.primary
    val trackColor = if (env.isDarkTheme) {
        Color(0xFF787880).copy(alpha = 0.34f)
    } else {
        Color(0xFF787878).copy(alpha = 0.22f)
    }
    val thumbRestColor = Color(0xFFF3F4F6)

    val trackBackdrop = rememberPrismalGlassLayer()
    val parentGlassLayer = LocalPrismalParentGlassLayer.current
    val underlayBackdrop = parentGlassLayer ?: env.wallpaperBackdrop

    val currentValue by rememberUpdatedState(value)
    val currentOnChange by rememberUpdatedState(onValueChange)

    var trackWidthPx by remember { mutableIntStateOf(0) }
    var didDrag by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var thumbDragging by remember { mutableStateOf(false) }
    var lastReportedValue by remember { mutableFloatStateOf(currentValue) }
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-4f)
    fun stepOf(v: Float): Int = (((v - valueRange.start) / span) * 20f).roundToInt()
    var lastHapticStep by remember { mutableIntStateOf(stepOf(currentValue)) }
    fun emit(next: Float) {
        val step = stepOf(next)
        if (step != lastHapticStep) {
            lastHapticStep = step
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        currentOnChange(next)
    }

    val trackWidthState = remember { mutableIntStateOf(0) }
    trackWidthState.intValue = trackWidthPx

    val dampedDragAnimation = remember(
        animationScope,
        valueRange.start,
        valueRange.endInclusive
    ) {
        PrismalSpringMotion(
            animationScope = animationScope,
            initialValue = currentValue.coerceIn(valueRange.start, valueRange.endInclusive),
            valueRange = valueRange,
            visibilityThreshold = visibilityThreshold,
            initialScale = 1f,
            pressedScale = 1.38f,
            onDragStarted = {
                thumbDragging = true
                isDragging = true
                didDrag = false
            },
            onDragStopped = {
                thumbDragging = false
                isDragging = false
                if (didDrag) {
                    lastReportedValue = targetValue
                    emit(targetValue)
                }
            },
            onDrag = { _, dragAmount ->
                val width = trackWidthState.intValue
                if (width == 0) return@PrismalSpringMotion
                if (!didDrag) {
                    didDrag = dragAmount.x != 0f
                }
                val delta = (valueRange.endInclusive - valueRange.start) * (dragAmount.x / width.toFloat())
                val nextValue = (
                    if (isLtr) targetValue + delta
                    else targetValue - delta
                ).fastCoerceIn(valueRange.start, valueRange.endInclusive)
                updateValue(nextValue)
                if (abs(nextValue - lastReportedValue) >= visibilityThreshold) {
                    lastReportedValue = nextValue
                    emit(nextValue)
                }
            }
        )
    }

    val isGlassActive by remember(dampedDragAnimation) {
        derivedStateOf { dampedDragAnimation.pressProgress > 0.002f }
    }

    LaunchedEffect(dampedDragAnimation) {
        snapshotFlow { currentValue.coerceIn(valueRange.start, valueRange.endInclusive) }
            .collectLatest { current ->
                lastReportedValue = current
                lastHapticStep = stepOf(current)
                if (!isDragging && dampedDragAnimation.targetValue != current) {
                    dampedDragAnimation.updateValue(current)
                }
            }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerInput(dampedDragAnimation, valueRange.start, valueRange.endInclusive, isLtr) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        if (!thumbDragging) {
                            isDragging = true
                            val width = size.width.coerceAtLeast(1)
                            val delta = (valueRange.endInclusive - valueRange.start) * (offset.x / width.toFloat())
                            val targetValue = (
                                if (isLtr) valueRange.start + delta
                                else valueRange.endInclusive - delta
                            ).fastCoerceIn(valueRange.start, valueRange.endInclusive)
                            dampedDragAnimation.snapToValue(targetValue)
                            lastReportedValue = targetValue
                            emit(targetValue)
                        }
                    },
                    onDragEnd = {
                        if (!thumbDragging) {
                            isDragging = false
                        }
                    },
                    onDragCancel = {
                        if (!thumbDragging) {
                            isDragging = false
                        }
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        if (!thumbDragging) {
                            val width = size.width.coerceAtLeast(1)
                            val delta = (valueRange.endInclusive - valueRange.start) * (dragAmount / width.toFloat())
                            val nextValue = (
                                if (isLtr) dampedDragAnimation.targetValue + delta
                                else dampedDragAnimation.targetValue - delta
                            ).fastCoerceIn(valueRange.start, valueRange.endInclusive)
                            dampedDragAnimation.updateValue(nextValue)
                            if (abs(nextValue - lastReportedValue) >= visibilityThreshold) {
                                lastReportedValue = nextValue
                                emit(nextValue)
                            }
                        }
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        val trackWidth = constraints.maxWidth
        trackWidthPx = trackWidth
        trackWidthState.intValue = trackWidth

        Box(Modifier.then(if (isGlassActive) Modifier.prismalGlassLayer(trackBackdrop) else Modifier)) {
            Box(
                Modifier
                    .clip(PrismalCapsule())
                    .background(trackColor)
                    .pointerInput(dampedDragAnimation, trackWidth, valueRange, isLtr) {
                        detectTapGestures { position ->
                            val delta = (valueRange.endInclusive - valueRange.start) * (position.x / trackWidth)
                            val targetValue = (
                                if (isLtr) valueRange.start + delta
                                else valueRange.endInclusive - delta
                            ).coerceIn(valueRange.start, valueRange.endInclusive)
                            dampedDragAnimation.animateToValue(targetValue)
                            emit(targetValue)
                        }
                    }
                    .height(6.dp)
                    .fillMaxWidth()
            )

            Box(
                Modifier
                    .clip(PrismalCapsule())
                    .background(accentColor)
                    .height(6.dp)
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints)
                        val fillWidth = (constraints.maxWidth * dampedDragAnimation.progress)
                            .fastRoundToInt()
                            .coerceIn(0, constraints.maxWidth)
                        layout(fillWidth, placeable.height) {
                            placeable.place(0, 0)
                        }
                    }
            )
        }

        Box(
            Modifier
                .graphicsLayer {
                    translationX = (-size.width / 2f + trackWidth * dampedDragAnimation.progress)
                        .fastCoerceIn(-size.width / 4f, trackWidth - size.width * 3f / 4f) *
                        if (isLtr) 1f else -1f
                }
                .then(dampedDragAnimation.modifier)
                .size(36.dp, 22.dp)
        ) {
            if (isGlassActive) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawPrismalGlass(
                            backdrop = rememberPrismalMergedSource(
                                underlayBackdrop,
                                rememberPrismalWrappedSource(trackBackdrop) { drawGlass ->
                                    val progress = dampedDragAnimation.pressProgress
                                    val sx = lerp(2f / 3f, 1f, progress)
                                    val sy = lerp(0f, 1f, progress)
                                    scale(sx, sy) {
                                        drawGlass()
                                    }
                                }
                            ),
                            shape = { PrismalCapsule() },
                            effects = {
                                val progress = dampedDragAnimation.pressProgress
                                applyPrismalGlassEffects(
                                    density = density,
                                    adaptiveLuminance = false,
                                    luminance = env.luminance(),
                                    blurRadiusPx = with(density) { 8.dp.toPx() } * (1f - progress),
                                    refractionHeightPx = with(density) { 10.dp.toPx() } * progress,
                                    refractionAmountPx = with(density) { 14.dp.toPx() } * progress,
                                    chromaticAberration = 0.6f
                                )
                            },
                            specular = {
                                val progress = dampedDragAnimation.pressProgress
                                PrismalSpecular.Ambient.copy(
                                    width = PrismalSpecular.Ambient.width / 1.5f,
                                    blurRadius = PrismalSpecular.Ambient.blurRadius / 1.5f,
                                    alpha = progress
                                )
                            },
                            depthShadow = {
                                PrismalDepthShadow(
                                    radius = 4.dp,
                                    color = Color.Black.copy(alpha = 0.08f)
                                )
                            },
                            depthInset = {
                                val progress = dampedDragAnimation.pressProgress
                                PrismalDepthInset(
                                    radius = 4.dp * progress,
                                    alpha = progress
                                )
                            },
                            layerBlock = {
                                scaleX = dampedDragAnimation.scaleX
                                scaleY = dampedDragAnimation.scaleY
                                val velocity = dampedDragAnimation.velocity / 10f
                                scaleX /= 1f - (velocity * 0.75f).fastCoerceIn(-0.2f, 0.2f)
                                scaleY *= 1f - (velocity * 0.25f).fastCoerceIn(-0.2f, 0.2f)
                            },
                            onDrawSurface = {
                                val progress = dampedDragAnimation.pressProgress
                                drawRect(thumbRestColor.copy(alpha = 1f - progress))
                            }
                        )
                )
            } else {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = dampedDragAnimation.scaleX
                            scaleY = dampedDragAnimation.scaleY
                        }
                        .background(thumbRestColor, PrismalCapsule())
                        .border(0.5.dp, Color.Black.copy(alpha = 0.08f), PrismalCapsule())
                )
            }
        }
    }
}

/** Segmented control adapting between Prismal liquid glass and Material 3 SegmentedButton. */
@Composable
fun AeroGlassSegmentedControl(
    labels: List<String>,
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val env = LocalGlassEnvironment.current
    if (env.designStyle == AppDesignStyle.MATERIAL_3) {
        SingleChoiceSegmentedButtonRow(modifier = modifier.fillMaxWidth()) {
            labels.forEachIndexed { index, label ->
                SegmentedButton(
                    selected = index == selectedIndex,
                    onClick = { onSelected(index) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = labels.size)
                ) {
                    Text(
                        text = label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        return
    }
    val trackColor = if (env.isDarkTheme) {
        Color.White.copy(alpha = 0.10f)
    } else {
        Color.Black.copy(alpha = 0.07f)
    }
    val thumbColor = if (env.isDarkTheme) {
        Color.White.copy(alpha = 0.22f)
    } else {
        Color.White.copy(alpha = 0.82f)
    }
    PrismalSegmentedControl(
        labels = labels,
        selectedIndex = selectedIndex,
        onSelected = onSelected,
        backdrop = env.wallpaperBackdrop,
        modifier = modifier.fillMaxWidth(),
        textStyle = TextStyle(
            fontSize = MaterialTheme.typography.labelMedium.fontSize,
            fontWeight = FontWeight.Medium
        ),
        textColor = MaterialTheme.colorScheme.onSurface,
        trackColor = trackColor,
        thumbColor = thumbColor,
        height = 40.dp,
        chromaticAberration = 0.25f,
        luminance = env.luminance
    )
}
