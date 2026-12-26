package io.github.cmdjulian.tippkurve.kicktipp

import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.exists
import kotlin.io.path.getPosixFilePermissions
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SessionFileTest {
    private val file = Files.createTempDirectory("tippkurve").resolve("data").resolve("session")
    private var now = 1000L

    private fun open() = SessionFile(file) { now }

    @Test
    fun survivesARestartAndIsPrivate() {
        open().update(listOf(SessionCookie("login", "a=b", 5000), SessionCookie("SESSION", "x", null)))
        assertEquals("login=a=b; SESSION=x", open().header())
        // On Windows, the folder of the user is private already.
        if ("posix" in file.fileSystem.supportedFileAttributeViews()) {
            assertEquals(PosixFilePermissions.fromString("rw-------"), file.getPosixFilePermissions())
        }
        now = 6000
        assertEquals(mapOf("SESSION" to "x"), open().cookies())
    }

    @Test
    fun followsTheServer() {
        val session = open()
        session.update(listOf(SessionCookie("login", "a", 5000), SessionCookie("SESSION", "x", null)))
        session.update(listOf(SessionCookie("login", "", null), SessionCookie("SESSION", "y", null)))
        assertEquals(mapOf("SESSION" to "y"), open().cookies())
        session.clear()
        assertFalse(file.exists())
        assertEquals("", open().header())
    }
}
