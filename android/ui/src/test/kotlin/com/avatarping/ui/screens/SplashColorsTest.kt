package com.avatarping.ui.screens

import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Test

class SplashColorsTest {
    @Test
    fun splashGradientUsesValidSrgbColors() {
        assertEquals(
            listOf(0xFF070B14.toInt(), 0xFF0F172A.toInt(), 0xFF070B14.toInt()),
            splashGradientColors.map { color ->
                assertEquals(ColorSpaces.Srgb, color.colorSpace)
                color.toArgb()
            }
        )
    }
}
