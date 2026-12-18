package com.pasarguard.vpn.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.geometry.Offset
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
    // Static light fields avoid a live blur pass for every layer of a scrolling list.
    Box(modifier.fillMaxSize().background(scheme.background).drawWithCache {
        val w = size.width
        val h = size.height
        val extent = minOf(w, 640.dp.toPx())
        fun pool(tint: Color, x: Float, y: Float, radius: Float, opacity: Float) = Brush.radialGradient(
            listOf(tint.copy(opacity), tint.copy(0f)), Offset(x, y), radius.coerceAtLeast(1f)
        )
        val north = pool(scheme.primary, w * .92f, h * .04f, extent, if (dark) .20f else .045f)
        val west = pool(scheme.secondary, -w * .08f, h * .32f, extent * .87f, if (dark) .16f else .025f)
        val south = pool(scheme.primary, w * .78f, h * .95f, extent * .9f, if (dark) .10f else .018f)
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
            drawRect(west)
            drawRect(south)
            if (dark) ribbons.forEachIndexed { index, path ->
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
        .42f to c.glassBorderBottom,
        .72f to c.glassBorderBottom,
        1f to c.heroEnd.copy(.23f)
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
    val wash = Brush.linearGradient(listOf(
        Color.White.copy(if (colors.isDark) .068f else .68f),
        scheme.primary.copy(.012f),
        scheme.secondary.copy(.032f)
    ))
    val panel: @Composable () -> Unit = {
        Column(Modifier.background(wash).padding(contentPadding), content = content)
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
    Button(onClick = onClick, enabled = enabled && !isLoading,
        modifier = modifier.heightIn(min = 54.dp).background(tint, shape), shape = shape,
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
    val duration = if (rememberReduceMotion()) 0 else MotionSpec.FAST_MS
    Surface(
        modifier = modifier.widthIn(max = 530.dp).fillMaxWidth().navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp),
        shape = shape,
        color = scheme.surface.copy(.94f),
        shadowElevation = 8.dp,
        border = glassEdge()
    ) {
        Row(
            modifier = Modifier.selectableGroup().padding(6.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            destinations.forEach { destination ->
                val selected = currentRoute == destination.route
                val tint by animateColorAsState(
                    if (selected) scheme.primary else scheme.onSurfaceVariant,
                    tween(duration), label = "tab tint"
                )
                val fill by animateColorAsState(
                    scheme.primary.copy(alpha = if (selected) .11f else 0f),
                    tween(duration), label = "tab background"
                )
                Column(
                    modifier = Modifier.weight(1f).heightIn(min = 54.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(fill)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(destination.route) })
                        .padding(horizontal = 1.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(destination.icon, contentDescription = null, tint = tint, modifier = Modifier.size(23.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(stringResource(destination.labelRes), style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = tint, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}
