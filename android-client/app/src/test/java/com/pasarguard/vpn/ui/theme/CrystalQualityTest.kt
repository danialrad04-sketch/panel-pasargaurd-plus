package com.pasarguard.vpn.ui.theme

import com.pasarguard.vpn.domain.model.GraphicsQuality.*
import org.junit.Assert.assertEquals
import org.junit.Test

class CrystalQualityTest {
    @Test fun autoTierByHardware() {
        assertEquals(LITE, resolveQuality(AUTO,true,true,34,512))
        assertEquals(BALANCED, resolveQuality(AUTO,false,true,24,128))
        assertEquals(BALANCED, resolveQuality(AUTO,false,true,33,192))
        assertEquals(ULTRA, resolveQuality(AUTO,false,true,33,256))
    }

    @Test fun manualTierCannotBypassHardwareChecks() {
        assertEquals(LITE, resolveQuality(ULTRA,true,true,34,256))
        assertEquals(BALANCED, resolveQuality(ULTRA,false,false,34,512))
        assertEquals(LITE, resolveQuality(LITE,false,true,34,512))
        assertEquals(BALANCED, resolveQuality(BALANCED,false,true,34,512))
    }
}
