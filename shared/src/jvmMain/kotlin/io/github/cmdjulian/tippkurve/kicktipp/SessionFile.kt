package io.github.cmdjulian.tippkurve.kicktipp

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.readLines
import kotlin.io.path.writeLines

/** [expiresAt] is in milliseconds since 1970, or null if Kicktipp did not limit it. */
internal data class SessionCookie(val name: String, val value: String, val expiresAt: Long?) {
    // Keeps the session out of logs.
    override fun toString(): String = "SessionCookie($name)"
}

/** Keeps Kicktipp's session across restarts, in a file that only the current user may read. */
internal class SessionFile(private val file: Path, private val now: () -> Long = System::currentTimeMillis) {
    private var cookies: Map<String, SessionCookie>? = null

    @Synchronized
    fun cookies(): Map<String, String> = load().values.filter { it.isValid() }.associate { it.name to it.value }

    fun header(): String = cookies().entries.joinToString("; ") { (name, value) -> "$name=$value" }

    /** An expired or empty cookie removes the stored one. */
    @Synchronized
    fun update(changes: List<SessionCookie>) {
        val previous = load()
        val updated = (previous + changes.associateBy(SessionCookie::name)).filterValues { it.isValid() }
        if (updated == previous) return
        cookies = updated
        save(updated.values)
    }

    @Synchronized
    fun clear() {
        cookies = emptyMap()
        file.deleteIfExists()
    }

    private fun SessionCookie.isValid() = value.isNotEmpty() && (expiresAt == null || expiresAt > now())

    private fun load(): Map<String, SessionCookie> = cookies ?: run {
        val lines = if (file.exists()) file.readLines() else emptyList()
        lines.mapNotNull { line ->
            val (name, expiresAt, value) = line.split('\t', limit = 3).takeIf { it.size == 3 } ?: return@mapNotNull null
            SessionCookie(name, value, expiresAt.toLongOrNull())
        }.associateBy(SessionCookie::name).also { cookies = it }
    }

    private fun save(cookies: Collection<SessionCookie>) {
        val directory = file.toAbsolutePath().parent.createDirectories()
        val posix = "posix" in file.fileSystem.supportedFileAttributeViews()
        val attributes = if (posix) {
            arrayOf(PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
        } else {
            emptyArray()
        }
        val temporary = Files.createTempFile(directory, "session", null, *attributes)
        temporary.writeLines(cookies.map { "${it.name}\t${it.expiresAt ?: ""}\t${it.value}" })
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
    }
}
