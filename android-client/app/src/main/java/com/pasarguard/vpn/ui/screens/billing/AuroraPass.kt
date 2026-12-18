package com.pasarguard.vpn.ui.screens.billing

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Frosted surface that follows the current light or dark palette. */
@Composable
internal fun AuroraPass(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    BillingCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 26.dp,
        contentPadding = PaddingValues(20.dp),
        content = content
    )
}
