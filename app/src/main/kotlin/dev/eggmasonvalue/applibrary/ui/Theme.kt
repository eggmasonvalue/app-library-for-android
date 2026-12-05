package dev.eggmasonvalue.applibrary.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.res.Resources
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/**
 * The OS's own font choices: the families the platform's theme uses for headlines and body text
 * (`config_headlineFontFamily`, `config_bodyFontFamily`), falling back to sans-serif.
 */
object SystemFonts {
    val headline: String by lazy { config("config_headlineFontFamily") }
    val headlineMedium: String by lazy { config("config_headlineFontFamilyMedium", headline) }
    val body: String by lazy { config("config_bodyFontFamily") }

    private fun config(
        name: String,
        fallback: String = "sans-serif",
    ): String {
        val r = Resources.getSystem()
        val id = r.getIdentifier(name, "string", "android")
        return (if (id != 0) r.getString(id) else "").ifBlank { fallback }
    }
}

/**
 * Opacity of the `surfaceContainer` glass shared by the folder panel and card widgets. The panel
 * adds blur behind it; widgets can't.
 */
const val GLASS_TINT = 0.62f

/** Whether the home wallpaper wants dark text on it, as the launcher decides for its own labels. */
fun Context.wallpaperWantsDarkText(): Boolean {
    val colors = getSystemService(WallpaperManager::class.java).getWallpaperColors(WallpaperManager.FLAG_SYSTEM)
    return colors != null && colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
}

fun Context.colorScheme(dark: Boolean): ColorScheme = if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialExpressiveTheme(
        colorScheme = LocalContext.current.colorScheme(isSystemInDarkTheme()),
        motionScheme = MotionScheme.expressive(),
        typography = systemTypography,
        content = content,
    )
}

private fun device(name: String) =
    FontFamily(
        listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { Font(DeviceFontFamilyName(name), it) },
    )

/** Material's type scale in the OS families: headline family for display, headline and title-large; body family elsewhere. */
private val systemTypography: Typography by lazy {
    val heading = device(SystemFonts.headline)
    val body = device(SystemFonts.body)
    val t = Typography()

    fun TextStyle.h() = copy(fontFamily = heading)

    fun TextStyle.b() = copy(fontFamily = body)
    Typography(
        displayLarge = t.displayLarge.h(),
        displayMedium = t.displayMedium.h(),
        displaySmall = t.displaySmall.h(),
        headlineLarge = t.headlineLarge.h(),
        headlineMedium = t.headlineMedium.h(),
        headlineSmall = t.headlineSmall.h(),
        titleLarge = t.titleLarge.h(),
        titleMedium = t.titleMedium.b(),
        titleSmall = t.titleSmall.b(),
        bodyLarge = t.bodyLarge.b(),
        bodyMedium = t.bodyMedium.b(),
        bodySmall = t.bodySmall.b(),
        labelLarge = t.labelLarge.b(),
        labelMedium = t.labelMedium.b(),
        labelSmall = t.labelSmall.b(),
        displayLargeEmphasized = t.displayLargeEmphasized.h(),
        displayMediumEmphasized = t.displayMediumEmphasized.h(),
        displaySmallEmphasized = t.displaySmallEmphasized.h(),
        headlineLargeEmphasized = t.headlineLargeEmphasized.h(),
        headlineMediumEmphasized = t.headlineMediumEmphasized.h(),
        headlineSmallEmphasized = t.headlineSmallEmphasized.h(),
        titleLargeEmphasized = t.titleLargeEmphasized.h(),
        titleMediumEmphasized = t.titleMediumEmphasized.b(),
        titleSmallEmphasized = t.titleSmallEmphasized.b(),
        bodyLargeEmphasized = t.bodyLargeEmphasized.b(),
        bodyMediumEmphasized = t.bodyMediumEmphasized.b(),
        bodySmallEmphasized = t.bodySmallEmphasized.b(),
        labelLargeEmphasized = t.labelLargeEmphasized.b(),
        labelMediumEmphasized = t.labelMediumEmphasized.b(),
        labelSmallEmphasized = t.labelSmallEmphasized.b(),
    )
}
