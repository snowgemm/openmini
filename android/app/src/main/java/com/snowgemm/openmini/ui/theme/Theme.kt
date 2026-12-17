package com.snowgemm.openmini.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.snowgemm.openmini.ui.glass.AppSurfaceStyle
import com.snowgemm.openmini.ui.glass.LiquidGlassConfig

@Composable
fun OpenMiniTheme(
    glassConfig: LiquidGlassConfig,
    content: @Composable () -> Unit
) {
    val accent = Color(glassConfig.accentHex)
    // Pick a foreground with reliable contrast for the user-selected accent.
    val onAccent = if (accent.luminance() > 0.179f) Color(0xFF06101F) else Color.White
    val scheme = when (glassConfig.surfaceStyle) {
        AppSurfaceStyle.AMOLED -> darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            background = Color(0xFF000000),
            surface = Color(0xFF0A0D14),
            surfaceVariant = Color(0xFF141926),
            onBackground = Color(0xFFF1F5F9),
            onSurface = Color(0xFFF1F5F9),
            onSurfaceVariant = Color(0xFF94A3B8)
        )
        AppSurfaceStyle.MIDNIGHT -> darkColorScheme(
            primary = accent,
            onPrimary = Color(0xFF06101F),
            background = Color(0xFF0B1020),
            surface = Color(0xFF12192E),
            surfaceVariant = Color(0xFF1B243E),
            onBackground = Color(0xFFF1F5F9),
            onSurface = Color(0xFFF1F5F9),
            onSurfaceVariant = Color(0xFF9FB0CC)
        )
        AppSurfaceStyle.LIGHT -> lightColorScheme(
            primary = accent,
            onPrimary = onAccent,
            background = Color(0xFFF2F5FC),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE6ECF7),
            onBackground = Color(0xFF0F172A),
            onSurface = Color(0xFF0F172A),
            onSurfaceVariant = Color(0xFF475569)
        )
    }

    MaterialTheme(
        colorScheme = scheme,
        content = content
    )
}
