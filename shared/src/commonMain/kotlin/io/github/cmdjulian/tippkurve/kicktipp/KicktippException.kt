package io.github.cmdjulian.tippkurve.kicktipp

sealed class KicktippException(message: String) : Exception(message) {
    class NotLoggedIn : KicktippException("Deine Kicktipp-Sitzung ist abgelaufen.")
    class Unavailable(status: Int) : KicktippException("Kicktipp antwortet gerade nicht (Status $status).")
    class UnexpectedPage : KicktippException("Diese Kicktipp-Seite konnte nicht gelesen werden.")
}
