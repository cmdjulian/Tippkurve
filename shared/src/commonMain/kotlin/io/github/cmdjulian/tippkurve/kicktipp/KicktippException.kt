package io.github.cmdjulian.tippkurve.kicktipp

sealed class KicktippException(message: String) : Exception(message) {
    class NotLoggedIn : KicktippException("Deine Kicktipp-Sitzung ist abgelaufen.")
    class Unavailable(val status: Int) : KicktippException("Kicktipp antwortet gerade nicht (Status $status).")
    class TipsClosed : KicktippException("Die Tippzeit ist vorbei, nicht gespeichert.")
    class TipsNotSaved : KicktippException("Kicktipp hat den Tipp nicht übernommen.")
    class UnexpectedPage : KicktippException("Diese Kicktipp-Seite konnte nicht gelesen werden.")
}
