package io.github.cmdjulian.tippkurve.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cmdjulian.tippkurve.extraColors
import io.github.cmdjulian.tippkurve.home.CardGrid
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.PageContext
import io.github.cmdjulian.tippkurve.home.Panel
import io.github.cmdjulian.tippkurve.home.cardSpacing
import io.github.cmdjulian.tippkurve.login.KICKTIPP_URL
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage
import io.github.cmdjulian.tippkurve.ui.BackHandler
import io.github.cmdjulian.tippkurve.ui.Chevron
import io.github.cmdjulian.tippkurve.ui.ChevronButton
import io.github.cmdjulian.tippkurve.ui.ChevronDirection
import io.github.cmdjulian.tippkurve.ui.Menu
import io.github.cmdjulian.tippkurve.ui.isShortcut
import io.github.cmdjulian.tippkurve.ui.rememberKeyboardScrollState

/** Longer lines would be hard to read. */
private val contentWidth = 860.dp
private val tableWidth = 1100.dp

private val AdminContent.width: Dp get() = if (blocks.any { it is AdminBlock.Table && it.isWide }) tableWidth else contentWidth

/** What only the admin of the open group can change. */
@Composable
internal fun AdminPage(context: PageContext) {
    val community = context.community
    val area = viewModel(key = "admin-${community.slug}") { AdminViewModel(community.slug, community.name) }.area
    val state by area.state.collectAsStateWithLifecycle()
    val browser = LocalUriHandler.current
    LaunchedEffect(area, context.refreshes) { area.refresh() }
    LaunchedEffect(state.isSessionExpired) {
        if (state.isSessionExpired) {
            area.sessionHandled()
            context.onSessionExpired()
        }
    }
    DisposableEffect(area, context.hooks) {
        context.hooks.onLeave = area::leave
        context.hooks.onKey = { event ->
            when {
                event.key == Key.Escape -> area.back()

                event.isShortcut && event.key == Key.S -> {
                    area.save()
                    true
                }

                else -> false
            }
        }
        onDispose {
            context.hooks.onLeave = { false }
            context.hooks.onKey = { false }
        }
    }
    BackHandler(enabled = !state.isOverview) { area.back() }
    state.question?.let { AdminQuestionDialog(it, area::answer) }

    val open = { link: AdminLink, inPlace: Boolean -> if (link.isExternal) browser.openUri(link.target) else area.open(link, inPlace) }
    val page = state.visit.page
    val positions = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!state.isOverview) {
            AdminHeader(
                state,
                onBack = { area.back() },
                onSave = area::save,
                // Not before a risky link was followed, because the browser would follow it as well.
                onBrowser = (page?.path ?: state.visit.link.target.takeIf { state.visit.link.risk == Risk.None })?.let { path ->
                    { browser.openUri(KICKTIPP_URL + path) }
                },
            )
        }
        val message = state.message ?: state.error?.takeIf { page != null }?.let { AdminMessage(it, NoticeKind.Error) }
        message?.let { MessageBar(it, onClose = area::dismissMessage.takeIf { _ -> state.message != null }) }
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
            when {
                page != null -> positions.SaveableStateProvider("${state.visits.size} ${state.visit.link.target}") {
                    if (state.isOverview) Overview(page, community.slug, open) else PageContent(page, state, area, open)
                }

                state.error != null -> Message(state.error.orEmpty(), action = "Erneut versuchen", area::retry)

                else -> Message("Wird geladen …")
            }
        }
    }
}

/** The way back, what is open, and the check mark as soon as something was changed. */
@Composable
private fun AdminHeader(state: AdminState, onBack: () -> Unit, onSave: () -> Unit, onBrowser: (() -> Unit)?) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.widthIn(max = state.visit.page?.width ?: contentWidth).fillMaxWidth().padding(start = 4.dp, end = cardSpacing, top = 4.dp).heightIn(
            min = 52.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ActionIcon(AppIcon.Back, "Zurück", color = colors.onSurface, onClick = onBack)
        val link = state.visit.link
        val title = state.visit.page?.title.orEmpty().ifEmpty { link.text }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val subject = listOfNotNull(link.subject, "Archiv".takeIf { link.isArchive }).filter { it != title }.joinToString(" · ")
            if (subject.isNotEmpty()) Text(subject, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val isSaving = state.visit.page?.forms.orEmpty().any { it.isSaving && state.visit.drafts[it.key].orEmpty().isNotEmpty() }
        when {
            state.isSending -> CircularProgressIndicator(Modifier.padding(12.dp).size(22.dp), strokeWidth = 2.5.dp)

            state.changes > 0 && isSaving -> ActionIcon(
                AppIcon.Check,
                if (state.changes == 1) "Änderung speichern" else "${state.changes} Änderungen speichern",
                Modifier.background(colors.primaryContainer, CircleShape),
                key = "S",
                color = colors.onPrimaryContainer,
                onClick = onSave,
            )
        }
        onBrowser?.let { ActionIcon(AppIcon.Browser, "Im Browser öffnen", color = colors.onSurfaceVariant, onClick = it) }
    }
}

