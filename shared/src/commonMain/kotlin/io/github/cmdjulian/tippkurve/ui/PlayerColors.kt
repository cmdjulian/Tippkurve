package io.github.cmdjulian.tippkurve.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cmdjulian.tippkurve.extraColors

/** In larger groups, colors could no longer be told apart. */
internal const val MAX_COLORED_PLAYERS = 6

/**
 * The same color for a player on all pages, by participant id. In large groups only the user and the leader have one.
 *
 * @param ids in the order of the ranking
 */
@Composable
internal fun playerColors(ids: List<String>, me: String?): Map<String, Color> {
    val palette = MaterialTheme.extraColors.players
    val others = ids.filter { it != me }
    val colored = if (ids.size <= MAX_COLORED_PLAYERS) others else others.take(1)
    val colors = colored.withIndex().associate { (index, id) -> id to palette[index % palette.size] }
    return if (me == null) colors else colors + (me to MaterialTheme.colorScheme.primary)
}

/** A player as a circle with two letters. */
@Composable
internal fun PlayerBadge(name: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier.size(20.dp).background(color, CircleShape).clearAndSetSemantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initials(name),
            color = MaterialTheme.colorScheme.surface,
            fontSize = 9.sp,
            lineHeight = 9.sp,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.Black,
            maxLines = 1,
        )
    }
}

internal fun initials(name: String): String {
    val words = name.split(' ', '-', '_', '.').filter { it.firstOrNull()?.isLetterOrDigit() == true }
    return if (words.size > 1) "${words.first().first()}${words.last().first()}".uppercase() else (words.firstOrNull() ?: name).take(2)
}
