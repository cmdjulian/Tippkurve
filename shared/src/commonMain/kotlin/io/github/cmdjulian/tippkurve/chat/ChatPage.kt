package io.github.cmdjulian.tippkurve.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.cmdjulian.tippkurve.home.Message
import io.github.cmdjulian.tippkurve.home.PageContext
import io.github.cmdjulian.tippkurve.home.germanTime
import io.github.cmdjulian.tippkurve.ui.AppIcon
import io.github.cmdjulian.tippkurve.ui.AppIconImage
import io.github.cmdjulian.tippkurve.ui.BackHandler
import io.github.cmdjulian.tippkurve.ui.LocalKeyboardScroll
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** A chat that another part of the app leads to. */
internal data class ChatTarget(val community: String, val chat: ChatRef)

/** How the chats are connected to the rest of the app. */
internal class ChatAccess(
    /** Changes with every login, so that nobody sees the chats of somebody else. */
    val session: String,
    val reads: ChatReads,
    /** What to open, until [onTargetOpened]. */
    val target: ChatTarget?,
    val onTargetOpened: () -> Unit,
    val onRead: () -> Unit,
)

/** From this width on, the list stays next to the open chat. */
private val twoPaneBreakpoint = 720.dp
private val refreshPeriod = 20.seconds

/** Other chats matter less than the one that is open. */
private const val LIST_REFRESH = 3

/** The chats of the open group. */
@Composable
internal fun ChatPage(context: PageContext, access: ChatAccess) {
    val slug = context.community.slug
    val viewModel = viewModel(key = "chats/${access.session}/$slug") { ChatViewModel(slug, access.reads) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(viewModel, context.refreshes) {
        viewModel.loadList()
        viewModel.loadChat()
    }
    LaunchedEffect(viewModel, access.target) {
        val target = access.target?.takeIf { it.community == slug } ?: return@LaunchedEffect
        viewModel.open(target.chat)
        access.onTargetOpened()
    }
    LaunchedEffect(state.sessionExpired) { if (state.sessionExpired) context.onSessionExpired() }
    LifecycleResumeEffect(viewModel) {
        viewModel.setReading(true)
        onPauseOrDispose { viewModel.setReading(false) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.saveDrafts() }
    LaunchedEffect(state.open?.content?.lastMessage) { access.onRead() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, lifecycle) {
        var wasAway = false
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (wasAway) viewModel.loadChat()
            wasAway = true
            var rounds = 0
            while (true) {
                delay(refreshPeriod)
                viewModel.loadChat()
                if (++rounds % LIST_REFRESH == 0) viewModel.loadList()
            }
        }
    }

    val open = state.open
    val scroll = LocalKeyboardScroll.current
    BackHandler(enabled = open != null) { viewModel.close() }
    DisposableEffect(scroll, open != null) {
        val back = { true.also { viewModel.close() } }
        if (open != null) scroll?.onBack = back
        onDispose { if (scroll?.onBack === back) scroll.onBack = null }
    }
    // The open chat takes over the keys for scrolling.
    val list = rememberLazyListState()
    DisposableEffect(scroll, list, open != null) {
        if (open == null) scroll?.content = list
        onDispose { if (scroll?.content === list) scroll.content = null }
    }
    val now by produceState(germanTime(Clock.System.now())) {
        while (true) {
            delay(1.minutes)
            value = germanTime(Clock.System.now())
        }
    }
    var choosingMember by remember { mutableStateOf(false) }
    if (choosingMember) {
        LaunchedEffect(viewModel) { viewModel.loadContacts() }
        NewChatSheet(
            state = state,
            onOpen = {
                choosingMember = false
                viewModel.open(it)
            },
            onRetry = { viewModel.loadContacts() },
            onDismiss = { choosingMember = false },
        )
    }

    val chats = state.chats
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val twoPanes = maxWidth >= twoPaneBreakpoint
        val listWidth = if (maxWidth >= 1000.dp) 360.dp else 280.dp
        val chatList: @Composable (Modifier) -> Unit = { modifier ->
            Box(modifier) {
                when {
                    chats != null -> ChatListPanel(state, chats, now, list, onNew = { choosingMember = true }) { viewModel.open(it) }
                    state.error != null -> Message(state.error.orEmpty(), action = "Erneut versuchen") { viewModel.loadList() }
                    else -> Message("Chats werden geladen …")
                }
            }
        }
        val thread: @Composable (OpenChat, Modifier) -> Unit = { chat, modifier ->
            ChatThreadPanel(chat, viewModel, now, onBack = { viewModel.close() }.takeUnless { twoPanes }, modifier)
        }
        when {
            twoPanes -> Row(Modifier.fillMaxSize()) {
                chatList(Modifier.width(listWidth).fillMaxHeight())
                if (open != null) {
                    thread(open, Modifier.weight(1f))
                } else if (chats != null) {
                    NothingOpen(Modifier.weight(1f))
                }
            }

            open != null -> thread(open, Modifier.fillMaxSize())

            else -> chatList(Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun NothingOpen(modifier: Modifier) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.fillMaxHeight(), Arrangement.spacedBy(12.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        AppIconImage(AppIcon.Chat, color, size = 40.dp)
        Text("Wähle einen Chat aus", color = color)
    }
}
