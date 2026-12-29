package io.github.nikonytal.chegoume

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat

enum class Lettering(val label: String, val hint: String) {
    Dots("Kanit y puntos", "Kanit, con los buses como en el panel"),
    Kanit("Kanit", "La misma letra en toda la app"),
    Jakarta("Jakarta", "La letra que tenía la app antes"),
}

var lettering by mutableStateOf(Lettering.Dots)

private class Faces(val body: FontFamily, val text: FontFamily, val title: FontFamily)

private val kanit = run {
    val medium = Font(R.font.kanit_medium, FontWeight.SemiBold); val bold = Font(R.font.kanit_semibold, FontWeight.Bold)
    Faces(FontFamily(Font(R.font.kanit_regular, FontWeight.Normal), Font(R.font.kanit_medium, FontWeight.Medium), medium, bold), FontFamily(medium), FontFamily(bold))
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private val jakarta = if (Build.VERSION.SDK_INT < 26) FontFamily.Default.let { Faces(it, it, it) } else {
    fun at(w: FontWeight) = Font(R.font.jakarta, w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight)))
    val semi = at(FontWeight.SemiBold); val bold = at(FontWeight.Bold)
    Faces(FontFamily(at(FontWeight.Normal), at(FontWeight.Medium), semi, bold), FontFamily(semi), FontFamily(bold))
}

private val dots = FontFamily(Font(R.font.puntos, FontWeight.Bold))

private val faces get() = if (lettering == Lettering.Jakarta) jakarta else kanit

val BodyFont get() = faces.body
val TextFont get() = faces.text
val TitleFont get() = faces.title
val LineFont get() = if (lettering == Lettering.Dots) dots else TitleFont

internal fun dotSize(line: String, size: Float) = (if (size > 15f) size * 0.8f else size) * (if (line.length == 4) 0.78f else 1f)

@Composable
fun LineText(line: String, color: Color, size: Float, modifier: Modifier = Modifier) {
    val s = if (lettering == Lettering.Dots) dotSize(line, size) else size
    Text(line, modifier, color = color, fontSize = s.sp, lineHeight = (s * 1.2f).sp, letterSpacing = 0.sp, fontFamily = LineFont, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
}

object LineInk {
    private var loaded: Lettering? = null
    private var face: Typeface = Typeface.DEFAULT_BOLD

    fun set(paint: Paint, c: Context) {
        val now = lettering
        if (loaded != now) {
            val id = when (now) { Lettering.Dots -> R.font.puntos; Lettering.Kanit -> R.font.kanit_semibold; Lettering.Jakarta -> R.font.jakarta }
            face = runCatching { ResourcesCompat.getFont(c, id) }.getOrNull() ?: Typeface.DEFAULT_BOLD
            loaded = now
        }
        if (Build.VERSION.SDK_INT >= 26) paint.fontVariationSettings = null
        paint.typeface = face
        if (Build.VERSION.SDK_INT >= 26 && now == Lettering.Jakarta) paint.fontVariationSettings = "'wght' 800"
    }
}
