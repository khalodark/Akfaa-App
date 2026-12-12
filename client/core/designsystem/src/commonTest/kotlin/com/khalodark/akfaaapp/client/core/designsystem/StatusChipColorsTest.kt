package com.khalodark.akfaaapp.client.core.designsystem

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals

/** Status chips use the four tones on the design's colour page (design PDF, page 4), plus a neutral one. */
class StatusChipColorsTest {
    private val scheme = akfaaLightColorScheme()

    @Test
    fun `on the way is blue and working is teal and cancelled is red from the colour roles`() {
        assertEquals(StatusChipColors(Color(0xFFCEE5FF), scheme.onTertiaryContainer), statusChipColors(StatusTone.OnTheWay, scheme))
        assertEquals(StatusChipColors(Color(0xFFBCECE5), Color(0xFF1F4F4A)), statusChipColors(StatusTone.Working, scheme))
        assertEquals(StatusChipColors(Color(0xFFFFDAD6), scheme.onErrorContainer), statusChipColors(StatusTone.Cancelled, scheme))
    }

    @Test
    fun `pending is amber and finished is neutral`() {
        assertEquals(StatusChipColors(Color(0xFFFFDDB3), Color(0xFF5D4200)), statusChipColors(StatusTone.Pending, scheme))
        assertEquals(StatusChipColors(Color(0xFFE3EAE7), Color(0xFF3F4947)), statusChipColors(StatusTone.Finished, scheme))
    }
}
