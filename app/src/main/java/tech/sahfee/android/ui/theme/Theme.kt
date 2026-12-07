package tech.sahfee.android.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val SahfeeBg = Color(0xFF050508)
val SahfeeSurface = Color(0xFF0E0E15)
val SahfeeSurfaceAlt = Color(0xFF171722)
val SahfeeEmerald = Color(0xFF10B981)
val SahfeeRed = Color(0xFFEF4444)
val SahfeeAmber = Color(0xFFF59E0B)
val SahfeeSky = Color(0xFF0EA5E9)
val SahfeeInk = Color(0xFFF4F4F6)
val SahfeeMuted = Color(0xFFA1A1AA)

private val SahfeeDarkColors = darkColorScheme(
    primary = SahfeeEmerald,
    onPrimary = Color(0xFF04130D),
    background = SahfeeBg,
    onBackground = SahfeeInk,
    surface = SahfeeSurface,
    onSurface = SahfeeInk,
    surfaceVariant = SahfeeSurfaceAlt,
    onSurfaceVariant = SahfeeMuted,
    error = SahfeeRed,
    onError = Color.White,
)

@Composable
fun SahfeeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = SahfeeDarkColors,
        content = content,
    )
}
