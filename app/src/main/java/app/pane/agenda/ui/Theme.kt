package app.pane.agenda.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.pane.agenda.R

/** The app's typeface (the widgets keep Pane's Selawik). */
val Outfit = FontFamily(
    Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_medium, FontWeight.Medium),
    Font(R.font.outfit_semibold, FontWeight.SemiBold),
)

private fun outfit(size: Int, weight: FontWeight = FontWeight.Normal, tracking: Double = -0.01, line: Int? = null) =
    TextStyle(
        fontFamily = Outfit,
        fontWeight = weight,
        fontSize = size.sp,
        letterSpacing = tracking.em,
        lineHeight = (line ?: (size * 1.3).toInt()).sp,
    )

/** Type scale from the design. */
object Type {
    val display = outfit(36, FontWeight.Medium, -0.02, 38)
    val headline = outfit(28, FontWeight.Medium, -0.02, 32)
    val title = outfit(22, FontWeight.Medium, -0.01)
    val section = outfit(15, FontWeight.SemiBold)
    val body = outfit(16)
    val bodyMedium = outfit(15, FontWeight.SemiBold)
    val label = outfit(14, FontWeight.SemiBold)
    val small = outfit(13)
    val smallBold = outfit(13, FontWeight.SemiBold)
    val tiny = outfit(12, FontWeight.SemiBold)
    val overline = outfit(14, FontWeight.Medium)
}

/** Fallback calendar colours (Agenda's own events use the primary colour). */
object CalColors {
    val work = Color(0xFF8AB4F8)
    val personal = Color(0xFF81C995)
}

@Composable
fun AgendaTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val scheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    val base = Typography()
    val typography = Typography(
        displaySmall = Type.display,
        headlineSmall = Type.headline,
        titleLarge = Type.title,
        titleMedium = Type.section,
        bodyLarge = Type.body,
        bodyMedium = Type.small,
        bodySmall = Type.small,
        labelLarge = Type.label,
        labelMedium = Type.tiny,
        labelSmall = base.labelSmall.copy(fontFamily = Outfit),
    )
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
