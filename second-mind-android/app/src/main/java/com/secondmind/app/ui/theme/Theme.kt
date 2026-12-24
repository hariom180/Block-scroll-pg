package com.secondmind.app.ui.theme

import androidx.compose.runtime.compositionLocalOf
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.secondmind.app.data.local.ThemePreference
import com.secondmind.app.data.local.VaultCategories

data class VaultColors(
    val isDark: Boolean,
    val canvas: Color,
    val card: Color,
    val elev: Color,
    val glass: Color,
    val sheet: Color,
    val border: Color,
    val text: Color,
    val text2: Color,
    val pop: Color,
    val onPop: Color,
    val ai: Color,
    val aiText: Color,
    val mint: Color,
    val rec: Color,
    val skel: Color,
    val skel2: Color
)

val OledDarkColors = VaultColors(
    isDark = true,
    canvas = Color(0xFF09090D),
    card = Color(0xFF13131A),
    elev = Color(0xFF1C1C26),
    glass = Color(0xEB1C1C26),
    sheet = Color(0xFF15151E),
    border = Color(0xFF262635),
    text = Color(0xFFF4F4F8),
    text2 = Color(0xFF9A9AB0),
    pop = Color(0xFFC8F93B),
    onPop = Color(0xFF09090D),
    ai = Color(0xFF7C5CFF),
    aiText = Color(0xFFB9A6FF),
    mint = Color(0xFF34D399),
    rec = Color(0xFFFF4D6D),
    skel = Color(0xFF23232F),
    skel2 = Color(0xFF343446)
)

val ChalkLightColors = VaultColors(
    isDark = false,
    canvas = Color(0xFFF6F5F0),
    card = Color(0xFFFFFFFF),
    elev = Color(0xFFECEAE2),
    glass = Color(0xF0ECEAE2),
    sheet = Color(0xFFF6F5F0),
    border = Color(0xFFE2E0D6),
    text = Color(0xFF111116),
    text2 = Color(0xFF5A5A6E),
    pop = Color(0xFF111116),
    onPop = Color(0xFFC8F93B),
    ai = Color(0xFF6D28D9),
    aiText = Color(0xFF5B21B6),
    mint = Color(0xFF047857),
    rec = Color(0xFFE11D48),
    skel = Color(0xFFECEAE2),
    skel2 = Color(0xFFF8F7F3)
)

val LocalVaultColors = compositionLocalOf { OledDarkColors }

fun categoryColor(category: String): Color = when (category) {
    VaultCategories.TOOL -> Color(0xFF22D3EE)
    VaultCategories.APP -> Color(0xFFC8F93B)
    VaultCategories.SFX -> Color(0xFFA78BFA)
    VaultCategories.SONG -> Color(0xFFFF5C8A)
    VaultCategories.MOVIE -> Color(0xFF60A5FA)
    VaultCategories.STUDY -> Color(0xFFFBBF24)
    VaultCategories.PLACE -> Color(0xFF34D399)
    VaultCategories.PRODUCT -> Color(0xFFFB923C)
    VaultCategories.IDEA -> Color(0xFFC084FC)
    else -> Color(0xFF22D3EE)
}

fun categoryIcon(category: String): ImageVector = when (category) {
    VaultCategories.TOOL -> Icons.Rounded.Language
    VaultCategories.APP -> Icons.Rounded.Smartphone
    VaultCategories.SFX -> Icons.Rounded.GraphicEq
    VaultCategories.SONG -> Icons.Rounded.MusicNote
    VaultCategories.MOVIE -> Icons.Rounded.Movie
    VaultCategories.STUDY -> Icons.Rounded.MenuBook
    VaultCategories.PLACE -> Icons.Rounded.LocationOn
    VaultCategories.PRODUCT -> Icons.Rounded.ShoppingBag
    VaultCategories.IDEA -> Icons.Rounded.Lightbulb
    else -> Icons.Rounded.AutoAwesome
}

@Composable
fun SecondMindTheme(
    themePreference: ThemePreference,
    content: @Composable () -> Unit
) {
    val useDark = when (themePreference) {
        ThemePreference.OLED_DARK -> true
        ThemePreference.CHALK_LIGHT -> false
        ThemePreference.SYSTEM -> isSystemInDarkTheme()
    }
    val vColors = if (useDark) OledDarkColors else ChalkLightColors
    // Switching light/dark fades the colours instead of flipping them in one frame.
    val shownColors = vColors.animated()
    val m3Scheme = if (useDark) {
        darkColorScheme(
            primary = vColors.pop,
            onPrimary = vColors.onPop,
            secondary = vColors.ai,
            background = vColors.canvas,
            surface = vColors.card,
            onBackground = vColors.text,
            onSurface = vColors.text
        )
    } else {
        lightColorScheme(
            primary = vColors.pop,
            onPrimary = vColors.onPop,
            secondary = vColors.ai,
            background = vColors.canvas,
            surface = vColors.card,
            onBackground = vColors.text,
            onSurface = vColors.text
        )
    }

    CompositionLocalProvider(LocalVaultColors provides shownColors) {
        MaterialTheme(colorScheme = m3Scheme, content = content)
    }
}

@Composable
private fun animateThemeColor(target: Color): Color =
    animateColorAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
        label = "themeColor"
    ).value

@Composable
private fun VaultColors.animated(): VaultColors = VaultColors(
    isDark = isDark,
    canvas = animateThemeColor(canvas),
    card = animateThemeColor(card),
    elev = animateThemeColor(elev),
    glass = animateThemeColor(glass),
    sheet = animateThemeColor(sheet),
    border = animateThemeColor(border),
    text = animateThemeColor(text),
    text2 = animateThemeColor(text2),
    pop = animateThemeColor(pop),
    onPop = animateThemeColor(onPop),
    ai = animateThemeColor(ai),
    aiText = animateThemeColor(aiText),
    mint = animateThemeColor(mint),
    rec = animateThemeColor(rec),
    skel = animateThemeColor(skel),
    skel2 = animateThemeColor(skel2)
)
