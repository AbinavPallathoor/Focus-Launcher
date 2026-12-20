package com.focuslauncher.app.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import com.focuslauncher.app.Appearance
import com.focuslauncher.app.BackgroundChoice
import com.focuslauncher.app.LauncherStyle
import com.focuslauncher.app.RingMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import java.io.File
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Black by default (or the chosen dark background / wallpaper); only white and greys for text,
// lines and dots. Softness comes from shape and motion, never from tinted surfaces.
val PureBlack = Color(0xFF000000)
val PureWhite = Color(0xFFFFFFFF)
val SubtextGrey = Color(0xFFA9A9A9)
/** Hairline outlines (cards, dividers) — a grey, not a surface. */
val LineGrey = Color(0xFF3A3A3A)

// The phone's system font is Google Sans Flex (LineageOS font overlay). The system's own clock
// family ("google-sans-flex-clock") is that same variable font with its roundness axis (ROND)
// at 100, so the launcher loads the font file directly and sets the axes itself: every style is
// rounded to match the lock screen clock. Falls back to the plain system font if the file is
// ever missing (e.g. after the font overlay is switched off).
private val SYSTEM_FLEX_FONT = File("/product/fonts/GoogleSansFlex-Regular.ttf")
private val hasFlexFont: Boolean = runCatching { SYSTEM_FLEX_FONT.canRead() }.getOrDefault(false)

@OptIn(ExperimentalTextApi::class)
private fun roundedFamily(opticalSize: Float, vararg weights: Int, width: Float = 100f): FontFamily {
    if (!hasFlexFont) return FontFamily.Default
    return FontFamily(
        weights.map { w ->
            Font(
                file = SYSTEM_FLEX_FONT,
                weight = FontWeight(w),
                variationSettings = FontVariation.Settings(
                    FontVariation.weight(w),
                    FontVariation.Setting("ROND", 100f),
                    FontVariation.Setting("opsz", opticalSize),
                    FontVariation.Setting("GRAD", 0f),
                    FontVariation.Setting("wdth", width),
                ),
            )
        }
    )
}

/** Rounded Google Sans Flex for all UI text. */
val SystemFontFamily: FontFamily = roundedFamily(18f, 300, 400, 500, 600)
/** Rounded, large optical size: the lock-screen style clock. */
val ClockFontFamily: FontFamily = roundedFamily(144f, 300, 400)
/** Medium weight, rounded, big optical size: like the stacked lock-screen clock. */
val StackClockFontFamily: FontFamily = roundedFamily(144f, 500)

private fun typographyFor(body: FontFamily, clock: TextStyle) = Typography(
    displayLarge = clock,
    headlineLarge = TextStyle(fontFamily = body, fontSize = 28.sp, color = PureWhite),
    headlineMedium = TextStyle(fontFamily = body, fontSize = 22.sp, color = PureWhite),
    titleMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = 16.sp, color = PureWhite),
    bodyLarge = TextStyle(fontFamily = body, fontSize = 18.sp, lineHeight = 24.sp, color = PureWhite),
    bodyMedium = TextStyle(fontFamily = body, fontSize = 15.sp, lineHeight = 20.sp, color = SubtextGrey),
    bodySmall = TextStyle(fontFamily = body, fontSize = 13.sp, lineHeight = 18.sp, color = SubtextGrey),
    labelMedium = TextStyle(fontFamily = body, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.8.sp, color = SubtextGrey),
)

private fun clockStyle(family: FontFamily, size: Int, weight: FontWeight = FontWeight.Normal, spacing: Float = -1f) =
    TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = size.sp,
        lineHeight = (size * 1.04f).sp,
        letterSpacing = spacing.sp,
        color = PureWhite,
    )

private fun typographyFor(style: LauncherStyle): Typography = when (style) {
    LauncherStyle.SOFT -> typographyFor(SystemFontFamily, clockStyle(ClockFontFamily, 112))
    // Dot matrix draws its own clock; this text clock style is only a fallback.
    LauncherStyle.DOT_MATRIX -> typographyFor(FontFamily.Monospace, clockStyle(FontFamily.Monospace, 88))
    LauncherStyle.MONO -> typographyFor(FontFamily.Monospace, clockStyle(FontFamily.Monospace, 92, FontWeight.Light, -4f))
    LauncherStyle.SERIF -> typographyFor(FontFamily.Serif, clockStyle(FontFamily.Serif, 108, FontWeight.Normal, -3f))
    LauncherStyle.STACK -> typographyFor(SystemFontFamily, clockStyle(StackClockFontFamily, 150, FontWeight(500), -2f))
}

