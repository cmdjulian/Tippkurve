package io.github.cmdjulian.tippkurve.login

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class KicktippSessionTest {
    @Test
    fun anonymousVisitorIsNotLoggedIn() {
        assertFalse(hasLoginCookie(parseCookieHeader("kurzname=info; SESSION=abc")))
        assertFalse(hasLoginCookie(parseCookieHeader(null)))
    }

    @Test
    fun clearedLoginCookieIsNotLoggedIn() {
        assertFalse(hasLoginCookie(parseCookieHeader("SESSION=abc; login=")))
    }

    @Test
    fun loginCookieMeansLoggedIn() {
        assertTrue(hasLoginCookie(parseCookieHeader("SESSION=abc; login=token")))
    }

    @Test
    fun cookieValuesMayContainEqualsSigns() {
        assertEquals(mapOf("SESSION" to "abc=="), parseCookieHeader("SESSION=abc=="))
    }

    @Test
    fun onlyKicktippHostsAreAccepted() {
        assertTrue(isKicktippHost("www.kicktipp.de"))
        assertFalse(isKicktippHost("kicktipp.de.example.com"))
        assertFalse(isKicktippHost("notkicktipp.de"))
        assertFalse(isKicktippHost(null))
    }
}
