package com.avatarping.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.avatarping.core.model.AppLanguage

object AvatarPingColors {
    val DeepNavy = Color(0xFF070B14)
    val SurfaceDark = Color(0xFF0F172A)
    val SurfaceElevated = Color(0xFF162036)
    val BorderDark = Color(0xFF233252)
    val ElectricBlue = Color(0xFF22D3EE)
    val RoyalBlue = Color(0xFF3B82F6)
    val AccentPurple = Color(0xFFA855F7)
    val ConnectedGreen = Color(0xFF10B981)
    val WarningAmber = Color(0xFFF59E0B)
    val ErrorRed = Color(0xFFEF4444)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
}

private val DarkPalette = darkColorScheme(
    primary = AvatarPingColors.ElectricBlue,
    secondary = AvatarPingColors.AccentPurple,
    tertiary = AvatarPingColors.RoyalBlue,
    background = AvatarPingColors.DeepNavy,
    surface = AvatarPingColors.SurfaceDark,
    surfaceVariant = AvatarPingColors.SurfaceElevated,
    onPrimary = Color(0xFF04111D),
    onSecondary = Color.White,
    onBackground = AvatarPingColors.TextPrimary,
    onSurface = AvatarPingColors.TextPrimary,
    onSurfaceVariant = AvatarPingColors.TextSecondary,
    error = AvatarPingColors.ErrorRed,
    outline = AvatarPingColors.BorderDark
)

private val LightPalette = lightColorScheme(
    primary = Color(0xFF0284C7),
    secondary = Color(0xFF7C3AED),
    background = Color(0xFFF8FAFC),
    surface = Color.White,
    surfaceVariant = Color(0xFFE2E8F0),
    onPrimary = Color.White,
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF0F172A),
    onSurfaceVariant = Color(0xFF475569),
    error = Color(0xFFDC2626)
)

@Composable
fun AvatarPingTheme(
    darkTheme: Boolean = true,
    language: AppLanguage = AppLanguage.PERSIAN,
    content: @Composable () -> Unit
) {
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
        MaterialTheme(
            colorScheme = if (darkTheme) DarkPalette else LightPalette,
            content = content
        )
    }
}
