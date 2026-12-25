package io.github.cmdjulian.tippkurve.home

import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.highlightOnRed
import io.github.cmdjulian.tippkurve.kicktipp.Community
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private val carouselBreakpoint = 600.dp
private val cardWidth = 380.dp
private const val WHEEL_PAUSE_MILLIS = 150L

/** [lastSlug] is the group the user comes from, which the carousel starts with. */
@Composable
internal fun CommunityPicker(state: HomeState, lastSlug: String?, onSelect: (Community) -> Unit) {
    if (state.communities.isEmpty()) {
        if (!state.loading) Message("In deinem Kicktipp-Profil wurde keine Tipprunde gefunden.")
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= carouselBreakpoint) {
            CommunityCarousel(state, lastSlug, onSelect)
        } else {
            CardGrid {
                fullLine { Text(QUESTION, style = MaterialTheme.typography.titleMedium) }
                items(state.communities) { community ->
                    Panel(Modifier.clickable { onSelect(community) }) {
                        Text(community.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        state.summaries[community.slug]?.let {
                            Text(
                                it.standing(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommunityCarousel(state: HomeState, lastSlug: String?, onSelect: (Community) -> Unit) {
    val communities = state.communities
    val pager = rememberPagerState(
        // Without a last group the middle one, so that there are cards on both sides.
        initialPage = communities.indexOfFirst { it.slug == lastSlug }.takeIf { it >= 0 } ?: ((communities.size - 1) / 2),
    ) { communities.size }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }

    fun scrollTo(page: Int) {
        if (page in communities.indices) scope.launch { pager.animateScrollToPage(page, animationSpec = spring(stiffness = 300f)) }
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(pager) {
        // Unlike a swipe, a mouse wheel or trackpad leaves the cards wherever it stops.
        snapshotFlow { pager.isScrollInProgress to pager.currentPageOffsetFraction }.collectLatest { (scrolling, offset) ->
            if (!scrolling && offset != 0f) {
                delay(WHEEL_PAUSE_MILLIS)
                scope.launch { pager.animateScrollToPage(pager.currentPage) }
            }
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (event.key) {
                    Key.DirectionLeft -> scrollTo(pager.targetPage - 1)
                    Key.DirectionRight -> scrollTo(pager.targetPage + 1)
                    Key.Enter, Key.NumPadEnter -> onSelect(communities[pager.targetPage])
                    else -> return@onKeyEvent false
                }
                true
            }
            .focusRequester(focus)
            .focusable(),
    ) {
        val cardHeight = (maxHeight - 170.dp).coerceIn(250.dp, 400.dp)
        val edge = (maxWidth - cardWidth) / 2
        // One side would always be empty with two cards, so they are centered as a pair.
        val pairShift = if (communities.size == 2) minOf(cardWidth / 2, edge - cardSpacing) else 0.dp
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(QUESTION, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxWidth().height(cardHeight),
                contentPadding = PaddingValues(horizontal = edge),
                pageSize = PageSize.Fixed(cardWidth),
                beyondViewportPageCount = 2,
                key = { communities[it].slug },
            ) { page ->
                val community = communities[page]
                CommunityCard(
                    community = community,
                    summary = state.summaries[community.slug],
                    modifier = Modifier.carouselCard(pager, page, pairShift),
                    onClick = { if (page == pager.currentPage) onSelect(community) else scrollTo(page) },
                )
            }
            if (communities.size > 1) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = { scrollTo(pager.targetPage - 1) }, enabled = pager.targetPage > 0) {
                        Text("‹ Zurück")
                    }
                    communities.indices.forEach { index ->
                        val color = with(MaterialTheme.colorScheme) { if (index == pager.targetPage) primary else onSurfaceVariant.copy(alpha = 0.4f) }
                        Box(Modifier.size(10.dp).clip(CircleShape).background(color).clickable { scrollTo(index) })
                    }
                    TextButton(
                        onClick = { scrollTo(pager.targetPage + 1) },
                        enabled = pager.targetPage < communities.lastIndex,
                    ) { Text("Weiter ›") }
                }
            }
        }
    }
}

/** The card in the middle stands in front, its neighbours turn away and fade out. */
private fun Modifier.carouselCard(pager: PagerState, page: Int, pairShift: Dp): Modifier = graphicsLayer {
    val offset = (page - pager.currentPage - pager.currentPageOffsetFraction).coerceIn(-2f, 2f)
    val distance = abs(offset)
    val scale = 1f - 0.13f * distance
    scaleX = scale
    scaleY = scale
    alpha = 1f - 0.4f * distance
    rotationY = -16f * offset
    translationX = pairShift.toPx() * (2 * (pager.currentPage + pager.currentPageOffsetFraction) - 1)
    cameraDistance = 14f
}

@Composable
private fun CommunityCard(community: Community, summary: CommunitySummary?, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val muted = colors.onPrimaryContainer.copy(alpha = 0.8f)
    Column(
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(colors.primaryContainer, MaterialTheme.extraColors.redCardEnd)))
            // Focus would scroll the card to the middle on press, so that the click then opens it.
            .focusProperties { canFocus = false }
            .clickable(onClick = onClick)
            .padding(28.dp),
    ) {
        Text(
            community.name,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            color = colors.onPrimaryContainer,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        if (summary != null) {
            summary.me?.let {
                Text("Platz", style = MaterialTheme.typography.titleMedium, color = muted)
                Text(
                    "${it.position}",
                    fontSize = 80.sp,
                    lineHeight = 84.sp,
                    fontWeight = FontWeight.Black,
                    color = colors.onPrimaryContainer,
                )
            }
            Text(
                summary.me?.let { "von ${summary.players} · ${it.totalPoints} Punkte" } ?: "${summary.players} Mitspieler",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = colors.onPrimaryContainer,
            )
            Spacer(Modifier.weight(1f))
            Text(summary.matchday, style = MaterialTheme.typography.bodyMedium, color = muted, maxLines = 1)
            summary.leader?.let {
                Text(
                    if (it == summary.me) "Du liegst vorn" else "Vorn: ${it.name} mit ${it.totalPoints} Punkten",
                    style = MaterialTheme.typography.bodyMedium,
                    color = highlightOnRed,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private fun CommunitySummary.standing(): String =
    me?.let { "Platz ${it.position} von $players · ${it.totalPoints} Punkte" } ?: "$players Mitspieler"

private const val QUESTION = "Welche Tipprunde möchtest du sehen?"
