package com.islandbar.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val IslandGreen = Color(0xFF34C759)
val IslandBlue = Color(0xFF0A84FF)
val IslandAmber = Color(0xFFFF9F0A)
val IslandRed = Color(0xFFFF3B30)

enum class IslandThemeId(val label: String) {
    GLASS("Glass"),
    OBSIDIAN("Obsidian"),
    FROST("Frost"),
    MIDNIGHT("Midnight"),
    MOSS("Moss"),
    AMBER("Amber")
}

data class IslandPalette(
    val id: IslandThemeId,
    val isLight: Boolean,
    val gradientStops: List<Color>,
    val statusBarText: Color,
    val pillBackgroundLegacy: Color,
    val pillTintHaze: Color,
    val pillBorder: Color,
    val pillText: Color,
    val accent: Color,
    val primaryButtonBg: Color,
    val primaryButtonText: Color,
    val secondaryButtonBg: Color,
    val cameraColor: Color,
    val locationColor: Color,
    val micColor: Color
)

object IslandThemes {
    val all: List<IslandPalette> = listOf(
        IslandPalette(
            id = IslandThemeId.GLASS,
            isLight = false,
            gradientStops = listOf(Color(0xFF161C29), Color(0xFF1F2A3E), Color(0xFF0C1018)),
            statusBarText = Color(0xFFF8FAFC),
            pillBackgroundLegacy = Color(0x2EFFFFFF),
            pillTintHaze = Color(0x24FFFFFF),
            pillBorder = Color(0x5CFFFFFF),
            pillText = Color.White,
            accent = Color(0xFFE2E8F0),
            primaryButtonBg = Color(0xE0FFFFFF),
            primaryButtonText = Color(0xFF0B1120),
            secondaryButtonBg = Color(0x1FFFFFFF),
            cameraColor = IslandGreen,
            locationColor = Color(0xFF60A5FA),
            micColor = Color(0xFFFBBF24)
        ),
        IslandPalette(
            id = IslandThemeId.OBSIDIAN,
            isLight = false,
            gradientStops = listOf(Color(0xFF0D1118), Color(0xFF11151E), Color(0xFF090B0E)),
            statusBarText = Color.White,
            pillBackgroundLegacy = Color(0xB3141414),
            pillTintHaze = Color(0x99141414),
            pillBorder = Color(0x40FFFFFF),
            pillText = Color.White,
            accent = IslandBlue,
            primaryButtonBg = Color.White,
            primaryButtonText = Color(0xFF090B0E),
            secondaryButtonBg = Color(0x1AFFFFFF),
            cameraColor = IslandGreen,
            locationColor = IslandBlue,
            micColor = IslandAmber
        ),
        IslandPalette(
            id = IslandThemeId.FROST,
            isLight = true,
            gradientStops = listOf(Color(0xFFF6F8FB), Color(0xFFEAEEF4), Color(0xFFDFE5EE)),
            statusBarText = Color(0xFF111318),
            pillBackgroundLegacy = Color(0xDCF8FAFC),
            pillTintHaze = Color(0xADFFFFFF),
            pillBorder = Color(0x24111318),
            pillText = Color(0xFF111318),
            accent = Color(0xFF0066CC),
            primaryButtonBg = Color(0xFF111318),
            primaryButtonText = Color.White,
            secondaryButtonBg = Color(0x12111318),
            cameraColor = Color(0xFF1E9E42),
            locationColor = Color(0xFF0066CC),
            micColor = Color(0xFFD97706)
        ),
        IslandPalette(
            id = IslandThemeId.MIDNIGHT,
            isLight = false,
            gradientStops = listOf(Color(0xFF0D1B38), Color(0xFF0A1326), Color(0xFF050912)),
            statusBarText = Color(0xFFF4F7FC),
            pillBackgroundLegacy = Color(0xC70C1426),
            pillTintHaze = Color(0x9E0C1426),
            pillBorder = Color(0x4094C5FF),
            pillText = Color(0xFFF8FAFC),
            accent = Color(0xFF5AC8FA),
            primaryButtonBg = Color(0xFFF8FAFC),
            primaryButtonText = Color(0xFF070E1D),
            secondaryButtonBg = Color(0x215AC8FA),
            cameraColor = IslandGreen,
            locationColor = Color(0xFF5AC8FA),
            micColor = IslandAmber
        ),
        IslandPalette(
            id = IslandThemeId.MOSS,
            isLight = false,
            gradientStops = listOf(Color(0xFF0D1F18), Color(0xFF0A1511), Color(0xFF060A08)),
            statusBarText = Color(0xFFF2F7F4),
            pillBackgroundLegacy = Color(0xC70B1611),
            pillTintHaze = Color(0x9E0B1611),
            pillBorder = Color(0x3886EFAC),
            pillText = Color(0xFFF2F7F4),
            accent = IslandGreen,
            primaryButtonBg = Color(0xFFEBF8EF),
            primaryButtonText = Color(0xFF07140D),
            secondaryButtonBg = Color(0x2434C759),
            cameraColor = IslandGreen,
            locationColor = Color(0xFF38BDF8),
            micColor = Color(0xFFFBBF24)
        ),
        IslandPalette(
            id = IslandThemeId.AMBER,
            isLight = false,
            gradientStops = listOf(Color(0xFF1E140D), Color(0xFF140F0B), Color(0xFF0A0806)),
            statusBarText = Color(0xFFFBF7F2),
            pillBackgroundLegacy = Color(0xC718120D),
            pillTintHaze = Color(0x9E18120D),
            pillBorder = Color(0x38FDE0AB),
            pillText = Color(0xFFFBF7F2),
            accent = Color(0xFFF59E0B),
            primaryButtonBg = Color(0xFFFCF5EA),
            primaryButtonText = Color(0xFF140E08),
            secondaryButtonBg = Color(0x26F59E0B),
            cameraColor = IslandGreen,
            locationColor = Color(0xFF60A5FA),
            micColor = Color(0xFFF59E0B)
        )
    )

    fun byId(id: IslandThemeId): IslandPalette =
        all.firstOrNull { it.id == id } ?: all.first()
}

val LocalIslandPalette = staticCompositionLocalOf { IslandThemes.all.first() }

@Composable
fun IslandBarTheme(
    themeId: IslandThemeId = IslandThemeId.OBSIDIAN,
    content: @Composable () -> Unit
) {
    val palette = IslandThemes.byId(themeId)
    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.accent,
            secondary = palette.cameraColor,
            error = IslandRed,
            background = palette.gradientStops.first(),
            surface = palette.gradientStops.last(),
            onPrimary = Color.White,
            onBackground = palette.statusBarText,
            onSurface = palette.statusBarText
        )
    } else {
        darkColorScheme(
            primary = palette.accent,
            secondary = palette.cameraColor,
            error = IslandRed,
            background = palette.gradientStops.last(),
            surface = palette.gradientStops.first(),
            onPrimary = Color.White,
            onBackground = Color.White,
            onSurface = Color.White
        )
    }

    CompositionLocalProvider(LocalIslandPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