private fun shapesFor(style: LauncherStyle): Shapes = when (style) {
    LauncherStyle.MONO -> Shapes(
        extraSmall = RoundedCornerShape(4.dp),
        small = RoundedCornerShape(6.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(10.dp),
        extraLarge = RoundedCornerShape(12.dp),
    )
    LauncherStyle.DOT_MATRIX -> Shapes(
        extraSmall = RoundedCornerShape(8.dp),
        small = RoundedCornerShape(12.dp),
        medium = RoundedCornerShape(16.dp),
        large = RoundedCornerShape(20.dp),
        extraLarge = RoundedCornerShape(24.dp),
    )
    else -> AppShapes
}

/**
 * The resolved look for the current style + background, read anywhere via [LocalLook].
 * [screen] is what full screens (home, search, settings) paint; [solid] is an opaque version
 * for small filled shapes such as ring nodes and dialogs.
 */
data class Look(
    val style: LauncherStyle,
    val background: BackgroundChoice,
    val ringMode: RingMode,
    val screen: Color,
    val solid: Color,
    val overlay: Color,
    val dotted: Boolean,
)

fun lookFor(appearance: Appearance): Look {
    val bg = appearance.background
    val solid = if (bg == BackgroundChoice.WALLPAPER) PureBlack else Color(bg.argb)
    return Look(
        style = appearance.style,
        background = bg,
        ringMode = appearance.ringMode,
        // Wallpaper: home is see-through; other screens dim the wallpaper heavily for legibility.
        screen = if (bg == BackgroundChoice.WALLPAPER) Color.Transparent else solid,
        solid = solid,
        overlay = if (bg == BackgroundChoice.WALLPAPER) PureBlack.copy(alpha = 0.82f) else solid,
        dotted = appearance.style == LauncherStyle.DOT_MATRIX,
    )
}

val LocalLook = staticCompositionLocalOf { lookFor(Appearance()) }

/**
 * A hairline outline in the current style: solid normally, a row of round dots in the
 * Dot matrix style.
 */
fun Modifier.styledOutline(look: Look, shape: Shape, color: Color = LineGrey, width: Dp = 1.dp): Modifier =
    if (!look.dotted) {
        border(BorderStroke(width, color), shape)
    } else {
        drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            val dot = 2.dp.toPx()
            drawOutline(
                outline = outline,
                // Dots need a little more contrast than a solid hairline to read as a line.
                color = if (color == LineGrey) SubtextGrey.copy(alpha = 0.55f) else color,
                style = Stroke(
                    width = dot,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(0f, dot * 3.2f), 0f),
                ),
            )
        }
    }

/**
 * Every Material 3 surface/container role is pinned to pure black, and the surface tint is
 * transparent, so no component (dialogs, sliders, text fields, menus) can pick up a tonal
 * grey or elevation tint.
 */
private val AppColorScheme = darkColorScheme(
    primary = PureWhite,
    onPrimary = PureBlack,
    primaryContainer = PureBlack,
    onPrimaryContainer = PureWhite,
    inversePrimary = PureBlack,
    secondary = SubtextGrey,
    onSecondary = PureBlack,
    secondaryContainer = PureBlack,
    onSecondaryContainer = PureWhite,
    tertiary = SubtextGrey,
    onTertiary = PureBlack,
    tertiaryContainer = PureBlack,
    onTertiaryContainer = PureWhite,
    background = PureBlack,
    onBackground = PureWhite,
    surface = PureBlack,
    onSurface = PureWhite,
    surfaceVariant = PureBlack,
    onSurfaceVariant = SubtextGrey,
    surfaceTint = Color.Transparent,
    inverseSurface = PureWhite,
    inverseOnSurface = PureBlack,
    error = PureWhite,
    onError = PureBlack,
    errorContainer = PureBlack,
    onErrorContainer = PureWhite,
    outline = LineGrey,
    outlineVariant = LineGrey,
    scrim = PureBlack,
    surfaceBright = PureBlack,
    surfaceDim = PureBlack,
    surfaceContainer = PureBlack,
    surfaceContainerHigh = PureBlack,
    surfaceContainerHighest = PureBlack,
    surfaceContainerLow = PureBlack,
    surfaceContainerLowest = PureBlack,
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Shared motion: gentle, slightly bouncy springs. Compose scales these by the system animator scale. */
object Motion {
    fun <T> soft(): SpringSpec<T> = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
    fun <T> bouncy(): SpringSpec<T> = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
    fun <T> quick(): SpringSpec<T> = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)
    val softOffset: SpringSpec<IntOffset> = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
}

@Composable
fun FocusLauncherTheme(appearance: Appearance = Appearance(), content: @Composable () -> Unit) {
    val look = remember(appearance) { lookFor(appearance) }
    val typography = remember(appearance.style) { typographyFor(appearance.style) }
    val shapes = remember(appearance.style) { shapesFor(appearance.style) }
    CompositionLocalProvider(LocalLook provides look) {
        MaterialTheme(
            colorScheme = AppColorScheme.copy(
                background = look.solid,
                surface = look.solid,
                surfaceContainer = look.solid,
                surfaceContainerHigh = look.solid,
                surfaceContainerHighest = look.solid,
                surfaceContainerLow = look.solid,
                surfaceContainerLowest = look.solid,
                surfaceVariant = look.solid,
                surfaceBright = look.solid,
                surfaceDim = look.solid,
            ),
            typography = typography,
            shapes = shapes,
            content = content
        )
    }
}
