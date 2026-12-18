package com.pasarguard.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.ui.theme.MotionSpec
import com.pasarguard.vpn.ui.theme.PasarGuardTheme
import com.pasarguard.vpn.ui.theme.Spacing
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

@Composable
fun DeepSpaceBackground(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val dark = PasarGuardTheme.colors.isDark
    val violetTint = PasarGuardTheme.colors.accentViolet
    // Static light fields avoid a live blur pass for every layer of a scrolling list.
    Box(modifier.fillMaxSize().background(scheme.background).drawWithCache {
        val w = size.width
        val h = size.height
        val extent = minOf(w, 640.dp.toPx())
        fun pool(tint: Color, x: Float, y: Float, radius: Float, opacity: Float) = Brush.radialGradient(
            listOf(tint.copy(opacity), tint.copy(0f)), Offset(x, y), radius.coerceAtLeast(1f)
        )
        val north = pool(scheme.primary, w * .87f, h * .03f, extent, if (dark) .26f else .17f)
        val violet = pool(violetTint, w * .38f, -h * .06f, extent * .67f, if (dark) .21f else .11f)
        val west = pool(scheme.secondary, -w * .08f, h * .32f, extent * .87f, if (dark) .16f else .13f)
        val south = pool(scheme.primary, w * .78f, h * .95f, extent * .9f, .10f)
        val ribbons = List(12) { i ->
            val start = h * .18f + i * extent * .007f
            Path().apply {
                moveTo(-w * .08f, start)
                cubicTo(w * .47f, start + extent * .46f, w * .68f, -extent * .2f, w * 1.1f, start - extent * .08f)
            }
        }
        val stroke = Stroke(width = .8.dp.toPx())
        onDrawBehind {
            drawRect(north)
            drawRect(violet)
            drawRect(west)
            drawRect(south)
            ribbons.forEachIndexed { index, path ->
                drawPath(path, scheme.primary.copy(.055f - index * .004f), style = stroke)
            }
        }
    }, content = content)
}

@Composable
private fun glassEdge(): BorderStroke {
    val c = PasarGuardTheme.colors
    return BorderStroke(1.dp, Brush.linearGradient(
        0f to c.glassBorderTop,
        .16f to c.heroStart.copy(.31f),
        .42f to c.glassBorderBottom,
        .72f to c.glassBorderBottom,
        .90f to c.heroEnd.copy(.31f),
        1f to c.glassBorderTop
    ))
}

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
    val shape = RoundedCornerShape(cornerRadius)
    // A diagonal refraction band and a narrow top glint share the clipped surface.
    val wash = Brush.linearGradient(
        0f to Color.White.copy(if (colors.isDark) .11f else .80f),
        .27f to scheme.primary.copy(.05f),
        .29f to scheme.primary.copy(.018f),
        .69f to scheme.secondary.copy(.014f),
        1f to scheme.secondary.copy(.085f)
    )
    val glint = Brush.horizontalGradient(
        0f to Color.Transparent, .22f to Color.White.copy(.65f),
        .48f to Color.Transparent, 1f to Color.Transparent
    )
    val panel: @Composable () -> Unit = {
        Column(
            Modifier.background(wash).drawWithCache {
                val line = Size(size.width, 1.dp.toPx())
                onDrawBehind { drawRect(glint, size = line) }
            }.padding(contentPadding), content = content
        )
    }
    if (onClick == null) {
        Surface(modifier = modifier, shape = shape, color = colors.glassSurface,
            contentColor = scheme.onSurface, border = glassEdge(), content = panel)
    } else {
        Surface(onClick = onClick, modifier = modifier.heightIn(min = 48.dp),
            shape = shape, color = colors.glassSurface, contentColor = scheme.onSurface,
            border = glassEdge(), content = panel)
    }
}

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
    val shape = RoundedCornerShape(18.dp)
    val ink = if (enabled || isLoading) scheme.onPrimary else scheme.onSurfaceVariant
    val tint = if (enabled || isLoading) Brush.linearGradient(
        listOf(scheme.primary, lerp(scheme.primary, scheme.secondary, .73f))
    ) else Brush.linearGradient(listOf(scheme.surfaceVariant, scheme.surfaceVariant))
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val reduceMotion = rememberReduceMotion()
    val pressure = animateFloatAsState(
        if (pressed && !reduceMotion) .972f else 1f,
        if (reduceMotion) tween(0) else MotionSpec.snappySpring(), label = "button pressure"
    )
    Button(onClick = onClick, enabled = enabled && !isLoading, interactionSource = interactions,
        modifier = modifier.heightIn(min = 54.dp).graphicsLayer {
            scaleX = pressure.value
            scaleY = pressure.value
        }.background(tint, shape), shape = shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = Color.Transparent, contentColor = ink,
            disabledContainerColor = Color.Transparent, disabledContentColor = ink
        ),
        border = BorderStroke(1.dp, Color.White.copy(.22f)),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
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
        if (heightPx > 0) heightPx.toDp() + 8.dp else LocalDockClearance.current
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

