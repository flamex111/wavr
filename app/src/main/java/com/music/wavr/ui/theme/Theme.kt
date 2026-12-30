package com.music.wavr.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.music.wavr.R
import com.music.wavr.data.settings.AppFont
import com.music.wavr.data.settings.AppSettings
import com.music.wavr.data.settings.PlayerTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue

// Apple Music's signature red. No longer the primary accent, but kept for the
// spots (Replay's rank badge) that want that specific red regardless of theme.
val AccentRed = Color(0xFFFA2D48)

/** wavr's own radii — without this every card/sheet fell back to stock
 *  Material 3 shapes, the main generic/BitChord-like read. */
val WavrShapes = Shapes(
    extraSmall = RoundedCornerShape(14.dp),
    small = RoundedCornerShape(18.dp),
    medium = RoundedCornerShape(26.dp),
    large = RoundedCornerShape(34.dp),
    extraLarge = RoundedCornerShape(42.dp),
)

/**
 * wavr palette (1.11.76, Krishna's opening animation): black fabric ground,
 * silver ink, ice accent. One palette for the whole app and the login, the
 * same colours the opening writes the wordmark in — silver carries the
 * light, ice is the accent, near-black is the ground. Album artwork keeps
 * its own colours; this is only the chrome around it.
 */
val WavrDoomWhite = Color(0xFFFEFEFC)
val WavrSilverWhite = Color(0xFFF2F5F9)
val WavrIce = Color(0xFF8FA5B8)
val WavrIceBright = Color(0xFFC9D6E2)
val WavrSteel = Color(0xFF8A94A6)
val WavrSteelLight = Color(0xFFC7CEDA)
val WavrObsidian = Color(0xFF050607)

// The black-gold names older screens still reference. They now resolve to
// the silver-ice palette, so every surface that asked for gold turns silver
// without each call site changing.
val WavrIvory = WavrSilverWhite
val WavrRoyalGold = WavrIce
val WavrRoyalGoldBright = WavrIceBright

// Premium glass tokens: one ice-silver material for the floating mini
// player, the nav pills and the onboarding sheet, so the three read as
// cut from the same sheet. Kept outside the colour schemes below —
// glass sits over artwork, not over the theme surface, so its tint and
// rim are fixed values rather than scheme roles.
object WavrGlass {
    /** Frost ink for glyphs and labels sitting on dark glass. */
    val contentDark = Color(0xFFF2F7FC)
    /** Ink for glyphs and labels sitting on light glass. */
    val contentLight = Color(0xFF0B1118)
    /** Dark glass body: blue-black, never neutral grey. */
    val tintDark = Color(0xFF0B1118)
    /** Light glass body: cold mist white. */
    val tintLight = Color(0xFFF4F8FC)
    /** The lit rim along a glass edge. */
    val edge = Color(0xFFDCE9F4).copy(alpha = 0.22f)
    val edgeWidth = 0.75.dp
    /** Selected-tab lift inside dark glass: ice, a step brighter than the bar. */
    val indicatorDark = Color(0xFFC9D6E2).copy(alpha = 0.20f)
    /** Selected-tab lift inside light glass. */
    val indicatorLight = Color.White.copy(alpha = 0.55f)
    /** Onboarding / login sheet body, translucent over the scene behind it. */
    val sheet = Color(0xFF0D131B)
    val sheetEdge = Color(0xFFC9D6E2).copy(alpha = 0.24f)
}

