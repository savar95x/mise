@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.core.view.WindowCompat

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** App theme preferences (prefs `ui`), observable so the theme switches immediately. */
object ThemePrefs {
    var pureBlack by mutableStateOf(false)
        private set
    var mode by mutableStateOf(ThemeMode.SYSTEM)
        private set
    private var loaded = false

    private fun p(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        pureBlack = p(ctx).getBoolean("pure_black", false)
        mode = ThemeMode.entries.firstOrNull { it.name == p(ctx).getString("theme", null) } ?: ThemeMode.SYSTEM
    }

    fun setPureBlack(ctx: Context, on: Boolean) {
        pureBlack = on
        p(ctx).edit().putBoolean("pure_black", on).apply()
    }

    fun setMode(ctx: Context, m: ThemeMode) {
        mode = m
        p(ctx).edit().putString("theme", m.name).apply()
    }

    /** Screenshots only. */
    fun force(mode: ThemeMode, pureBlack: Boolean) {
        loaded = true
        this.mode = mode
        this.pureBlack = pureBlack
    }
}


/*
 * Rivedi's own schemes (0.48), hand-picked, not seeded: the story cards' paper, ink and a touch of coral. Surfaces
 * carry no hue (warm paper and white in light, `Brand.Ink` and neutral greys in dark), primary is ink on light and
 * cream on dark (Log, Add, Save, selected chips and tabs), secondary and tertiary are the same neutral grey. Coral is
 * in the scheme only as the error colour: otherwise it's the accent ([Accent]), for scores, pins, the mic, waveforms,
 * insights and small highlights. The rules and every hex value are in DESIGN.md at the repo root. 0.47's coral-seeded tonal scheme tinted every surface pink and peach; don't seed again.
 */
/** Light mode's page: warm paper, very subtle, much nearer white than the placard's cream (0.49). */
internal val Paper = Color(0xFFFAF9F6)
private val InkText = Color(0xFF1A1A1C)

internal val RivediLight: ColorScheme = lightColorScheme(
    primary = Brand.Ink,
    onPrimary = Paper,
    primaryContainer = Color(0xFFE6E5E2),
    onPrimaryContainer = InkText,
    inversePrimary = Brand.Cream,
    secondary = Color(0xFF5C5C5F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9E8E5),
    onSecondaryContainer = InkText,
    tertiary = Color(0xFF5C5C5F),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE9E8E5),
    onTertiaryContainer = InkText,
    background = Paper,
    onBackground = InkText,
    surface = Paper,
    onSurface = InkText,
    surfaceVariant = Color(0xFFE9E8E5),
    onSurfaceVariant = Color(0xFF5C5C5F),
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFF2C2C2E),
    inverseOnSurface = Color(0xFFF2F1EE),
    // Errors are rare (a failed update, a failed search): the deeper coral, not a new red (0.49, DESIGN.md).
    error = Brand.CoralDeep,
    onError = Color.White,
    errorContainer = Color(0xFFE9E8E5),
    onErrorContainer = Brand.CoralDeep,
    outline = Color(0xFF8A8A8D),
    outlineVariant = Color(0xFFDAD9D6),
    scrim = Color.Black,
    surfaceBright = Color.White,
    surfaceDim = Color(0xFFE2E1DE),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFCFBF9),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color(0xFFEDECEA),
    surfaceContainerHighest = Color(0xFFE5E4E2),
)

private val CreamText = Color(0xFFEDEBE7)

internal val RivediDark: ColorScheme = darkColorScheme(
    primary = Brand.Cream,
    onPrimary = Brand.Ink,
    primaryContainer = Color(0xFF2E2E31),
    onPrimaryContainer = CreamText,
    inversePrimary = Brand.Ink,
    secondary = Color(0xFFB4B3B0),
    onSecondary = Color(0xFF1A1A1C),
    secondaryContainer = Color(0xFF2C2C2F),
    onSecondaryContainer = CreamText,
    tertiary = Color(0xFFB4B3B0),
    onTertiary = Color(0xFF1A1A1C),
    tertiaryContainer = Color(0xFF2C2C2F),
    onTertiaryContainer = CreamText,
    background = Brand.Ink,
    onBackground = CreamText,
    surface = Brand.Ink,
    onSurface = CreamText,
    surfaceVariant = Color(0xFF2C2C2F),
    onSurfaceVariant = Color(0xFFAAA9A6),
    surfaceTint = Color.Transparent,
    inverseSurface = CreamText,
    inverseOnSurface = Color(0xFF1A1A1C),
    error = Brand.Coral,
    onError = Brand.Ink,
    errorContainer = Color(0xFF2C2C2F),
    onErrorContainer = Brand.Coral,
    outline = Color(0xFF7C7C7F),
    outlineVariant = Color(0xFF3A3A3D),
    scrim = Color.Black,
    surfaceBright = Color(0xFF353538),
    surfaceDim = Brand.Ink,
    surfaceContainerLowest = Color(0xFF0A0A0B),
    surfaceContainerLow = Color(0xFF151517),
    surfaceContainer = Color(0xFF1B1B1E),
    surfaceContainerHigh = Color(0xFF252528),
    surfaceContainerHighest = Color(0xFF303033),
)

/**
 * The accent and the selected look, beside the scheme. With Rivedi's colours: coral for scores, pins and small
 * highlights (`Brand.Coral` for fills, icons and large text; `Brand.CoralDeep` for small text on light, for
 * contrast), and ink (cream on dark) for whatever is selected and for the main action. The signature moments (mic,
 * recording, waveforms, insights, story cards) use `Brand` directly. One look only since 0.50 (no dynamic colour).
 */
