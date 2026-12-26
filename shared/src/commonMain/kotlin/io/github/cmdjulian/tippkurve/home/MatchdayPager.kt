package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.unit.dp
import io.github.cmdjulian.tippkurve.ui.LocalKeyboardScroll
import io.github.cmdjulian.tippkurve.ui.shortcutPrefix
import kotlin.math.abs

/**
 * All matchdays next to each other, to swipe between them with a finger. The neighbours are already there when the
 * swipe begins. With a mouse the pages only change by [HomeState.overview], because sideways movements of a trackpad
 * happen by accident while scrolling.
 *
 * @param page gets the state as if its matchday was the open one
 */
@Composable
internal fun MatchdayPager(state: HomeState, onSelect: (Int) -> Unit, page: @Composable (HomeState) -> Unit) {
    val overview = state.overview ?: return
    val swipeable = shortcutPrefix == null
    val current by rememberUpdatedState(state)
    val select by rememberUpdatedState(onSelect)
    val pager = rememberPagerState(initialPage = overview.matchday - 1) {
        maxOf(current.overview?.lastMatchday ?: 0, current.overview?.matchday ?: 0)
    }
    // More than 0 while the pager follows a matchday that was chosen somewhere else.
    var following by remember { mutableIntStateOf(0) }
    var swipedTo by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(overview.matchday) {
        val target = overview.matchday - 1
        // The user may already be on the way to the next page.
        val isOwnChange = swipedTo == overview.matchday && pager.isScrollInProgress
        swipedTo = null
        if (isOwnChange || pager.currentPage == target) return@LaunchedEffect
        following++
        try {
            if (abs(pager.currentPage - target) == 1) pager.animateScrollToPage(target) else pager.scrollToPage(target)
        } finally {
            following--
        }
    }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage + 1 }.collect { matchday ->
            if (following == 0 && matchday != current.overview?.matchday) {
                swipedTo = matchday
                select(matchday)
            }
        }
    }

    val keyboardScroll = LocalKeyboardScroll.current
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxSize(),
        beyondViewportPageCount = if (swipeable) 1 else 0,
        verticalAlignment = Alignment.Top,
        userScrollEnabled = swipeable,
    ) { index ->
        val isOpen = index + 1 == overview.matchday
        val pageState = state.on(index + 1)
        // Keys must not scroll or select anything on a page that is out of sight.
        CompositionLocalProvider(LocalKeyboardScroll provides keyboardScroll.takeIf { isOpen }) {
            Box(Modifier.fillMaxSize().focusProperties { onEnter = { if (!isOpen) cancelFocusChange() } }.focusGroup()) {
                if (pageState == null) EmptyCards() else page(pageState)
            }
        }
    }
}

/** Stands in for a matchday that is still loading. */
@Composable
private fun EmptyCards() {
    Column(Modifier.fillMaxSize().padding(cardSpacing), verticalArrangement = Arrangement.spacedBy(cardSpacing)) {
        repeat(EMPTY_CARDS) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(112.dp)
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f), RoundedCornerShape(18.dp)),
            )
        }
    }
}

private const val EMPTY_CARDS = 5