@Composable
fun FloatingPillBottomDock(
    destinations: List<DockDestination>,
    currentRoute: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(30.dp)
    val reduced = rememberReduceMotion()
    val duration = if (reduced) 0 else MotionSpec.FAST_MS
    val selectedIndex = destinations.indexOfFirst { it.route == currentRoute }
    val target = selectedIndex.coerceAtLeast(0).toFloat()
    // Leading and trailing edges settle at different times. Sample in the draw phase only.
    val lead = animateFloatAsState(target, tween(if (reduced) 0 else 290), label = "dock lead")
    val trail = animateFloatAsState(target, tween(if (reduced) 0 else 395), label = "dock trail")
    val gap = 4.dp
    val dark = PasarGuardTheme.colors.isDark
    Surface(
        modifier = modifier.widthIn(max = 530.dp).fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = shape,
        color = scheme.surface.copy(.97f),
        shadowElevation = 12.dp,
        border = glassEdge()
    ) {
        Row(
            modifier = Modifier.selectableGroup().padding(6.dp).drawWithCache {
                val count = destinations.size.coerceAtLeast(1)
                val step = (size.width + gap.toPx()) / count
                val width = (step - gap.toPx()).coerceAtLeast(0f)
                val radius = CornerRadius(24.dp.toPx())
                val lens = Brush.verticalGradient(
                    0f to scheme.primary.copy(if (dark) .28f else .16f),
                    .54f to scheme.primary.copy(.10f),
                    1f to scheme.secondary.copy(.17f)
                )
                val rim = Brush.verticalGradient(
                    0f to scheme.primary.copy(.68f), .55f to scheme.primary.copy(.12f),
                    1f to scheme.secondary.copy(.38f)
                )
                val edge = Stroke(1.dp.toPx())
                val cap = Size(24.dp.toPx().coerceAtMost(width * .45f), 2.dp.toPx())
                val rtl = layoutDirection == LayoutDirection.Rtl
                onDrawBehind {
                    if (selectedIndex < 0 || width <= 0f) return@onDrawBehind
                    val a = lead.value * step
                    val b = trail.value * step
                    val left = if (rtl) size.width - maxOf(a, b) - width else minOf(a, b)
                    val bounds = Size(width + kotlin.math.abs(a - b), size.height)
                    val origin = Offset(left, 0f)
                    drawRoundRect(lens, origin, bounds, radius)
                    drawRoundRect(rim, origin, bounds, radius, style = edge)
                    drawRoundRect(scheme.primary, Offset(left + (bounds.width - cap.width) / 2f, 0f),
                        cap, CornerRadius(cap.height))
                }
            },
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { destination ->
                val selected = currentRoute == destination.route
                val tint by animateColorAsState(
                    if (selected) scheme.primary else scheme.onSurfaceVariant,
                    tween(duration), label = "tab tint"
                )
                val lift = animateFloatAsState(
                    if (selected) 1f else 0f,
                    if (reduced) tween(0) else MotionSpec.snappySpring(), label = "tab lift"
                )
                Column(
                    modifier = Modifier.weight(1f).heightIn(min = 54.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(destination.route) })
                        .padding(horizontal = 1.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(destination.icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp).graphicsLayer {
                        translationY = -1.dp.toPx() * lift.value
                        scaleX = 1f + .07f * lift.value
                        scaleY = scaleX
                    })
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(destination.labelRes), style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
