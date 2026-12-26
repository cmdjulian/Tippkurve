package io.github.cmdjulian.tippkurve.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.russhwolf.settings.Settings
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.kicktipp.Season
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage
import io.github.cmdjulian.tippkurve.ui.Chevron
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import io.github.cmdjulian.tippkurve.ui.Hint
import io.github.cmdjulian.tippkurve.ui.Menu
import io.github.cmdjulian.tippkurve.ui.PositionMark
import io.github.cmdjulian.tippkurve.ui.shortcutPrefix
import io.github.cmdjulian.tippkurve.ui.withShortcut

internal enum class HomeTab(val title: String, val icon: AppIcon) {
    Tips("Tipps", AppIcon.Tips),
    Bonus("Bonus", AppIcon.Star),
    Ranking("Tabelle", AppIcon.Ranking),
    Analytics("Analytics", AppIcon.Chart),
    League("Liga", AppIcon.Fixtures),
    Chats("Chats", AppIcon.Chat),
    Admin("Spielleiter", AppIcon.Shield),
    ;

    /** A phone only has room for these at the bottom. The others are behind one more button. */
    val isMain: Boolean get() = this <= Analytics
}

/** The pages of the open group. An archived season can neither be managed nor has it chats of its own. */
internal val HomeState.tabs: List<HomeTab>
    get() = HomeTab.entries.filter {
        when (it) {
            HomeTab.Admin -> season == null && isAdmin
            HomeTab.Chats -> season == null
            else -> true
        }
    }

internal val sideMenuWidth = 280.dp

/** What the side menu can do apart from opening pages. */
internal class MenuActions(
    val onSelectSeason: (Season?) -> Unit,
    val onChangeCommunity: () -> Unit,
    val unread: Int,
    val onOpenInbox: () -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenKeymap: () -> Unit,
    val onClose: () -> Unit,
)

/** One line for everything, with [center] exactly in the middle of the window. */
@Composable
private fun Bar(center: (@Composable () -> Unit)?, start: @Composable () -> Unit, end: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = 4.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) { start() }
        if (center != null) {
            center()
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { end() }
        } else {
            end()
        }
    }
}

