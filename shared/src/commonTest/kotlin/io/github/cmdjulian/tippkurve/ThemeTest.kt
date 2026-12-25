package io.github.cmdjulian.tippkurve

import androidx.compose.ui.graphics.Color
import io.github.cmdjulian.tippkurve.login.css
import io.github.cmdjulian.tippkurve.login.loginPageStyleScript
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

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
        assertContains(loginPageStyleScript(themeColors(dark = false)), "background:#e7e2e0")
    }
}
