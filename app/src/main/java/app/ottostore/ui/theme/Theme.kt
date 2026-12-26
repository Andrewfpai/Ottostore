package app.ottostore.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import app.ottostore.R

// The same paper-and-ink palette and type as Shiori, so the apps feel like one family.

val Literata = FontFamily(
    Font(R.font.literata, FontWeight.Normal),
    Font(R.font.literata, FontWeight.Medium),
    Font(R.font.literata, FontWeight.SemiBold),
)

val ZenKaku = FontFamily(
    Font(R.font.zen_kaku_regular, FontWeight.Normal),
    Font(R.font.zen_kaku_medium, FontWeight.Medium),
    Font(R.font.zen_kaku_bold, FontWeight.Bold),
)

/** Quiet tones for app monograms: indigo, matcha, gold, wisteria, clay. */
val Tones = listOf(
    Color(0xFF33465E), Color(0xFF56653F), Color(0xFF8E6A23), Color(0xFF5F5278), Color(0xFF7A4A3A),
)
val CoverInk = Color(0xFFF4F1EA)

@Immutable
data class OttostoreColors(
    val isDark: Boolean,
    val bg: Color,
    val card: Color,
    val ink: Color,
    val muted: Color,
    val faint: Color,
    val hairline: Color,
    val track: Color,
    val pill: Color,
    val onPill: Color,
    val accent: Color,
    val warn: Color,
)

val LightColors = OttostoreColors(
    isDark = false,
    bg = Color(0xFFF1F0EC), card = Color(0xFFFBFAF7), ink = Color(0xFF1E1E1C), muted = Color(0xFF5F5E59),
    faint = Color(0xFF8A8881), hairline = Color(0xFFE2E0D9), track = Color(0xFFE3E1DB),
    pill = Color(0xFF1E1E1C), onPill = Color(0xFFF7F6F2), accent = Color(0xFF33465E), warn = Color(0xFFA3262F),
)

val DarkColors = OttostoreColors(
    isDark = true,
    bg = Color(0xFF171715), card = Color(0xFF201F1D), ink = Color(0xFFECEAE4), muted = Color(0xFFA3A19A),
    faint = Color(0xFF7C7A74), hairline = Color(0xFF2E2D2A), track = Color(0xFF34332F),
    pill = Color(0xFFECEAE4), onPill = Color(0xFF171715), accent = Color(0xFF9DB0C8), warn = Color(0xFFE39A92),
)

val LocalColors = staticCompositionLocalOf { LightColors }

@Composable
fun OttostoreTheme(dark: Boolean, content: @Composable () -> Unit) {
    val c = if (dark) DarkColors else LightColors
    val scheme = if (dark) {
        darkColorScheme(
            primary = c.ink, onPrimary = c.bg, secondary = c.muted, onSecondary = c.bg,
            background = c.bg, onBackground = c.ink, surface = c.card, onSurface = c.ink,
            surfaceVariant = c.track, onSurfaceVariant = c.muted, outline = c.hairline,
            surfaceContainerHigh = c.card, surfaceContainerHighest = c.track, error = c.warn,
        )
    } else {
        lightColorScheme(
            primary = c.ink, onPrimary = c.bg, secondary = c.muted, onSecondary = c.bg,
            background = c.bg, onBackground = c.ink, surface = c.card, onSurface = c.ink,
            surfaceVariant = c.track, onSurfaceVariant = c.muted, outline = c.hairline,
            surfaceContainerHigh = c.card, surfaceContainerHighest = c.track, error = c.warn,
        )
    }
    val base = Typography()
    fun TextStyle.zen() = copy(fontFamily = ZenKaku)
    val type = Typography(
        displaySmall = base.displaySmall.copy(fontFamily = Literata),
        headlineLarge = base.headlineLarge.copy(fontFamily = Literata),
        headlineMedium = base.headlineMedium.copy(fontFamily = Literata),
        headlineSmall = base.headlineSmall.copy(fontFamily = Literata, fontWeight = FontWeight.SemiBold),
        titleLarge = base.titleLarge.copy(fontFamily = Literata, fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.zen(),
        titleSmall = base.titleSmall.zen(),
        bodyLarge = base.bodyLarge.zen(),
        bodyMedium = base.bodyMedium.zen(),
        bodySmall = base.bodySmall.zen(),
        labelLarge = base.labelLarge.zen(),
        labelMedium = base.labelMedium.zen(),
        labelSmall = base.labelSmall.zen(),
    )
    CompositionLocalProvider(LocalColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
