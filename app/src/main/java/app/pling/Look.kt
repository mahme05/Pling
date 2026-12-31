package app.pling

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

private val light = lightColorScheme(
    primary = Color(0xFF2446D8), onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE3FF), onPrimaryContainer = Color(0xFF0B1E78),
    background = Color(0xFFF1F4F8), onBackground = Color(0xFF14203A),
    surface = Color(0xFFF1F4F8), onSurface = Color(0xFF14203A),
    surfaceVariant = Color(0xFFE1E7F0), onSurfaceVariant = Color(0xFF50607C),
    surfaceContainerLow = Color.White, surfaceContainerHigh = Color.White,
    outline = Color(0xFF8391AA), outlineVariant = Color(0xFFD3DBE7),
)

private val dark = darkColorScheme(
    primary = Color(0xFF9DB0FF), onPrimary = Color(0xFF0A1C70),
    primaryContainer = Color(0xFF26367F), onPrimaryContainer = Color(0xFFDDE3FF),
    background = Color(0xFF0E1422), onBackground = Color(0xFFE6EBF5),
    surface = Color(0xFF0E1422), onSurface = Color(0xFFE6EBF5),
    surfaceVariant = Color(0xFF26304A), onSurfaceVariant = Color(0xFFA6B3CB),
    surfaceContainerLow = Color(0xFF182036), surfaceContainerHigh = Color(0xFF202A44),
    outline = Color(0xFF7685A3), outlineVariant = Color(0xFF2E3A57),
)

@Composable
fun PlingTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) dark else light, content = content)

/** Deep sounds are violet, the plain chime is teal, high sounds are orange. */
@Composable
fun Shape.color(): Color {
    val isDark = isSystemInDarkTheme()
    val deep = if (isDark) Color(0xFF9C8CFF) else Color(0xFF5B3FD6)
    val plain = if (isDark) Color(0xFF3CC9AE) else Color(0xFF0A8A76)
    val high = if (isDark) Color(0xFFFF9A62) else Color(0xFFD4531A)
    val t = (pitch / 7f).coerceIn(-1f, 1f)
    return if (t < 0) lerp(plain, deep, -t) else lerp(plain, high, t)
}

/** Draws a sound as a decaying wave: tighter is higher, shorter is quicker, taller is louder, repeats are rings. */
@Composable
fun Trace(shape: Shape, modifier: Modifier = Modifier) {
    val color = shape.color()
    Canvas(modifier) {
        val inset = 3.dp.toPx()
        val width = size.width - 2 * inset
        val mid = size.height / 2
        val amp = (mid - inset) * (0.25f + 0.75f * shape.volume)
        val length = 0.8f / shape.speed // as a share of the width, for one ring
        val waves = 9f * 2f.pow(shape.pitch / 12f)
        val total = length + 0.32f * (shape.rings - 1)
        val scale = if (total > 1f) 1f / total else 1f
        val path = Path().apply { moveTo(inset, mid) }
        val steps = 400
        for (i in 0..steps) {
            val x = i / steps.toFloat() * total
            val sinceStrike = x - 0.32f * minOf((x / 0.32f).toInt(), shape.rings - 1)
            val decay = exp(-3.5f * sinceStrike / length)
            path.lineTo(inset + x * scale * width, mid - amp * decay * sin(2 * PI * waves * sinceStrike).toFloat())
        }
        drawLine(color.copy(alpha = 0.25f), Offset(inset, mid), Offset(size.width - inset, mid), 1.dp.toPx())
        drawPath(path, color, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
