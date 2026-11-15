package com.dan1eidtj.mayas.core.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.dan1eidtj.mayas.core_ui.ui.theme.MayasTypography

object MayasTheme {


    val colors: MayasColorScheme
        @Composable
        @ReadOnlyComposable
        get() = LocalMayasColorScheme.current

    val Background: Color @Composable @ReadOnlyComposable get() = colors.background
    val Surface: Color @Composable @ReadOnlyComposable get() = colors.surface
    val SurfaceVariant: Color @Composable @ReadOnlyComposable get() = colors.surfaceVariant
    val ElevatedSurface: Color @Composable @ReadOnlyComposable get() = colors.elevatedSurface
    val TextPrimary: Color @Composable @ReadOnlyComposable get() = colors.textPrimary
    val TextSecondary: Color @Composable @ReadOnlyComposable get() = colors.textSecondary
    val BubbleMine: Color @Composable @ReadOnlyComposable get() = colors.bubbleMine
    val BubbleOther: Color @Composable @ReadOnlyComposable get() = colors.bubbleOther
    val Divider: Color @Composable @ReadOnlyComposable get() = colors.divider
    val Outline: Color @Composable @ReadOnlyComposable get() = colors.outline
    val LinkColor: Color @Composable @ReadOnlyComposable get() = colors.linkColor
    val Accent: Color @Composable @ReadOnlyComposable get() = colors.accent
    val AccentLight: Color @Composable @ReadOnlyComposable get() = colors.accentLight
    val IconPrimary: Color @Composable @ReadOnlyComposable get() = colors.iconPrimary
    val CreditsBackground: Color @Composable @ReadOnlyComposable get() = colors.creditsBackground
    val CreditsText: Color @Composable @ReadOnlyComposable get() = colors.creditsText
    val CreditsSecondaryText: Color @Composable @ReadOnlyComposable get() = colors.creditsSecondaryText
    val PurpleGradient: List<Color> @Composable @ReadOnlyComposable get() = colors.purpleGradient
    val BlueGradient: List<Color> @Composable @ReadOnlyComposable get() = colors.blueGradient
    val RedGradient: List<Color> @Composable @ReadOnlyComposable get() = colors.redGradient
    val GoldGradient: List<Color> @Composable @ReadOnlyComposable get() = colors.goldGradient
    val PinkGradient: List<Color> @Composable @ReadOnlyComposable get() = colors.pinkGradient



    // Compatibility aliases for older screens. Keep them palette-backed so legacy
    // components follow the currently selected Mayas theme as well.
    val Accent2: Color @Composable @ReadOnlyComposable get() = colors.accentLight
    val ErrorRed: Color @Composable @ReadOnlyComposable get() = colors.error
    val RedAccent: Color @Composable @ReadOnlyComposable get() = colors.accent
    val TextGrey: Color @Composable @ReadOnlyComposable get() = colors.textSecondary

    // Glow* colors are a separate cosmetic palette for user-selected avatar glows, frames and styles.
    // Use Accent/AccentLight for app controls and navigation so they follow the selected Mayas theme.
    val GlowBlack = Color(0xFF151515)
    val GlowPurple = Color(0xFF9559FF)
    val GlowPink = Color(0xFFFF4D8D)
    val GlowBlue = Color(0xFF5AC8FA)
    val GlowGreen = Color(0xFF54FF36)
    val GlowGold = Color(0xFFFFB800)
    val GlowRed = Color(0xFFFF5252)
    val GlowOrange = Color(0xFFFF9500)
    val GlowCyan = Color(0xFF251060)
    val GlowMint = Color(0xFF00C7BE)
    val GlowIndigo = Color(0xFF5856D6)
    val GlowLime = Color(0xFFD0FF00)
    val GlowRose = Color(0xFFFF2D55)
    val GlowAmber = Color(0xFFFFC400)
    val GlowSky = Color(0xFF00B2FF)
    val GlowWhite = Color(0xFFFFFFFF)

