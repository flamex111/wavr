package com.music.bitchord.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.Typography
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
import com.music.bitchord.R
import com.music.bitchord.data.settings.AppFont

// Apple Music's signature red. No longer the primary accent, but kept for the
// spots (Replay's rank badge) that want that specific red regardless of theme.
val AccentRed = Color(0xFFFA2D48)

/**
 * wavr palette (Krishna's Doom reference): doom white, ivory, royal gold,
 * steel, obsidian. One palette for the whole app and the login — richer
 * than flat black-and-gold: ivory carries the light, steel carries the
 * chrome, royal gold is the accent, obsidian is the ground.
 */
val WavrDoomWhite = Color(0xFFFEFEFC)
val WavrIvory = Color(0xFFF3EAD8)
val WavrRoyalGold = Color(0xFFC9A227)
val WavrRoyalGoldBright = Color(0xFFE8C766)
val WavrSteel = Color(0xFF8A94A6)
val WavrSteelLight = Color(0xFFC7CEDA)
val WavrObsidian = Color(0xFF0B0B0E)

private val DarkColors = darkColorScheme(
    primary = WavrRoyalGoldBright,
    onPrimary = WavrObsidian,
    primaryContainer = Color(0xFF3A2E0E),
    onPrimaryContainer = WavrIvory,
    secondary = WavrSteelLight,
    onSecondary = WavrObsidian,
    secondaryContainer = Color(0xFF232833),
    onSecondaryContainer = WavrSteelLight,
    tertiary = WavrIvory,
    onTertiary = WavrObsidian,
    tertiaryContainer = Color(0xFF2E2A20),
    onTertiaryContainer = WavrIvory,
    error = Color(0xFFFF8A80),
    onError = WavrObsidian,
    errorContainer = Color(0xFF3A1712),
    onErrorContainer = Color(0xFFFFD9D2),
    background = WavrObsidian,
    onBackground = WavrDoomWhite,
    surface = Color(0xFF141419),
    onSurface = WavrDoomWhite,
    surfaceVariant = Color(0xFF1E2128),
    onSurfaceVariant = Color(0xFF9AA3B2),
    outline = Color(0xFF3A404C),
    outlineVariant = Color(0xFF262B34),
    inverseSurface = WavrIvory,
    inverseOnSurface = WavrObsidian,
    inversePrimary = Color(0xFF7A5C00),
    scrim = Color.Black,
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF7A5C00),
    onPrimary = WavrDoomWhite,
    primaryContainer = Color(0xFFF0DFAC),
    onPrimaryContainer = Color(0xFF3A2E0E),
    secondary = Color(0xFF4E5A6B),
    onSecondary = WavrDoomWhite,
    secondaryContainer = Color(0xFFDCE2EC),
    onSecondaryContainer = Color(0xFF232833),
    tertiary = WavrObsidian,
    onTertiary = WavrIvory,
    tertiaryContainer = WavrIvory,
    onTertiaryContainer = WavrObsidian,
    error = Color(0xFFB3261E),
    onError = WavrDoomWhite,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
    background = Color(0xFFF6F0E2),
    onBackground = WavrObsidian,
    surface = WavrDoomWhite,
    onSurface = WavrObsidian,
    surfaceVariant = Color(0xFFEDE4D0),
    onSurfaceVariant = Color(0xFF556274),
    outline = Color(0xFFB9AE94),
    outlineVariant = Color(0xFFDDD2B8),
    inverseSurface = WavrObsidian,
    inverseOnSurface = WavrIvory,
    inversePrimary = WavrRoyalGoldBright,
    scrim = Color.Black,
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
private val BitChordTypography = Typography(
    displayLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.W800, fontSize = 30.sp, letterSpacing = (-0.4).sp),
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
fun BitChordTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    font: AppFont = AppFont.DEFAULT,
    content: @Composable () -> Unit,
) {
    // Keep the window itself painted the theme background. The XML
    // windowBackground is fixed black; anything revealed past the
    // Compose root (overscroll, edge-to-edge insets, theme switch)
    // must match the page, never flash white/black against it.
    val view = LocalView.current
    val windowBackground = if (darkTheme) DarkColors.background else LightColors.background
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
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = when (font) {
            AppFont.DEFAULT -> BitChordTypography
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

