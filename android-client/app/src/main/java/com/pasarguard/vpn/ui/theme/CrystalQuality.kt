package com.pasarguard.vpn.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.pasarguard.vpn.domain.model.GraphicsQuality

internal fun resolveQuality(requested: GraphicsQuality, lowRam: Boolean, gl3: Boolean, sdk: Int, memoryMb: Int): GraphicsQuality {
    if (requested == GraphicsQuality.LITE || lowRam) return GraphicsQuality.LITE
    if (requested == GraphicsQuality.BALANCED || !gl3) return GraphicsQuality.BALANCED
    if (requested == GraphicsQuality.ULTRA || (sdk >= 33 && memoryMb >= 256)) return GraphicsQuality.ULTRA
    return GraphicsQuality.BALANCED
}

@Composable
internal fun crystalQuality(): GraphicsQuality {
    val context = LocalContext.current
    val requested = LocalGraphicsQuality.current
    return remember(context, requested) {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        resolveQuality(requested, manager.isLowRamDevice,
            manager.deviceConfigurationInfo.reqGlEsVersion >= 0x30000, Build.VERSION.SDK_INT, manager.memoryClass)
    }
}