private val DarkColors = darkColorScheme(
    primary = WavrIceBright,
    onPrimary = WavrObsidian,
    primaryContainer = Color(0xFF1C2833).copy(alpha = 0.72f),
    onPrimaryContainer = Color(0xFFDCE7F0),
    secondary = WavrSteelLight,
    onSecondary = WavrObsidian,
    secondaryContainer = Color(0xFF202933).copy(alpha = 0.66f),
    onSecondaryContainer = WavrSteelLight,
    tertiary = WavrSilverWhite,
    onTertiary = WavrObsidian,
    tertiaryContainer = Color(0xFF232A32).copy(alpha = 0.66f),
    onTertiaryContainer = WavrSilverWhite,
    error = Color(0xFFFF8A80),
    onError = WavrObsidian,
    errorContainer = Color(0xFF3A1712),
    onErrorContainer = Color(0xFFFFD9D2),
    background = WavrObsidian,
    onBackground = WavrDoomWhite,
    surface = Color(0xFF0D1219).copy(alpha = 0.82f),
    onSurface = WavrDoomWhite,
    surfaceVariant = Color(0xFF18212C).copy(alpha = 0.66f),
    onSurfaceVariant = Color(0xFF9AA9B8),
    outline = Color(0xFF3D4B5C),
    outlineVariant = Color(0xFF5B7186).copy(alpha = 0.45f),
    inverseSurface = WavrSilverWhite,
    inverseOnSurface = WavrObsidian,
    inversePrimary = Color(0xFF4A6076),
    scrim = Color.Black,
    // Every container role named, so dialogs/sheets/menus never fall back
    // to stock Material grey-purple — the old BitChord-like read.
    surfaceDim = Color(0xFF05080C),
    surfaceBright = Color(0xFF243140),
    surfaceContainerLowest = Color(0xFF04070A),
    surfaceContainerLow = Color(0xFF0A1017).copy(alpha = 0.86f),
    surfaceContainer = Color(0xFF101823).copy(alpha = 0.88f),
    surfaceContainerHigh = Color(0xFF182330).copy(alpha = 0.90f),
    surfaceContainerHighest = Color(0xFF212E3E).copy(alpha = 0.92f),
    primaryFixed = WavrIceBright,
    primaryFixedDim = WavrIce,
    onPrimaryFixed = WavrObsidian,
    onPrimaryFixedVariant = Color(0xFF2C3E50),
    secondaryFixed = WavrSteelLight,
    secondaryFixedDim = WavrSteel,
    onSecondaryFixed = WavrObsidian,
    onSecondaryFixedVariant = Color(0xFF35424F),
    tertiaryFixed = WavrSilverWhite,
    tertiaryFixedDim = WavrSteelLight,
    onTertiaryFixed = WavrObsidian,
    onTertiaryFixedVariant = Color(0xFF3A4654),
)


// Light theme stays light — it is the user's setting — but in the same
// silver-ice family: mist ground, ice accent deep enough to read on it.
private val LightColors = lightColorScheme(
    primary = Color(0xFF4A6076),
    onPrimary = WavrDoomWhite,
    primaryContainer = Color(0xFFD8E2EC),
    onPrimaryContainer = Color(0xFF1C2833),
    secondary = Color(0xFF4E5A6B),
    onSecondary = WavrDoomWhite,
    secondaryContainer = Color(0xFFDCE2EC),
    onSecondaryContainer = Color(0xFF232833),
    tertiary = WavrObsidian,
    onTertiary = WavrSilverWhite,
    tertiaryContainer = WavrSilverWhite,
    onTertiaryContainer = WavrObsidian,
    error = Color(0xFFB3261E),
    onError = WavrDoomWhite,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFEEF2F6),
    onBackground = WavrObsidian,
    surface = WavrDoomWhite,
    onSurface = WavrObsidian,
    surfaceVariant = Color(0xFFE2E9F0),
    onSurfaceVariant = Color(0xFF556274),
    outline = Color(0xFF9AA9B8),
    outlineVariant = Color(0xFFCBD6E0),
    inverseSurface = WavrObsidian,
    inverseOnSurface = WavrSilverWhite,
    inversePrimary = WavrIceBright,
    scrim = Color.Black,
    surfaceDim = Color(0xFFDCE5EE),
    surfaceBright = WavrDoomWhite,
    surfaceContainerLowest = WavrDoomWhite,
    surfaceContainerLow = Color(0xFFF4F8FC),
    surfaceContainer = Color(0xFFEDF2F7),
    surfaceContainerHigh = Color(0xFFE3EBF2),
    surfaceContainerHighest = Color(0xFFD8E2EC),
    primaryFixed = Color(0xFFD8E2EC),
    primaryFixedDim = WavrIce,
    onPrimaryFixed = Color(0xFF1C2833),
    onPrimaryFixedVariant = Color(0xFF354A5E),
    secondaryFixed = Color(0xFFDCE2EC),
    secondaryFixedDim = WavrSteel,
    onSecondaryFixed = Color(0xFF232833),
    onSecondaryFixedVariant = Color(0xFF414D5C),
    tertiaryFixed = WavrSilverWhite,
    tertiaryFixedDim = WavrSteelLight,
    onTertiaryFixed = WavrObsidian,
    onTertiaryFixedVariant = Color(0xFF3A4654),
)

