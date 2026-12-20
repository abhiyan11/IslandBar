package com.islandbar.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class IslandPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val glow: Color,
    val accent: Color,
    val ink: Color,
    val inkMuted: Color,
    val chip: Color,
    val chipBorder: Color,
    val statusInk: Color,
    val isDark: Boolean,
)

object IslandColors {
    val Camera = Color(0xFF34C759)
    val Mic = Color(0xFFFF9F0A)
    val Location = Color(0xFF0A84FF)
    val Danger = Color(0xFFFF3B30)
    val PillFill = Color(0xB3141414)
    val PillBorder = Color(0x40FFFFFF)
    val PillTint = Color(0x99141414)
}

private val DarkPalette = IslandPalette(
    bgTop = Color(0xFF07080B),
    bgBottom = Color(0xFF14161F),
    glow = Color(0x337C8CFF),
    accent = Color(0xFF8E9BFF),
    ink = Color(0xFFF5F5F7),
    inkMuted = Color(0x8CF5F5F7),
    chip = Color(0x12FFFFFF),
    chipBorder = Color(0x1AFFFFFF),
    statusInk = Color.White,
    isDark = true,
)

private val LightPalette = IslandPalette(
    bgTop = Color(0xFFF6F5F2),
    bgBottom = Color(0xFFE6E8F0),
    glow = Color(0x334B5BE0),
    accent = Color(0xFF4B5BE0),
    ink = Color(0xFF111216),
    inkMuted = Color(0x8C111216),
    chip = Color(0x0D111216),
    chipBorder = Color(0x14111216),
    statusInk = Color(0xFF111216),
    isDark = false,
)

val LocalPalette = compositionLocalOf { DarkPalette }

/** Theme switch cross-fades every colour over 500 ms; nothing animates while idle. */
@Composable
fun IslandBarTheme(dark: Boolean, content: @Composable () -> Unit) {
    val t = if (dark) DarkPalette else LightPalette
    val spec = tween<Color>(500)
    val palette = IslandPalette(
        bgTop = animateColorAsState(t.bgTop, spec, label = "bgTop").value,
        bgBottom = animateColorAsState(t.bgBottom, spec, label = "bgBottom").value,
        glow = animateColorAsState(t.glow, spec, label = "glow").value,
        accent = animateColorAsState(t.accent, spec, label = "accent").value,
        ink = animateColorAsState(t.ink, spec, label = "ink").value,
        inkMuted = animateColorAsState(t.inkMuted, spec, label = "inkMuted").value,
        chip = animateColorAsState(t.chip, spec, label = "chip").value,
        chipBorder = animateColorAsState(t.chipBorder, spec, label = "chipBorder").value,
        statusInk = animateColorAsState(t.statusInk, spec, label = "statusInk").value,
        isDark = dark,
    )
    val scheme = if (dark) darkColorScheme(primary = t.accent) else lightColorScheme(primary = t.accent)
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
