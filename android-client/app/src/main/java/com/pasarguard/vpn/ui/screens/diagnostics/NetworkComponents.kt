package com.pasarguard.vpn.ui.screens.diagnostics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pasarguard.vpn.R
import com.pasarguard.vpn.ui.theme.PasarGuardTheme

@Composable
internal fun NetworkHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val colors = PasarGuardTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.background(colors.glassSurface, CircleShape)
                    .border(1.dp, colors.glassBorderTop, CircleShape)
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.action_back),
                    tint = colors.textPrimary)
            }
        }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
            color = colors.textPrimary, fontWeight = FontWeight.Bold)
        actions()
    }
}

@Composable
internal fun NetworkGlyph(
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(15.dp)
    Box(
        modifier.size(42.dp)
            .background(Brush.linearGradient(listOf(tint.copy(.20f), tint.copy(.05f))), shape)
            .border(1.dp, tint.copy(.22f), shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = tint)
    }
}
