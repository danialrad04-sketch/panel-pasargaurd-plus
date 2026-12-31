package com.pasarguard.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.BrandConfig
import com.pasarguard.vpn.ui.theme.MotionSpec
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.Spacing
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

/**
 * Donino Plus canvas: a night (or ivory) backdrop with a cobalt glow in the top corner,
 * a warm orange bloom on the opposite side and a faint dotted grid. Cross-fades when the
 * theme or palette changes instead of snapping.
 */
@Composable
fun DeepSpaceBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val colors = PasarGuardTheme.colors
    val reduced = rememberReduceMotion()
    val canvas by animateColorAsState(
        targetValue = scheme.background,
        animationSpec = tween(if (reduced) 0 else 460, easing = MotionSpec.softEasing),
        label = "canvas crossfade"
    )
    val glowPrimary by animateColorAsState(
        targetValue = colors.heroEnd,
        animationSpec = tween(if (reduced) 0 else 460, easing = MotionSpec.softEasing),
        label = "glow primary"
    )
    val glowWarm by animateColorAsState(
        targetValue = scheme.secondary,
        animationSpec = tween(if (reduced) 0 else 460, easing = MotionSpec.softEasing),
        label = "glow warm"
    )
    Box(modifier.fillMaxSize().background(canvas)) {
        Box(
            Modifier.matchParentSize().drawWithCache {
                val w = size.width
                val h = size.height
                val dark = colors.isDark
                val cool = Brush.radialGradient(
                    listOf(glowPrimary.copy(alpha = if (dark) .24f else .13f), Color.Transparent),
                    center = Offset(w * .88f, -h * .02f),
                    radius = w * .95f
                )
                val warm = Brush.radialGradient(
                    listOf(glowWarm.copy(alpha = if (dark) .14f else .11f), Color.Transparent),
                    center = Offset(w * .04f, h * .26f),
                    radius = w * .9f
                )
                val floor = Brush.verticalGradient(
                    0f to Color.Transparent,
                    .72f to Color.Transparent,
                    1f to glowPrimary.copy(alpha = if (dark) .07f else .04f)
                )
                onDrawBehind {
                    drawRect(cool)
                    drawRect(warm)
                    drawRect(floor)
                }
            }
        )
        Box(
            Modifier.matchParentSize().dottedCanvas(
                color = if (colors.isDark) Color.White else Color(0xFF0B1220),
                step = 24.dp,
                radius = 1.dp,
                maxAlpha = if (colors.isDark) .11f else .08f
            )
        )
        content()
    }
}

@Composable
private fun glassEdge() = BorderStroke(
    1.dp, Brush.linearGradient(
        listOf(
            PasarGuardTheme.colors.glassBorderTop,
            PasarGuardTheme.colors.glassBorderBottom,
            PasarGuardTheme.colors.glassBorderTop.copy(alpha = .55f)
        )
    )
)

/**
 * Bento surface: paper-white in light mode, deep navy in dark mode, one hairline border and
 * a barely-there cobalt→orange sheen. Used by every section card in the app.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    contentPadding: PaddingValues = PaddingValues(Spacing.md),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val colors = PasarGuardTheme.colors
    val shape = RoundedCornerShape(cornerRadius.coerceIn(12.dp, 32.dp))
    val panel: @Composable () -> Unit = {
        Column(
            Modifier
                .background(
                    Brush.linearGradient(
                        listOf(
                            scheme.primary.copy(if (colors.isDark) .075f else .035f),
                            Color.Transparent,
                            scheme.secondary.copy(if (colors.isDark) .05f else .028f)
                        )
                    )
                )
                .padding(contentPadding),
            content = content
        )
    }
    if (onClick == null) {
        Surface(
            modifier = modifier,
            shape = shape,
            color = colors.glassSurface,
            contentColor = scheme.onSurface,
            border = glassEdge(),
            content = panel
        )
    } else {
        Surface(
            onClick = onClick,
            modifier = modifier.heightIn(min = 48.dp),
            shape = shape,
            color = colors.glassSurface,
            contentColor = scheme.onSurface,
            border = glassEdge(),
            content = panel
        )
    }
}

/**
 * Primary action: cobalt gradient with white ink, soft cobalt shadow and a tactile press
 * scale (spring from rest). Disabled state falls back to a muted surface.
 */