/**
 * SF Pro Display, the face Apple Music itself is set in, drawn one weight
 * lighter than it is asked for.
 *
 * Measured against Apple Music's own screens, every weight here came out a
 * cut heavier than the same text there: its titles are Semibold where these
 * asked for Bold, its metadata Medium where these asked for Semibold. The
 * shift is made once, in the family, so it reaches the type scale and every
 * weight set in place alike and keeps the steps between them: Heavy draws
 * Bold, Bold draws Semibold, Semibold draws Medium, Medium draws Regular.
 * Regular stays Regular — no lighter cut is bundled, and Apple's body text is
 * Regular too. A FontWeight in this app therefore names the step it sits at in
 * the scale, not the cut it draws.
 *
 * Compose synthesises nothing, so a weight outside these falls back to the
 * nearest one listed.
 */
val SFProDisplay = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_regular, FontWeight.W500),
    Font(R.font.sf_pro_display_medium, FontWeight.W600),
    Font(R.font.sf_pro_display_semibold, FontWeight.W700),
    Font(R.font.sf_pro_display_bold, FontWeight.W800),
)

/*
 * Letter spacing measured off Apple Music's own screens: the spacing the
 * bundled Display cut needs, at the weight it draws, to set a line to the
 * width Apple sets it. Apple sets text under 20pt in SF Pro Text, which is
 * spaced looser than Display, so the small sizes open up — about +0.25 to
 * +0.4 at 12 to 14 — and the spacing closes as the size grows, to just under
 * nothing for semibold titles at 18 to 24. The large titles had nothing to
 * measure against and follow the same trend.
 */
private val WavrTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 40.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.4).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.25).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.2).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = 0.05.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp, letterSpacing = 0.3.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp, letterSpacing = 0.25.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp, letterSpacing = 0.3.sp),
).withFamily(SFProDisplay)

/**
 * SF Pro Display as the app first shipped it, before [SFProDisplay] moved every
 * weight a cut lighter: each weight draws its own cut, Heavy included. Kept for
 * [AppFont.LEGACY].
 */
val SFProDisplayLegacy = FontFamily(
    Font(R.font.sf_pro_display_regular, FontWeight.W400),
    Font(R.font.sf_pro_display_medium, FontWeight.W500),
    Font(R.font.sf_pro_display_semibold, FontWeight.W600),
    Font(R.font.sf_pro_display_bold, FontWeight.W700),
    Font(R.font.sf_pro_display_heavy, FontWeight.W800),
)

// Heavy, tight typography — the original scale [AppFont.LEGACY] restores.
private val LegacyTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.8).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.7).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.W700, fontSize = 22.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.W700, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 16.sp, letterSpacing = (-0.2).sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.W400, fontSize = 16.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.W400, fontSize = 14.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.W600, fontSize = 12.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.W600, fontSize = 11.sp),
).withFamily(SFProDisplayLegacy)

