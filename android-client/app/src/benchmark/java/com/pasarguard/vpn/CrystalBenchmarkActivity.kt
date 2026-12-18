package com.pasarguard.vpn

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pasarguard.vpn.domain.model.ConnectionStatus
import com.pasarguard.vpn.domain.model.GraphicsQuality
import com.pasarguard.vpn.ui.components.ConnectionDial
import com.pasarguard.vpn.ui.theme.LocalGraphicsQuality
import com.pasarguard.vpn.ui.theme.PasarGuardVpnTheme
import kotlinx.coroutines.delay

// Synthetic state transitions only. Never starts the tunnel or opens billing.
class CrystalBenchmarkActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val quality = GraphicsQuality.entries.firstOrNull { it.name == intent.getStringExtra("quality") }
            ?: GraphicsQuality.AUTO
        setContent {
            CompositionLocalProvider(LocalGraphicsQuality provides quality) {
                PasarGuardVpnTheme {
                    var status by remember { mutableStateOf(ConnectionStatus.DISCONNECTED) }
                    LaunchedEffect(Unit) {
                        delay(350)
                        status = ConnectionStatus.CONNECTING
                        delay(2000)
                        status = ConnectionStatus.CONNECTED
                        delay(1200)
                        status = ConnectionStatus.DISCONNECTING
                        delay(700)
                        status = ConnectionStatus.DISCONNECTED
                    }
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ConnectionDial(status, "Demo", {})
                    }
                }
            }
        }
    }
}
