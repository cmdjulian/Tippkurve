package io.github.cmdjulian.tippkurve.login

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.brandButtonColors
import io.github.cmdjulian.tippkurve.ui.ThemeButton

@Composable
internal fun WelcomeScreen(onLogin: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(horizontal = 28.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ThemeButton(Modifier.align(Alignment.End))
        CurveHero(Modifier.fillMaxWidth().weight(1f).padding(vertical = 32.dp))
        Text("Tippkurve", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Black)
        Spacer(Modifier.height(12.dp))
        Text(
            "Deine Tipprunde. Jeder Spieltag. Jede Aufholjagd.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(40.dp))
        Button(
            onClick = onLogin,
            modifier = Modifier.fillMaxWidth().height(58.dp),
            shape = RoundedCornerShape(18.dp),
            colors = brandButtonColors(),
        ) {
            Text("Mit Kicktipp anmelden", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(16.dp))
        Text(
            "Inoffizielle App. Dein Passwort gibst du direkt bei Kicktipp ein.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Decorative standings curves, as fractions of the chart height from the bottom. */
private val HeroCurves = listOf(
    listOf(0.25f, 0.42f, 0.38f, 0.55f, 0.50f, 0.62f),
    listOf(0.35f, 0.30f, 0.52f, 0.48f, 0.70f, 0.74f),
    listOf(0.10f, 0.18f, 0.15f, 0.40f, 0.66f, 0.92f),
)

@Composable
private fun CurveHero(modifier: Modifier = Modifier) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(durationMillis = 1800, easing = FastOutSlowInEasing)) }
    val colors = MaterialTheme.colorScheme
    Canvas(modifier) {
        repeat(5) { line ->
            val y = size.height * line / 4
            drawLine(colors.outlineVariant, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
        }
        drawCurve(HeroCurves[0], colors.tertiary.copy(alpha = 0.55f), 3.dp.toPx(), progress.value)
        drawCurve(HeroCurves[1], colors.secondary.copy(alpha = 0.7f), 3.dp.toPx(), progress.value)
        drawCurve(HeroCurves[2], colors.primary, 6.dp.toPx(), progress.value)
    }
}

private fun DrawScope.drawCurve(values: List<Float>, color: Color, width: Float, progress: Float) {
    val inset = 14.dp.toPx()
    val measure = PathMeasure().apply {
        setPath(smoothPath(values, Size(size.width - inset, size.height)), forceClosed = false)
    }
    val end = measure.length * progress
    val visible = Path()
    measure.getSegment(0f, end, visible, startWithMoveTo = true)
    drawPath(visible, color, style = Stroke(width, cap = StrokeCap.Round))
    if (end > 0f) {
        val tip = measure.getPosition(end)
        drawCircle(color.copy(alpha = 0.2f), radius = width * 2.2f, center = tip)
        drawCircle(color, radius = width * 1.2f, center = tip)
    }
}

private fun smoothPath(values: List<Float>, size: Size): Path {
    val points = values.mapIndexed { index, value ->
        Offset(size.width * index / values.lastIndex, size.height * (1 - value))
    }
    return Path().apply {
        moveTo(points.first().x, points.first().y)
        points.zipWithNext().forEach { (from, to) ->
            val middle = (from.x + to.x) / 2
            cubicTo(middle, from.y, middle, to.y, to.x, to.y)
        }
    }
}
