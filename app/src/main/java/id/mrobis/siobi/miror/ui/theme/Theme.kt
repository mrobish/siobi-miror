package id.mrobis.siobi.miror.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF1E5D6B),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFCDE9EF),
    onPrimaryContainer = Color(0xFF0A2A32),
    secondary = Color(0xFF4B6268),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDCE8EB),
    onSecondaryContainer = Color(0xFF14272C),
    tertiary = Color(0xFF47644E),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF4F7F8),
    onBackground = Color(0xFF161D20),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF161D20),
    surfaceVariant = Color(0xFFE6EEF0),
    onSurfaceVariant = Color(0xFF445358),
    outline = Color(0xFFBAC7CB),
    outlineVariant = Color(0xFFD8E2E5),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFCE8E6),
    onErrorContainer = Color(0xFF410E0B)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF83C9D7),
    onPrimary = Color(0xFF052E37),
    primaryContainer = Color(0xFF184853),
    onPrimaryContainer = Color(0xFFD3EFF5),
    secondary = Color(0xFFB1C7CD),
    onSecondary = Color(0xFF1C3238),
    secondaryContainer = Color(0xFF334950),
    onSecondaryContainer = Color(0xFFD4E6EC),
    tertiary = Color(0xFFA7CBAF),
    onTertiary = Color(0xFF15341E),
    background = Color(0xFF0F1416),
    onBackground = Color(0xFFE1E8EA),
    surface = Color(0xFF161D20),
    onSurface = Color(0xFFE1E8EA),
    surfaceVariant = Color(0xFF232E32),
    onSurfaceVariant = Color(0xFFB5C4C9),
    outline = Color(0xFF46565B),
    outlineVariant = Color(0xFF2A363A),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF7D231E),
    onErrorContainer = Color(0xFFF9DEDC)
)

@Composable
fun SiobiMirorTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = Typography(),
        content = content
    )
}