/** Applies [family] to every style in the scale, so nothing is left on Roboto. */
private fun Typography.withFamily(family: FontFamily) = Typography(
    displayLarge = displayLarge.copy(fontFamily = family),
    displayMedium = displayMedium.copy(fontFamily = family),
    displaySmall = displaySmall.copy(fontFamily = family),
    headlineLarge = headlineLarge.copy(fontFamily = family),
    headlineMedium = headlineMedium.copy(fontFamily = family),
    headlineSmall = headlineSmall.copy(fontFamily = family),
    titleLarge = titleLarge.copy(fontFamily = family),
    titleMedium = titleMedium.copy(fontFamily = family),
    titleSmall = titleSmall.copy(fontFamily = family),
    bodyLarge = bodyLarge.copy(fontFamily = family),
    bodyMedium = bodyMedium.copy(fontFamily = family),
    bodySmall = bodySmall.copy(fontFamily = family),
    labelLarge = labelLarge.copy(fontFamily = family),
    labelMedium = labelMedium.copy(fontFamily = family),
    labelSmall = labelSmall.copy(fontFamily = family),
)

@Composable
fun WavrTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    content: @Composable () -> Unit,
) {
    // Keep the window itself painted the theme background. The XML
    // windowBackground is fixed black; anything revealed past the
    // Compose root (overscroll, edge-to-edge insets, theme switch)
    // must match the page, never flash white/black against it.
    val view = LocalView.current
    val playerTheme by AppSettings.playerTheme.collectAsState()
    val dotMatrix = playerTheme == PlayerTheme.DOT_MATRIX
    val windowBackground = if (dotMatrix) DotColors.background
        else if (darkTheme) DarkColors.background else LightColors.background
    SideEffect {
        if (!view.isInEditMode) {
            findWindow(view)?.setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(
                    android.graphics.Color.argb(
                        (windowBackground.alpha * 255).toInt(),
                        (windowBackground.red * 255).toInt(),
                        (windowBackground.green * 255).toInt(),
                        (windowBackground.blue * 255).toInt(),
                    ),
                ),
            )
        }
    }
    MaterialTheme(
        colorScheme = if (dotMatrix) DotColors else if (darkTheme) DarkColors else LightColors,
        shapes = WavrShapes,
        typography = when (font) {
            AppFont.DEFAULT -> WavrTypography
            AppFont.LEGACY -> LegacyTypography
        },
        content = content,
    )
}

/**
 * Draws the status and navigation bar glyphs dark or light.
 *
 * `enableEdgeToEdge()` decides this from the *system* dark-mode setting, which
 * is the wrong input the moment the in-app theme disagrees with it: Light theme
 * on a phone in dark mode left white icons on a white bar, invisible. The bars
 * have to follow the content the app is actually painting. The player supplies
 * its own stable light-icon value and paints contrast behind it; every other
 * surface follows the theme. Hence a parameter rather than reading it here.
 */
@Composable
fun SystemBarIcons(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = findWindow(view) ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = dark
            isAppearanceLightNavigationBars = dark
        }
    }
}

// Nothing dot-music palette: pure black ground, white ink, grey secondary,
// red accent. Applied app-wide while Dot Matrix is the player theme, so
// home/search/library/settings/sheets all read as one dot appearance.
private val DotColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF1C1C1E).copy(alpha = 0.62f),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFAEAEB2),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF1C1C1E),
    onSecondaryContainer = Color(0xFFAEAEB2),
    tertiary = Color(0xFFE60012),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF2A0A0D),
    onTertiaryContainer = Color.White,
    error = Color(0xFFE60012),
    onError = Color.White,
    errorContainer = Color(0xFF2A0A0D),
    onErrorContainer = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF141416).copy(alpha = 0.72f),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1E).copy(alpha = 0.55f),
    onSurfaceVariant = Color(0xFF8E8E93),
    outline = Color(0xFF38383A),
    outlineVariant = Color(0xFF242426),
    inverseSurface = Color.White,
    inverseOnSurface = Color.Black,
    inversePrimary = Color.Black,
    scrim = Color.Black,
    surfaceDim = Color.Black,
    surfaceBright = Color(0xFF2C2C2E),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF101012),
    surfaceContainer = Color(0xFF161618),
    surfaceContainerHigh = Color(0xFF1E1E20),
    surfaceContainerHighest = Color(0xFF2A2A2C),
)
