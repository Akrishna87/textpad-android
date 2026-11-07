package app.textpad.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.textpad.data.ThemeChoice

private val Indigo = Color(0xFF4F46E5)

private val LightColors = lightColorScheme(
    primary = Indigo,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE2E0FF),
    onPrimaryContainer = Color(0xFF14127A),
    secondaryContainer = Color(0xFFE5E1F9),
    background = Color(0xFFFCFAFF),
    surface = Color(0xFFFCFAFF),
    surfaceContainer = Color(0xFFF0EDF9),
    surfaceContainerHigh = Color(0xFFEAE7F4),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFC2C1FF),
    onPrimary = Color(0xFF211EA3),
    primaryContainer = Color(0xFF3A3AC4),
    onPrimaryContainer = Color(0xFFE2E0FF),
    background = Color(0xFF131318),
    surface = Color(0xFF131318),
    surfaceContainer = Color(0xFF1F1F25),
    surfaceContainerHigh = Color(0xFF2A292F),
)

@Composable
fun isDark(choice: ThemeChoice): Boolean = when (choice) {
    ThemeChoice.System -> isSystemInDarkTheme()
    ThemeChoice.Light -> false
    ThemeChoice.Dark -> true
}

@Composable
fun TextPadTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val dark = isDark(choice)
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = scheme, content = content)
}
