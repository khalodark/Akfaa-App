package com.khalodark.akfaaapp.client.core.designsystem

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals

/** The light scheme must match the FixIt design tokens (design PDF, page 4). */
class AkfaaColorSchemeTest {

    private val scheme = akfaaLightColorScheme()

    @Test
    fun `primary roles use the teal seed tokens`() {
        assertEquals(Color(0xFF3A6863), scheme.primary)
        assertEquals(Color(0xFFFFFFFF), scheme.onPrimary)
        assertEquals(Color(0xFFBCECE5), scheme.primaryContainer)
        assertEquals(Color(0xFF1F4F4A), scheme.onPrimaryContainer)
    }

    @Test
    fun `secondary and tertiary roles use the design tokens`() {
        assertEquals(Color(0xFF4A6360), scheme.secondary)
        assertEquals(Color(0xFFCCE8E3), scheme.secondaryContainer)
        assertEquals(Color(0xFF47617A), scheme.tertiary)
        assertEquals(Color(0xFFCEE5FF), scheme.tertiaryContainer)
    }

    @Test
    fun `surface and outline roles use the design tokens`() {
        assertEquals(Color(0xFFF5FAF8), scheme.surface)
        assertEquals(Color(0xFFE9EFEC), scheme.surfaceContainer)
        assertEquals(Color(0xFFE3EAE7), scheme.surfaceContainerHigh)
        assertEquals(Color(0xFF6F7977), scheme.outline)
        assertEquals(Color(0xFF171D1C), scheme.onSurface)
        assertEquals(Color(0xFF3F4947), scheme.onSurfaceVariant)
    }

    @Test
    fun `error roles use the design tokens`() {
        assertEquals(Color(0xFFBA1A1A), scheme.error)
        assertEquals(Color(0xFFFFDAD6), scheme.errorContainer)
    }
}
