package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.analytics.AnalyticsTab
import io.github.cmdjulian.tippkurve.brandButtonColors
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.Season
import io.github.cmdjulian.tippkurve.kicktipp.WebKicktippRepository
import io.github.cmdjulian.tippkurve.ui.ThemeButton
import kotlinx.coroutines.delay

private enum class HomeTab(val title: String) {
    Tips("Tipps"),
    Bonus("Bonus"),
    Ranking("Tabelle"),
    Analytics("Analytics"),
    Open("Offen"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    sessionKey: String,
    onLogout: () -> Unit,
    onSessionExpired: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = viewModel(key = sessionKey) { HomeViewModel(WebKicktippRepository(), Settings()) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(HomeTab.Tips) }
    // Nothing can be open in a finished season.
    val tabs = HomeTab.entries.filter { it != HomeTab.Open || state.season == null }
    val tab = if (selectedTab in tabs) selectedTab else HomeTab.Tips

    var lastSlug by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(state.community) { state.community?.let { lastSlug = it.slug } }

    LaunchedEffect(state.sessionExpired) { if (state.sessionExpired) onSessionExpired() }

    // The momentum of a trackpad gesture outlasts a quick refresh and would trigger the next one right away.
    var pullEnabled by remember { mutableStateOf(true) }
    LaunchedEffect(state.refreshing) {
        if (state.refreshing) {
            pullEnabled = false
        } else if (!pullEnabled) {
            delay(PULL_COOLDOWN_MILLIS)
            pullEnabled = true
        }
    }

    val openCounts = mapOf(HomeTab.Open to state.openTips, HomeTab.Bonus to state.openBonusTips)
    BoxWithConstraints(modifier) {
        val sidebar = maxWidth >= sidebarBreakpoint && state.community != null
        val sidePane = maxWidth >= sidePaneBreakpoint
        Row(Modifier.fillMaxSize()) {
            if (sidebar) {
                Sidebar(
                    state = state,
                    tabs = tabs,
                    selected = tab,
                    openCounts = openCounts,
                    onSelectTab = { selectedTab = it },
                    onSelectSeason = viewModel::selectSeason,
                    onRefresh = viewModel::refresh,
                    onChangeCommunity = { viewModel.selectCommunity(null) },
                    onLogout = onLogout,
                )
            }
            Column(Modifier.weight(1f)) {
                if (!sidebar) {
                    Header(state, onChangeCommunity = { viewModel.selectCommunity(null) }, onLogout = onLogout)
                    if (state.community != null) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { SeasonPicker(state, viewModel::selectSeason) }
                            ThemeButton(Modifier.padding(end = 8.dp))
                        }
                        Tabs(tabs, tab, openCounts, onSelect = { selectedTab = it })
                    }
                }
                PullToRefreshBox(
                    isRefreshing = state.refreshing,
                    onRefresh = viewModel::refresh,
                    enabled = pullEnabled,
                    modifier = Modifier.fillMaxWidth().weight(1f),
                ) {
                    HomeContent(state, tab, sidePane, lastSlug, viewModel)
                    if (state.loading && !state.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
                }
            }
        }
    }
}

@Composable
private fun HomeContent(
    state: HomeState,
    tab: HomeTab,
    sidePane: Boolean,
    lastSlug: String?,
    viewModel: HomeViewModel,
) {
    val overview = state.overview
    when {
        state.error != null -> Message(state.error, action = "Erneut versuchen", viewModel::refresh)

        state.community == null -> CommunityPicker(state, lastSlug, viewModel::selectCommunity)

        tab == HomeTab.Open -> OpenTipsTab(state)

        tab == HomeTab.Bonus -> BonusTab(state)

        tab == HomeTab.Analytics -> AnalyticsTab(state)

        overview != null -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            MatchdaySwitcher(overview, viewModel::selectMatchday)
            if (tab == HomeTab.Tips) {
                Row {
                    Box(Modifier.weight(1f)) { TipsTab(state, overview, viewModel.raceLoader) }
                    if (sidePane) {
                        RankingTab(
                            overview = overview,
                            participantId = state.me?.participantId,
                            modifier = Modifier.width(340.dp),
                            // The tips next to it already end with the same distance.
                            contentPadding = PaddingValues(top = cardSpacing, end = cardSpacing, bottom = cardSpacing),
                            onSelectMe = viewModel::selectParticipant,
                        )
                    }
                }
            } else {
                // Longer lines would only move the names away from their points.
                RankingTab(
                    overview = overview,
                    participantId = state.me?.participantId,
                    modifier = Modifier.widthIn(max = 760.dp),
                    onSelectMe = viewModel::selectParticipant,
                )
            }
        }
    }
}

