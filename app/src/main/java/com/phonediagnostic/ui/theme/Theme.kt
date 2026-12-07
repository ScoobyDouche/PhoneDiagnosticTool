package com.phonediagnostic.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF90CAF9),
    secondary = Color(0xFF80CBC4),
    tertiary = Color(0xFFCE93D8),
    background = Color(0xFF121212),
    surface = Color(0xFF1E1E1E)
)

/**
 * Light mode without pure white: a soft grey page with slightly lighter
 * off-white cards. Full #FFFFFF across the whole screen is glaring,
 * especially at high brightness.
 */
private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF1565C0),
    secondary = Color(0xFF00695C),
    tertiary = Color(0xFF6A1B9A),
    background = Color(0xFFE6E8EB),
    onBackground = Color(0xFF1B1C1F),
    surface = Color(0xFFE6E8EB),
    onSurface = Color(0xFF1B1C1F),
    surfaceVariant = Color(0xFFD9DDE2),
    onSurfaceVariant = Color(0xFF44474E),
    surfaceContainerLowest = Color(0xFFF2F3F5),
    surfaceContainerLow = Color(0xFFEFF1F3),
    surfaceContainer = Color(0xFFEAECEF),
    surfaceContainerHigh = Color(0xFFDFE2E6),
    surfaceContainerHighest = Color(0xFFD7DADF),
    outlineVariant = Color(0xFFC4C7CD)
)

/**
 * Wallpaper colours (Android 12+) are kept for accents, but their near-white
 * surfaces are toned down the same way as [LightColorScheme]: each surface
 * role is mixed toward a neutral grey so the page stops glaring while keeping
 * a hint of the wallpaper tint.
 */
private fun ColorScheme.softened(): ColorScheme {
    val grey = Color(0xFFC9CCD1)
    fun soft(c: Color, amount: Float) = lerp(c, grey, amount)
    val page = soft(surfaceContainer, 0.30f)
    return copy(
        background = page,
        surface = page,
        surfaceContainerLowest = soft(surfaceContainerLowest, 0.14f),
        surfaceContainerLow = soft(surfaceContainerLow, 0.16f),
        surfaceContainer = soft(surfaceContainer, 0.22f),
        surfaceContainerHigh = soft(surfaceContainerHigh, 0.30f),
        surfaceContainerHighest = soft(surfaceContainerHighest, 0.36f),
        surfaceVariant = soft(surfaceVariant, 0.20f)
    )
}

@Composable
fun PhoneDiagnosticTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context).softened()
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
