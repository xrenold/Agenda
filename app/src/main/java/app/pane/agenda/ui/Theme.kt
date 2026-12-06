package app.pane.agenda.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.pane.agenda.R

/** Pane's typeface. */
val Selawik = FontFamily(
    Font(R.font.selawik_light, FontWeight.Light),
    Font(R.font.selawik_semilight, FontWeight(350)),
    Font(R.font.selawik_regular, FontWeight.Normal),
    Font(R.font.selawik_semibold, FontWeight.SemiBold),
)

object Metro {
    val Black = Color.Black
    val Text = Color.White
    val Dim = Color(0xFF9A9A9A)
    val Faint = Color(0xFF3A3A3A)

    /** Pane's accent: Monet's accent1 600. */
    @Composable
    fun accent(): Color = colorResource(android.R.color.system_accent1_600)

    @Composable
    fun accentLight(): Color = colorResource(android.R.color.system_accent1_200)

    @Composable
    fun late(): Color = colorResource(android.R.color.system_accent3_300)

    val pivot = TextStyle(fontFamily = Selawik, fontWeight = FontWeight.Light, fontSize = 48.sp)
    val section = TextStyle(fontFamily = Selawik, fontWeight = FontWeight.Light, fontSize = 22.sp)
    val body = TextStyle(fontFamily = Selawik, fontWeight = FontWeight.Normal, fontSize = 17.sp)
    val small = TextStyle(fontFamily = Selawik, fontWeight = FontWeight.Normal, fontSize = 13.sp)
    val caps = TextStyle(fontFamily = Selawik, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, letterSpacing = 0.5.sp)
}

@Composable
fun MetroTheme(content: @Composable () -> Unit) {
    val scheme = dynamicDarkColorScheme(LocalContext.current).copy(
        background = Color.Black,
        surface = Color(0xFF101010),
        primary = Metro.accent(),
        onPrimary = Color.White,
    )
    MaterialTheme(colorScheme = scheme, content = content)
}