/** The bar for layouts with a menu at the side. */
@Composable
internal fun MenuBar(
    state: HomeState,
    tab: HomeTab,
    count: Int,
    wide: Boolean,
    /** Opens or hides the menu, or is null while a visible menu has the button for it. */
    menuButton: (@Composable () -> Unit)?,
    /** Replaces the menu on a page that another one led to. */
    onBack: (() -> Unit)?,
    onOpenRanking: () -> Unit,
    center: (@Composable () -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    Bar(
        center = center,
        start = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onBack != null) {
                    ActionIcon(AppIcon.Back, "Zurück", color = colors.onSurface, onClick = onBack)
                } else if (menuButton != null) {
                    BadgedBox(badge = { if (count > 0) CountBadge(count) }) { menuButton() }
                } else {
                    Spacer(Modifier.width(4.dp))
                }
                Text(tab.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, maxLines = 1)
                Text(
                    // An old season must be visible without the menu.
                    state.season?.name ?: state.community?.name.orEmpty(),
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        end = { StandingLine(state, wide, onOpenRanking) },
    )
}

/** Three lines for a menu that slides over the page, or a window with a sidebar as on a Mac. */
@Composable
internal fun MenuButton(isSidebar: Boolean, isOpen: Boolean = false, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurface
    val title = if (isOpen) "Menü ausblenden" else "Menü"
    Hint(withShortcut(title, "B"), isButton = true) {
        IconButton(onClick = onClick) {
            Canvas(Modifier.size(20.dp).semantics { contentDescription = title }) {
                val line = 2.dp.toPx()
                if (isSidebar) {
                    val top = size.height * 0.1f
                    val height = size.height - 2 * top
                    val divider = size.width * 0.38f
                    drawRoundRect(
                        color,
                        Offset(line / 2, top + line / 2),
                        Size(size.width - line, height - line),
                        CornerRadius(3.5.dp.toPx()),
                        style = Stroke(line),
                    )
                    drawLine(color, Offset(divider, top), Offset(divider, top + height), line)
                    listOf(0.32f, 0.5f).forEach { y ->
                        drawLine(color, Offset(size.width * 0.17f, size.height * y), Offset(size.width * 0.25f, size.height * y), line * 0.75f)
                    }
                } else {
                    listOf(0.2f, 0.5f, 0.8f).forEach { y ->
                        drawLine(color, Offset(0f, size.height * y), Offset(size.width, size.height * y), line, StrokeCap.Round)
                    }
                }
            }
        }
    }
}

@Composable
private fun StandingLine(state: HomeState, showName: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val standing = state.standing ?: return
    Row(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClickLabel = "Tabelle öffnen", onClick = onClick)
            .padding(horizontal = if (showName) 12.dp else 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (showName) {
            Text(
                standing.name,
                Modifier.weight(1f, fill = false),
                color = colors.primary,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        PositionMark(standing.position, colors.onSurface, ribbon = true)
        // On a phone the name of the group needs the room.
        Text(
            "${standing.totalPoints}" + if (showName) " Punkte" else "",
            Modifier.semantics { contentDescription = "${standing.totalPoints} Punkte" },
            color = colors.onSurfaceVariant,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** The bar of [NavLayout.Tabs], whose pages are at the bottom, see [BottomTabs]. */
@Composable
internal fun TabsBar(
    state: HomeState,
    wide: Boolean,
    onSelectSeason: (Season?) -> Unit,
    onChangeCommunity: () -> Unit,
    unread: Int,
    onOpenInbox: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRanking: () -> Unit,
    center: (@Composable () -> Unit)?,
) {
    Bar(
        center = center,
        start = { CommunityTitle(state, onSelectSeason, onChangeCommunity) },
        end = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StandingLine(state, wide, onOpenRanking, Modifier.weight(1f, fill = false))
                // The buttons are wider than their icons, and the name of the group needs the room.
                Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
                    InboxButton(unread, onOpenInbox)
                    ActionIcon(AppIcon.Settings, "Einstellungen", onClick = onOpenSettings)
                }
            }
        },
    )
}

/** A bell with the number of new messages. */
@Composable
internal fun InboxButton(unread: Int, onClick: () -> Unit) {
    BadgedBox(badge = { if (unread > 0) CountBadge(unread, Modifier.offset(x = (-14).dp, y = 10.dp)) }) {
        ActionIcon(AppIcon.Bell, "Benachrichtigungen", onClick = onClick)
    }
}

/** The name of the group, which opens its seasons and leads to the other groups. Without seasons it does so directly. */
@Composable
private fun CommunityTitle(state: HomeState, onSelectSeason: (Season?) -> Unit, onChangeCommunity: () -> Unit) {
    val hasSeasons = state.archivedSeasons.isNotEmpty()
    val hasOthers = state.communities.size > 1
    // While the seasons still load, the menu opens as well and shows them as soon as they are there.
    val skipsMenu = !hasSeasons && state.seasonOverview != null && state.seasonOverview.latestArchivedSeasonId == null
    var isOpen by remember { mutableStateOf(false) }
    fun closing(action: () -> Unit) {
        isOpen = false
        action()
    }
    Box(Modifier.padding(start = 4.dp)) {
        Row(
            Modifier
                .clip(RoundedCornerShape(14.dp))
                .clickable(
                    enabled = hasSeasons || hasOthers,
                    onClickLabel = if (skipsMenu) "Runde wechseln" else "Saison oder Runde wechseln",
                ) { if (skipsMenu) onChangeCommunity() else isOpen = true }
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                state.community?.name.orEmpty(),
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (hasSeasons || hasOthers) Chevron(ChevronDirection.Down, MaterialTheme.colorScheme.primary, size = 14.dp)
        }
        Menu(isOpen, onDismiss = { isOpen = false }) {
            Column(Modifier.width(264.dp).padding(horizontal = 8.dp)) {
                if (hasSeasons) SeasonRows(state) { closing { if (it != state.season) onSelectSeason(it) } }
                if (hasSeasons && hasOthers) HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.extraColors.cardBorder)
                if (hasOthers) ActionRow(AppIcon.Switch, "Runde wechseln") { closing(onChangeCommunity) }
            }
        }
    }
}

/** The pages of [NavLayout.Tabs]. */
@Composable
internal fun BottomTabs(tabs: List<HomeTab>, selected: HomeTab, counts: Map<HomeTab, Int>, bottomInset: Dp, onSelect: (HomeTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    HorizontalDivider(color = MaterialTheme.extraColors.cardBorder)
    // One block in the color of the page down to the edge of the screen, behind the bar of the system.
    NavigationBar(containerColor = colors.background, windowInsets = WindowInsets(bottom = bottomInset)) {
        val (main, others) = tabs.partition(HomeTab::isMain)
        main.forEach { tab -> BottomTab(tab.title, tab.icon, counts[tab] ?: 0, tab == selected) { onSelect(tab) } }
        var isOpen by remember { mutableStateOf(false) }
        if (others.isNotEmpty()) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Row {
                    // The open page instead of the dots, so that it is clear where the user is.
                    val open = others.find { it == selected }
                    BottomTab(open?.title ?: "Mehr", open?.icon ?: AppIcon.More, others.sumOf { counts[it] ?: 0 }, open != null) { isOpen = true }
                }
                Menu(isOpen, onDismiss = { isOpen = false }) {
                    Column(Modifier.width(220.dp).padding(horizontal = 8.dp)) {
                        others.forEach { tab ->
                            ActionRow(tab.icon, tab.title, count = counts[tab] ?: 0) {
                                isOpen = false
                                onSelect(tab)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RowScope.BottomTab(title: String, icon: AppIcon, count: Int, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    NavigationBarItem(
        selected = selected,
        onClick = onClick,
        icon = {
            BadgedBox(badge = { if (count > 0) CountBadge(count) }) {
                AppIconImage(icon, if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant)
            }
        },
        label = { Text(title, maxLines = 1) },
        colors = NavigationBarItemDefaults.colors(
            indicatorColor = colors.primaryContainer,
            selectedTextColor = colors.onSurface,
            unselectedTextColor = colors.onSurfaceVariant,
        ),
    )
}

/** Slides over the content, so that it takes no room from it. */
@Composable
internal fun SideMenu(visible: Boolean, onClose: () -> Unit, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f))
                .pointerInput(onClose) { detectTapGestures { onClose() } },
        )
    }
    AnimatedVisibility(visible, enter = slideInHorizontally { -it }, exit = slideOutHorizontally { -it }) { content() }
}

@Composable
internal fun MenuContent(
    state: HomeState,
    selected: HomeTab,
    counts: Map<HomeTab, Int>,
    focus: FocusRequester,
    /** Hides a menu that is a part of the window. Null for one that slides over the page. */
    onHide: (() -> Unit)?,
    actions: MenuActions,
    bottomInset: Dp,
    onSelectTab: (HomeTab) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .width(sideMenuWidth)
            .fillMaxHeight()
            .background(MaterialTheme.extraColors.sideMenu)
            // Neither clicks nor arrow keys must reach what is behind the menu.
            .pointerInput(Unit) { detectTapGestures { } }
            .focusProperties { onExit = { if (onHide == null) cancelFocusChange() } }
            .focusGroup()
            .padding(bottom = bottomInset)
            .padding(start = cardSpacing, top = if (onHide == null) cardSpacing else 0.dp, end = cardSpacing, bottom = cardSpacing),
    ) {
        if (onHide != null) {
            // Exactly where the button to open it is, so that the mouse can stay there.
            Box(Modifier.height(56.dp).offset(x = 4.dp - cardSpacing), contentAlignment = Alignment.CenterStart) {
                MenuButton(isSidebar = true, isOpen = true, onHide)
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MenuTitle(state, actions)
            state.tabs.forEachIndexed { index, tab ->
                val isSelected = tab == selected
                val count = counts[tab] ?: 0
                val color = if (isSelected) colors.onPrimaryContainer else colors.onSurface
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isSelected) colors.primaryContainer else Color.Transparent)
                        .then(if (isSelected) Modifier.focusRequester(focus) else Modifier)
                        .selectable(selected = isSelected, role = Role.Tab) { onSelectTab(tab) }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIconImage(tab.icon, color)
                    Text(tab.title, color = color, fontWeight = if (isSelected) FontWeight.Black else FontWeight.Medium)
                    if (count > 0) CountBadge(count, onRed = isSelected)
                    Spacer(Modifier.weight(1f))
                    Shortcut("${index + 1}", color)
                }
            }
            SeasonList(state, actions.onSelectSeason)
        }
        // Always at the bottom, even if everything above has to scroll.
        ActionList(actions)
    }
}

/** The name of the group, which leads to the other ones. */
@Composable
private fun MenuTitle(state: HomeState, actions: MenuActions) {
    val canChange = state.communities.size > 1
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = canChange, onClickLabel = "Runde wechseln", onClick = actions.onChangeCommunity)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            state.community?.name.orEmpty(),
            Modifier.weight(1f),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (canChange) AppIconImage(AppIcon.Switch, MaterialTheme.colorScheme.onSurfaceVariant, size = 20.dp)
    }
}