@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isLoading: Boolean = false,
    leadingIcon: ImageVector? = null
) {
    val scheme = MaterialTheme.colorScheme
    val colors = PasarGuardTheme.colors
    val shape = RoundedCornerShape(18.dp)
    val active = enabled || isLoading
    val ink = if (active) Color.White else scheme.onSurfaceVariant
    val gradient = if (active) {
        Brush.linearGradient(
            listOf(BrandConfig.cobalt, lerp(BrandConfig.cobalt, colors.heroFillEnd, .55f), Color(0xFF5B76FF))
        )
    } else {
        Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.surfaceVariant))
    }
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val reduceMotion = rememberReduceMotion()
    val pressure = animateFloatAsState(
        targetValue = if (pressed && !reduceMotion) .97f else 1f,
        animationSpec = if (reduceMotion) tween(0) else MotionSpec.bouncySpring(),
        label = "button pressure"
    )
    Button(
        onClick = onClick,
        enabled = enabled && !isLoading,
        interactionSource = interactions,
        modifier = modifier
            .heightIn(min = 56.dp)
            .graphicsLayer {
                scaleX = pressure.value
                scaleY = pressure.value
            }
            .then(
                if (active) Modifier.shadow(
                    elevation = 14.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = BrandConfig.cobalt.copy(alpha = .45f),
                    spotColor = BrandConfig.cobalt.copy(alpha = .55f)
                ) else Modifier
            )
            .background(gradient, shape),
        shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent,
            contentColor = ink,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = ink
        ),
        border = BorderStroke(1.dp, if (active) Color.White.copy(.2f) else scheme.outlineVariant),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp)
    ) {
        if (isLoading) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = ink)
            Spacer(Modifier.width(Spacing.sm))
        } else if (leadingIcon != null) {
            Icon(leadingIcon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(Spacing.sm))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

// Includes system navigation, the actual measured labels at the user's font scale and a small gap.
val LocalDockClearance = staticCompositionLocalOf { 112.dp }

@Composable
internal fun DockLayout(content: @Composable (Modifier) -> Unit) {
    var heightPx by remember { mutableIntStateOf(0) }
    val clearance = with(LocalDensity.current) {
        if (heightPx > 0) heightPx.toDp() + 10.dp else LocalDockClearance.current
    }
    CompositionLocalProvider(LocalDockClearance provides clearance) {
        Box(Modifier.fillMaxSize()) {
            content(Modifier.align(Alignment.BottomCenter).onSizeChanged { heightPx = it.height })
        }
    }
}

data class DockDestination(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector
)

/**
 * Floating Donino dock: a rounded night-glass (or paper) capsule with a sliding active pill,
 * a cobalt→orange hairline at its top edge and a gentle lift on the selected icon.
 */
@Composable
fun FloatingPillBottomDock(
    destinations: List<DockDestination>,
    currentRoute: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val colors = PasarGuardTheme.colors
    val shape = RoundedCornerShape(30.dp)
    val reduced = rememberReduceMotion()
    val duration = if (reduced) 0 else MotionSpec.STANDARD_MS
    val selectedIndex = destinations.indexOfFirst { it.route == currentRoute }
    val target = selectedIndex.coerceAtLeast(0).toFloat()
    val indicator = animateFloatAsState(
        targetValue = target,
        animationSpec = if (reduced) tween(0) else MotionSpec.softSpring(),
        label = "dock indicator"
    )
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val gap = 4.dp
    Surface(
        modifier = modifier.widthIn(max = 530.dp).fillMaxWidth().navigationBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
        shape = shape,
        color = if (colors.isDark) colors.glassSurface.copy(alpha = .96f) else colors.glassSurface,
        contentColor = scheme.onSurface,
        shadowElevation = 14.dp,
        border = glassEdge()
    ) {
        Row(
            modifier = Modifier.selectableGroup().padding(6.dp).drawWithCache {
                val count = destinations.size.coerceAtLeast(1)
                val step = (size.width + gap.toPx()) / count
                val width = (step - gap.toPx()).coerceAtLeast(0f)
                val rtl = layoutDirection == LayoutDirection.Rtl
                val radius = CornerRadius(size.height / 2f)
                val fill = Brush.linearGradient(
                    listOf(scheme.primary.copy(alpha = if (colors.isDark) .24f else .12f), scheme.primary.copy(alpha = if (colors.isDark) .08f else .04f)),
                    Offset.Zero, Offset(width, size.height)
                )
                val accent = Brush.horizontalGradient(listOf(scheme.primary, scheme.secondary))
                onDrawBehind {
                    if (selectedIndex < 0 || width <= 0f) return@onDrawBehind
                    val x = indicator.value * step
                    val left = if (rtl) size.width - x - width else x
                    drawRoundRect(fill, Offset(left, 0f), Size(width, size.height), radius)
                    drawRoundRect(
                        brush = accent,
                        topLeft = Offset(left + width * .30f, 0f),
                        size = Size(width * .40f, 3.dp.toPx()),
                        cornerRadius = CornerRadius(1.5.dp.toPx())
                    )
                    drawCircle(
                        scheme.primary.copy(alpha = if (colors.isDark) .12f else .07f),
                        minOf(width * .34f, size.height * .42f),
                        Offset(left + width * .5f, size.height * .48f)
                    )
                }
            },
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { destination ->
                val selected = currentRoute == destination.route
                val tint by animateColorAsState(
                    targetValue = if (selected) scheme.primary else scheme.onSurfaceVariant,
                    animationSpec = tween(duration, easing = MotionSpec.softEasing),
                    label = "tab tint"
                )
                val lift = animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = if (reduced) tween(0) else MotionSpec.bouncySpring(),
                    label = "tab lift"
                )
                Column(
                    modifier = Modifier.weight(1f).heightIn(min = 56.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .selectable(selected = selected, role = Role.Tab, onClick = {
                            if (!selected && !reduced) haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onSelect(destination.route)
                        })
                        .padding(horizontal = 1.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        destination.icon,
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(23.dp).graphicsLayer {
                            translationY = -2.dp.toPx() * lift.value
                            scaleX = 1f + .08f * lift.value
                            scaleY = scaleX
                        }
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        stringResource(destination.labelRes),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = tint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}
