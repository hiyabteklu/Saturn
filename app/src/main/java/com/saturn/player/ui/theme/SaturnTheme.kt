package com.saturn.player.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationInstance
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.platform.LocalContext
import com.saturn.player.data.ThemeMode

/** Global ripple killer using Foundation 1.6 Indication API (compose-bom:2024.06.00). */
object NoIndication : Indication {
    private object Instance : IndicationInstance {
        override fun ContentDrawScope.drawIndication() {
            drawContent()
        }
    }

    @Composable
    override fun rememberUpdatedInstance(interactionSource: InteractionSource): IndicationInstance {
        return Instance
    }
}

val LocalSaturnPalette = staticCompositionLocalOf { paletteFor(ThemeMode.NAVY) }
val LocalReduceTransparency = staticCompositionLocalOf { false }
val LocalReduceMotion = staticCompositionLocalOf { false }

object SaturnTheme {
    val palette: SaturnPalette
        @Composable
        @ReadOnlyComposable
        get() = LocalSaturnPalette.current

    val reduceTransparency: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReduceTransparency.current

    val reduceMotion: Boolean
        @Composable
        @ReadOnlyComposable
        get() = LocalReduceMotion.current
}

/** Auto-detects low-end devices (RAM <= 4 GB or API < 29) for solid glass fallback. */
fun isLowEndDevice(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return true
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return false
    val info = ActivityManager.MemoryInfo()
    am.getMemoryInfo(info)
    val fourGbBytes = 4L * 1024L * 1024L * 1024L
    return info.totalMem <= fourGbBytes
}

fun systemAnimationsDisabled(context: Context): Boolean {
    return runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) == 0f
    }.getOrDefault(false)
}

@Composable
fun SaturnTheme(
    themeMode: ThemeMode = ThemeMode.NAVY,
    reduceTransparency: Boolean = false,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val ctx = LocalContext.current
    val palette = remember(themeMode) { paletteFor(themeMode) }
    val effectiveReduceTransparency = remember(reduceTransparency, ctx) {
        reduceTransparency || isLowEndDevice(ctx)
    }
    val effectiveReduceMotion = remember(reduceMotion, ctx) {
        reduceMotion || systemAnimationsDisabled(ctx)
    }

    // Override Material colorScheme strictly with Saturn tokens (dynamic color OFF).
    val m3Scheme = remember(palette) {
        if (palette.isLight) {
            lightColorScheme(
                primary = palette.textPrimary,
                onPrimary = palette.base,
                secondary = palette.textSecondary,
                background = palette.base,
                onBackground = palette.textPrimary,
                surface = palette.surfaceRaised,
                onSurface = palette.textPrimary,
                outline = palette.outline,
                error = palette.danger
            )
        } else {
            darkColorScheme(
                primary = palette.textPrimary,
                onPrimary = palette.base,
                secondary = palette.textSecondary,
                background = palette.base,
                onBackground = palette.textPrimary,
                surface = palette.surfaceRaised,
                onSurface = palette.textPrimary,
                outline = palette.outline,
                error = palette.danger
            )
        }
    }

    CompositionLocalProvider(
        LocalSaturnPalette provides palette,
        LocalReduceTransparency provides effectiveReduceTransparency,
        LocalReduceMotion provides effectiveReduceMotion,
        LocalIndication provides NoIndication,
        LocalContentColor provides palette.textPrimary
    ) {
        MaterialTheme(
            colorScheme = m3Scheme,
            content = content
        )
    }
}