/** What is needed now and then, in the same form as the pages but quieter. */
@Composable
private fun ActionList(actions: MenuActions) {
    Column {
        ActionRow(AppIcon.Bell, "Benachrichtigungen", key = "I", count = actions.unread, onClick = actions.onOpenInbox)
        ActionRow(AppIcon.Settings, "Einstellungen", key = ",", onClick = actions.onOpenSettings)
        if (shortcutPrefix != null) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                FooterShortcut("Menü", "B", actions.onClose)
                FooterShortcut("Tasten", "K", actions.onOpenKeymap)
            }
        }
    }
}

@Composable
private fun ActionRow(icon: AppIcon, title: String, key: String? = null, count: Int = 0, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIconImage(icon, color, size = 20.dp)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = color)
        if (count > 0) CountBadge(count)
        if (key != null) Shortcut(key, color)
    }
}

@Composable
private fun FooterShortcut(title: String, key: String, onClick: () -> Unit) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 13.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = color)
        Shortcut(key, color)
    }
}

@Composable
private fun Shortcut(key: String, color: Color) {
    shortcutPrefix?.let { Text(it + key, color = color, style = MaterialTheme.typography.labelMedium) }
}

private const val CURRENT_SEASON = "Aktuelle Saison"

/** The current season as null, and all others that Kicktipp still has. */
internal val HomeState.seasons: List<Season?> get() = listOf(null) + archivedSeasons

