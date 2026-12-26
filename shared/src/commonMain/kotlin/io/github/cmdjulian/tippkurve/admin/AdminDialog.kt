package io.github.cmdjulian.tippkurve.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.brandButtonColors
import io.github.cmdjulian.tippkurve.ui.AppDialog
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage

/** Asks before something that cannot be undone, and names what it is about. */
@Composable
internal fun AdminQuestionDialog(question: AdminQuestion, onAnswer: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    AppDialog(question.title, maxWidth = 460.dp, onDismiss = { onAnswer(false) }) {
        question.items.forEach { item ->
            Text(
                item,
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.surface).padding(12.dp),
                fontWeight = FontWeight.Bold,
            )
        }
        Text(question.text, color = colors.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), verticalAlignment = Alignment.CenterVertically) {
            TextButton({ onAnswer(false) }) { Text("Abbrechen", color = colors.onSurface) }
            Button({ onAnswer(true) }, colors = brandButtonColors()) {
                if (question.isDestructive) AppIconImage(AppIcon.Delete, colors.onPrimaryContainer, Modifier.padding(end = 8.dp), size = 18.dp)
                Text(question.confirm)
            }
        }
    }
}
