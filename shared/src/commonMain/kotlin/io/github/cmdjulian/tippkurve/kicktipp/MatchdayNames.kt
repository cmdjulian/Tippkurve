package io.github.cmdjulian.tippkurve.kicktipp

/** The names of all matchdays, because the last rounds of a tournament are called "Achtelfinale" or "Finale". */
internal class MatchdayNames(private val names: Map<Int, String> = emptyMap()) {
    fun of(matchday: Int): String = names[matchday]?.takeIf(String::isNotEmpty) ?: "$matchday. Spieltag"

    /** For the axis of a chart, where only a few letters have room. */
    fun short(matchday: Int): String = shortNames[of(matchday)] ?: "$matchday."

    /** After "für", such as "den 3. Spieltag" or "das Finale". */
    fun accusative(matchday: Int): String = of(matchday).let { name ->
        when {
            name.endsWith("Spieltag") -> "den $name"
            name.endsWith("finale", ignoreCase = true) -> "das $name"
            else -> "„$name“"
        }
    }

    private companion object {
        val shortNames = mapOf(
            "Sechzehntelfinale" to "1/16",
            "Achtelfinale" to "1/8",
            "Viertelfinale" to "1/4",
            "Halbfinale" to "1/2",
            "Finale" to "F",
        )
    }
}
