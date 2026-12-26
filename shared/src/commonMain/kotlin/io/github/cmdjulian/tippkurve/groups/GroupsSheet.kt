package io.github.cmdjulian.tippkurve.groups

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cmdjulian.tippkurve.brandButtonColors
import io.github.cmdjulian.tippkurve.groups.GroupsParser.nameField
import io.github.cmdjulian.tippkurve.groups.GroupsParser.playerField
import io.github.cmdjulian.tippkurve.kicktipp.Community
import io.github.cmdjulian.tippkurve.login.KICKTIPP_URL
import io.github.cmdjulian.tippkurve.ui.ActionIcon
import io.github.cmdjulian.tippkurve.ui.AppDialog
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage
import io.github.cmdjulian.tippkurve.ui.BackHandler
import io.github.cmdjulian.tippkurve.ui.digitIndex
import io.github.cmdjulian.tippkurve.ui.isShortcut
import io.github.cmdjulian.tippkurve.ui.shortcutPrefix

private val cardShape = RoundedCornerShape(12.dp)
private const val DESCRIPTION_LINES = 3

/** The competition without any matches, which Kicktipp offers for leagues it does not know. */
private const val OWN_COMPETITION = "0"

/** Create, find and join groups. [onJoined] gets a group the user is a member of now. */
@Composable
internal fun GroupsSheet(sessionKey: String, onJoined: (Community) -> Unit, onSessionExpired: () -> Unit, onDismiss: () -> Unit) {
    val viewModel = viewModel(key = "groups-$sessionKey") { GroupsViewModel() }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel) { viewModel.start() }
    LaunchedEffect(state.sessionExpired) { if (state.sessionExpired) onSessionExpired() }
    LaunchedEffect(state.joined) {
        state.joined?.let {
            viewModel.reset()
            onJoined(it)
        }
    }
    val join = state.join
    val close = { if (viewModel.close()) onDismiss() }
    AppDialog(
        title = if (join == null) "Neue Runde" else join.name ?: join.link.slug,
        maxWidth = 560.dp,
        onDismiss = close,
        onKey = { event ->
            val tab = event.digitIndex?.takeIf { event.isShortcut && join == null }?.let(GroupsTab.entries::getOrNull)
            when {
                event.key == Key.Escape && join != null -> viewModel.leaveGroup()
                tab != null -> viewModel.select(tab)
                else -> return@AppDialog false
            }
            true
        },
    ) {
        BackHandler(enabled = join != null) { viewModel.leaveGroup() }
        if (join != null) {
            JoinContent(join, viewModel)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GroupsTab.entries.forEach { tab ->
                    FilterChip(
                        selected = tab == state.tab,
                        onClick = { viewModel.select(tab) },
                        label = { Text(tab.title) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                    )
                }
            }
            when (state.tab) {
                GroupsTab.Join -> FindContent(state.find, viewModel)
                GroupsTab.Create -> CreateContent(state.create, viewModel)
            }
        }
    }
}

@Composable
private fun ColumnScope.FindContent(state: FindState, viewModel: GroupsViewModel) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    // On a phone the keyboard would hide the open groups.
    LaunchedEffect(Unit) { if (shortcutPrefix != null) focus.requestFocus() }
    Labelled("Name oder Link", "Der Name muss genau stimmen. Einen Link bekommst du von jemandem aus der Runde.", state.message) {
        TextInput(
            text = state.text,
            description = "Name oder Link",
            modifier = Modifier.focusRequester(focus),
            placeholder = "kicktipp.de/meine-runde",
            hasError = state.message != null,
            imeAction = ImeAction.Search,
            onEnter = viewModel::search,
            trailing = {
                if (state.searching) {
                    CircularProgressIndicator(Modifier.padding(end = 14.dp).size(20.dp), strokeWidth = 2.dp)
                } else {
                    ActionIcon(AppIcon.Search, "Suchen", enabled = state.text.isNotBlank(), onClick = viewModel::search)
                }
            },
            onChange = viewModel::editSearch,
        )
    }
    Text("Offen für alle", Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    val open = state.open
    if (open != null) {
        if (open.groups.isEmpty()) Text("Gerade gibt es keine offenen Runden.", color = colors.onSurfaceVariant)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            open.groups.forEach { group -> OpenGroupCard(group) { viewModel.openGroup(GroupLink(group.slug), group.title) } }
        }
    }
    when {
        state.openError != null -> Failure(state.openError) { if (open == null) viewModel.loadOpenGroups() else viewModel.loadMoreGroups() }
        open == null || state.loadingMore -> Loading()
        open.next != null -> TextButton(viewModel::loadMoreGroups, Modifier.align(Alignment.CenterHorizontally)) { Text("Weitere Runden") }
    }
}