@androidx.compose.runtime.Immutable
class Accents(
    val fill: Color, val onFill: Color, val text: Color,
    val selected: Color, val onSelected: Color,
    val action: Color, val onAction: Color,
)

internal val LocalAccents = androidx.compose.runtime.staticCompositionLocalOf {
    Accents(Brand.Coral, Brand.Ink, Brand.CoralDeep, Brand.Ink, Paper, Brand.Ink, Paper)
}

object Accent {
    /** Fills, icons and large text: badges, pins. */
    val fill: Color @Composable get() = LocalAccents.current.fill
    /** Content on [fill]. */
    val onFill: Color @Composable get() = LocalAccents.current.onFill
    /** Small text in the accent: scores, highlight labels. */
    val text: Color @Composable get() = LocalAccents.current.text
    /** Selected chips, segments and tabs. */
    val selected: Color @Composable get() = LocalAccents.current.selected
    val onSelected: Color @Composable get() = LocalAccents.current.onSelected
    /** The main action (Log, Add): ink on light, cream on dark. */
    val action: Color @Composable get() = LocalAccents.current.action
    val onAction: Color @Composable get() = LocalAccents.current.onAction
}

/** Filter chips in the selected look (ink on light, cream on dark). */
@Composable
internal fun chipColors() = androidx.compose.material3.FilterChipDefaults.filterChipColors(
    selectedContainerColor = Accent.selected,
    selectedLabelColor = Accent.onSelected,
    selectedLeadingIconColor = Accent.onSelected,
    selectedTrailingIconColor = Accent.onSelected,
)

/** Segmented buttons in the selected look. */
@Composable
internal fun segmentColors() = androidx.compose.material3.SegmentedButtonDefaults.colors(
    activeContainerColor = Accent.selected,
    activeContentColor = Accent.onSelected,
)

/**
 * AMOLED variant of a dark scheme (same recipe as Aria, Minutia and Hiatus): page #000, raised containers pulled
 * most of the way to black.
 */
internal fun ColorScheme.pureBlack(): ColorScheme = copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceDim = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = lerp(Color.Black, surfaceContainerLow, 0.45f),
    surfaceContainer = lerp(Color.Black, surfaceContainer, 0.55f),
    surfaceContainerHigh = lerp(Color.Black, surfaceContainerHigh, 0.65f),
    surfaceContainerHighest = lerp(Color.Black, surfaceContainerHighest, 0.75f),
    surfaceVariant = lerp(Color.Black, surfaceVariant, 0.7f),
)

@Composable
internal fun isAppDark(): Boolean = when (ThemePrefs.mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/**
 * The chosen sans on every style, the Expressive "emphasized" ones too (0.52): the Expressive components use those,
 * and before they kept the system font.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private fun Typography.withFont(f: FontFamily): Typography {
    fun TextStyle.f() = copy(fontFamily = f)
    return copy(
        displayLarge = displayLarge.f(), displayMedium = displayMedium.f(), displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f(), headlineMedium = headlineMedium.f(), headlineSmall = headlineSmall.f(),
        titleLarge = titleLarge.f(), titleMedium = titleMedium.f(), titleSmall = titleSmall.f(),
        bodyLarge = bodyLarge.f(), bodyMedium = bodyMedium.f(), bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f(), labelMedium = labelMedium.f(), labelSmall = labelSmall.f(),
        displayLargeEmphasized = displayLargeEmphasized.f(), displayMediumEmphasized = displayMediumEmphasized.f(),
        displaySmallEmphasized = displaySmallEmphasized.f(), headlineLargeEmphasized = headlineLargeEmphasized.f(),
        headlineMediumEmphasized = headlineMediumEmphasized.f(), headlineSmallEmphasized = headlineSmallEmphasized.f(),
        titleLargeEmphasized = titleLargeEmphasized.f(), titleMediumEmphasized = titleMediumEmphasized.f(),
        titleSmallEmphasized = titleSmallEmphasized.f(), bodyLargeEmphasized = bodyLargeEmphasized.f(),
        bodyMediumEmphasized = bodyMediumEmphasized.f(), bodySmallEmphasized = bodySmallEmphasized.f(),
        labelLargeEmphasized = labelLargeEmphasized.f(), labelMediumEmphasized = labelMediumEmphasized.f(),
        labelSmallEmphasized = labelSmallEmphasized.f(),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RivediTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    ThemePrefs.load(ctx)
    Fonts.load(ctx)
    val dark = isAppDark()
    // One look only (0.50): Rivedi's own scheme on every phone. Dynamic colour was removed; nothing takes the
    // wallpaper's tones.
    val base = if (dark) RivediDark else RivediLight
    val scheme = if (dark && ThemePrefs.pureBlack) base.pureBlack() else base
    val accents = Accents(
        Brand.Coral, Brand.Ink, if (dark) Brand.Coral else Brand.CoralDeep,
        scheme.primary, scheme.onPrimary,
        scheme.primary, scheme.onPrimary,
    )
    val font = Fonts.fontFamily
    val typography = remember(font) { font?.let { Typography().withFont(it) } ?: Typography() }
    val activity = ctx as? android.app.Activity
    val view = LocalView.current
    SideEffect {
        activity?.window?.let { w ->
            w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(scheme.background.toArgb()))
            WindowCompat.getInsetsController(w, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
        typography = typography,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalAccents provides accents, content = content)
    }
}
