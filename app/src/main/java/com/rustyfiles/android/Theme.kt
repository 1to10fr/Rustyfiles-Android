package com.rustyfiles.android

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import android.app.Activity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Typography

/**
 * The colours of the desktop app (its charcoal theme: window, content and card greys, the ember
 * accent of the logo, a translucent accent for what is selected), so the phone looks like it.
 */
@Immutable
class RfColors(
    val dark: Boolean,
    val window: Color,
    val content: Color,
    val card: Color,
    val tile: Color,
    val tileHover: Color,
    val border: Color,
    val divider: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val accent: Color,
    val accentText: Color,
    val selection: Color,
    val danger: Color,
)

val DarkRf = RfColors(
    dark = true,
    window = Color(0xFF1B1C1F), content = Color(0xFF161719), card = Color(0xFF232428),
    tile = Color(0xFF2A2B30), tileHover = Color(0xFF2C2D32),
    border = Color(0x26FFFFFF), divider = Color(0x18FFFFFF),
    text = Color(0xFFE8E6E3), text2 = Color(0xFFB0ADA8), text3 = Color(0xFF85827D),
    accent = Color(0xFFFF6A1A), accentText = Color(0xFF2A1000),
    selection = Color(0x3DFF6A1A), danger = Color(0xFFFF7B72),
)

val LightRf = RfColors(
    dark = false,
    window = Color(0xFFEEECE9), content = Color(0xFFF8F7F5), card = Color(0xFFFFFFFF),
    tile = Color(0xFFF1EFEC), tileHover = Color(0xFFE2DED8),
    border = Color(0x332B2824), divider = Color(0x222B2824),
    text = Color(0xFF22201D), text2 = Color(0xFF55514B), text3 = Color(0xFF6B665F),
    accent = Color(0xFFC4500A), accentText = Color(0xFFFFFFFF),
    selection = Color(0x26C4500A), danger = Color(0xFFB3261E),
)

/** The desktop app's own fonts (SIL Open Font License): Inal Sans for the interface, Bricolage Grotesque for its name. */
val InalSans = FontFamily(
    Font(R.font.inal_sans_regular, FontWeight.Normal),
    Font(R.font.inal_sans_medium, FontWeight.Medium),
    Font(R.font.inal_sans_semibold, FontWeight.SemiBold),
    Font(R.font.inal_sans_semibold, FontWeight.Bold),
)
val Bricolage = FontFamily(
    Font(R.font.bricolage_semibold, FontWeight.Normal),
    Font(R.font.bricolage_semibold, FontWeight.SemiBold),
)

private fun inal(weight: FontWeight, size: Int, line: Int, spacing: Double = 0.0) =
    TextStyle(fontFamily = InalSans, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = spacing.sp)

val RfTypography = Typography(
    displaySmall = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontFamily = Bricolage, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.3).sp),
    titleLarge = inal(FontWeight.SemiBold, 20, 26),
    titleMedium = inal(FontWeight.SemiBold, 16, 22, 0.1),
    titleSmall = inal(FontWeight.Medium, 14, 20, 0.1),
    bodyLarge = inal(FontWeight.Normal, 15, 21, 0.1),
    bodyMedium = inal(FontWeight.Normal, 14, 20, 0.15),
    bodySmall = inal(FontWeight.Normal, 12, 16, 0.2),
    labelLarge = inal(FontWeight.Medium, 13, 18, 0.2),
    labelMedium = inal(FontWeight.Medium, 12, 16, 0.3),
    labelSmall = inal(FontWeight.Medium, 11, 14, 0.4),
)

val LocalRf = staticCompositionLocalOf { DarkRf }

object Rf {
    val colors: RfColors
        @Composable @ReadOnlyComposable get() = LocalRf.current
}

/** A colour for each kind of file, as small tinted tiles. */
fun kindColor(kind: Kind, c: RfColors): Color = when (kind) {
    Kind.FOLDER -> c.accent
    Kind.IMAGE -> if (c.dark) Color(0xFF3DD6C6) else Color(0xFF0B8F83)
    Kind.VIDEO -> if (c.dark) Color(0xFFA78BFA) else Color(0xFF6D4AE0)
    Kind.AUDIO -> if (c.dark) Color(0xFFF472B6) else Color(0xFFC2257D)
    Kind.TEXT -> c.text2
    Kind.CODE -> if (c.dark) Color(0xFF4ADE80) else Color(0xFF1B8A45)
    Kind.ARCHIVE -> if (c.dark) Color(0xFFF0A64A) else Color(0xFF9A5A00)
    Kind.PDF -> if (c.dark) Color(0xFFFF7B72) else Color(0xFFC62828)
    Kind.DOCUMENT -> if (c.dark) Color(0xFF60A5FA) else Color(0xFF1D5FBF)
    Kind.SHEET -> if (c.dark) Color(0xFF34D399) else Color(0xFF127A4B)
    Kind.SLIDES -> if (c.dark) Color(0xFFFB923C) else Color(0xFFB4530A)
    Kind.DATABASE -> if (c.dark) Color(0xFF22D3EE) else Color(0xFF0E7490)
    Kind.OTHER -> c.text3
}

@Composable
fun RustyTheme(content: @Composable () -> Unit) {
    val c = Look.colors(isSystemInDarkTheme())
    val scheme = if (c.dark) {
        darkColorScheme(
            primary = c.accent, onPrimary = c.accentText,
            primaryContainer = c.accent.copy(alpha = 0.30f).compositeOver(c.card), onPrimaryContainer = c.text,
            secondary = c.accent, onSecondary = c.accentText,
            background = c.content, onBackground = c.text,
            surface = c.card, onSurface = c.text,
            surfaceVariant = c.tile, onSurfaceVariant = c.text2,
            surfaceTint = Color.Transparent,
            surfaceContainer = c.card, surfaceContainerHigh = c.tileHover, surfaceContainerHighest = c.tileHover,
            surfaceContainerLow = c.window, surfaceContainerLowest = c.content,
            outline = c.text3, outlineVariant = c.divider, error = c.danger,
        )
    } else {
        lightColorScheme(
            primary = c.accent, onPrimary = c.accentText,
            primaryContainer = c.accent.copy(alpha = 0.18f).compositeOver(c.card), onPrimaryContainer = c.text,
            secondary = c.accent, onSecondary = c.accentText,
            background = c.content, onBackground = c.text,
            surface = c.card, onSurface = c.text,
            surfaceVariant = c.tile, onSurfaceVariant = c.text2,
            surfaceTint = Color.Transparent,
            surfaceContainer = c.card, surfaceContainerHigh = c.tileHover, surfaceContainerHighest = c.tileHover,
            surfaceContainerLow = c.window, surfaceContainerLowest = c.content,
            outline = c.text3, outlineVariant = c.divider, error = c.danger,
        )
    }
    val shapes = Shapes(
        extraSmall = RoundedCornerShape(6.dp),
        small = RoundedCornerShape(10.dp),
        medium = RoundedCornerShape(14.dp),
        large = RoundedCornerShape(18.dp),
        extraLarge = RoundedCornerShape(24.dp),
    )
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val ctl = WindowCompat.getInsetsController(window, view)
            ctl.isAppearanceLightStatusBars = !c.dark
            ctl.isAppearanceLightNavigationBars = !c.dark
        }
    }
    CompositionLocalProvider(LocalRf provides c) {
        MaterialTheme(colorScheme = scheme, shapes = shapes, typography = RfTypography, content = content)
    }
}
