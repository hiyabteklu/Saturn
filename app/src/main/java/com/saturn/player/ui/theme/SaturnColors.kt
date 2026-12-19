package com.saturn.player.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.saturn.player.data.ThemeMode

/**
 * Single source of truth for Saturn's Silver + Navy Glass palette tokens (docs/DESIGN.md §3).
 * No accent hue, no dynamic color, no stock Material purple/teal.
 */
object SaturnTokens {
    val Abyss = Color(0xFF03070F)
    val Navy900 = Color(0xFF060D1E)
    val Navy800 = Color(0xFF0A1530)
    val Navy700 = Color(0xFF0F1F44)
    val Navy600 = Color(0xFF1A2D5C)

    val Silver100 = Color(0xFFF1F4F9)
    val Silver200 = Color(0xFFDDE3EC)
    val Silver300 = Color(0xFFB7C0CE)
    val Silver400 = Color(0xFF8E99AB)
    val Silver500 = Color(0xFF5F6B80)

    val GlassFill = Color.White.copy(alpha = 0.07f)
    val GlassFillTop = Color.White.copy(alpha = 0.11f)
    val GlassFillBottom = Color.White.copy(alpha = 0.05f)
    val GlassFillStrong = Color.White.copy(alpha = 0.12f)
    val GlassStrokeStart = Color.White.copy(alpha = 0.22f)
    val GlassStrokeEnd = Color.White.copy(alpha = 0.04f)
    val GlassInnerHighlight = Color.White.copy(alpha = 0.18f)
    val IceGlow = Silver100.copy(alpha = 0.25f)

    val Warn = Color(0xFFE8B04A)
    val Danger = Color(0xFFE5646E)

    // Light "Silver Mist" variant (optional, listed last in Settings)
    val MistBase = Color(0xFFE6ECF4)
    val MistMid = Color(0xFFD9E1EE)
    val MistTop = Color(0xFFF2F5FA)
    val MistInk = Color(0xFF0B152A)
    val MistInkSecondary = Color(0xFF2D3B56)
    val MistInkTertiary = Color(0xFF53627C)
    val MistOutline = Color(0xFF9AA8BE)
}

@Immutable
data class SaturnPalette(
    val isLight: Boolean,
    val base: Color,
    val mid: Color,
    val top: Color,
    val surfaceRaised: Color,
    val outline: Color,
    val textPrimary: Color,
    val textTitle: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val textDisabled: Color,
    val glassTop: Color,
    val glassBottom: Color,
    val glassStrong: Color,
    val glassSolidFallback: Color,
    val strokeStart: Color,
    val strokeEnd: Color,
    val innerHighlight: Color,
    val glow: Color,
    val poolAlpha: Float,
    val warn: Color = SaturnTokens.Warn,
    val danger: Color = SaturnTokens.Danger
)

fun paletteFor(mode: ThemeMode): SaturnPalette = when (mode) {
    ThemeMode.NAVY -> SaturnPalette(
        isLight = false,
        base = SaturnTokens.Navy900,
        mid = SaturnTokens.Navy800,
        top = SaturnTokens.Navy700,
        surfaceRaised = SaturnTokens.Navy700,
        outline = SaturnTokens.Navy600,
        textPrimary = SaturnTokens.Silver100,
        textTitle = SaturnTokens.Silver200,
        textSecondary = SaturnTokens.Silver300,
        textTertiary = SaturnTokens.Silver400,
        textDisabled = SaturnTokens.Silver500,
        glassTop = SaturnTokens.GlassFillTop,
        glassBottom = SaturnTokens.GlassFillBottom,
        glassStrong = SaturnTokens.GlassFillStrong,
        glassSolidFallback = SaturnTokens.Navy700.copy(alpha = 0.94f),
        strokeStart = SaturnTokens.GlassStrokeStart,
        strokeEnd = SaturnTokens.GlassStrokeEnd,
        innerHighlight = SaturnTokens.GlassInnerHighlight,
        glow = SaturnTokens.IceGlow,
        poolAlpha = 0.08f
    )
    ThemeMode.AMOLED_ABYSS -> SaturnPalette(
        isLight = false,
        base = SaturnTokens.Abyss,
        mid = Color(0xFF040A17),
        top = Color(0xFF081228),
        surfaceRaised = Color(0xFF0A142B),
        outline = SaturnTokens.Navy600,
        textPrimary = SaturnTokens.Silver100,
        textTitle = SaturnTokens.Silver200,
        textSecondary = SaturnTokens.Silver300,
        textTertiary = SaturnTokens.Silver400,
        textDisabled = SaturnTokens.Silver500,
        glassTop = Color.White.copy(alpha = 0.09f),
        glassBottom = Color.White.copy(alpha = 0.03f),
        glassStrong = Color.White.copy(alpha = 0.12f),
        glassSolidFallback = Color(0xFF0B162F).copy(alpha = 0.96f),
        strokeStart = Color.White.copy(alpha = 0.20f),
        strokeEnd = Color.White.copy(alpha = 0.04f),
        innerHighlight = Color.White.copy(alpha = 0.14f),
        glow = SaturnTokens.IceGlow,
        poolAlpha = 0.06f
    )
    ThemeMode.SILVER_MIST -> SaturnPalette(
        isLight = true,
        base = SaturnTokens.MistBase,
        mid = SaturnTokens.MistMid,
        top = SaturnTokens.MistTop,
        surfaceRaised = Color(0xFFF6F8FC),
        outline = SaturnTokens.MistOutline,
        textPrimary = SaturnTokens.MistInk,
        textTitle = SaturnTokens.MistInk,
        textSecondary = SaturnTokens.MistInkSecondary,
        textTertiary = SaturnTokens.MistInkTertiary,
        textDisabled = Color(0xFF7B889E),
        glassTop = Color.White.copy(alpha = 0.72f),
        glassBottom = Color.White.copy(alpha = 0.48f),
        glassStrong = Color.White.copy(alpha = 0.85f),
        glassSolidFallback = Color(0xFFF2F5FA).copy(alpha = 0.96f),
        strokeStart = Color.White.copy(alpha = 0.90f),
        strokeEnd = SaturnTokens.MistOutline.copy(alpha = 0.35f),
        innerHighlight = Color.White.copy(alpha = 0.85f),
        glow = Color(0xFF53627C).copy(alpha = 0.18f),
        poolAlpha = 0.22f
    )
}
