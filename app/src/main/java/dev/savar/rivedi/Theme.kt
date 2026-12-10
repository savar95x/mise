@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package dev.savar.rivedi

import android.content.Context
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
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
    /** Use the wallpaper's colours (dynamic colour, Android 12+) for the frame instead of Rivedi's own (0.47; off). */
    var wallpaper by mutableStateOf(false)
        private set
    private var loaded = false

    private fun p(ctx: Context) = ctx.getSharedPreferences("ui", Context.MODE_PRIVATE)

    fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        pureBlack = p(ctx).getBoolean("pure_black", false)
        mode = ThemeMode.entries.firstOrNull { it.name == p(ctx).getString("theme", null) } ?: ThemeMode.SYSTEM
        wallpaper = p(ctx).getBoolean("wallpaper", false)
    }

    fun setWallpaper(ctx: Context, on: Boolean) {
        wallpaper = on
        p(ctx).edit().putBoolean("wallpaper", on).apply()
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
    fun force(mode: ThemeMode, pureBlack: Boolean, wallpaper: Boolean = false) {
        loaded = true
        this.mode = mode
        this.pureBlack = pureBlack
        this.wallpaper = wallpaper
    }
}

/** Dynamic colour exists from Android 12. */
fun supportsWallpaperColours(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/*
 * Rivedi's own Material 3 schemes (0.47), seeded from the story cards' coral (`Brand.Coral`, #E2957A, hue 45°):
 * tonal ramps by CIE L* (Material's "tone") with Material 3's tone for every role. Primary at the coral's hue,
 * secondary the same hue muted, tertiary an analogous warm gold, neutrals barely tinted so surfaces read warm
 * (near-black in dark, off-white in light). Generated once and written out (scripts/scheme.py); don't hand-tweak
 * single roles, regenerate.
 */
internal val CoralLight: ColorScheme = lightColorScheme(
    primary = Color(0xFF8F4C35),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFDBCE),
    onPrimaryContainer = Color(0xFF331200),
    inversePrimary = Color(0xFFFFB59B),
    secondary = Color(0xFF76574C),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDBCF),
    onSecondaryContainer = Color(0xFF2E1509),
    tertiary = Color(0xFF616038),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFE8E5B6),
    onTertiaryContainer = Color(0xFF1E1C00),
    background = Color(0xFFFFF8F6),
    onBackground = Color(0xFF211A18),
    surface = Color(0xFFFFF8F6),
    onSurface = Color(0xFF211A18),
    surfaceVariant = Color(0xFFF2DED8),
    onSurfaceVariant = Color(0xFF53433E),
    surfaceTint = Color(0xFF8F4C35),
    inverseSurface = Color(0xFF362F2C),
    inverseOnSurface = Color(0xFFF9EFEB),
    error = Color(0xFFB12938),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD8),
    onErrorContainer = Color(0xFF410004),
    outline = Color(0xFF85736E),
    outlineVariant = Color(0xFFD6C3BC),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFFFFF8F6),
    surfaceContainer = Color(0xFFF6ECE8),
    surfaceContainerHigh = Color(0xFFF0E6E3),
    surfaceContainerHighest = Color(0xFFEAE0DD),
    surfaceContainerLow = Color(0xFFFCF2EE),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFE2D8D5),
)

internal val CoralDark: ColorScheme = darkColorScheme(
    primary = Color(0xFFFFB59B),
    onPrimary = Color(0xFF581D08),
    primaryContainer = Color(0xFF73341F),
    onPrimaryContainer = Color(0xFFFFDBCE),
    inversePrimary = Color(0xFF8F4C35),
    secondary = Color(0xFFE4BFB2),
    onSecondary = Color(0xFF452A20),
    secondaryContainer = Color(0xFF5D4036),
    onSecondaryContainer = Color(0xFFFFDBCF),
    tertiary = Color(0xFFCBC99B),
    onTertiary = Color(0xFF32320C),
    tertiaryContainer = Color(0xFF494922),
    onTertiaryContainer = Color(0xFFE8E5B6),
    background = Color(0xFF19120F),
    onBackground = Color(0xFFEAE0DD),
    surface = Color(0xFF19120F),
    onSurface = Color(0xFFEAE0DD),
    surfaceVariant = Color(0xFF53433E),
    onSurfaceVariant = Color(0xFFD6C3BC),
    surfaceTint = Color(0xFFFFB59B),
    inverseSurface = Color(0xFFEAE0DD),
    inverseOnSurface = Color(0xFF362F2C),
    error = Color(0xFFFFB3B0),
    onError = Color(0xFF680016),
    errorContainer = Color(0xFF920023),
    onErrorContainer = Color(0xFFFFDAD8),
    outline = Color(0xFF9F8D87),
    outlineVariant = Color(0xFF53433E),
    scrim = Color(0xFF000000),
    surfaceBright = Color(0xFF3F3835),
    surfaceContainer = Color(0xFF251E1C),
    surfaceContainerHigh = Color(0xFF302826),
    surfaceContainerHighest = Color(0xFF3B3331),
    surfaceContainerLow = Color(0xFF211A18),
    surfaceContainerLowest = Color(0xFF150C08),
    surfaceDim = Color(0xFF19120F),
)

/**
 * AMOLED variant of a dark scheme (same recipe as Aria, Minutia and Hiatus): page #000, raised containers pulled
 * most of the way to black but keeping a hint of the wallpaper hue.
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

private fun Typography.withFont(f: FontFamily): Typography {
    fun TextStyle.f() = copy(fontFamily = f)
    return Typography(
        displayLarge = displayLarge.f(), displayMedium = displayMedium.f(), displaySmall = displaySmall.f(),
        headlineLarge = headlineLarge.f(), headlineMedium = headlineMedium.f(), headlineSmall = headlineSmall.f(),
        titleLarge = titleLarge.f(), titleMedium = titleMedium.f(), titleSmall = titleSmall.f(),
        bodyLarge = bodyLarge.f(), bodyMedium = bodyMedium.f(), bodySmall = bodySmall.f(),
        labelLarge = labelLarge.f(), labelMedium = labelMedium.f(), labelSmall = labelSmall.f(),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RivediTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    ThemePrefs.load(ctx)
    Fonts.load(ctx)
    val dark = isAppDark()
    // Rivedi's own coral scheme by default, on every Android version (0.47). The wallpaper's colours only when asked,
    // and only for the frame: the signature moments use `Brand` directly, so they stay coral either way.
    val base = when {
        ThemePrefs.wallpaper && supportsWallpaperColours() -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> CoralDark
        else -> CoralLight
    }
    val scheme = if (dark && ThemePrefs.pureBlack) base.pureBlack() else base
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
        content = content,
    )
}
