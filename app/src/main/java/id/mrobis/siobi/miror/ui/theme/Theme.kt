package id.mrobis.siobi.miror.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Tema netral terang/gelap. Satu-satunya aksen berwarna adalah teal pada
 * [primary] (tombol utama, status terpilih, tautan); latar, surface, dan
 * container lain sengaja abu-abu netral agar tampilan bersih dan tenang.
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF0E6E7E),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDDEEF1),
    onPrimaryContainer = Color(0xFF0B323B),
    secondary = Color(0xFF5B6066),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFECEDEF),
    onSecondaryContainer = Color(0xFF2B2E33),
    tertiary = Color(0xFF5B6066),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFECEDEF),
    onTertiaryContainer = Color(0xFF2B2E33),
    background = Color(0xFFF7F7F8),
    onBackground = Color(0xFF17181A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF17181A),
    surfaceVariant = Color(0xFFF0F0F2),
    onSurfaceVariant = Color(0xFF666B72),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFAFAFB),
    surfaceContainer = Color(0xFFF4F4F6),
    surfaceContainerHigh = Color(0xFFEEEEF0),
    surfaceContainerHighest = Color(0xFFE8E8EB),
    outline = Color(0xFFC9CCD1),
    outlineVariant = Color(0xFFE4E5E8),
    error = Color(0xFFB3261E),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFF9E3E1),
    onErrorContainer = Color(0xFF5F1410)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5EC8D3),
    onPrimary = Color(0xFF05323A),
    primaryContainer = Color(0xFF14424B),
    onPrimaryContainer = Color(0xFFCDEEF2),
    secondary = Color(0xFFB9BDC4),
    onSecondary = Color(0xFF2B2E33),
    secondaryContainer = Color(0xFF2A2C2F),
    onSecondaryContainer = Color(0xFFE3E5E8),
    tertiary = Color(0xFFB9BDC4),
    onTertiary = Color(0xFF2B2E33),
    tertiaryContainer = Color(0xFF2A2C2F),
    onTertiaryContainer = Color(0xFFE3E5E8),
    background = Color(0xFF101112),
    onBackground = Color(0xFFF2F3F4),
    surface = Color(0xFF1A1B1D),
    onSurface = Color(0xFFF2F3F4),
    surfaceVariant = Color(0xFF242628),
    onSurfaceVariant = Color(0xFFA7ABB1),
    surfaceContainerLowest = Color(0xFF0C0D0E),
    surfaceContainerLow = Color(0xFF161718),
    surfaceContainer = Color(0xFF1E1F21),
    surfaceContainerHigh = Color(0xFF26282A),
    surfaceContainerHighest = Color(0xFF2E3033),
    outline = Color(0xFF4A4D51),
    outlineVariant = Color(0xFF2E3033),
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
        typography = Typography(
            headlineSmall = TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                letterSpacing = (-0.3).sp
            ),
            titleLarge = TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 20.sp,
                lineHeight = 26.sp,
                letterSpacing = (-0.2).sp
            ),
            titleMedium = TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 17.sp,
                lineHeight = 23.sp,
                letterSpacing = (-0.1).sp
            ),
            titleSmall = TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp
            ),
            bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
            bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
            bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 19.sp),
            labelLarge = TextStyle(
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                lineHeight = 20.sp
            ),
            labelMedium = TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                lineHeight = 18.sp
            ),
            labelSmall = TextStyle(
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp
            )
        ),
        shapes = Shapes(
            extraSmall = RoundedCornerShape(8.dp),
            small = RoundedCornerShape(12.dp),
            medium = RoundedCornerShape(16.dp),
            large = RoundedCornerShape(20.dp),
            extraLarge = RoundedCornerShape(20.dp)
        ),
        content = content
    )
}
