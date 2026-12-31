package app.sounddownloader

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

/** Colours of the progress panel. It is a dark "display" in both themes, like the level meter of a recorder. */
object Panel {
    val background = Color(0xFF0B3A45)
    val text = Color(0xFFE9F4F3)
    val muted = Color(0xFFA5C4C8)
    val idle = Color(0xFF2F6370)
    val lit = Color(0xFFFFB547)
}

private val light = lightColorScheme(
    primary = Color(0xFF0B5563), onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE6E9), onPrimaryContainer = Color(0xFF06323B),
    secondary = Color(0xFF8A5300), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE2B8), onSecondaryContainer = Color(0xFF3D2500),
    background = Color(0xFFF3F6F5), onBackground = Color(0xFF14211F),
    surface = Color(0xFFF3F6F5), onSurface = Color(0xFF14211F),
    surfaceVariant = Color(0xFFE1E8E7), onSurfaceVariant = Color(0xFF4A5A59),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBFCFC),
    surfaceContainer = Color(0xFFEAF0EF), surfaceContainerHigh = Color(0xFFE4EBEA), surfaceContainerHighest = Color(0xFFDDE5E4),
    outline = Color(0xFF6F807F), outlineVariant = Color(0xFFC6D1D0),
    error = Color(0xFFB3261E), onError = Color.White, errorContainer = Color(0xFFF9DEDC), onErrorContainer = Color(0xFF5B1410),
)

private val dark = darkColorScheme(
    primary = Color(0xFF86D1DE), onPrimary = Color(0xFF00363F),
    primaryContainer = Color(0xFF0F4C59), onPrimaryContainer = Color(0xFFCFE6E9),
    secondary = Color(0xFFFFB95C), onSecondary = Color(0xFF472A00),
    secondaryContainer = Color(0xFF5E3B05), onSecondaryContainer = Color(0xFFFFE2B8),
    background = Color(0xFF0B1719), onBackground = Color(0xFFDFE8E7),
    surface = Color(0xFF0B1719), onSurface = Color(0xFFDFE8E7),
    surfaceVariant = Color(0xFF263638), onSurfaceVariant = Color(0xFFAFC0C0),
    surfaceContainerLowest = Color(0xFF132326), surfaceContainerLow = Color(0xFF11201F),
    surfaceContainer = Color(0xFF16272A), surfaceContainerHigh = Color(0xFF1C2F32), surfaceContainerHighest = Color(0xFF24383B),
    outline = Color(0xFF849696), outlineVariant = Color(0xFF34474A),
    error = Color(0xFFFFB4AB), onError = Color(0xFF690005), errorContainer = Color(0xFF7A1D17), onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) dark else light,
        typography = base.copy(
            titleLarge = base.titleLarge.copy(fontWeight = FontWeight.SemiBold),
            titleMedium = base.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            titleSmall = base.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        ),
        shapes = Shapes(small = RoundedCornerShape(10.dp), medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(22.dp)),
        content = content,
    )
}
