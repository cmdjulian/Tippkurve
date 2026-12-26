package io.github.cmdjulian.tippkurve.home

import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.cmdjulian.tippkurve.brandButtonColors
import io.github.cmdjulian.tippkurve.highlightOnRed
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage
import io.github.cmdjulian.tippkurve.ui.BackHandler
import io.github.cmdjulian.tippkurve.ui.ChevronButton
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs

private val maxCardWidth = 380.dp

/** How much of the neighbours a phone shows on each side, with the gap to them. */
private val peek = 36.dp
private const val WHEEL_PAUSE_MILLIS = 150L

/** The keys of the choice. The whole screen passes them on, so that they work wherever the focus is. */
internal class PickerKeys {
    var onKey: (KeyEvent) -> Boolean = { false }
}

/** [lastSlug] is the group the user comes from, which the carousel starts with. */
@Composable
internal fun CommunityPicker(state: HomeState, lastSlug: String?, keys: PickerKeys, onAddGroup: () -> Unit, onSelect: (Community) -> Unit) {
    if (state.communities.isEmpty()) {
        if (!state.loading) NoCommunity(keys, onAddGroup)
        return
    }
    val last = state.communities.find { it.slug == lastSlug }
    BackHandler(enabled = last != null) { last?.let(onSelect) }
    CommunityCarousel(state, lastSlug, keys, onSelect)
}

@Composable
private fun NoCommunity(keys: PickerKeys, onAddGroup: () -> Unit) {
    val add by rememberUpdatedState(onAddGroup)
    DisposableEffect(keys) {
        keys.onKey = { event -> (event.key == Key.Enter || event.key == Key.NumPadEnter).also { if (it) add() } }
        onDispose { keys.onKey = { false } }
    }
    // Scrollable, so that pull to refresh works here as well.
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Column(
                Modifier.fillParentMaxSize().padding(32.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Noch keine Tipprunde", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
                Text(
                    "Tritt einer Runde bei oder gründe deine eigene.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Button(onAddGroup, colors = brandButtonColors()) {
                    AppIconImage(AppIcon.Add, MaterialTheme.colorScheme.onPrimaryContainer, size = 20.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Neue Runde")
                }
            }
        }
    }
}

@Composable
private fun CommunityCarousel(state: HomeState, lastSlug: String?, keys: PickerKeys, onSelect: (Community) -> Unit) {
    val communities = state.communities
    val pager = rememberPagerState(
        // Without a last group the middle one, so that there are cards on both sides.
        initialPage = communities.indexOfFirst { it.slug == lastSlug }.takeIf { it >= 0 } ?: ((communities.size - 1) / 2),
    ) { communities.size }
    val scope = rememberCoroutineScope()

    fun scrollTo(page: Int) {
        if (page in communities.indices) scope.launch { pager.animateScrollToPage(page, animationSpec = spring(stiffness = 300f)) }
    }
    val select by rememberUpdatedState(onSelect)
    DisposableEffect(keys, communities) {
        keys.onKey = { event ->
            var isUsed = true
            when (event.key) {
                Key.DirectionLeft -> scrollTo(pager.targetPage - 1)

                Key.DirectionRight -> scrollTo(pager.targetPage + 1)

                // Back to where the user came from.
                Key.Escape -> communities.find { it.slug == lastSlug }?.let(select)

                Key.Enter, Key.NumPadEnter -> select(communities[pager.targetPage])

                else -> isUsed = false
            }
            isUsed
        }
        onDispose { keys.onKey = { false } }
    }
    LaunchedEffect(pager) {
        // Unlike a swipe, a mouse wheel or trackpad leaves the cards wherever it stops.
        snapshotFlow { pager.isScrollInProgress to pager.currentPageOffsetFraction }.collectLatest { (scrolling, offset) ->
            if (!scrolling && offset != 0f) {
                delay(WHEEL_PAUSE_MILLIS)
                scope.launch { pager.animateScrollToPage(pager.currentPage) }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cardHeight = (maxHeight - 170.dp).coerceIn(250.dp, 400.dp)
        val cardWidth = minOf(maxCardWidth, maxWidth - peek * 2)
        val edge = (maxWidth - cardWidth) / 2
        // One side would always be empty with two cards, so they are centered as a pair if both fit.
        val pairShift = if (communities.size == 2 && maxWidth >= cardWidth * 2) minOf(cardWidth / 2, edge - cardSpacing) else 0.dp
        Column(
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                "Welche Tipprunde?",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
            )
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
                    fade = { 0.4f * abs(pager.offsetOf(page)) },
                    modifier = Modifier.carouselCard(pager, page, pairShift),
                    onClick = { if (page == pager.currentPage) onSelect(community) else scrollTo(page) },
                )
            }
            if (communities.size > 1) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ChevronButton(
                        ChevronDirection.Left,
                        "Vorige Runde",
                        onClick = { scrollTo(pager.targetPage - 1) }.takeIf { pager.targetPage > 0 },
                    )
                    communities.indices.forEach { index ->
                        val color = with(MaterialTheme.colorScheme) { if (index == pager.targetPage) primary else onSurfaceVariant.copy(alpha = 0.4f) }
                        Box(Modifier.size(10.dp).clip(CircleShape).background(color).clickable { scrollTo(index) })
                    }
                    ChevronButton(
                        ChevronDirection.Right,
                        "Nächste Runde",
                        onClick = { scrollTo(pager.targetPage + 1) }.takeIf { pager.targetPage < communities.lastIndex },
                    )
                }
            }
        }
    }
}

private fun PagerState.offsetOf(page: Int): Float = (page - currentPage - currentPageOffsetFraction).coerceIn(-2f, 2f)

/** The card in the middle is the largest, all of them lie flat next to each other. */
private fun Modifier.carouselCard(pager: PagerState, page: Int, pairShift: Dp): Modifier = graphicsLayer {
    val offset = pager.offsetOf(page)
    val scale = 1f - 0.07f * abs(offset)
    scaleX = scale
    scaleY = scale
    translationX = pairShift.toPx() * (2 * (pager.currentPage + pager.currentPageOffsetFraction) - 1)
}

@Composable
private fun CommunityCard(community: Community, summary: CommunitySummary?, fade: () -> Float, modifier: Modifier, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val muted = colors.onPrimaryContainer.copy(alpha = 0.8f)
    Column(
        modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            // Instead of making the card transparent, which would let the football shine through.
            .drawWithContent {
                drawContent()
                drawRect(colors.background, alpha = fade())
            }
            .background(colors.primaryContainer)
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