internal val Season?.title: String get() = this?.name ?: CURRENT_SEASON

/** All seasons right in the menu, like the pages above but quieter. */
@Composable
private fun SeasonList(state: HomeState, onSelect: (Season?) -> Unit) {
    if (state.archivedSeasons.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Text(
        "Saison",
        Modifier.padding(start = 12.dp, top = 20.dp, bottom = 2.dp),
        style = MaterialTheme.typography.labelMedium,
        color = colors.onSurfaceVariant,
    )
    SeasonRows(state, onSelect)
}

@Composable
internal fun SeasonRows(state: HomeState, onSelect: (Season?) -> Unit) {
    val colors = MaterialTheme.colorScheme
    state.seasons.forEach { season ->
        val isSelected = season == state.season
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(if (isSelected) colors.surfaceVariant else Color.Transparent)
                .selectable(isSelected, role = Role.RadioButton) { onSelect(season) }
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // As wide as the icons of the pages above.
            Box(Modifier.width(24.dp), contentAlignment = Alignment.Center) {
                val mark = Modifier.size(16.dp)
                if (isSelected) {
                    // As thick as the lines of the icons, with the dot in the middle.
                    Box(mark.border(2.dp, colors.primary, CircleShape).padding(4.dp).background(colors.primary, CircleShape))
                } else {
                    Box(mark.border(2.dp, colors.onSurfaceVariant.copy(alpha = 0.5f), CircleShape))
                }
            }
            Text(
                season.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isSelected) colors.onSurface else colors.onSurfaceVariant,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Shows that an old season is open, where the bar has no room for it, and leads back. */
@Composable
internal fun ArchiveNotice(season: Season, onLeave: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .padding(bottom = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceVariant)
            .clickable(onClickLabel = "Zur aktuellen Saison", onClick = onLeave)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            season.name,
            Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text("Zur aktuellen Saison", style = MaterialTheme.typography.labelLarge, color = colors.primary, maxLines = 1)
    }
}
