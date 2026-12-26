package io.github.cmdjulian.tippkurve

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import io.github.cmdjulian.tippkurve.login.css
import io.github.cmdjulian.tippkurve.login.loginPageStyleScript
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ThemeTest {
    @Test
    fun unknownModesFollowTheSystem() {
        assertEquals(ThemeMode.System, themeModeOf(null))
        assertEquals(ThemeMode.System, themeModeOf("Sepia"))
        ThemeMode.entries.forEach { assertEquals(it, themeModeOf(it.name)) }
    }

    @Test
    fun loginPageUsesTheThemeColors() {
        assertEquals("#00000a", Color(0xFF00000A).css())
        assertContains(loginPageStyleScript(themeColors(dark = true)), "background:#0d1220")
        assertContains(loginPageStyleScript(themeColors(dark = false)), "background:#f4f7fb")
    }

    @Test
    fun lightTextsAreReadable() {
        val colors = themeColors(dark = false)
        val extras = extraColors(dark = false)
        val areas = listOf(colors.background, colors.surfaceVariant, extras.sideMenu, extras.menu, extras.motif)
        val texts = listOf(colors.onSurface, colors.onSurfaceVariant, colors.primary, colors.secondary, extras.gain, extras.loss)
        texts.forEach { text -> areas.forEach { assertContrast(TEXT, text, it) } }
        // The points in the tooltip of a chart use `secondary`.
        listOf(colors.onSurface, colors.secondary).forEach { assertContrast(TEXT, it, extras.tooltip) }
        listOf(colors.onPrimaryContainer, extras.highlightOnRed).forEach { assertContrast(TEXT, it, colors.primaryContainer) }
        assertContrast(TEXT, colors.onSurface, extras.expected)
        assertContrast(TEXT, extras.gain, extras.gain.copy(alpha = 0.18f).compositeOver(colors.surfaceVariant))
    }

    @Test
    fun lightShapesStandOut() {
        val colors = themeColors(dark = false)
        val extras = extraColors(dark = false)
        listOf(colors.outline, extras.weakBar).forEach { assertContrast(SHAPE, it, colors.surfaceVariant) }
        // Lines on cards, and circles with letters in the color of the page.
        extras.players.forEach { player ->
            listOf(colors.surfaceVariant, colors.surface).forEach { assertContrast(TEXT, player, it) }
        }
    }

    @Test
    fun lightPlayersAreToldApart() {
        val players = extraColors(dark = false).players + themeColors(dark = false).primary
        players.forEachIndexed { index, color ->
            players.drop(index + 1).forEach { other ->
                assertTrue(distance(color, other) >= 0.12f, "${color.css()} looks like ${other.css()}")
            }
        }
    }

    /** As defined by WCAG. */
    private fun assertContrast(minimum: Float, color: Color, background: Color) {
        val (dark, light) = listOf(color.luminance(), background.luminance()).sorted()
        val contrast = (light + 0.05f) / (dark + 0.05f)
        assertTrue(contrast >= minimum, "${color.css()} on ${background.css()} only has $contrast")
    }

    /** How different two colors look. */
    private fun distance(a: Color, b: Color): Float {
        val (first, second) = listOf(a, b).map { it.convert(ColorSpaces.Oklab) }
        val differences = listOf(first.red - second.red, first.green - second.green, first.blue - second.blue)
        return sqrt(differences.map { it * it }.sum())
    }

    private companion object {
        const val TEXT = 4.5f

        /** Also enough for icons and large texts. */
        const val SHAPE = 3f
    }
}
