package com.pasarguard.vpn.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.statusBarsPadding
import com.pasarguard.vpn.R
import com.pasarguard.vpn.ui.theme.rememberReduceMotion

@Composable
internal fun PremiumServicePoster(onPlans: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val reduced = rememberReduceMotion()
    val tilt = animateFloatAsState(if (pressed && !reduced) 1f else 0f,
        if (reduced) tween(0) else spring(dampingRatio = .66f, stiffness = 510f), label = "Poster tilt")
    val distance = with(LocalDensity.current) { 24.dp.toPx() }
    val shape = RoundedCornerShape(20.dp)
    val jade = Color(0xFFA8F7D6)
    val action = stringResource(R.string.entry_plans)
    Column(
        modifier.fillMaxWidth().graphicsLayer {
            rotationX = 4f * tilt.value
            scaleX = 1f - .023f * tilt.value
            scaleY = scaleX
            cameraDistance = distance
        }.clip(shape).background(Color(0xFF0B251F))
            .border(1.dp, Color(0xFF3F7768), shape)
            .clickable(interactionSource = interaction, indication = null,
                role = Role.Button, onClickLabel = action, onClick = onPlans)
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.95f)) {
            Image(painterResource(R.drawable.donino_premium_poster), null,
                Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                listOf(Color.Transparent, Color.Transparent, Color(0xFF0B251F))
            )))
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Text(stringResource(R.string.entry_premium_title), Modifier.semantics { heading() },
                style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                color = Color(0xFFF2FFF9))
            Text(stringResource(R.string.entry_premium_desc), style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFCCE4DB))
            Spacer(Modifier.height(2.dp))
            Row(Modifier.fillMaxWidth().heightIn(min = 45.dp).background(jade, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(action, Modifier.weight(1f), color = Color(0xFF06241A), fontWeight = FontWeight.Bold)
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, tint = Color(0xFF06241A))
            }
        }
    }
}

@Composable
internal fun ServerChoiceScreen(
    onPlans: () -> Unit,
    onPersonal: () -> Unit,
    onFree: () -> Unit,
    onImport: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    DeepSpaceBackground {
        Box(Modifier.fillMaxSize().statusBarsPadding().padding(bottom = LocalDockClearance.current),
            contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.entry_choose_title), Modifier.semantics { heading() },
                        style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.entry_choose_desc), style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant)
                }
                PremiumServicePoster(onPlans)
                GlassCard(Modifier.fillMaxWidth(), onClick = onPersonal) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        Icon(Icons.Rounded.Router, null, tint = scheme.primary)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.route_personal), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.entry_personal_desc), style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(19.dp))
                    }
                }
                GlassCard(Modifier.fillMaxWidth(), onClick = onFree) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                        Icon(Icons.Rounded.Public, null, tint = scheme.tertiary)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.route_free_title), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.entry_free_desc), style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant)
                        }
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(19.dp))
                    }
                }
                TextButton(onClick = onImport, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Icon(Icons.Rounded.Key, null, Modifier.size(18.dp))
                    Text(stringResource(R.string.entry_existing), Modifier.padding(start = 7.dp))
                }
            }
        }
    }
}

@Composable
internal fun ScenicSection(
    image: Int,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    minHeight: androidx.compose.ui.unit.Dp = 108.dp
) {
    val shape = RoundedCornerShape(18.dp)
    Box(modifier.fillMaxWidth().heightIn(min = minHeight).clip(shape).background(Color(0xFF0B201F))
        .border(1.dp, Color(0xFF446361), shape)) {
        Image(painterResource(image), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(
            listOf(Color(0x24051119), Color(0xEE061318))
        )))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, Modifier.semantics { heading() }, color = Color(0xFFF2FFF9),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) Text(subtitle, color = Color(0xFFD4ECE9),
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}