@Composable
private fun MessageBar(message: AdminMessage, onClose: (() -> Unit)?) {
    val color = message.kind.color
    Row(
        Modifier
            .widthIn(max = contentWidth)
            .fillMaxWidth()
            .padding(horizontal = cardSpacing, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .border(1.5.dp, color, RoundedCornerShape(12.dp))
            .semantics { liveRegion = LiveRegionMode.Polite }
            .padding(start = 16.dp)
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (message.kind == NoticeKind.Success) AppIconImage(AppIcon.Check, color)
        Text(message.text, Modifier.weight(1f).padding(vertical = 12.dp), color = color, fontWeight = FontWeight.Bold)
        if (onClose != null) ActionIcon(AppIcon.Close, "Ausblenden", color = MaterialTheme.colorScheme.onSurfaceVariant, onClick = onClose)
    }
}

private val NoticeKind.color: Color
    @Composable get() = when (this) {
        NoticeKind.Info -> MaterialTheme.colorScheme.onSurface
        NoticeKind.Success -> MaterialTheme.extraColors.gain
        NoticeKind.Error -> MaterialTheme.colorScheme.error
    }

/** All pages that Kicktipp offers, sorted by topic. */
@Composable
private fun Overview(page: AdminContent, community: String, onOpen: (AdminLink, Boolean) -> Unit) {
    val topics = remember(page) { entryPoints(page.menu, community).groupBy(AdminEntryPoint::topic) }
    if (topics.isEmpty()) return Message("Kicktipp zeigt hier gerade nichts an.")
    Box(Modifier.widthIn(max = 1200.dp)) {
        CardGrid(minColumnWidth = 360.dp, maxColumns = 2, fillLastRow = true) {
            AdminTopic.entries.filter { it in topics }.forEach { topic ->
                item {
                    Panel {
                        Text(topic.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black)
                        topics.getValue(topic).forEach { entry -> LinkRow(entry.link, entry.icon, entry.note) { onOpen(entry.link, false) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun LinkRow(link: AdminLink, icon: AppIcon, note: String = "", onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val color = if (link.risk == Risk.Destructive) colors.error else colors.primary
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClickLabel = if (link.isExternal) "Im Browser öffnen" else null, role = Role.Button, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        AppIconImage(icon, color)
        Column(Modifier.weight(1f)) {
            Text(link.text, fontWeight = FontWeight.Medium, color = if (link.risk == Risk.Destructive) colors.error else colors.onSurface)
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (link.isExternal) {
            if (icon != AppIcon.Browser) AppIconImage(AppIcon.Browser, colors.onSurfaceVariant, size = 16.dp)
        } else {
            Chevron(ChevronDirection.Right, colors.onSurfaceVariant, size = 16.dp)
        }
    }
}

private val AdminLink.icon: AppIcon
    get() = when {
        risk == Risk.Destructive -> AppIcon.Delete
        isExternal -> AppIcon.Browser
        isAdd -> AppIcon.Add
        isArchive -> AppIcon.Calendar
        subject != null -> AppIcon.Person
        else -> AppIcon.Open
    }

/** Any page of the admin area, piece by piece as Kicktipp has arranged it. */
@Composable
private fun PageContent(page: AdminContent, state: AdminState, area: AdminArea, onOpen: (AdminLink, Boolean) -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberKeyboardScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = page.width).fillMaxWidth().padding(cardSpacing), verticalArrangement = Arrangement.spacedBy(cardSpacing)) {
            page.blocks.grouped().forEach { blocks ->
                val form = blocks.first() as? AdminBlock.Form
                if (form != null) FormContent(form, state, area, onOpen) else Blocks(blocks, null, onOpen)
            }
            if (page.blocks.isEmpty()) {
                Text(
                    "Diese Seite kann die App nicht zeigen. Oben rechts öffnest du sie im Browser.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FormContent(form: AdminBlock.Form, state: AdminState, area: AdminArea, onOpen: (AdminLink, Boolean) -> Unit) {
    val formState =
        AdminFormState(form, state.visit.drafts[form.key].orEmpty(), state.fieldErrors, enabled = !state.isSending) { name, values ->
            area.edit(form, name, values)
        }
    form.content.grouped().forEach { Blocks(it, formState, onOpen) }
    if (form.hasUpload) Text("Dateien kannst du nur im Browser hochladen.", color = MaterialTheme.colorScheme.onSurfaceVariant)
    // The check mark at the top already does what the first one does.
    val buttons = form.form.buttons.filter { it != form.savingButton && it.text.isNotEmpty() }
    if (buttons.isNotEmpty()) {
        Panel {
            buttons.forEach { button ->
                val risk = AdminSafety.riskOfButton(button, form.form.isPost, "", form.form.action.substringAfterLast('/'))
                val icon = if (risk == Risk.Destructive) AppIcon.Delete else AppIcon.Send
                LinkRow(AdminLink(button.text, "", risk), icon) { area.press(form, button) }
            }
        }
    }
}

private val AdminBlock.isLine: Boolean get() = this is AdminBlock.Field || this is AdminBlock.Info

/** Questions and facts in a row share a card. */
private fun List<AdminBlock>.grouped(): List<List<AdminBlock>> = fold(emptyList()) { groups, block ->
    val last = groups.lastOrNull()
    if (block.isLine && last?.first()?.isLine == true) groups.dropLast(1) + listOf(last + block) else groups + listOf(listOf(block))
}

@Composable
private fun Blocks(blocks: List<AdminBlock>, state: AdminFormState?, onOpen: (AdminLink, Boolean) -> Unit) {
    if (blocks.first().isLine) AdminFieldsPanel(blocks, state) else blocks.forEach { Block(it, state, onOpen) }
}

@Composable
private fun Block(block: AdminBlock, state: AdminFormState?, onOpen: (AdminLink, Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    when (block) {
        is AdminBlock.Heading -> Text(
            block.text,
            Modifier.padding(start = 4.dp, top = 8.dp),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Black,
        )

        is AdminBlock.Paragraph -> Text(block.text, Modifier.padding(horizontal = 4.dp))

        is AdminBlock.Notice -> Panel {
            if (block.title.isNotEmpty()) Text(block.title, fontWeight = FontWeight.Bold)
            LongText(block.text, color = if (block.kind == NoticeKind.Info) colors.onSurfaceVariant else block.kind.color)
        }

        is AdminBlock.Links -> Panel { block.links.forEach { link -> LinkRow(link, link.icon) { onOpen(link, false) } } }

        is AdminBlock.Tabs -> Tabs(block, onOpen)

        is AdminBlock.Stepper -> Stepper(block, onOpen)

        is AdminBlock.Table -> AdminTablePanel(block, state, onOpen)

        is AdminBlock.Field, is AdminBlock.Info, is AdminBlock.Form -> Unit
    }
}

@Composable
private fun Tabs(block: AdminBlock.Tabs, onOpen: (AdminLink, Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        block.tabs.forEachIndexed { index, tab ->
            val isSelected = index == block.selected
            Text(
                tab.text,
                Modifier
                    .clip(CircleShape)
                    .background(if (isSelected) colors.primaryContainer else colors.surfaceVariant)
                    .border(1.dp, if (isSelected) Color.Transparent else MaterialTheme.extraColors.cardBorder, CircleShape)
                    .selectable(isSelected, role = Role.Tab) { if (!isSelected) onOpen(tab, true) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                color = if (isSelected) colors.onPrimaryContainer else colors.onSurface,
                fontWeight = FontWeight.Bold,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun Stepper(block: AdminBlock.Stepper, onOpen: (AdminLink, Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var isOpen by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        ChevronButton(ChevronDirection.Left, "Zurückblättern", onClick = block.previous?.let { { onOpen(it, true) } })
        Box {
            TextButton({ isOpen = true }, Modifier.widthIn(min = 170.dp), enabled = block.all.isNotEmpty()) {
                Text(block.title, color = colors.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                if (block.all.isNotEmpty()) Chevron(ChevronDirection.Down, colors.primary, Modifier.padding(start = 6.dp), size = 14.dp)
            }
            Menu(isOpen, onDismiss = { isOpen = false }) {
                block.all.forEach { link ->
                    DropdownMenuItem(
                        text = { Text(link.text, fontWeight = if (link.text == block.title) FontWeight.Black else null) },
                        onClick = {
                            isOpen = false
                            if (link.text != block.title) onOpen(link, true)
                        },
                    )
                }
            }
        }
        ChevronButton(ChevronDirection.Right, "Weiterblättern", onClick = block.next?.let { { onOpen(it, true) } })
    }
}
