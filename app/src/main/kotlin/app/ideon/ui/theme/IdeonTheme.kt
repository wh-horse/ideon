package app.ideon.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Ideon Color System aligned with the visual spec:
 * Canvas #11141B, Surface #171A23, Panel #252B36, Border #343E50,
 * Primary #B6C4FF, Secondary #7778CE, Success #83B6A2, Accent #D7AD85.
 */
object IdeonColors {
    val Background = Color(0xFF11141B)
    val BackgroundDeep = Color(0xFF0C0F14)
    val Surface = Color(0xFF171A23)
    val CardSurface = Surface
    val CardSurfaceSelected = Color(0xFF1D222E)
    val CardHeader = Color(0xFF13161E)

    val Panel = Color(0xFF252B36)
    val PanelElevated = Color(0xFF2B3240)
    val PanelTranslucent = Color(0xDB252B36)

    val BorderSubtle = Color(0xFF343E50)
    val BorderBright = Color(0xFF47546B)

    val Primary = Color(0xFFB6C4FF)
    val Accent = Primary
    val Secondary = Color(0xFF7778CE)
    val Violet = Secondary
    val Success = Color(0xFF83B6A2)
    val Teal = Success
    val WarmAccent = Color(0xFFD7AD85)
    val Amber = WarmAccent
    val Rose = Color(0xFFC97B8B)

    val TextPrimary = Color(0xFFECEFF6)
    val TextSecondary = Color(0xFF9AA5B8)
    val TextMuted = Color(0xFF647084)

    val NodePaletteHex = listOf(
        "#B6C4FF",
        "#83B6A2",
        "#7778CE",
        "#D7AD85",
        "#C97B8B",
    )
}

/**
 * Ideon Motion design system: soft acceleration and deceleration without bouncy overshoot.
 */
object IdeonMotion {
    const val TapMs = 90
    const val ButtonRevealMs = 135
    const val SelectMs = 150
    const val FocusBranchMs = 180
    const val ToolbarMenuMs = 200
    const val NodeBirthMs = 220
    const val LayoutMs = 300
    const val PageToSketchMs = 300
    const val GraphToPageMs = 320
    const val GroupExpandMs = 340
    const val CameraFocusMs = 380

    val EaseOut: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
    val EaseInOut: Easing = FastOutSlowInEasing

    fun duration(ms: Int, reduceMotion: Boolean): Int = if (reduceMotion) 0 else ms
}

val LocalReduceMotion = compositionLocalOf { false }

fun parseHexColor(hex: String, fallback: Color = IdeonColors.Primary): Color {
    val clean = hex.removePrefix("#").trim()
    return runCatching {
        when (clean.length) {
            6 -> Color(0xFF000000L or clean.toLong(16))
            8 -> Color(clean.toLong(16))
            else -> fallback
        }
    }.getOrDefault(fallback)
}

private val IdeonDarkScheme = darkColorScheme(
    primary = IdeonColors.Primary,
    onPrimary = IdeonColors.Background,
    secondary = IdeonColors.Success,
    onSecondary = IdeonColors.Background,
    tertiary = IdeonColors.Secondary,
    background = IdeonColors.Background,
    onBackground = IdeonColors.TextPrimary,
    surface = IdeonColors.Panel,
    onSurface = IdeonColors.TextPrimary,
    surfaceVariant = IdeonColors.Surface,
    onSurfaceVariant = IdeonColors.TextSecondary,
    outline = IdeonColors.BorderSubtle,
    error = IdeonColors.Rose,
)

private val IdeonTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.4).sp,
        color = IdeonColors.TextPrimary,
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp,
        color = IdeonColors.TextPrimary,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 21.sp,
        color = IdeonColors.TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = IdeonColors.TextPrimary,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = IdeonColors.TextSecondary,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
        color = IdeonColors.TextSecondary,
    ),
)

@Composable
fun IdeonTheme(
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
        MaterialTheme(
            colorScheme = IdeonDarkScheme,
            typography = IdeonTypography,
            content = content,
        )
    }
}