    val NeonBlueStart = Color(0xFF003D6B)
    val NeonBlueEnd = Color(0xFF320085)
    val GoldStart = Color(0xFFFFD700)
    val GoldEnd = Color(0xFFFFA500)
    val FireStart = Color(0xFFFF4500)
    val FireEnd = Color(0xFFFF8C00)
    val IceStart = Color(0xFFE0F7FA)
    val IceEnd = Color(0xFF80DEEA)
    val SunsetStart = Color(0xFFFF5F6D)
    val SunsetEnd = Color(0xFFFFC371)
    val ForestStart = Color(0xFF11998E)
    val ForestEnd = Color(0xFF38EF7D)
    val MidnightStart = Color(0xFF232526)
    val MidnightEnd = Color(0xFF414345)

    val HolidayVictory = Color(0xFFFF9C06)
    val HolidaySummer = Color(0xFF00FFC2)
    val HolidayNewYear = Color(0xFF00B1FF)
    val HolidayLove = Color(0xFFFF4081)

    val Error: Color @Composable @ReadOnlyComposable get() = colors.error
    val Success: Color @Composable @ReadOnlyComposable get() = colors.success
    val Online: Color @Composable @ReadOnlyComposable get() = colors.online
    val OnAccent: Color @Composable @ReadOnlyComposable get() = contrastingContentColor(colors.accent)
    val OnError: Color @Composable @ReadOnlyComposable get() = contrastingContentColor(colors.error)
    val OnSuccess: Color @Composable @ReadOnlyComposable get() = contrastingContentColor(colors.success)

    val FrameGold: List<Color> = listOf(GlowGold, Color(0xFFFFE082), GlowGold)
    val FrameNeon: List<Color> = listOf(Color(0xFF0063FF), Color(0xFFFF00FF), Color(0xFF0063FF))
    val FrameFire: List<Color> = listOf(Color(0xFFFF3B30), Color(0xFFFFD60A), Color(0xFFFF3B30))
    val FrameDefault: List<Color> = listOf(GlowPurple, GlowBlue, GlowPink, GlowPurple)

    val FrameBlack: List<Color> = listOf(
        Color(0xFF3A3A3A),
        Color(0xFF0D0D0D),
        Color(0xFFB5B5B5),
        Color(0xFF0D0D0D),
        Color(0xFF3A3A3A)
    )

    val FrameBlackHalo = Color.White.copy(alpha = 0.15f)

    // Новые рамки. Первый и последний цвет совпадают, чтобы sweepGradient замыкался без шва.
    val FrameSakura: List<Color>   = listOf(Color(0xFFFFD6E8), Color(0xFFFFFFFF), Color(0xFFFF9EC7), Color(0xFFFFFFFF), Color(0xFFFFD6E8))
    val FrameLilac: List<Color>    = listOf(Color(0xFFFFFFFF), Color(0xFFC3A6FF), Color(0xFFFFFFFF))
    val FrameMintPink: List<Color> = listOf(Color(0xFFA8F0C6), Color(0xFFFFB3D1), Color(0xFFA8F0C6))
    val FrameCoffee: List<Color>   = listOf(Color(0xFFF3E3CF), Color(0xFF7A5238), Color(0xFFF3E3CF))
    val FrameIce: List<Color>      = listOf(Color(0xFF9FD8FF), Color(0xFFFFFFFF), Color(0xFF9FD8FF))
    val FramePinkRed: List<Color>  = listOf(Color(0xFFFFB6D0), Color(0xFFFF1744), Color(0xFFFFB6D0))

    val NicknameGold: List<Color> = listOf(Color(0xFFFFE57F), GlowGold, Color(0xFFB8860B))
    val NicknameRose: List<Color> = listOf(Color(0xFFFF8FAB), GlowRose, Color(0xFFB0003A))
    val NicknameAmber: List<Color> = listOf(Color(0xFFFFE082), GlowAmber, Color(0xFFC77800))
    val NicknameSky: List<Color> = listOf(Color(0xFF7FE0FF), GlowSky, Color(0xFF0066CC))
    val NicknameWhite: List<Color> = listOf(Color.White, Color(0xFFE0E0E0), Color(0xFFB0B0B0))
    val NicknameBlack: List<Color> = listOf(Color(0xFF4A4A4A), GlowBlack, Color(0xFF000000))

