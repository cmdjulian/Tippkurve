package io.github.cmdjulian.tippkurve

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** [System] follows the setting of the device. */
enum class ThemeMode(internal val title: String) {
    System("Automatisch"),
    Light("Hell"),
    Dark("Dunkel"),
}

internal fun themeModeOf(name: String?): ThemeMode = ThemeMode.entries.find { it.name == name } ?: ThemeMode.System

private val LightColors = lightColorScheme(
    primary = Color(0xFFB31A00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFC01C00),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFF7D4E00),
    tertiary = Color(0xFF5A4A46),
    background = Color(0xFFE7E2E0),
    onBackground = Color(0xFF17110F),
    surface = Color(0xFFE7E2E0),
    onSurface = Color(0xFF17110F),
    surfaceVariant = Color.White,
    onSurfaceVariant = Color(0xFF51453F),
    outline = Color(0xFF857873),
    outlineVariant = Color(0xFFBDB3AF),
)

private val NightColors = darkColorScheme(
    primary = Color(0xFFFF6154),
    onPrimary = Color(0xFF3A0500),
    primaryContainer = Color(0xFFD62F22),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFFFC857),
    tertiary = Color(0xFFD5DCEB),
    background = Color(0xFF0D1220),
    onBackground = Color(0xFFF1F4FB),
    surface = Color(0xFF0D1220),
    onSurface = Color(0xFFF1F4FB),
    surfaceVariant = Color(0xFF1E2741),
    onSurfaceVariant = Color(0xFF9CA8C2),
    outline = Color(0xFF5D6A87),
    outlineVariant = Color(0xFF2A3550),
)

/** Colors the app needs beyond Material's roles. */
@Immutable
internal class ExtraColors(
    /** Stands out from the cards. */
    val tooltip: Color,
    /** Menus open on top of cards, where only a light theme shows their shadow. */
    val menu: Color,
    /** The menu at the side, on which other menus open. */
    val sideMenu: Color,
    /** The footballer behind everything, close to the background so that texts and cards stand out from it. */
    val motif: Color,
    /** Sets the cards apart from the background and the footballer on it. */
    val cardBorder: Color,
    val gain: Color,
    val loss: Color,
    /** Bars below the average, next to `primary` for those above it. */
    val weakBar: Color,
    /** Told apart from each other and from `primary`, which is always the user. */
    val players: List<Color>,
)

/** Highlights on red, which is equally dark in both themes. */
internal val highlightOnRed = Color(0xFFFFC857)

private val LightExtras = ExtraColors(
    tooltip = Color(0xFFFFEDE6),
    menu = Color.White,
    sideMenu = Color(0xFFF4F0EE),
    motif = Color(0xFFDCD6D3),
    cardBorder = Color(0xFFCFC6C2),
    gain = Color(0xFF1E7A3C),
    loss = Color(0xFFB3261E),
    weakBar = Color(0xFFDD8E7B),
    players = listOf(0xFFB87A00, 0xFF1B7FA6, 0xFF2E8B4F, 0xFF7C4DCC, 0xFFC2408F, 0xFF6E615D).map(::Color),
)

private val NightExtras = ExtraColors(
    tooltip = Color(0xFF33415F),
    menu = Color(0xFF2F3C5C),
    sideMenu = Color(0xFF192136),
    motif = Color(0xFF161D30),
    cardBorder = Color(0xFF313D5C),
    gain = Color(0xFF7ED99A),
    loss = Color(0xFFFF8A80),
    weakBar = Color(0xFFA32A20),
    players = listOf(0xFFFFC857, 0xFF7EC8E3, 0xFF7ED99A, 0xFFC9A2FF, 0xFFFF9FD0, 0xFFD5DCEB).map(::Color),
)

private val LocalExtraColors = staticCompositionLocalOf { NightExtras }

internal val MaterialTheme.extraColors: ExtraColors
    @Composable get() = LocalExtraColors.current

/** The chosen mode and how to change it, for the button that several screens show. */
internal class ThemeChoice(val mode: ThemeMode, val onSelect: (ThemeMode) -> Unit)

internal val LocalThemeChoice = staticCompositionLocalOf { ThemeChoice(ThemeMode.System) {} }

/** Filled buttons use the deep brand red, while `primary` stays readable as text and lines. */
@Composable
internal fun brandButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.primaryContainer,
    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
)

internal fun themeColors(dark: Boolean): ColorScheme = if (dark) NightColors else LightColors

@Composable
internal fun TippkurveTheme(choice: ThemeChoice, content: @Composable () -> Unit) {
    val dark = when (choice.mode) {
        ThemeMode.System -> isSystemInDarkTheme()
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    SystemAppearance(choice.mode, dark)
    CompositionLocalProvider(
        LocalThemeChoice provides choice,
        LocalExtraColors provides if (dark) NightExtras else LightExtras,
    ) {
        MaterialTheme(colorScheme = themeColors(dark), content = content)
    }
}

/** Adapts what the system draws around the app, such as the icons in the status bar. */
@Composable
internal expect fun SystemAppearance(mode: ThemeMode, dark: Boolean)
