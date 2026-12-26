package io.github.cmdjulian.tippkurve.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.admin.AdminPage
import io.github.cmdjulian.tippkurve.admin.AdminViewModel
import io.github.cmdjulian.tippkurve.analytics.AnalyticsTab
import io.github.cmdjulian.tippkurve.autostart
import io.github.cmdjulian.tippkurve.chat.ChatAccess
import io.github.cmdjulian.tippkurve.chat.ChatPage
import io.github.cmdjulian.tippkurve.chat.ChatTarget
import io.github.cmdjulian.tippkurve.groups.GroupsSheet
import io.github.cmdjulian.tippkurve.inbox.InboxEntry
import io.github.cmdjulian.tippkurve.inbox.InboxSheet
import io.github.cmdjulian.tippkurve.kicktipp.WebKicktippRepository
import io.github.cmdjulian.tippkurve.league.LeaguePage
import io.github.cmdjulian.tippkurve.reminder.rememberReminderPermission
import io.github.cmdjulian.tippkurve.save.OpenSaves
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.BackHandler
import io.github.cmdjulian.tippkurve.ui.KeyboardScroll
import io.github.cmdjulian.tippkurve.ui.LocalKeyboardScroll
import io.github.cmdjulian.tippkurve.ui.ThemeButton
import io.github.cmdjulian.tippkurve.ui.digitIndex
import io.github.cmdjulian.tippkurve.ui.isShortcut
import io.github.cmdjulian.tippkurve.ui.keyNavigation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeScreen(
    sessionKey: String,
    onLogout: () -> Unit,
    onSessionExpired: () -> Unit,
    sidebarVisible: Boolean,
    onShowSidebar: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** The room that the system or the keyboard takes at the bottom. */
    bottomInset: Dp = 0.dp,
    layout: NavLayout = deviceNavLayout(),
    viewModel: HomeViewModel = viewModel(key = sessionKey) { HomeViewModel(WebKicktippRepository(), Settings()) },
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(HomeTab.Tips) }
    val tabs = state.tabs
    // A page can disappear, for example with another season.
    val tab = if (selectedTab in tabs || state.ownTips == null) selectedTab else HomeTab.Tips
    var refreshes by rememberSaveable { mutableStateOf(0) }
    val refresh = {
        refreshes++
        viewModel.refresh()
    }
    var groupsOpen by rememberSaveable { mutableStateOf(false) }
    // Where the user came from, for the way back.
    var history by rememberSaveable { mutableStateOf(emptyList<HomeTab>()) }
    // A link from another page, unlike the menu, shows an arrow back to it.
    var cameByLink by rememberSaveable { mutableStateOf(false) }

    val hooks = remember { PageHooks() }

    fun open(target: HomeTab, byLink: Boolean = false) {
        if (target == selectedTab || hooks.onLeave { open(target, byLink) }) return
        history = (history + selectedTab).takeLast(MAX_HISTORY)
        selectedTab = target
        cameByLink = byLink
    }

    fun goBack() {
        selectedTab = history.lastOrNull() ?: return
        history = history.dropLast(1)
        cameByLink = false
    }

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

    val now by produceState(germanTime(Clock.System.now())) {
        while (true) {
            delay(1.minutes)
            value = germanTime(Clock.System.now())
        }
    }
    val dueTips = remember(state.upcoming) { state.missingTips }?.takeIf { it.isDue(now) }
    val counts = mapOf(HomeTab.Tips to (dueTips?.tips?.size ?: 0), HomeTab.Bonus to (state.openBonusTips ?: 0))
    val scope = rememberCoroutineScope()
    val logout: () -> Unit = {
        scope.launch {
            OpenSaves.finish() // Afterwards there is no session to save with.
            viewModel.reminders.clear()
            viewModel.chatNews.clear()
            viewModel.inbox.clear()
            AdminViewModel.forgetAll()
            onLogout()
        }
    }
    // On a phone the app may be stopped at any time while it is in the background.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.saveNow() }

    val reminders = viewModel.reminders
    var remindersOn by remember { mutableStateOf(reminders.isEnabled == true) }
    fun switchReminders(on: Boolean) {
        reminders.enable(on)
        remindersOn = on
    }
    val askForReminders = rememberReminderPermission(::switchReminders)
    LaunchedEffect(state.community != null) {
        // Not before the user has seen what the app is about.
        if (state.community != null && reminders.isAvailable && reminders.isEnabled == null) askForReminders()
    }
    LaunchedEffect(remindersOn) { if (remindersOn) reminders.run() }

    val chatNews = viewModel.chatNews
    var chatsOn by remember { mutableStateOf(chatNews.isEnabled) }
    fun switchChats(on: Boolean) {
        chatNews.enable(on)
        chatsOn = on
    }
    val askForChats = rememberReminderPermission(::switchChats)
    LaunchedEffect(chatsOn) { if (chatsOn) chatNews.run() }
    val autostart = remember { autostart() }

    val inbox by viewModel.inbox.state.collectAsStateWithLifecycle()
    var inboxOpen by rememberSaveable { mutableStateOf(false) }
    var chatTarget by remember { mutableStateOf<ChatTarget?>(null) }
    // After everything else, because Kicktipp only answers one request at a time.
    val mayLoadInbox = state.seasonOverview != null || state.seasonFailed || (state.community == null && !state.loading)
    LaunchedEffect(mayLoadInbox, state.refreshing) {
        while (mayLoadInbox && !state.refreshing) {
            viewModel.inbox.load()
            delay(INBOX_REFRESH_MINUTES.minutes)
        }
    }
    if (inboxOpen) {
        fun openEntry(entry: InboxEntry) {
            // Before the group changes, because the question is about this one.
            if (!hooks.onLeave { openEntry(entry) }) {
                state.communities.find { it.slug == entry.community && it != state.community }?.let(viewModel::selectCommunity)
                if (entry.chat != null) {
                    // An archived season has no chats.
                    if (state.season != null && state.community?.slug == entry.community) viewModel.selectSeason(null)
                    chatTarget = ChatTarget(entry.community, entry.chat)
                    open(HomeTab.Chats, byLink = true)
                    return
                }
                open(if (entry.topic?.toIntOrNull() == null) HomeTab.Bonus else HomeTab.Tips, byLink = true)
                entry.topic?.toIntOrNull()?.takeIf { state.community?.slug == entry.community && state.season == null }?.let(viewModel::selectMatchday)
            }
        }
        InboxSheet(
            inbox,
            onOpen = {
                inboxOpen = false
                openEntry(it)
            },
            onDismiss = { inboxOpen = false },
        )
        // Also what arrives while the list is open.
        LaunchedEffect(inbox.entries) { viewModel.inbox.markSeen() }
    }

    val scroll = remember { KeyboardScroll() }
    val menuFocus = remember { FocusRequester() }
    var menuOpen by rememberSaveable { mutableStateOf(false) }
    val pickerKeys = remember { PickerKeys() }
    var pickerOpen by remember { mutableStateOf(false) }
    var keymapOpen by remember { mutableStateOf(false) }
    if (keymapOpen) KeymapDialog { keymapOpen = false }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var choosingName by rememberSaveable { mutableStateOf(false) }
    var nameDeclined by rememberSaveable(state.community?.slug) { mutableStateOf(false) }
    if (groupsOpen) {
        GroupsSheet(
            sessionKey,
            onJoined = {
                groupsOpen = false
                selectedTab = HomeTab.Tips
                history = emptyList()
                viewModel.openJoined(it)
            },
            onSessionExpired,
            onDismiss = { groupsOpen = false },
        )
    }
    if (settingsOpen) {
        SettingsDialog(
            state = state,
            remindersOn = remindersOn.takeIf { reminders.isAvailable },
            onSwitchReminders = { if (it) askForReminders() else switchReminders(false) },
            chatsOn = chatsOn,
            onSwitchChats = { if (it) askForChats() else switchChats(false) },
            autostart = autostart,
            onChangeName = {
                settingsOpen = false
                choosingName = true
            },
            onLogout = {
                settingsOpen = false
                logout()
            },
            onDismiss = { settingsOpen = false },
        )
    }
    state.overview?.takeIf { choosingName || (state.isNameUnknown && !nameDeclined) }?.let { overview ->
        NameDialog(
            ranking = overview.ranking,
            onSelect = {
                choosingName = false
                viewModel.selectParticipant(it)
            },
            onDismiss = {
                choosingName = false
                nameDeclined = true
            },
        )
    }
    BoxWithConstraints(modifier) {
        val isOpen = state.community != null
        val showSidebar = isOpen && sidebarVisible && layout == NavLayout.Sidebar
        val pageWidth = if (showSidebar) maxWidth - sideMenuWidth else maxWidth
        val wide = pageWidth >= oneLineBreakpoint
        val sidePane = pageWidth >= sidePaneBreakpoint
        val showMenu = isOpen && menuOpen && layout == NavLayout.OverlayMenu
        BackHandler(enabled = isOpen && history.isNotEmpty()) { goBack() }
        BackHandler(enabled = showMenu) { menuOpen = false }
        var menuHasFocus by remember { mutableStateOf(false) }

        fun onKey(event: KeyEvent): Boolean {
            if (!isOpen && pickerKeys.onKey(event)) return true
            if (isOpen && !showMenu && hooks.onKey(event)) return true
            val overview = state.overview?.takeIf { tab == HomeTab.Tips || tab == HomeTab.Ranking }
            val chosenTab = event.digitIndex?.let(tabs::getOrNull)
            when {
                event.key == Key.Escape && showMenu -> menuOpen = false

                event.key == Key.Escape && scroll.onBack?.invoke() == true -> Unit

                event.key == Key.Escape && history.isNotEmpty() -> goBack()

                event.key == Key.F5 || (event.isShortcut && event.key == Key.R) -> refresh()

                event.isShortcut && event.key == Key.S -> viewModel.saveNow()

                event.isShortcut && event.key == Key.B && isOpen -> when (layout) {
                    NavLayout.Sidebar -> onShowSidebar(!sidebarVisible)
                    NavLayout.OverlayMenu -> menuOpen = !menuOpen
                    NavLayout.Tabs -> settingsOpen = true
                }

                event.key == Key.F1 || (event.isShortcut && event.key == Key.K) -> {
                    menuOpen = false
                    keymapOpen = true
                }

                event.isShortcut && event.key == Key.Comma && isOpen -> {
                    menuOpen = false
                    settingsOpen = true
                }

                event.isShortcut && event.key == Key.I -> {
                    menuOpen = false
                    inboxOpen = true
                }

                event.isShortcut && event.key == Key.N -> {
                    menuOpen = false
                    groupsOpen = true
                }

                event.isShortcut && event.key == Key.G && overview != null -> {
                    menuOpen = false
                    pickerOpen = true
                }

                event.isShortcut && chosenTab != null && isOpen -> {
                    open(chosenTab)
                    menuOpen = false
                }

                event.isShortcut && overview != null && event.key == Key.DirectionLeft ->
                    if (overview.matchday > 1) viewModel.selectMatchday(overview.matchday - 1)

                event.isShortcut && overview != null && event.key == Key.DirectionRight ->
                    if (overview.matchday < overview.lastMatchday) viewModel.selectMatchday(overview.matchday + 1)

                showMenu && !menuHasFocus && (event.key == Key.DirectionDown || event.key == Key.DirectionUp || event.key == Key.Tab) ->
                    menuFocus.requestFocus()

                else -> return false
            }
            return true
        }

        CompositionLocalProvider(LocalKeyboardScroll provides scroll) {
            Box(Modifier.fillMaxSize().keyNavigation(scroll, onKey = { onKey(it) })) {
                fun closing(action: () -> Unit) = {
                    menuOpen = false
                    action()
                }
                val actions = MenuActions(
                    onSelectSeason = { closing { if (it != state.season) viewModel.selectSeason(it) }() },
                    onChangeCommunity = closing { viewModel.selectCommunity(null) },
                    unread = inbox.unread,
                    onOpenInbox = closing { inboxOpen = true },
                    onOpenSettings = closing { settingsOpen = true },
                    onOpenKeymap = closing { keymapOpen = true },
                    onClose = { if (layout == NavLayout.Sidebar) onShowSidebar(false) else menuOpen = false },
                )
                val switcher: @Composable () -> Unit = {
                    state.overview?.takeIf { state.error == null && (tab == HomeTab.Tips || tab == HomeTab.Ranking) }?.let {
                        MatchdaySwitcher(it, state.nextMatchday, pickerOpen, { open -> pickerOpen = open }, viewModel::selectMatchday)
                    }
                }
                // Above the keyboard they would only take room from the tips.
                val isTyping = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                val hasBottomTabs = isOpen && layout == NavLayout.Tabs && !isTyping
                Row(Modifier.fillMaxSize()) {
                    AnimatedVisibility(showSidebar, enter = expandHorizontally(), exit = shrinkHorizontally()) {
                        MenuContent(state, tab, counts, menuFocus, { onShowSidebar(false) }, actions, bottomInset) { open(it) }
                    }
                    Column(
                        Modifier.weight(1f).fillMaxHeight().padding(bottom = if (hasBottomTabs) 0.dp else bottomInset),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        when {
                            !isOpen -> PickerHeader(inbox.unread, { groupsOpen = true }, { inboxOpen = true }, logout)

                            layout == NavLayout.Tabs -> TabsBar(
                                state = state,
                                wide = wide,
                                onSelectSeason = viewModel::selectSeason,
                                onChangeCommunity = { viewModel.selectCommunity(null) },
                                unread = inbox.unread,
                                onOpenInbox = { inboxOpen = true },
                                onOpenSettings = { settingsOpen = true },
                                onOpenRanking = { open(HomeTab.Ranking, byLink = true) },
                                center = switcher.takeIf { wide },
                            )

                            else -> MenuBar(
                                state = state,
                                tab = tab,
                                count = counts.values.sum() + inbox.unread,
                                wide = wide,
                                menuButton = if (showSidebar) {
                                    null
                                } else {
                                    {
                                        val isSidebar = layout == NavLayout.Sidebar
                                        MenuButton(isSidebar) { if (isSidebar) onShowSidebar(true) else menuOpen = true }
                                    }
                                },
                                onBack = { goBack() }.takeIf { cameByLink },
                                onOpenRanking = { open(HomeTab.Ranking, byLink = true) },
                                center = switcher.takeIf { wide },
                            )
                        }
                        if (isOpen && !wide) switcher()
                        state.season?.takeIf { layout == NavLayout.Tabs }?.let { ArchiveNotice(it) { viewModel.selectSeason(null) } }
                        PullToRefreshBox(
                            isRefreshing = state.refreshing,
                            onRefresh = refresh,
                            enabled = pullEnabled,
                            modifier = Modifier.fillMaxWidth().weight(1f),
                        ) {
                            HomeContent(
                                state = state,
                                tab = tab,
                                dueTips = dueTips,
                                sidePane = sidePane,
                                lastSlug = lastSlug,
                                pickerKeys = pickerKeys,
                                viewModel = viewModel,
                                chats = ChatAccess(sessionKey, viewModel.chatNews.reads, chatTarget, { chatTarget = null }, viewModel.inbox::updateRead),
                                context = state.community?.let { PageContext(it, state.season, refreshes, onSessionExpired, hooks) },
                                onAddGroup = { groupsOpen = true },
                                onOpenMatchday = {
                                    open(HomeTab.Tips, byLink = true)
                                    viewModel.selectMatchday(it)
                                },
                            )
                            SlowLoadingBar(state.loading && !state.refreshing)
                        }
                        if (hasBottomTabs) BottomTabs(tabs, tab, counts, bottomInset) { open(it) }
                    }
                }
                SideMenu(showMenu, onClose = { menuOpen = false }) {
                    Box(Modifier.onFocusChanged { menuHasFocus = it.hasFocus }) {
                        MenuContent(state, tab, counts, menuFocus, onHide = null, actions, bottomInset) { closing { open(it) }() }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeContent(
    state: HomeState,
    tab: HomeTab,
    dueTips: MissingTips?,
    sidePane: Boolean,
    lastSlug: String?,
    pickerKeys: PickerKeys,
    viewModel: HomeViewModel,
    chats: ChatAccess,
    onAddGroup: () -> Unit,
    /** Null while no group is open. */
    context: PageContext?,
    onOpenMatchday: (Int) -> Unit,
) {
    val overview = state.overview
    when {
        // These load on their own, so they work even if the tips do not.
        context != null && tab == HomeTab.League -> LeaguePage(context)

        context != null && tab == HomeTab.Chats -> ChatPage(context, chats)

        context != null && tab == HomeTab.Admin -> AdminPage(context)

        state.error != null -> Message(state.error, action = "Erneut versuchen", viewModel::refresh)

        state.community == null -> CommunityPicker(state, lastSlug, pickerKeys, onAddGroup, viewModel::selectCommunity)

        tab == HomeTab.Bonus -> BonusTab(state, viewModel)

        tab == HomeTab.Analytics -> AnalyticsTab(state, viewModel::overviewOf, onOpenMatchday)

        overview != null -> MatchdayPager(state, viewModel::selectMatchday) { MatchdayContent(it, tab, dueTips, sidePane, viewModel) }
    }
}

/** The tips or the ranking of the matchday that is open in [state]. */
@Composable
private fun MatchdayContent(state: HomeState, tab: HomeTab, dueTips: MissingTips?, sidePane: Boolean, viewModel: HomeViewModel) {
    val overview = state.overview ?: return
    if (tab == HomeTab.Tips) {
        Row {
            Box(Modifier.weight(1f)) { TipsTab(state, overview, dueTips, viewModel) }
            if (sidePane) {
                RankingTab(
                    overview = overview,
                    participantId = state.me?.participantId,
                    placedTips = state.placedTips,
                    modifier = Modifier.width(340.dp),
                    // The tips next to it already end with the same distance.
                    contentPadding = PaddingValues(top = cardSpacing, end = cardSpacing, bottom = cardSpacing),
                    // The keyboard scrolls the tips.
                    state = rememberLazyListState(),
                    onSelectMe = viewModel::selectParticipant,
                )
            }
        }
    } else {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            // Longer lines would only move the names away from their points.
            RankingTab(
                overview = overview,
                participantId = state.me?.participantId,
                placedTips = state.placedTips,
                modifier = Modifier.widthIn(max = 760.dp),
                onSelectMe = viewModel::selectParticipant,
            )
        }
    }
}

/** Above the choice of a group. */
@Composable
private fun PickerHeader(unread: Int, onAddGroup: () -> Unit, onOpenInbox: () -> Unit, onLogout: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("Tippkurve", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
        ActionIcon(AppIcon.Add, "Runde gründen oder beitreten", key = "N", onClick = onAddGroup)
        InboxButton(unread, onOpenInbox)
        ThemeButton()
        ActionIcon(AppIcon.Logout, "Abmelden", onClick = onLogout)
    }
}

/** Kicktipp usually answers so quickly that a bar would only flash. */
@Composable
private fun SlowLoadingBar(loading: Boolean) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(loading) {
        if (loading) delay(SLOW_MILLIS)
        visible = loading
    }
    if (visible && loading) {
        LinearProgressIndicator(
            Modifier.fillMaxWidth().height(3.dp),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
        )
    }
}

private const val INBOX_REFRESH_MINUTES = 10
private const val SLOW_MILLIS = 800L
private const val MAX_HISTORY = 20
private const val PULL_COOLDOWN_MILLIS = 1500L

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
                    if (action != null) ActionIcon(AppIcon.Refresh, action, onClick = onAction)
                }
            }
        }
    }
}