    // --- Новые цвета ников (двойные градиенты) ---
    val NicknameSoftPink: List<Color>    = listOf(Color(0xFFFFD6E8), Color(0xFFFF9EC7)) // нежно розовый
    val NicknameWhitePink: List<Color>   = listOf(Color(0xFFFFFFFF), Color(0xFFFFB8D6)) // бело-розовый
    val NicknameWhiteViolet: List<Color> = listOf(Color(0xFFFFFFFF), Color(0xFFC3A6FF)) // бело-фиолетовый
    val NicknameMintPink: List<Color>    = listOf(Color(0xFFA8F0C6), Color(0xFFFFB3D1)) // нежно зелёный + нежно розовый
    val NicknameBeigeCoffee: List<Color> = listOf(Color(0xFFF3E3CF), Color(0xFF7A5238)) // бежевый + кофейный
    val NicknameMintYellow: List<Color>  = listOf(Color(0xFFB8F2C8), Color(0xFFFFF0A6)) // нежно зелёный + нежно жёлтый
    val NicknameSkyWhite: List<Color>    = listOf(Color(0xFF9FD8FF), Color(0xFFFFFFFF)) // нежно голубой + белый
    val NicknamePinkRed: List<Color>     = listOf(Color(0xFFFFB6D0), Color(0xFFFF1744)) // нежно розовый + ярко красный

    val NicknameSimpleGold = Color(0xFFFFD700)
    val NicknameSimpleCyan = Color(0xFF00F2FE)


    val CardRadius = RoundedCornerShape(18.dp)
    val BubbleRadius = RoundedCornerShape(20.dp)
    val ScreenPadding = 16.dp


    // Legacy Material3 presets now use the same conversion as the active app theme.
    // This prevents callers of these compatibility properties from receiving a second,
    // hard-coded purple color scheme.
    val DarkColors: ColorScheme
        @Composable
        @ReadOnlyComposable
        get() = mayasToMaterialColorScheme(DarkMayasColorScheme)

    val LightColors: ColorScheme
        @Composable
        @ReadOnlyComposable
        get() = mayasToMaterialColorScheme(LightMayasColorScheme)

}


data class NickStyle(val key: String, val colors: List<Color>)

/**
 * Реестр НОВЫХ градиентных цветов ника (доступны с Mayas+, как и остальные цвета в пикере).
 * Рендер ника берёт кисть через [nickBrush]. Чтобы добавить цвет: значение в MayasTheme + строка здесь.
 */
val NicknameStyles: List<NickStyle> = listOf(
    NickStyle("softpink",    MayasTheme.NicknameSoftPink),
    NickStyle("whitepink",   MayasTheme.NicknameWhitePink),
    NickStyle("whiteviolet", MayasTheme.NicknameWhiteViolet),
    NickStyle("mintpink",    MayasTheme.NicknameMintPink),
    NickStyle("beigecoffee", MayasTheme.NicknameBeigeCoffee),
    NickStyle("mintyellow",  MayasTheme.NicknameMintYellow),
    NickStyle("skywhite",    MayasTheme.NicknameSkyWhite),
    NickStyle("pinkred",     MayasTheme.NicknamePinkRed),
)

fun nickStyle(key: String?): NickStyle? = NicknameStyles.firstOrNull { it.key == key }

/** Кисть для ника по ключу или null, если ключ не из реестра. */
fun nickBrush(key: String?): Brush? =
    nickStyle(key)?.let { Brush.linearGradient(it.colors) }

/**
 * Строит Material3 [ColorScheme] на основе активной [MayasColorScheme],
 * а не из статичных Dark/Light пресетов, привязанных к системной теме.
 *
 * Это единственная точка конвертации Mayas-палитры в цвета, которые
 * используют "голые" M3-компоненты без явных MayasTheme.* цветов
 * (Button, TextField, Scaffold, AlertDialog, Switch и т.д.). Благодаря
 * этому такие компоненты автоматически следуют выбранной теме Mayas
 * (включая кастомные темы), а не системной тёмной/светлой теме Android.
 */