/** Header, seasons and tabs in one column, for windows that are wider than high. */
@Composable
private fun Sidebar(
    state: HomeState,
    tabs: List<HomeTab>,
    selected: HomeTab,
    openCounts: Map<HomeTab, Int?>,
    onSelectTab: (HomeTab) -> Unit,
    onSelectSeason: (Season?) -> Unit,
    onRefresh: () -> Unit,
    onChangeCommunity: () -> Unit,
    onLogout: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.width(230.dp).fillMaxHeight().padding(start = cardSpacing, top = cardSpacing, bottom = cardSpacing)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(Modifier.padding(horizontal = 12.dp)) {
                Text(
                    state.community?.name.orEmpty(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                state.me?.let {
                    Text(it.name, Modifier.padding(top = 4.dp), color = colors.primary, fontWeight = FontWeight.Bold)
                    Text(
                        "Platz ${it.position} · ${it.totalPoints} Punkte",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            SeasonPicker(state, onSelectSeason, Modifier)
            tabs.forEach { tab ->
                val isSelected = tab == selected
                val open = openCounts[tab] ?: 0
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) colors.primaryContainer else Color.Transparent)
                        .selectable(selected = isSelected, role = Role.Tab) { onSelectTab(tab) }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val color = if (isSelected) colors.onPrimaryContainer else colors.onSurface
                    Text(tab.title, color = color, fontWeight = if (isSelected) FontWeight.Black else FontWeight.Medium)
                    if (open > 0) Text("$open", color = if (isSelected) color else colors.secondary, fontWeight = FontWeight.Bold)
                }
            }
            Column(Modifier.padding(top = 16.dp)) {
                // A mouse cannot pull down to refresh.
                TextButton(onClick = onRefresh, enabled = !state.refreshing) { Text("Aktualisieren") }
                if (state.communities.size > 1) TextButton(onClick = onChangeCommunity) { Text("Runde wechseln") }
                TextButton(onClick = onLogout) { Text("Abmelden") }
            }
        }
        // Always at the bottom, even if everything above has to scroll. Moved so that the icon lines up with the texts.
        ThemeButton(Modifier.offset(x = (-2).dp))
    }
}

@Composable
private fun Header(state: HomeState, onChangeCommunity: () -> Unit, onLogout: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                state.community?.name ?: "Tippkurve",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            state.me?.let {
                Text(
                    "${it.name} · Platz ${it.position} · ${it.totalPoints} Punkte",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // With a group its name needs the room, so the button moves to the next line.
        if (state.community == null) ThemeButton()
        if (state.community != null && state.communities.size > 1) {
            TextButton(onClick = onChangeCommunity) { Text("Wechseln") }
        }
        TextButton(onClick = onLogout) { Text("Abmelden") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Tabs(
    tabs: List<HomeTab>,
    selected: HomeTab,
    openCounts: Map<HomeTab, Int?>,
    onSelect: (HomeTab) -> Unit,
) {
    PrimaryScrollableTabRow(
        selectedTabIndex = tabs.indexOf(selected),
        modifier = Modifier.padding(vertical = 8.dp),
        containerColor = Color.Transparent,
        edgePadding = 8.dp,
        minTabWidth = 72.dp,
    ) {
        tabs.forEach { tab ->
            val open = openCounts[tab] ?: 0
            Tab(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                text = { Text(if (open > 0) "${tab.title} ($open)" else tab.title, maxLines = 1, softWrap = false) },
                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SeasonPicker(
    state: HomeState,
    onSelect: (Season?) -> Unit,
    modifier: Modifier = Modifier.padding(start = 8.dp),
) {
    if (state.archivedSeasons.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Box(modifier) {
        TextButton(onClick = { expanded = true }) { Text("${state.season?.name ?: CURRENT_SEASON} ▾") }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.extraColors.menu,
        ) {
            (listOf(null) + state.archivedSeasons).forEach { season ->
                DropdownMenuItem(
                    text = { Text(season?.name ?: CURRENT_SEASON) },
                    onClick = {
                        expanded = false
                        if (season != state.season) onSelect(season)
                    },
                )
            }
        }
    }
}

private const val PULL_COOLDOWN_MILLIS = 1500L
private const val CURRENT_SEASON = "Aktuelle Saison"

@Composable
private fun MatchdaySwitcher(overview: MatchdayOverview, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = { onSelect(overview.matchday - 1) }, enabled = overview.matchday > 1) { Text("‹ Zurück") }
        Text(overview.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        TextButton(
            onClick = { onSelect(overview.matchday + 1) },
            enabled = overview.matchday < overview.lastMatchday,
        ) { Text("Weiter ›") }
    }
}

@Composable
internal fun Message(text: String, action: String? = null, onAction: () -> Unit = {}) {
    // Scrollable, so that pull to refresh works here as well.
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Box(Modifier.fillParentMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(text, textAlign = TextAlign.Center)
                    if (action != null) Button(onClick = onAction, colors = brandButtonColors()) { Text(action) }
                }
            }
        }
    }
}
