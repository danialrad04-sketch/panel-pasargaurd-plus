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
    Box(modifier.fillMaxSize().background(scheme.background), content = content)
}

@Composable
private fun glassEdge() = BorderStroke(
    1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = .085f)
)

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
    val shape = RoundedCornerShape(cornerRadius.coerceAtMost(20.dp))
    val panel: @Composable () -> Unit = {
        Column(Modifier.padding(contentPadding), content = content)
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
    val shape = RoundedCornerShape(15.dp)
    val ink = if (enabled || isLoading) scheme.onPrimary else scheme.onSurfaceVariant
    val tint = if (enabled || isLoading) Brush.linearGradient(
        listOf(scheme.primary, lerp(scheme.primary, scheme.onPrimary, .065f))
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
    val shape = RoundedCornerShape(26.dp)
    val reduced = rememberReduceMotion()
    val duration = if (reduced) 0 else MotionSpec.FAST_MS
    val selectedIndex = destinations.indexOfFirst { it.route == currentRoute }
    val target = selectedIndex.coerceAtLeast(0).toFloat()
    // Leading and trailing edges settle at different times. Sample in the draw phase only.
    val lead = animateFloatAsState(target, tween(if (reduced) 0 else 290), label = "dock lead")
    val trail = animateFloatAsState(target, tween(if (reduced) 0 else 395), label = "dock trail")
    val gap = 4.dp
    Surface(
        modifier = modifier.widthIn(max = 530.dp).fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = shape,
        color = scheme.surfaceContainerHigh,
        shadowElevation = 9.dp,
        border = glassEdge()
    ) {
        Row(
            modifier = Modifier.selectableGroup().padding(6.dp).drawWithCache {
                val count = destinations.size.coerceAtLeast(1)
                val step = (size.width + gap.toPx()) / count
                val width = (step - gap.toPx()).coerceAtLeast(0f)
                val rtl = layoutDirection == LayoutDirection.Rtl
                val radius = CornerRadius(14.dp.toPx())
                onDrawBehind {
                    if (selectedIndex < 0 || width <= 0f) return@onDrawBehind
                    val a = lead.value * step
                    val b = trail.value * step
                    val left = if (rtl) size.width - maxOf(a, b) - width else minOf(a, b)
                    val movingWidth = width + kotlin.math.abs(a - b)
                    val glowWidth = movingWidth * .92f
                    val center = left + movingWidth / 2f
                    val top = Offset(center - glowWidth / 2f, 0f)
                    drawRoundRect(
                        Brush.verticalGradient(listOf(scheme.primary.copy(.29f), scheme.primary.copy(.05f)),
                            startY = 0f, endY = size.height),
                        top, Size(glowWidth, size.height), radius
                    )
                    val marker = (glowWidth * .36f).coerceIn(12.dp.toPx(), 27.dp.toPx())
                    drawRoundRect(scheme.primary, Offset(center - marker / 2f, 1.dp.toPx()),
                        Size(marker, 3.dp.toPx()), CornerRadius(2.dp.toPx()))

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
                    Box(Modifier.size(32.dp).graphicsLayer {
                        translationY = -1.5.dp.toPx() * lift.value
                        scaleX = 1f + .1f * lift.value
                        scaleY = scaleX
                    }.background(if (selected) scheme.primary.copy(alpha = .14f) else Color.Transparent,
                        RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                        Icon(destination.icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(destination.labelRes), style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