/** Selects whichever of black or white gives stronger contrast on a solid background. */
fun contrastingContentColor(background: Color): Color {
    val luminance = background.luminance()
    val whiteContrast = 1.05f / (luminance + 0.05f)
    val blackContrast = (luminance + 0.05f) / 0.05f
    return if (blackContrast >= whiteContrast) Color.Black else Color.White
}

private fun mayasToMaterialColorScheme(scheme: MayasColorScheme): ColorScheme {
    val isDark = scheme.background.luminance() < 0.5f
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    fun surfaceTone(from: Color, to: Color, fraction: Float): Color =
        androidx.compose.ui.graphics.lerp(from, to, fraction)
    val surfaceContainerLowest = if (isDark) surfaceTone(scheme.surface, Color.Black, 0.22f) else scheme.surface
    val surfaceContainerLow = if (isDark) surfaceTone(scheme.surface, scheme.surfaceVariant, 0.22f) else surfaceTone(scheme.surface, scheme.surfaceVariant, 0.18f)
    val surfaceContainer = if (isDark) surfaceTone(scheme.surface, scheme.surfaceVariant, 0.48f) else surfaceTone(scheme.surface, scheme.surfaceVariant, 0.42f)
    val surfaceContainerHigh = if (isDark) surfaceTone(scheme.surface, scheme.surfaceVariant, 0.72f) else surfaceTone(scheme.surface, scheme.surfaceVariant, 0.68f)
    val surfaceContainerHighest = if (isDark) scheme.surfaceVariant else surfaceTone(scheme.surface, scheme.surfaceVariant, 0.92f)

    return base.copy(
        primary = scheme.accent,
        onPrimary = contrastingContentColor(scheme.accent),
        primaryContainer = scheme.accent.copy(alpha = 0.18f).compositeOver(scheme.surfaceVariant),
        onPrimaryContainer = scheme.textPrimary,
        secondary = scheme.accentLight,
        onSecondary = contrastingContentColor(scheme.accentLight),
        secondaryContainer = scheme.accentLight.copy(alpha = 0.16f).compositeOver(scheme.surfaceVariant),
        onSecondaryContainer = scheme.textPrimary,
        tertiary = scheme.accentLight,
        onTertiary = contrastingContentColor(scheme.accentLight),
        tertiaryContainer = scheme.accentLight.copy(alpha = 0.14f).compositeOver(scheme.surfaceVariant),
        onTertiaryContainer = scheme.textPrimary,
        inversePrimary = scheme.accentLight,
        background = scheme.background,
        onBackground = scheme.textPrimary,
        surface = scheme.surface,
        onSurface = scheme.textPrimary,
        surfaceVariant = scheme.surfaceVariant,
        onSurfaceVariant = scheme.textSecondary,
        inverseSurface = scheme.textPrimary,
        inverseOnSurface = scheme.background,
        surfaceTint = scheme.accent,
        surfaceDim = if (isDark) surfaceTone(scheme.surface, Color.Black, 0.14f) else surfaceTone(scheme.surface, Color.Black, 0.10f),
        surfaceBright = if (isDark) surfaceTone(scheme.surfaceVariant, Color.White, 0.12f) else scheme.surface,
        surfaceContainerLowest = surfaceContainerLowest,
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surfaceContainer,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        outline = scheme.outline,
        outlineVariant = scheme.divider,
        error = scheme.error,
        onError = contrastingContentColor(scheme.error),
        errorContainer = scheme.error.copy(alpha = 0.16f).compositeOver(scheme.surfaceVariant),
        onErrorContainer = scheme.error,
        scrim = Color.Black.copy(alpha = 0.32f),
    )
}

@Composable
fun MayasAppTheme(
    colorScheme: MayasColorScheme = DarkMayasColorScheme,
    content: @Composable () -> Unit
) {
    val materialColors = remember(colorScheme) { mayasToMaterialColorScheme(colorScheme) }

    CompositionLocalProvider(LocalMayasColorScheme provides colorScheme) {
        MaterialTheme(
            colorScheme = materialColors,
            typography = MayasTypography,
            content = content
        )
    }
}