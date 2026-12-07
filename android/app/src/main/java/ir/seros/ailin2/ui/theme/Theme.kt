package ir.seros.ailin2.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import ir.seros.ailin2.data.AppThemeMode

data class AvaColors(
    val bg: Color,
    val card: Color,
    val soft: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val accent: Color,
    val accentInk: Color,
    val ok: Color,
    val danger: Color,
)

private val LightAva = AvaColors(
    bg = Color(0xFFF6F5F0),
    card = Color(0xFFFFFFFF),
    soft = Color(0xFFECEAE2),
    ink = Color(0xFF14181C),
    muted = Color(0xFF5A626A),
    line = Color(0xFFDCD8CE),
    accent = Color(0xFF0F6D5B),
    accentInk = Color(0xFFFFFFFF),
    ok = Color(0xFF1D7A4C),
    danger = Color(0xFFB3261E),
)

private val DarkAva = AvaColors(
    bg = Color(0xFF101417),
    card = Color(0xFF1A2025),
    soft = Color(0xFF252D34),
    ink = Color(0xFFF1F4F7),
    muted = Color(0xFFA2ACB5),
    line = Color(0xFF313B44),
    accent = Color(0xFF3BD1B4),
    accentInk = Color(0xFF06241E),
    ok = Color(0xFF56D496),
    danger = Color(0xFFFF7D75),
)

private val HighContrastAva = AvaColors(
    bg = Color(0xFF000000),
    card = Color(0xFF0C0C0C),
    soft = Color(0xFF1A1A1A),
    ink = Color(0xFFFFFFFF),
    muted = Color(0xFFE0E0E0),
    line = Color(0xFFFFD600),
    accent = Color(0xFFFFD600),
    accentInk = Color(0xFF000000),
    ok = Color(0xFF00E676),
    danger = Color(0xFFFF5252),
)

val LocalAvaColors = staticCompositionLocalOf { LightAva }

@Composable
fun AvaTheme(
    mode: AppThemeMode,
    content: @Composable () -> Unit,
) {
    val palette = when (mode) {
        AppThemeMode.LIGHT -> LightAva
        AppThemeMode.DARK -> DarkAva
        AppThemeMode.HIGH_CONTRAST -> HighContrastAva
    }
    val scheme = if (mode == AppThemeMode.LIGHT) {
        lightColorScheme(
            background = palette.bg,
            surface = palette.card,
            primary = palette.accent,
            onPrimary = palette.accentInk,
            onBackground = palette.ink,
            onSurface = palette.ink,
        )
    } else {
        darkColorScheme(
            background = palette.bg,
            surface = palette.card,
            primary = palette.accent,
            onPrimary = palette.accentInk,
            onBackground = palette.ink,
            onSurface = palette.ink,
        )
    }

    CompositionLocalProvider(
        LocalAvaColors provides palette,
        LocalLayoutDirection provides LayoutDirection.Rtl,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(),
            content = content,
        )
    }
}
