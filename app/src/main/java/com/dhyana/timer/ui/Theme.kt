package com.dhyana.timer.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.dhyana.timer.AppTheme

private fun dark(bg: Long, surface: Long, raised: Long, accent: Long, onAccent: Long, text: Long, muted: Long): ColorScheme =
    darkColorScheme(
        primary = Color(accent), onPrimary = Color(onAccent),
        primaryContainer = Color(accent).copy(alpha = 0.18f).compositeOver(Color(surface)), onPrimaryContainer = Color(accent),
        secondaryContainer = Color(raised), onSecondaryContainer = Color(text),
        background = Color(bg), onBackground = Color(text),
        surface = Color(bg), onSurface = Color(text),
        surfaceVariant = Color(raised), onSurfaceVariant = Color(muted),
        surfaceContainerLowest = Color(bg), surfaceContainerLow = Color(surface),
        surfaceContainer = Color(surface), surfaceContainerHigh = Color(raised), surfaceContainerHighest = Color(raised),
        outline = Color(muted).copy(alpha = 0.5f), outlineVariant = Color(raised),
    )

private fun Color.compositeOver(bg: Color): Color {
    val a = alpha
    return Color(red * a + bg.red * (1 - a), green * a + bg.green * (1 - a), blue * a + bg.blue * (1 - a), 1f)
}

fun schemeFor(t: AppTheme): ColorScheme = when (t) {
    AppTheme.NIGHT -> dark(0xFF000000, 0xFF0F0F12, 0xFF1C1B20, 0xFFE8B86D, 0xFF2A1C05, 0xFFEDE6DA, 0xFFA39C91)
    AppTheme.MIDNIGHT -> dark(0xFF0A0F24, 0xFF111833, 0xFF1C2448, 0xFFA9B9FF, 0xFF0F1A4A, 0xFFE6E9F7, 0xFF9AA2C4)
    AppTheme.FOREST -> dark(0xFF08130E, 0xFF0F1F17, 0xFF183024, 0xFF93D6AC, 0xFF07301A, 0xFFE3F0E7, 0xFF98B3A2)
    AppTheme.DAWN -> lightColorScheme(
        primary = Color(0xFFB0621C), onPrimary = Color.White,
        primaryContainer = Color(0xFFF6E2CC), onPrimaryContainer = Color(0xFF6B3A0E),
        secondaryContainer = Color(0xFFF1E8DC), onSecondaryContainer = Color(0xFF2E241B),
        background = Color(0xFFFBF6EE), onBackground = Color(0xFF2E241B),
        surface = Color(0xFFFBF6EE), onSurface = Color(0xFF2E241B),
        surfaceVariant = Color(0xFFEFE6D9), onSurfaceVariant = Color(0xFF7A6B5B),
        surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFFBF5),
        surfaceContainer = Color(0xFFF6EFE4), surfaceContainerHigh = Color(0xFFF1E8DC), surfaceContainerHighest = Color(0xFFEDE3D5),
        outline = Color(0xFFBFAE99), outlineVariant = Color(0xFFE3D7C6),
    )
}

@Composable
fun DhyanaTheme(theme: AppTheme, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = schemeFor(theme), content = content)
}

private fun icon(name: String, path: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(path), fill = SolidColor(Color.Black))
        .build()

object AppIcons {
    val Pause = icon("Pause", "M6,19h4V5H6v14zM14,5v14h4V5h-4z")
    val Stop = icon("Stop", "M6,6h12v12H6z")
    val Mic = icon(
        "Mic",
        "M12,14c1.66,0 2.99,-1.34 2.99,-3L15,5c0,-1.66 -1.34,-3 -3,-3S9,3.34 9,5v6c0,1.66 1.34,3 3,3z" +
            "M17.3,11c0,3 -2.54,5.1 -5.3,5.1S6.7,14 6.7,11H5c0,3.41 2.72,6.23 6,6.72V21h2v-3.28c3.28,-0.48 6,-3.3 6,-6.72h-1.7z",
    )
    val Lotus = icon(
        "Lotus",
        "M12,3C14.6,6 14.6,10.5 12,14C9.4,10.5 9.4,6 12,3Z" +
            "M11.2,14.3C7.8,13.7 5.2,10.6 5,7C8.1,7.8 10.6,10.4 11.2,14.3Z" +
            "M12.8,14.3C16.2,13.7 18.8,10.6 19,7C15.9,7.8 13.4,10.4 12.8,14.3Z" +
            "M5,16C9,18.8 15,18.8 19,16L19,17.4C15,20.2 9,20.2 5,17.4Z",
    )
}
