package com.fieldproof.ai.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val FieldProofDarkColorScheme = darkColorScheme(
    primary            = Accent,
    onPrimary          = OnAccent,
    primaryContainer   = SurfaceElevated,
    onPrimaryContainer = OnBackground,
    secondary          = Success,
    onSecondary        = Background,
    secondaryContainer = Surface,
    onSecondaryContainer = OnBackground,
    background         = Background,
    onBackground       = OnBackground,
    surface            = Surface,
    onSurface          = OnBackground,
    surfaceVariant     = SurfaceElevated,
    onSurfaceVariant   = OnSurface,
    outline            = OnSurface,
    outlineVariant     = BorderSubtle,
    surfaceContainer   = Surface,
    surfaceContainerHigh = SurfaceElevated,
    error              = Critical,
    onError            = OnBackground,
    tertiary           = Warning,
    onTertiary         = OnAccent
)

// Light theme inherits same palette (the app is always dark by design,
// but system light theme falls back gracefully).
private val FieldProofLightColorScheme = lightColorScheme(
    primary            = Color(0xFF2D6A00),
    onPrimary          = Color(0xFFFFFFFF),
    background         = Color(0xFFF4F6F1),
    onBackground       = Color(0xFF0D1510),
    surface            = Color(0xFFFFFFFF),
    onSurface          = Color(0xFF0D1510),
    error              = Critical
)

@Composable
fun FieldProofTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) FieldProofDarkColorScheme else FieldProofLightColorScheme

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            WindowCompat.setDecorFitsSystemWindows(window, false)
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !darkTheme
            insetsController.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = FieldProofTypography,
        content = content
    )
}