@Composable
private fun OpenGroupCard(group: OpenGroup, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(colors.surface)
            .clickable(onClickLabel = "Beitreten", onClick = onClick)
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(group.title, fontWeight = FontWeight.Bold)
            if (group.subtitle.isNotEmpty()) Text(group.subtitle, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            if (group.description.isNotEmpty()) {
                Text(
                    group.description,
                    Modifier.padding(top = 2.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = DESCRIPTION_LINES,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        AppIconImage(AppIcon.Open, colors.primary, size = 20.dp)
    }
}

@Composable
private fun CreateContent(state: CreateState, viewModel: GroupsViewModel) {
    val colors = MaterialTheme.colorScheme
    val page = state.page
    val form = state.form
    if (page == null || form == null) {
        if (state.error != null) Failure(state.error, viewModel::loadCreatePage) else Loading()
        return
    }
    val isSending = form.step == SendStep.Sending
    if (page.competitionField != null) {
        val hint = if (state.competition?.id == OWN_COMPETITION) {
            "Die Spiele trägst du danach selbst auf kicktipp.de ein."
        } else {
            "Du kannst ihn später ändern und mit anderen kombinieren."
        }
        Labelled("Wettbewerb", hint, form.messages.byField[page.competitionField]) {
            Picker(state.competition?.name.orEmpty(), enabled = !isSending) { close ->
                page.sections.forEach { section ->
                    Text(
                        section.title,
                        Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.primary,
                        fontWeight = FontWeight.Bold,
                    )
                    section.competitions.forEach { competition ->
                        PickerItem(competition.name, competition == state.competition) { close { viewModel.selectCompetition(competition) } }
                    }
                }
            }
        }
    }
    val name = form.form.nameField
    val player = form.form.playerField
    form.form.fields.forEach { field ->
        FormFieldInput(
            field = field,
            values = form.valuesOf(field),
            error = form.messages.byField[field.name],
            enabled = !isSending,
            onChange = { viewModel.editCreate(field.name, it) },
            onEnter = viewModel::askToCreate,
            label = when (field) {
                name -> "Name der Runde"
                player -> "Dein Name in der Runde"
                else -> field.label.ifEmpty { "Angabe" }
            },
            help = when (field) {
                name -> "Am besten ohne Wettbewerb und Jahr, dann passt er auch nächste Saison."
                player -> "2 bis 15 Zeichen. Leer lassen, wenn du nur Spielleiter bist und nicht mittippst."
                else -> field.help
            },
        )
    }
    val playerName = player?.let { form.valueOf(it.name).trim() }
    SendArea(
        form = form,
        action = "Runde gründen",
        question = "„${name?.let { form.valueOf(it.name).trim() }.orEmpty()}“ gründen?",
        details = listOfNotNull(
            state.competition?.name,
            playerName?.let { if (it.isEmpty()) "Du tippst nicht mit" else "Du spielst als $it" },
        ).joinToString(" · "),
        onAsk = viewModel::askToCreate,
        onCancel = viewModel::cancelCreate,
        onConfirm = viewModel::create,
    )
}

@Composable
private fun JoinContent(state: JoinState, viewModel: GroupsViewModel) {
    val colors = MaterialTheme.colorScheme
    val uriHandler = LocalUriHandler.current
    val address = "/${state.page?.slug ?: state.link.slug}/"
    // The button is wider than its icon, which belongs right below the title.
    Row(Modifier.offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
        ActionIcon(AppIcon.Back, "Zurück zur Auswahl", enabled = state.form?.step != SendStep.Sending, onClick = viewModel::leaveGroup)
        Text("kicktipp.de$address", Modifier.weight(1f), color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val page = state.page
    if (page == null) {
        if (state.error != null) Failure(state.error, viewModel::reloadGroup) else Loading()
        return
    }
    if (page.text.isNotEmpty()) Text(page.text, style = MaterialTheme.typography.bodyMedium)
    page.messages.notices.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
    val form = state.form
    if (form == null) {
        page.messages.errors.forEach { ErrorText(it) }
        val hint = if (state.isAnswer) {
            "Kicktipp führt dich noch nicht als Mitglied. Vielleicht muss der Spielleiter dich erst freischalten."
        } else {
            "Dieser Runde kannst du hier nicht beitreten. Frag den Spielleiter nach einer Einladung."
        }
        Text(hint, fontWeight = FontWeight.Bold)
        TextButton({ uriHandler.openUri(KICKTIPP_URL + address) }) { Text("Auf kicktipp.de ansehen") }
        return
    }
    form.form.fields.forEach { field ->
        FormFieldInput(
            field = field,
            values = form.valuesOf(field),
            error = form.messages.byField[field.name],
            enabled = form.step != SendStep.Sending,
            onChange = { viewModel.editJoin(field.name, it) },
            onEnter = viewModel::askToJoin,
        )
    }
    SendArea(
        form = form,
        action = "Beitreten",
        question = "„${state.name ?: page.slug}“ beitreten?",
        details = "Die anderen Mitglieder sehen dich dann in der Tabelle.",
        onAsk = viewModel::askToJoin,
        onCancel = viewModel::cancelJoin,
        onConfirm = viewModel::join,
    )
}

/** Why it did not work, and the button that asks once more before anything is sent. */
@Composable
private fun SendArea(form: FormState, action: String, question: String, details: String, onAsk: () -> Unit, onCancel: () -> Unit, onConfirm: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val messages = (form.messages.errors + listOfNotNull(form.failure)).distinct()
    if (messages.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { messages.forEach { ErrorText(it) } }
    if (form.step == SendStep.Editing) {
        Button(onAsk, Modifier.fillMaxWidth(), colors = brandButtonColors()) { Text(action, fontWeight = FontWeight.Bold) }
        return
    }
    val isSending = form.step == SendStep.Sending
    val focus = remember { FocusRequester() }
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(Unit) {
        focus.requestFocus()
        withFrameNanos { } // The dialog grows first.
        view.bringIntoView()
    }
    Column(
        Modifier.bringIntoViewRequester(view).fillMaxWidth().clip(cardShape).background(colors.surface).padding(
            start = 16.dp,
            end = 12.dp,
            top = 14.dp,
            bottom = 8.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(question, fontWeight = FontWeight.Black)
        Text(details, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            TextButton(onCancel, enabled = !isSending) { Text("Abbrechen") }
            Spacer(Modifier.width(8.dp))
            Button(onConfirm, Modifier.focusRequester(focus), enabled = !isSending, colors = brandButtonColors()) {
                if (isSending) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(16.dp), strokeWidth = 2.dp)
                Text(if (isSending) "Wird gesendet …" else action, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ErrorText(text: String) = Text(text, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)

@Composable
private fun Loading() = Text("Wird geladen …", color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Failure(text: String, onRetry: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        ActionIcon(AppIcon.Refresh, "Erneut versuchen", onClick = onRetry)
    }
}
