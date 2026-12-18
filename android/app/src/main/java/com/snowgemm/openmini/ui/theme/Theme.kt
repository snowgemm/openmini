package com.snowgemm.openmini.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import com.snowgemm.openmini.ui.glass.AppSurfaceStyle
import com.snowgemm.openmini.ui.glass.LiquidGlassConfig
import com.snowgemm.openmini.ui.state.ChatAppearanceConfig
import com.snowgemm.openmini.ui.state.ChatFontPreset

@Composable
fun OpenMiniTheme(
    glassConfig: LiquidGlassConfig,
    appearance: ChatAppearanceConfig = ChatAppearanceConfig(),
    content: @Composable () -> Unit
) {
    val accent = Color(glassConfig.accentHex)
    val onAccent = if (accent.luminance() > 0.179f) Color(0xFF06101F) else Color.White
    val scheme = when (glassConfig.surfaceStyle) {
        AppSurfaceStyle.AMOLED -> darkColorScheme(
            primary = accent, onPrimary = onAccent,
            background = Color(0xFF000000), surface = Color(0xFF0A0D14),
            surfaceVariant = Color(0xFF141926),
            onBackground = Color(0xFFF1F5F9), onSurface = Color(0xFFF1F5F9),
            onSurfaceVariant = Color(0xFF94A3B8)
        )
        AppSurfaceStyle.MIDNIGHT -> darkColorScheme(
            primary = accent, onPrimary = onAccent,
            background = Color(0xFF0B1020), surface = Color(0xFF12192E),
            surfaceVariant = Color(0xFF1B243E),
            onBackground = Color(0xFFF1F5F9), onSurface = Color(0xFFF1F5F9),
            onSurfaceVariant = Color(0xFF9FB0CC)
        )
        AppSurfaceStyle.CATPPUCCIN -> darkColorScheme(
            primary = accent, onPrimary = onAccent,
            background = Color(0xFF1E1E2E), surface = Color(0xFF181825),
            surfaceVariant = Color(0xFF313244),
            onBackground = Color(0xFFCDD6F4), onSurface = Color(0xFFCDD6F4),
            onSurfaceVariant = Color(0xFFA6ADC8)
        )
        AppSurfaceStyle.NORD -> darkColorScheme(
            primary = accent, onPrimary = onAccent,
            background = Color(0xFF2E3440), surface = Color(0xFF242933),
            surfaceVariant = Color(0xFF3B4252),
            onBackground = Color(0xFFECEFF4), onSurface = Color(0xFFECEFF4),
            onSurfaceVariant = Color(0xFFA3B1C6)
        )
        AppSurfaceStyle.CYBER -> darkColorScheme(
            primary = accent, onPrimary = onAccent,
            background = Color(0xFF07080F), surface = Color(0xFF101223),
            surfaceVariant = Color(0xFF1C1F3D),
            onBackground = Color(0xFFF1F5FF), onSurface = Color(0xFFF1F5FF),
            onSurfaceVariant = Color(0xFF7E89B8)
        )
        AppSurfaceStyle.PAPER -> lightColorScheme(
            primary = accent, onPrimary = onAccent,
            background = Color(0xFFF7F3EB), surface = Color(0xFFEFE8DA),
            surfaceVariant = Color(0xFFE5DAC5),
            onBackground = Color(0xFF2C251D), onSurface = Color(0xFF2C251D),
            onSurfaceVariant = Color(0xFF786B5C)
        )
        AppSurfaceStyle.LIGHT -> lightColorScheme(
            primary = accent, onPrimary = onAccent,
            background = Color(0xFFF2F5FC), surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE6ECF7),
            onBackground = Color(0xFF0F172A), onSurface = Color(0xFF0F172A),
            onSurfaceVariant = Color(0xFF475569)
        )
    }

    val fontFamily = when (appearance.fontPreset) {
        ChatFontPreset.SYSTEM -> FontFamily.SansSerif
        ChatFontPreset.SERIF -> FontFamily.Serif
        ChatFontPreset.MONOSPACE -> FontFamily.Monospace
    }
    val fontSize = appearance.fontSizeSp.coerceIn(12f, 22f)
    val lineHeight = (fontSize * appearance.lineHeightMultiplier.coerceIn(1.3f, 2f)).sp
    val typography = Typography(
        bodyLarge = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = fontFamily, fontSize = fontSize.sp, lineHeight = lineHeight
        ),
        bodyMedium = MaterialTheme.typography.bodyMedium.copy(
            fontFamily = fontFamily, fontSize = fontSize.sp, lineHeight = lineHeight
        ),
        bodySmall = MaterialTheme.typography.bodySmall.copy(
            fontFamily = fontFamily, fontSize = (fontSize * 0.87f).sp,
            lineHeight = (lineHeight.value * 1f).sp
        ),
        titleLarge = MaterialTheme.typography.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = MaterialTheme.typography.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = MaterialTheme.typography.titleSmall.copy(fontFamily = fontFamily),
        labelLarge = MaterialTheme.typography.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = MaterialTheme.typography.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = MaterialTheme.typography.labelSmall.copy(fontFamily = fontFamily)
    )

    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
