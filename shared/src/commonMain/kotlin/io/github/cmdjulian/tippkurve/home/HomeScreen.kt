package io.github.cmdjulian.tippkurve.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.analytics.AnalyticsTab
import io.github.cmdjulian.tippkurve.brandButtonColors
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.kicktipp.MatchdayOverview
import io.github.cmdjulian.tippkurve.kicktipp.Season
import io.github.cmdjulian.tippkurve.kicktipp.WebKicktippRepository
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

    Column(modifier) {
        Header(state, onChangeCommunity = { viewModel.selectCommunity(null) }, onLogout = onLogout)
        if (state.community != null) {
            SeasonPicker(state, viewModel::selectSeason)
            Tabs(
                tabs = tabs,
                selected = tab,
                openCounts = mapOf(HomeTab.Open to state.openTips, HomeTab.Bonus to state.openBonusTips),
                onSelect = { selectedTab = it },
            )
        }
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (state.loading && !state.refreshing) LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = viewModel::refresh,
            enabled = pullEnabled,
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            val overview = state.overview
            when {
                state.error != null -> Message(state.error.orEmpty(), action = "Erneut versuchen", viewModel::refresh)

                state.community == null -> CommunityPicker(state, viewModel::selectCommunity)

                tab == HomeTab.Open -> OpenTipsTab(state)

                tab == HomeTab.Bonus -> BonusTab(state)

                tab == HomeTab.Analytics -> AnalyticsTab(state)

                overview != null -> Column(Modifier.fillMaxSize()) {
                    MatchdaySwitcher(overview, viewModel::selectMatchday)
                    if (tab == HomeTab.Tips) {
                        TipsTab(state, overview, viewModel.raceLoader)
                    } else {
                        RankingTab(overview, state.me?.participantId, viewModel::selectParticipant)
                    }
                }
            }
        }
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
private fun SeasonPicker(state: HomeState, onSelect: (Season?) -> Unit) {
    if (state.archivedSeasons.isEmpty()) return
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.padding(start = 8.dp)) {
        TextButton(onClick = { expanded = true }) { Text("${state.season?.name ?: CURRENT_SEASON} ▾") }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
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
private fun CommunityPicker(state: HomeState, onSelect: (Community) -> Unit) {
    if (state.communities.isEmpty()) {
        if (!state.loading) Message("In deinem Kicktipp-Profil wurde keine Tipprunde gefunden.")
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { Text("Welche Tipprunde möchtest du sehen?", style = MaterialTheme.typography.titleMedium) }
        items(state.communities, key = Community::slug) { community ->
            Panel(Modifier.clickable { onSelect(community) }) {
                Text(community.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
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
