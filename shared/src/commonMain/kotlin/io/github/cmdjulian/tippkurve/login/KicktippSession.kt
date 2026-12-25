package io.github.cmdjulian.tippkurve.login

internal const val KICKTIPP_URL = "https://www.kicktipp.de"
internal const val KICKTIPP_LOGIN_URL = "$KICKTIPP_URL/info/profil/login"
internal const val LOGIN_COOKIE = "login"

/** Whether [host] is kicktipp.de itself or one of its subdomains. */
internal fun isKicktippHost(host: String?): Boolean {
    val normalized = host?.lowercase() ?: return false
    return normalized == "kicktipp.de" || normalized.endsWith(".kicktipp.de")
}

/** Kicktipp sets a non-empty `login` cookie once the user is signed in and clears it on logout. */
internal fun hasLoginCookie(cookies: Map<String, String>): Boolean = !cookies[LOGIN_COOKIE].isNullOrBlank()

/** Parses a `Cookie` header such as `a=1; b=2`. */
internal fun parseCookieHeader(header: String?): Map<String, String> =
    header.orEmpty()
        .split(';')
        .filter { '=' in it }
        .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim() }
