package io.github.nikonytal.chegoume.ui.theme

import androidx.compose.material3.Typography
import io.github.nikonytal.chegoume.BodyFont
import io.github.nikonytal.chegoume.Lettering
import io.github.nikonytal.chegoume.lettering
import androidx.compose.ui.unit.sp

private val base = Typography()

fun appTypography(): Typography {
    val spacing = if (lettering == Lettering.Jakarta) 0.5.sp else 0.sp
    return Typography(
        bodyLarge = base.bodyLarge.copy(fontFamily = BodyFont, letterSpacing = spacing),
        bodyMedium = base.bodyMedium.copy(fontFamily = BodyFont),
        bodySmall = base.bodySmall.copy(fontFamily = BodyFont),
        labelLarge = base.labelLarge.copy(fontFamily = BodyFont),
    )
}
